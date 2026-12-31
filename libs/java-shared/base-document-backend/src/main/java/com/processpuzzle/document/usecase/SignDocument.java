package com.processpuzzle.document.usecase;

import com.processpuzzle.core.security.CurrentPrincipal;
import com.processpuzzle.document.domain.Document;
import com.processpuzzle.document.domain.DocumentContentConverter;
import com.processpuzzle.document.domain.DocumentRepository;
import com.processpuzzle.document.domain.DocumentSignature;
import com.processpuzzle.document.domain.DocumentSignatureRepository;
import com.processpuzzle.document.domain.PublishedDocument;
import com.processpuzzle.document.domain.PublishedDocumentRepository;
import com.processpuzzle.document.usecase.exception.DocumentAccessDeniedException;
import com.processpuzzle.document.usecase.exception.DocumentNotFoundException;
import com.processpuzzle.document.usecase.exception.DocumentPublishingConflictException;
import com.processpuzzle.document.usecase.service.DocumentGuard;
import com.processpuzzle.document.usecase.service.DocumentPlatformFacts;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Records that the current principal accepts one locale's published content, for one object — see
 * {@link DocumentSignature} for what is recorded and why.
 *
 * <p><b>Only published content is signable.</b> The snapshot is what a reader is shown; a draft can
 * change under the signer between reading and signing, and nobody else could ever see what they signed.
 *
 * <p><b>The signer comes from the security context, never from the request.</b> The access policy's
 * principal is preferred when the deploying application supplies one; otherwise the token's display
 * name, through {@link CurrentPrincipal}. With neither there is nobody to sign as, which is a 403 rather
 * than an anonymous signature.
 *
 * <p><b>Only a member signs, even a public document.</b> Reading follows {@link DocumentGuard#canRead},
 * where {@code isPublic} lets anyone in; signing does not, because a signature publishes a fact into the
 * organization's event stream that can advance its workflows. A token of another realm is a 403.
 *
 * <p>What this cannot check is the subject: this module knows nothing of base-entity, so whether the
 * signer is the person {@code subjectId} names is the calling workflow's business — it hands the task
 * to the right role.
 *
 * <p><b>Signing twice is answered, not repeated.</b> The same signer, object, locale and revision return
 * the existing signature with {@link Outcome#created()} false, and publish no second fact — a
 * double-clicked button must not advance a workflow twice.
 */
@Service
@Transactional
public class SignDocument {

    private final DocumentRepository repository;
    private final PublishedDocumentRepository publishedRepository;
    private final DocumentSignatureRepository signatureRepository;
    private final DocumentGuard guard;
    private final DocumentPlatformFacts facts;
    private final ObjectProvider<CurrentPrincipal> currentPrincipal;

    public SignDocument(DocumentRepository repository,
                        PublishedDocumentRepository publishedRepository,
                        DocumentSignatureRepository signatureRepository,
                        DocumentGuard guard,
                        DocumentPlatformFacts facts,
                        ObjectProvider<CurrentPrincipal> currentPrincipal) {
        this.repository = repository;
        this.publishedRepository = publishedRepository;
        this.signatureRepository = signatureRepository;
        this.guard = guard;
        this.facts = facts;
        this.currentPrincipal = currentPrincipal;
    }

    /** @param requestedLocale the locale read; the document's {@code sourceLocale} when null */
    public Outcome execute(String orgKey, String documentId, String subjectType, String subjectId,
                           String requestedLocale) {
        return execute(orgKey, documentId, subjectType, subjectId, requestedLocale, Map.of());
    }

    /** @param fieldValues the data-field values the signer was shown; recorded with a new signature */
    public Outcome execute(String orgKey, String documentId, String subjectType, String subjectId,
                           String requestedLocale, Map<String, String> fieldValues) {
        Document document = repository.findByOrgKeyAndId(orgKey, documentId)
                .orElseThrow(() -> new DocumentNotFoundException(orgKey, documentId));
        if (!guard.canRead(document)) {
            throw new DocumentNotFoundException(orgKey, documentId);
        }
        guard.requireOrganizationAccess(orgKey);
        Signer signer = signerOf(guard, currentPrincipal, orgKey)
                .orElseThrow(() -> new DocumentAccessDeniedException(
                        "There is no authenticated member of '" + orgKey + "' to sign document '" + documentId
                                + "' as"));

        String locale = requestedLocale == null ? document.getSourceLocale() : requestedLocale;
        PublishedDocument snapshot = publishedRepository.findByOrgKeyAndDocumentIdAndLocale(orgKey, documentId, locale)
                .orElseThrow(() -> DocumentPublishingConflictException.notPublished(documentId, locale));

        Optional<DocumentSignature> existing = signer.id() != null
                ? signatureRepository.findFirstByOrgKeyAndDocumentIdAndLocaleAndRevisionAndSubjectTypeAndSubjectIdAndSignedById(
                        orgKey, documentId, locale, snapshot.getPublishedRevision(), subjectType, subjectId, signer.id())
                : signatureRepository.findFirstByOrgKeyAndDocumentIdAndLocaleAndRevisionAndSubjectTypeAndSubjectIdAndSignedBy(
                        orgKey, documentId, locale, snapshot.getPublishedRevision(), subjectType, subjectId, signer.name());
        if (existing.isPresent()) {
            return new Outcome(existing.get(), false);
        }

        DocumentSignature created = new DocumentSignature(
                UUID.randomUUID().toString(), orgKey, documentId, document.getTitle(), locale,
                snapshot.getPublishedRevision(), hashOf(snapshot), subjectType, subjectId, signer.name(), signer.id(),
                Instant.now());
        created.recordFieldValues(fieldValues);
        DocumentSignature signature = signatureRepository.save(created);
        facts.signed(document, signature);
        return new Outcome(signature, true);
    }

    /** Who is acting as a member of {@code orgKey}; shared with {@link AttachSignedPdf}, which must agree. */
    static Optional<Signer> signerOf(DocumentGuard guard, ObjectProvider<CurrentPrincipal> currentPrincipal,
                                     String orgKey) {
        CurrentPrincipal principal = currentPrincipal.getIfAvailable();
        String fromPolicy = guard.currentPrincipal();
        if (fromPolicy != null && !fromPolicy.isBlank()) {
            return Optional.of(new Signer(fromPolicy, idOf(principal)));
        }
        if (principal == null || !isMember(principal, orgKey)) {
            return Optional.empty();
        }
        return principal.displayName().map(name -> new Signer(name, idOf(principal)));
    }

    /**
     * Whether the token belongs to {@code orgKey}: the realm of a tenant of its own, or the organization claim of a shared
     * realm, where the realm is the same for every tenant.
     */
    private static boolean isMember(CurrentPrincipal principal, String orgKey) {
        return principal.isMemberOf(orgKey) || principal.organizations().contains(orgKey);
    }

    /** The identity provider's id of whoever is acting, when something is acting and has one. */
    private static String idOf(CurrentPrincipal principal) {
        return principal == null ? null : principal.subject().filter(id -> !id.isBlank()).orElse(null);
    }

    /**
     * Whoever signs: the name that is shown, and the identity provider's id where there is one. Signing twice for the
     * same object is the same signature when the signers are the same, which the ids settle when both have one and
     * the names otherwise.
     */
    record Signer(String name, String id) {
        boolean is(DocumentSignature signature) {
            return id != null && signature.getSignedById() != null ? id.equals(signature.getSignedById()) : name.equals(signature.getSignedBy());
        }
    }

    /** Hex SHA-256 of the block list exactly as it is stored, so the hash can be recomputed from the row. */
    static String hashOf(PublishedDocument snapshot) {
        String stored = new DocumentContentConverter().convertToDatabaseColumn(snapshot.getContent());
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(stored.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException absent) {
            throw new IllegalStateException("SHA-256 is required of every Java platform", absent);
        }
    }

    /** @param created false when the same signature already existed and was returned as it was */
    public record Outcome(DocumentSignature signature, boolean created) {
    }
}
