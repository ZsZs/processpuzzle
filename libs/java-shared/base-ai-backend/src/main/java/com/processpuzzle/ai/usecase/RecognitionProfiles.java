package com.processpuzzle.ai.usecase;

import com.processpuzzle.ai.domain.EnrollmentPhotoRepository;
import com.processpuzzle.ai.domain.MatchingSettings;
import com.processpuzzle.ai.domain.RecognitionProfile;
import com.processpuzzle.ai.domain.RecognitionProfileRepository;
import com.processpuzzle.ai.usecase.exception.AiRequestException;
import com.processpuzzle.ai.usecase.port.SubjectDirectory;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The recognition-profile use cases. Plain CRUD over one row with one validation routine, gathered in
 * one service for the reason base-widget gives for its {@code WidgetDefinitionCrud}.
 */
@Service
public class RecognitionProfiles {

    private static final String INVALID_PROFILE = "ai.profile.invalid";

    private final RecognitionProfileRepository profiles;
    private final EnrollmentPhotoRepository photos;
    private final SubjectDirectory subjects;
    private final OrganizationGuard guard;

    public RecognitionProfiles(RecognitionProfileRepository profiles, EnrollmentPhotoRepository photos,
                               ObjectProvider<SubjectDirectory> subjects, OrganizationGuard guard) {
        this.profiles = profiles;
        this.photos = photos;
        this.subjects = subjects.getIfUnique(() -> SubjectDirectory.PERMISSIVE);
        this.guard = guard;
    }

    @Transactional(readOnly = true)
    public Page<RecognitionProfile> findAll(String orgKey, Pageable pageable) {
        guard.requireAccess(orgKey);
        return profiles.findByOrgKey(orgKey, pageable);
    }

    @Transactional(readOnly = true)
    public RecognitionProfile find(String orgKey, String entityName) {
        guard.requireAccess(orgKey);
        return require(orgKey, entityName);
    }

    @Transactional
    public RecognitionProfile create(String orgKey, Draft draft) {
        guard.requireDesign(orgKey);
        validate(orgKey, draft.entityName(), draft);
        if (profiles.existsByOrgKeyAndEntityName(orgKey, draft.entityName())) {
            throw AiRequestException.conflict("ai.profile.already-exists",
                    "Entity type '" + draft.entityName() + "' already has a recognition profile.");
        }
        RecognitionProfile profile = new RecognitionProfile(orgKey, draft.entityName());
        apply(profile, draft);
        return profiles.save(profile);
    }

    /**
     * Creates a bundled default unless the entity type already has a profile; never overwrites one.
     *
     * <p>Trusted input, so no access check — there is no caller at startup — and no check that the entity
     * type exists: base-entity seeds its own defaults on the same startup event, in no guaranteed order
     * relative to this, so the type may not exist <em>yet</em>. Everything else is validated as on create.
     *
     * @return the created profile, or empty when one was already present
     */
    @Transactional
    public Optional<RecognitionProfile> seed(String orgKey, Draft draft) {
        validateStructure(draft.entityName(), draft);
        if (profiles.existsByOrgKeyAndEntityName(orgKey, draft.entityName())) {
            return Optional.empty();
        }
        RecognitionProfile profile = new RecognitionProfile(orgKey, draft.entityName());
        apply(profile, draft);
        return Optional.of(profiles.save(profile));
    }

    /**
     * Creates or replaces a profile from a starter's bundle. Trusted input like {@link #seed}: the caller is the install
     * itself, which runs as ProcessPuzzle staff for an organization they are not a member of, so there is no access check.
     * The rules of create and update still apply.
     */
    @Transactional
    public RecognitionProfile importProfile(String orgKey, Draft draft) {
        validate(orgKey, draft.entityName(), draft);
        RecognitionProfile profile = profiles.findByOrgKeyAndEntityName(orgKey, draft.entityName())
                .orElseGet(() -> new RecognitionProfile(orgKey, draft.entityName()));
        apply(profile, draft);
        return profiles.save(profile);
    }

    /** Deletes a profile on a starter's behalf, without an access check. The caller checks that no subject is enrolled. */
    @Transactional
    public void discard(String orgKey, String entityName) {
        profiles.delete(require(orgKey, entityName));
    }

    /** Full replacement; the path's entityName is the source of truth, as the contract says. */
    @Transactional
    public RecognitionProfile update(String orgKey, String entityName, Draft draft) {
        guard.requireDesign(orgKey);
        RecognitionProfile profile = require(orgKey, entityName);
        validate(orgKey, entityName, draft);
        apply(profile, draft);
        return profiles.save(profile);
    }

