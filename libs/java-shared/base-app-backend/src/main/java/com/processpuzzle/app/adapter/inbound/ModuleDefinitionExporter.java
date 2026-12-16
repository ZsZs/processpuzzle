package com.processpuzzle.app.adapter.inbound;

import com.processpuzzle.app.adapter.inbound.dto.ModuleYamlDocument;
import com.processpuzzle.app.domain.ModuleDefinition;
import com.processpuzzle.app.domain.ModuleDefinitionRepository;
import com.processpuzzle.app.model.ModuleDefinitionInput;
import com.processpuzzle.core.definition.CanonicalYaml;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.ExportResult;
import com.processpuzzle.core.definition.ExportedFile;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes the <em>released</em> modules as bundle files, {@code modules/<key>.yaml}, one module under a
 * {@code moduleDefinitions:} root, the file {@link ModuleImportParticipant} reads.
 *
 * <p>The file is built from the authored fields only (key, name, texts id, description, transloco scope, routes), not by
 * stripping volatile names from the whole tree: a widget in a route carries an {@code id} of its own, which is content.
 * A module's translations and assets are not part of this file; {@link TranslationExporter} and {@link AssetExporter}
 * write them.
 */
@Component
public class ModuleDefinitionExporter {

    private static final String GROUP = "modules/";

    private final ModuleDefinitionRepository repository;
    private final AppMapper mapper;

    public ModuleDefinitionExporter(ModuleDefinitionRepository repository, AppMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    /** One file per released module among {@code keys}; the keys with no released row are reported, not written. */
    @Transactional(readOnly = true)
    public ExportResult export(String orgKey, Set<String> keys) {
        return export(orgKey, keys, Channel.RELEASED);
    }

    public ExportResult export(String orgKey, Set<String> keys, Channel channel) {
        List<ModuleDefinition> released = repository.findByOrgKeyAndChannel(orgKey, channel).stream()
                .filter(module -> keys.contains(module.getKey()))
                .sorted(Comparator.comparing(ModuleDefinition::getKey))
                .toList();
        Set<String> notReleased = new LinkedHashSet<>(keys);
        List<ExportedFile> files = new ArrayList<>();
        for (ModuleDefinition module : released) {
            notReleased.remove(module.getKey());
            files.add(new ExportedFile(GROUP + ExportedFile.fileName(module.getKey()) + ".yaml",
                    CanonicalYaml.of(new ModuleYamlDocument(List.of(entry(module))), Set.of())));
        }
        return new ExportResult(files, notReleased);
    }

    /** The key of every module the organization holds, whichever revision, so a never-released module is named too. */
    @Transactional(readOnly = true)
    public Set<String> allKeys(String orgKey) {
        Set<String> keys = new java.util.TreeSet<>();
        for (Channel channel : Channel.values()) {
            repository.findByOrgKeyAndChannel(orgKey, channel).forEach(module -> keys.add(module.getKey()));
        }
        return keys;
    }

    private ModuleDefinitionInput entry(ModuleDefinition module) {
        com.processpuzzle.app.model.ModuleDefinition model = mapper.toModel(module);
        ModuleDefinitionInput entry = new ModuleDefinitionInput(model.getKey(), model.getName());
        entry.setTranslocoId(model.getTranslocoId());
        entry.setDescription(model.getDescription());
        entry.setTranslocoScope(model.getTranslocoScope());
        entry.setRoutes(model.getRoutes());
        entry.setContexts(model.getContexts());
        return entry;
    }
}
