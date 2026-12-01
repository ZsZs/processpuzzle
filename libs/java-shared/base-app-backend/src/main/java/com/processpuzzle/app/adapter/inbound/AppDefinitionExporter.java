package com.processpuzzle.app.adapter.inbound;

import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.app.domain.AppGraph;
import com.processpuzzle.app.adapter.inbound.dto.AppYamlDocument;
import com.processpuzzle.app.domain.AppDefinition;
import com.processpuzzle.app.domain.AppDefinitionRepository;
import com.processpuzzle.app.model.AppDefinitionInput;
import com.processpuzzle.core.definition.CanonicalYaml;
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
 * Writes the <em>published</em> revision of each app as a bundle file, {@code apps/<id>.yaml}, one app under an
 * {@code appDefinitions:} root, the file {@link AppImportParticipant} reads. An app never published is not part of what
 * was tested, so it is reported and not written.
 *
 * <p>Unlike the designer's {@code ExportAppDefinition}, which exports the draft, this reads the published graph, and it
 * carries the working contexts too, which the importer reads and the REST export leaves out. The app's name, texts id and
 * description are held once, not per revision, so they are the current ones.
 */
@Component
public class AppDefinitionExporter {

    private static final String GROUP = "apps/";

    private final AppDefinitionRepository repository;
    private final AppMapper mapper;

    public AppDefinitionExporter(AppDefinitionRepository repository, AppMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public ExportResult export(String orgKey, Set<String> keys) {
        return export(orgKey, keys, Channel.RELEASED);
    }

    /** The apps of {@code channel}: its published graph, or the draft graph the designers are working on. */
    @Transactional(readOnly = true)
    public ExportResult export(String orgKey, Set<String> keys, Channel channel) {
        boolean draft = channel == Channel.DRAFT;
        List<AppDefinition> found = repository.findByOrgKey(orgKey).stream()
                .filter(app -> keys.contains(app.getId()) && (draft ? app.getDraftGraph() != null : app.hasPublishedRevision()))
                .sorted(Comparator.comparing(AppDefinition::getId))
                .toList();
        Set<String> notReleased = new LinkedHashSet<>(keys);
        List<ExportedFile> files = new ArrayList<>();
        for (AppDefinition app : found) {
            notReleased.remove(app.getId());
            files.add(new ExportedFile(GROUP + ExportedFile.fileName(app.getId()) + ".yaml",
                    CanonicalYaml.of(new AppYamlDocument(List.of(entry(app, app.graphFor(draft)))), Set.of())));
        }
        return new ExportResult(files, notReleased);
    }

    /** The id of every app the organization holds, published or not: an app is one row with a draft and a published graph. */
    @Transactional(readOnly = true)
    public Set<String> allKeys(String orgKey) {
        return repository.findByOrgKey(orgKey).stream().map(AppDefinition::getId)
                .collect(java.util.stream.Collectors.toCollection(java.util.TreeSet::new));
    }

    private AppDefinitionInput entry(AppDefinition app, AppGraph graph) {
        com.processpuzzle.app.model.AppDefinition model = mapper.toModel(app, graph);
        AppDefinitionInput entry = new AppDefinitionInput(model.getId(), model.getName());
        entry.setTranslocoId(model.getTranslocoId());
        entry.setDescription(model.getDescription());
        entry.setTheme(model.getTheme());
        entry.setLayout(model.getLayout());
        entry.setRegions(model.getRegions());
        entry.setRoutes(model.getRoutes());
        entry.setModules(model.getModules());
        entry.setContexts(model.getContexts());
        return entry;
    }
}
