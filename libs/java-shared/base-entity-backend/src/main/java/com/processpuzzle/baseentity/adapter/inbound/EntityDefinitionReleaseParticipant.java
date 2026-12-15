package com.processpuzzle.baseentity.adapter.inbound;

import com.processpuzzle.baseentity.definition.domain.BaseEntityAttribute;
import com.processpuzzle.baseentity.definition.domain.BaseEntityDefinition;
import com.processpuzzle.baseentity.definition.domain.EntityDefinitionRepository;
import com.processpuzzle.baseentity.definition.domain.SharedTypes;
import com.processpuzzle.baseentity.definition.domain.ValueKind;
import com.processpuzzle.baseentity.definition.usecases.outbound.EntityInstanceDataPort;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.DefinitionKinds;
import com.processpuzzle.core.definition.DefinitionReference;
import com.processpuzzle.core.definition.HostEntityTypes;
import com.processpuzzle.core.definition.MigrationStep;
import com.processpuzzle.core.definition.PendingChange;
import com.processpuzzle.core.definition.ProblemResolution;
import com.processpuzzle.core.definition.ReleaseCandidate;
import com.processpuzzle.core.definition.ReleaseParticipant;
import com.processpuzzle.core.definition.ReleaseProblem;
import com.processpuzzle.core.tenancy.DataSpaceDirectory;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Releases entity definitions: copies each draft onto its released row, and deletes the released rows whose draft
 * was deleted. The running application validates and stores entity objects against the released row only.
 *
 * <p><strong>What it refuses.</strong> Objects are not migrated from one release to the next, so a change some
 * existing objects would no longer fit is an error, which says how many objects:
 * <ul>
 *   <li>a definition removed while it has objects;</li>
 *   <li>a required attribute added without a default, while objects have no value for it;</li>
 *   <li>an attribute whose value kind or multiplicity changes, while objects hold values of another shape;</li>
 *   <li>a definition switching between embedded and stand-alone while it has objects — they are stored the other
 *   way.</li>
 * </ul>
 * Warnings, which a designer may release past: an attribute removed while objects hold values for it (they stay
 * stored, unread), and an attribute that becomes required while objects have no value for it (they cannot be saved
 * until they get one). The objects are judged by what they hold, so a change no object's data contradicts — a type
 * changed on an attribute nobody filled in — is no problem. A rename is a removal and an addition, and is judged as
 * such.
 *
 * <p>A problem a {@link EntityMigrationParticipant migration step} can resolve says how: a removed attribute may be
 * renamed to one the draft adds in its place, and an attribute objects have no value for may be filled.
 */
@Component
public class EntityDefinitionReleaseParticipant implements ReleaseParticipant {

    private final EntityDefinitionRepository repository;
    private final EntityInstanceDataPort instances;
    private final EntityDefinitionFingerprint fingerprint;
    private final ObjectProvider<DataSpaceDirectory> dataSpaces;
    private final ObjectProvider<HostEntityTypes> hostTypes;

    public EntityDefinitionReleaseParticipant(EntityDefinitionRepository repository,
                                              EntityInstanceDataPort instances,
                                              EntityDefinitionFingerprint fingerprint,
                                              ObjectProvider<DataSpaceDirectory> dataSpaces,
                                              ObjectProvider<HostEntityTypes> hostTypes) {
        this.repository = repository;
        this.instances = instances;
        this.fingerprint = fingerprint;
        this.dataSpaces = dataSpaces;
        this.hostTypes = hostTypes;
    }

    @Override
    public String kind() {
        return DefinitionKinds.ENTITY;
    }

    @Override
    public int order() {
        return DefinitionKinds.ENTITY_ORDER;
    }

    @Override
    public Set<String> drafts(String orgKey) {
        return byCode(orgKey, Channel.DRAFT).keySet();
    }

