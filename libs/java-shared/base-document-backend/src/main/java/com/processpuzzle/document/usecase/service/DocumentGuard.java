package com.processpuzzle.document.usecase.service;

import com.processpuzzle.document.domain.Document;
import com.processpuzzle.document.domain.DocumentRoles;
import com.processpuzzle.document.usecase.exception.DocumentAccessDeniedException;
import com.processpuzzle.document.usecase.exception.DocumentPublishingConflictException;
import com.processpuzzle.document.usecase.port.DocumentAccessPolicy;
import com.processpuzzle.document.usecase.port.PermitAllDocumentAccessPolicy;
import com.processpuzzle.core.tenancy.RolesReferenced;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Stream;

/**
 * The single place this feature consults {@link DocumentAccessPolicy}. Use cases depend on this
 * component, never on the port directly.
 *
 * <p>The policy is resolved with {@link ObjectProvider#getIfUnique}, not
 * {@code @ConditionalOnMissingBean} — same reasoning {@code OrganizationGuard} documents in
 * base-app: that condition is only reliable inside auto-configuration, which is processed after
 * user beans are registered, and the deploying application component-scans {@code com.processpuzzle}
 * anyway. {@code getIfUnique} is order-independent.
 *
 * <h2>The access ladder</h2>
 *
 * <p>Reading resolves in one order, and the order is the whole design:
 *
 * <ol>
 *   <li>{@code isPublic} — anyone, authenticated or not. Nothing else is consulted.
 *   <li>otherwise the principal must be authenticated and a member of the organization,
 *   <li>and must hold one of {@code readerRoles}, unless that list is empty, which means any member.
 * </ol>
 *
 * <p>Editing and publishing never take the first rung: {@code isPublic} widens who may <em>read</em>
 * published content and says nothing about who may write. A public document is still edited only by
 * its editors.
 */
@Component
public class DocumentGuard {

    private static final String ROLES_DESCRIPTION = "Referenced by documents and content books";

    private final DocumentAccessPolicy policy;
    private final ApplicationEventPublisher events;

    @Autowired
    public DocumentGuard(ObjectProvider<DocumentAccessPolicy> policyProvider, ApplicationEventPublisher events) {
        this.policy = policyProvider.getIfUnique(PermitAllDocumentAccessPolicy::new);
        this.events = events;
    }

    /** For callers that have no one to tell about the roles they name. */
    public DocumentGuard(ObjectProvider<DocumentAccessPolicy> policyProvider) {
        this(policyProvider, event -> { });
    }

    /**
     * Tells the organization's role catalog that these access roles are now in use, so each exists in
     * the identity provider and can be picked on My Profile. Called by every use case that stores
     * {@link DocumentRoles}; it sits here because this is the one component they all already share.
     */
    public void declareRoles(String orgKey, DocumentRoles roles) {
        List<String> named = Stream.of(roles.readerRoles(), roles.editorRoles(), roles.publisherRoles())
                .flatMap(List::stream)
                .toList();
        if (!named.isEmpty()) {
            events.publishEvent(new RolesReferenced(orgKey, ROLES_DESCRIPTION, named));
        }
    }

    /** Rejects the call with 403 when the principal is not a member of {@code orgKey}. */
    public void requireOrganizationAccess(String orgKey) {
        policy.requireAccess(orgKey);
    }

    /**
     * Whether the principal may read this document's <em>published</em> content.
     *
     * <p>Returns a boolean rather than throwing, because the public read path turns a denial into
     * 404 rather than 403 — telling an anonymous caller "this exists but you may not see it" leaks
     * exactly what a private document is for.
     */
    public boolean canRead(Document document) {
        return canRead(document.accessOrgKey(), document.isPublic(), document.getRoles());
    }

    /**
     * The same ladder for anything that carries the document access fields — a {@code ContentBook}
     * guards its tree with them. One ladder rather than a second copy, so the two cannot drift.
     */
    public boolean canRead(String orgKey, boolean isPublic, DocumentRoles roles) {
        if (isPublic) {
            return true;
        }
        if (!policy.isAuthenticated()) {
            return false;
        }
        try {
            requireOrganizationAccess(orgKey);
        } catch (DocumentAccessDeniedException denied) {
            return false;
        }
        return holdsAnyOf(roles.readerRoles());
    }

    /** Rejects with 403 unless the principal may edit this document's metadata or draft content. */
    public void requireEditor(Document document) {
        requireEditor(document.accessOrgKey(), document.getRoles(), "document", document.getId());
    }

    /**
     * {@link #requireEditor(Document)} for anything that carries the document access fields.
     *
     * @param subjectKind what is being edited, for the refusal's message — {@code "content book"}
     */
    public void requireEditor(String orgKey, DocumentRoles roles, String subjectKind, String subjectId) {
        requireOrganizationAccess(orgKey);
        if (!holdsAnyOf(roles.editorRoles())) {
            throw DocumentAccessDeniedException.lacksRole("edit", subjectKind, subjectId);
        }
    }

    /**
     * Rejects with 403 unless the principal may publish, unpublish or discard a draft.
     * {@code publisherRoles} falling back to {@code editorRoles} is decided by
     * {@code DocumentRoles.effectivePublisherRoles()}, so the fallback is defined once next to the
     * data rather than re-derived at each call site.
     */
    public void requirePublisher(Document document) {
        requireOrganizationAccess(document.accessOrgKey());
        if (!holdsAnyOf(document.getRoles().effectivePublisherRoles())) {
            throw DocumentAccessDeniedException.lacksRole("publish", document.getId());
        }
    }

    /**
     * Rejects with 409 once the document is archived: archiving is what locks it, so every write to it
     * but a delete calls this after its permission check.
     */
    public void requireWritable(Document document) {
        if (document.isArchived()) {
            throw DocumentPublishingConflictException.archived(document.getId());
        }
    }

    /** Who is acting, for audit fields. {@code null} when there is no identity provider wired. */
    public String currentPrincipal() {
        return policy.currentPrincipal();
    }

    private boolean holdsAnyOf(List<String> roles) {
        if (roles == null || roles.isEmpty()) {
            return true;
        }
        return policy.hasAnyRole(roles);
    }
}
