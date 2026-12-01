package com.processpuzzle.baseentity.adapter.inbound;

import com.processpuzzle.baseentity.definition.adapters.inbound.EntityDefinitionMapper;
import com.processpuzzle.baseentity.definition.domain.BaseEntityDefinition;
import com.processpuzzle.baseentity.definition.usecases.inbound.FindEntityDefinitionsByCodesUseCase;
import com.processpuzzle.core.definition.CanonicalYaml;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.ExportResult;
import com.processpuzzle.core.definition.ExportedFile;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Writes the <em>released</em> entity definitions of an organization as bundle files, one {@code entities/<code>.yaml}
 * per definition, in the {@code entityDefinitions:} format {@link EntityDefinitionImportParticipant} reads.
 *
 * <p>A definition is what the API model says of it, minus what is assigned rather than authored (ids, versions, audit
 * fields, the organization, the release state — the same set {@link EntityDefinitionFingerprint} leaves out, so an
 * export of an untouched definition and its fingerprint always agree about what the definition is). The attributes are
 * sorted by code, as the fingerprint sorts them: they are a set, and the order a database returns them in must not show
 * in a file that is committed to Git. Their {@code displayOrder} says where each one is shown.
 */
@Component
public class EntityDefinitionExporter {

    static final String GROUP = "entities";
    private static final String LIST = "entityDefinitions";
    private static final Set<String> VOLATILE_FIELDS =
        Set.of("id", "version", "createdAt", "createdBy", "updatedAt", "updatedBy", "organizationId", "releaseState");

    private final FindEntityDefinitionsByCodesUseCase findByCodes;
    private final EntityDefinitionMapper mapper;

    public EntityDefinitionExporter(FindEntityDefinitionsByCodesUseCase findByCodes, EntityDefinitionMapper mapper) {
        this.findByCodes = findByCodes;
        this.mapper = mapper;
    }

    /** The files of the released definitions among {@code codes}; the others are named, not written. */
    public ExportResult export(String orgKey, Set<String> codes) {
        List<BaseEntityDefinition> released = findByCodes.find(orgKey, codes, Channel.RELEASED).stream()
            .sorted(Comparator.comparing(BaseEntityDefinition::getCode))
            .toList();
        Set<String> notReleased = new LinkedHashSet<>(codes);
        released.forEach(definition -> notReleased.remove(definition.getCode()));
        List<ExportedFile> files = released.stream().map(this::file).toList();
        return new ExportResult(files, notReleased);
    }

    private ExportedFile file(BaseEntityDefinition definition) {
        return new ExportedFile(GROUP + "/" + ExportedFile.fileName(definition.getCode()) + ".yaml",
            CanonicalYaml.of(Map.of(LIST, List.of(model(definition))), VOLATILE_FIELDS));
    }

    private com.processpuzzle.baseentity.model.BaseEntityDefinition model(BaseEntityDefinition definition) {
        com.processpuzzle.baseentity.model.BaseEntityDefinition model = mapper.toModel(definition);
        // Cleared rather than only stripped: the canonical writer has no java.time module.
        model.setCreatedAt(null);
        model.setUpdatedAt(null);
        if (model.getAttributes() != null) {
            model.setAttributes(model.getAttributes().stream()
                .sorted(Comparator.comparing(attribute -> attribute.getCode() == null ? "" : attribute.getCode()))
                .toList());
        }
        return model;
    }
}