    /**
     * Each draft's code, and its name too: a definition is keyed by its code, but the rest of the platform — an app's
     * routes, a state machine, the screens — names the entity type by its name.
     *
     * <p>The names a module of the host serves itself (a {@code Document}) are referable by every organization, though
     * none defines them: see {@link HostEntityTypes}.
     */
    @Override
    public Set<String> referableKeys(String orgKey) {
        Set<String> keys = new TreeSet<>();
        for (BaseEntityDefinition draft : byCode(orgKey, Channel.DRAFT).values()) {
            keys.add(draft.getCode());
            addNames(keys, draft);
        }
        sharedTypesOfCommon(orgKey).forEach(shared -> addNames(keys, shared));
        hostTypes.orderedStream().forEach(host -> keys.addAll(host.names()));
        return keys;
    }

    /** Code and name of each released type that has no draft answering to them any more: removed, or renamed. */
    @Override
    public Set<String> removedReferableKeys(String orgKey) {
        Set<String> kept = new TreeSet<>();
        byCode(orgKey, Channel.DRAFT).values().forEach(draft -> addNames(kept, draft));
        Set<String> removed = new TreeSet<>();
        byCode(orgKey, Channel.RELEASED).values().forEach(released -> addNames(removed, released));
        removed.removeAll(kept);
        return removed;
    }

    private static void addNames(Set<String> keys, BaseEntityDefinition definition) {
        keys.add(definition.getCode());
        if (definition.getName() != null && !definition.getName().isBlank()) {
            keys.add(definition.getName());
        }
    }

    /**
     * The types the organization's commons share, as released — of every starter it installed that has a common: the
     * organization may refer to them but does not release them — nor the embedded components of them, which live in their records — so they are referable without being among its
     * {@linkplain #drafts drafts}.
     */
    private List<BaseEntityDefinition> sharedTypesOfCommon(String orgKey) {
        DataSpaceDirectory directory = dataSpaces.getIfAvailable();
        if (directory == null) {
            return List.of();
        }
        return directory.commonsOf(orgKey).stream()
            .flatMap(common -> repository.findAllByOrgKeyAndChannel(common, Channel.RELEASED).stream())
            .filter(definition -> SharedTypes.sharingOf(repository, definition).isPresent())
            .toList();
    }

    @Override
    public List<PendingChange> pending(String orgKey) {
        Map<String, BaseEntityDefinition> drafts = byCode(orgKey, Channel.DRAFT);
        Map<String, BaseEntityDefinition> released = byCode(orgKey, Channel.RELEASED);
        Set<String> codes = new TreeSet<>(drafts.keySet());
        codes.addAll(released.keySet());

        List<PendingChange> pending = new ArrayList<>();
        for (String code : codes) {
            PendingChange change = PendingChange.between(kind(), code,
                fingerprint.of(drafts.get(code)), fingerprint.of(released.get(code)));
            if (change != null) {
                pending.add(change);
            }
        }
        return pending;
    }

    @Override
    public List<DefinitionReference> references(String orgKey) {
        List<DefinitionReference> references = new ArrayList<>();
        for (BaseEntityDefinition draft : byCode(orgKey, Channel.DRAFT).values()) {
            draft.getComponentParents().forEach(parent ->
                references.add(DefinitionReference.required(kind(), draft.getCode(), DefinitionKinds.ENTITY, parent)));
            draft.getAttributes().stream()
                .map(BaseEntityAttribute::getLinkedEntityType)
                .filter(linked -> linked != null && !linked.isBlank())
                .distinct()
                .forEach(linked ->
                    references.add(DefinitionReference.required(kind(), draft.getCode(), DefinitionKinds.ENTITY, linked)));
        }
        return references;
    }

    @Override
    public List<ReleaseProblem> check(String orgKey, ReleaseCandidate candidate) {
        Map<String, BaseEntityDefinition> drafts = byCode(orgKey, Channel.DRAFT);
        Map<String, BaseEntityDefinition> released = byCode(orgKey, Channel.RELEASED);
        List<ReleaseProblem> problems = new ArrayList<>();
        for (BaseEntityDefinition current : released.values()) {
            BaseEntityDefinition draft = drafts.get(current.getCode());
            if (Objects.equals(fingerprint.of(draft), fingerprint.of(current))) {
                continue;
            }
            List<Map<String, Object>> payloads = instances.payloadsOf(orgKey, current.getCode());
            if (payloads.isEmpty()) {
                continue;
            }
            if (draft == null) {
                problems.add(ReleaseProblem.error(kind(), current.getCode(), "entity.release.removedWithObjects",
                        "'%s' still has %d object(s); delete them before releasing its removal."
                            .formatted(current.getCode(), payloads.size()))
                    .about(null, (long) payloads.size()));
            } else {
                problems.addAll(attributeProblems(current, draft, payloads));
            }
        }
        return problems;
    }