    @Transactional
    public void delete(String orgKey, String entityName) {
        guard.requireDesign(orgKey);
        RecognitionProfile profile = require(orgKey, entityName);
        if (photos.existsByOrgKeyAndEntityName(orgKey, entityName)) {
            throw AiRequestException.conflict("ai.profile.has-enrollments",
                    "Subjects of '" + entityName + "' are still enrolled; delete their enrollments first.");
        }
        profiles.delete(profile);
    }

    /**
     * The profile, for another use case of this module; no access check of its own. Public, not
     * package-private: this bean is proxied for its transactions, and a method the proxy does not
     * override would run against the proxy's own empty fields.
     */
    public RecognitionProfile require(String orgKey, String entityName) {
        return profiles.findByOrgKeyAndEntityName(orgKey, entityName)
                .orElseThrow(() -> AiRequestException.notFound("ai.profile.not-found",
                        "Entity type '" + entityName + "' has no recognition profile."));
    }

    private void apply(RecognitionProfile profile, Draft draft) {
        profile.setName(draft.name());
        profile.setDescription(draft.description());
        profile.setDetectorClass(draft.detectorClass());
        profile.setGalleryAttributeKey(draft.galleryAttributeKey());
        profile.setIdentifierAttributeKey(blankToNull(draft.identifierAttributeKey()));
        profile.setIdentifierPattern(blankToNull(draft.identifierPattern()));
        profile.setMatching(draft.matching() == null ? MatchingSettings.defaults() : draft.matching());
    }

    private void validate(String orgKey, String entityName, Draft draft) {
        validateStructure(entityName, draft);
        if (!subjects.entityTypeExists(orgKey, entityName)) {
            throw AiRequestException.notFound("ai.profile.entity-not-found",
                    "'" + entityName + "' is not an entity type of this organization.");
        }
        if (!subjects.isPhotoAttribute(orgKey, entityName, draft.galleryAttributeKey())) {
            throw AiRequestException.invalid("ai.profile.gallery-attribute-invalid",
                    "'" + draft.galleryAttributeKey() + "' is not an artifact attribute of '" + entityName + "'.");
        }
        String attribute = blankToNull(draft.identifierAttributeKey());
        if (attribute != null && !subjects.isTextAttribute(orgKey, entityName, attribute)) {
            throw AiRequestException.invalid("ai.profile.identifier-attribute-invalid",
                    "'" + attribute + "' is not a text attribute of '" + entityName + "'.");
        }
    }

    /** What can be checked without asking another feature. */
    private void validateStructure(String entityName, Draft draft) {
        if (entityName == null || entityName.isBlank()) {
            throw AiRequestException.invalid(INVALID_PROFILE, "entityName is required.");
        }
        if (draft.name() == null || draft.name().isBlank()) {
            throw AiRequestException.invalid(INVALID_PROFILE, "name is required.");
        }
        if (draft.detectorClass() == null || draft.detectorClass().isBlank()) {
            throw AiRequestException.invalid(INVALID_PROFILE, "detectorClass is required.");
        }
        if (draft.galleryAttributeKey() == null || draft.galleryAttributeKey().isBlank()) {
            throw AiRequestException.invalid(INVALID_PROFILE, "galleryAttributeKey is required.");
        }
        String pattern = blankToNull(draft.identifierPattern());
        if (pattern != null) {
            try {
                Pattern.compile(pattern);
            } catch (PatternSyntaxException e) {
                throw AiRequestException.invalid("ai.profile.identifier-pattern-invalid",
                        "identifierPattern is not a valid regular expression: " + e.getDescription());
            }
        }
        validateMatching(draft.matching());
    }

    private static void validateMatching(MatchingSettings matching) {
        if (matching != null) {
            requireFraction("identifierWeight", matching.getIdentifierWeight());
            requireFraction("acceptScore", matching.getAcceptScore());
            requireFraction("acceptMargin", matching.getAcceptMargin());
            if (matching.getSampleFps() < 0.5 || matching.getSampleFps() > 30) {
                throw AiRequestException.invalid(INVALID_PROFILE, "sampleFps must be between 0.5 and 30.");
            }
        }
    }

    private static void requireFraction(String name, double value) {
        if (value < 0 || value > 1) {
            throw AiRequestException.invalid(INVALID_PROFILE, name + " must be between 0 and 1.");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    /** The writable half of a profile, as the use cases receive it. */
    public record Draft(
            String entityName,
            String name,
            String description,
            String detectorClass,
            String galleryAttributeKey,
            String identifierAttributeKey,
            String identifierPattern,
            MatchingSettings matching) {
    }
}