    /** What changing {@code current} into {@code draft} would do to the objects that already exist. */
    private List<ReleaseProblem> attributeProblems(BaseEntityDefinition current, BaseEntityDefinition draft,
                                                   List<Map<String, Object>> payloads) {
        String code = current.getCode();
        List<ReleaseProblem> problems = new ArrayList<>();
        if (current.isEmbedded() != draft.isEmbedded()) {
            problems.add(ReleaseProblem.error(kind(), code, "entity.release.embeddingChanged",
                    "'%s' cannot switch between embedded and stand-alone while it has %d object(s)."
                        .formatted(code, payloads.size()))
                .about(null, (long) payloads.size()));
        }
        Map<String, BaseEntityAttribute> before = attributesOf(current);
        Map<String, BaseEntityAttribute> after = attributesOf(draft);
        before.forEach((attributeCode, old) -> {
            BaseEntityAttribute changed = after.get(attributeCode);
            if (changed == null) {
                removedAttribute(code, old, before, after, payloads, problems);
            } else if (old.getValueKind() != changed.getValueKind() || old.isMultiValued() != changed.isMultiValued()) {
                retypedAttribute(code, changed, payloads, problems);
            } else if (!old.isRequired() && changed.isRequired() && changed.getDefaultValue() == null) {
                nowRequiredAttribute(code, changed, payloads, problems);
            }
        });
        after.forEach((attributeCode, added) -> {
            if (!before.containsKey(attributeCode) && added.isRequired() && added.getDefaultValue() == null) {
                addedRequiredAttribute(code, added, payloads, problems);
            }
        });
        return problems;
    }

    private void removedAttribute(String code, BaseEntityAttribute old, Map<String, BaseEntityAttribute> before,
                                  Map<String, BaseEntityAttribute> after, List<Map<String, Object>> payloads,
                                  List<ReleaseProblem> problems) {
        String attributeCode = old.getCode();
        long holding = count(payloads, attributeCode, value -> !StoredValues.isBlank(value));
        if (holding > 0) {
            problems.add(ReleaseProblem.warning(kind(), code, "entity.release.attributeRemoved",
                    "'%s.%s' is removed; the values %d object(s) hold for it stay stored but are no longer shown."
                        .formatted(code, attributeCode, holding))
                .about(attributeCode, holding)
                .resolvableBy(renames(code, old, before, after)));
        }
    }

    private void retypedAttribute(String code, BaseEntityAttribute changed, List<Map<String, Object>> payloads,
                                  List<ReleaseProblem> problems) {
        String attributeCode = changed.getCode();
        long misfits = count(payloads, attributeCode, value -> !StoredValues.isBlank(value)
            && !StoredValues.fits(value, changed.getValueKind(), changed.isMultiValued()));
        if (misfits > 0) {
            problems.add(ReleaseProblem.error(kind(), code, "entity.release.attributeTypeChanged",
                    "'%s.%s' changes its type, but %d object(s) hold values that do not fit the new one."
                        .formatted(code, attributeCode, misfits))
                .about(attributeCode, misfits));
        }
    }

    private void nowRequiredAttribute(String code, BaseEntityAttribute changed, List<Map<String, Object>> payloads,
                                      List<ReleaseProblem> problems) {
        String attributeCode = changed.getCode();
        long empty = count(payloads, attributeCode, StoredValues::isBlank);
        if (empty > 0) {
            problems.add(ReleaseProblem.warning(kind(), code, "entity.release.attributeNowRequired",
                    "'%s.%s' becomes required; %d object(s) without a value cannot be saved until they get one."
                        .formatted(code, attributeCode, empty))
                .about(attributeCode, empty)
                .resolvableBy(fill(code, changed)));
        }
    }

    private void addedRequiredAttribute(String code, BaseEntityAttribute added, List<Map<String, Object>> payloads,
                                        List<ReleaseProblem> problems) {
        String attributeCode = added.getCode();
        long empty = count(payloads, attributeCode, StoredValues::isBlank);
        if (empty > 0) {
            problems.add(ReleaseProblem.error(kind(), code, "entity.release.requiredWithoutDefault",
                    "'%s.%s' is required and has no default, but %d object(s) have no value for it."
                        .formatted(code, attributeCode, empty))
                .about(attributeCode, empty)
                .resolvableBy(fill(code, added)));
        }
    }

    /**
     * Renaming the removed attribute {@code old} to an attribute the draft adds in its place — one of the same shape.
     * None when the draft adds no such attribute.
     */
    private List<ProblemResolution> renames(String code, BaseEntityAttribute old, Map<String, BaseEntityAttribute> before,
                                            Map<String, BaseEntityAttribute> after) {
        List<String> candidates = after.values().stream()
            .filter(added -> !before.containsKey(added.getCode()))
            .filter(added -> added.getValueKind() == old.getValueKind() && added.isMultiValued() == old.isMultiValued())
            .map(BaseEntityAttribute::getCode)
            .toList();
        if (candidates.isEmpty()) {
            return List.of();
        }
        return List.of(ProblemResolution.asking(
            new MigrationStep(null, kind(), code, EntityMigrationParticipant.RENAME_ATTRIBUTE, old.getCode(), Map.of()),
            "to", "text", candidates));
    }

    /**
     * Filling the attribute where objects have no value, with one the designer gives. None for a reference or a
     * multi-valued attribute, whose value a designer does not type.
     */
    private List<ProblemResolution> fill(String code, BaseEntityAttribute attribute) {
        String inputKind = switch (attribute.getValueKind()) {
            case TEXT, ENUM -> "text";
            case NUMBER -> "number";
            case BOOLEAN -> "boolean";
            case DATE -> "date";
            case DATE_TIME -> "dateTime";
            case REFERENCE, PERIOD -> null;
        };
        if (inputKind == null || attribute.isMultiValued()) {
            return List.of();
        }
        List<String> choices = attribute.getValueKind() == ValueKind.ENUM && attribute.getEnumValues() != null
            ? attribute.getEnumValues() : List.of();
        return List.of(ProblemResolution.asking(
            new MigrationStep(null, kind(), code, EntityMigrationParticipant.FILL_ATTRIBUTE, attribute.getCode(), Map.of()),
            "value", inputKind, choices));
    }

    /** How many of the objects hold, under {@code attributeCode}, a value that {@code matches}. */
    private static long count(List<Map<String, Object>> payloads, String attributeCode, Predicate<Object> matches) {
        return payloads.stream().map(payload -> payload.get(attributeCode)).filter(matches).count();
    }

    @Override
    public void release(String orgKey) {
        Map<String, BaseEntityDefinition> drafts = byCode(orgKey, Channel.DRAFT);
        Map<String, BaseEntityDefinition> released = byCode(orgKey, Channel.RELEASED);
        drafts.forEach((code, draft) -> {
            BaseEntityDefinition current = released.get(code);
            if (current == null) {
                repository.save(BaseEntityDefinition.releasedCopyOf(draft));
            } else {
                current.releaseFrom(draft);
                repository.save(current);
            }
        });
        released.forEach((code, current) -> {
            if (!drafts.containsKey(code)) {
                repository.delete(current);
            }
        });
    }

    private Map<String, BaseEntityDefinition> byCode(String orgKey, Channel channel) {
        return repository.findAllByOrgKeyAndChannel(orgKey, channel).stream()
            .collect(Collectors.toMap(BaseEntityDefinition::getCode, Function.identity(), (a, b) -> a, LinkedHashMap::new));
    }

    private static Map<String, BaseEntityAttribute> attributesOf(BaseEntityDefinition definition) {
        return definition.getAttributes().stream()
            .collect(Collectors.toMap(BaseEntityAttribute::getCode, Function.identity(), (a, b) -> a, LinkedHashMap::new));
    }
}
