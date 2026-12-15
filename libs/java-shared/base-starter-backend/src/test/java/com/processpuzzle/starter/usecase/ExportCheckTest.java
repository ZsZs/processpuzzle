package com.processpuzzle.starter.usecase;

import static org.assertj.core.api.Assertions.assertThat;

import com.processpuzzle.core.definition.DefinitionKinds;
import com.processpuzzle.starter.StarterProperties;
import com.processpuzzle.starter.bundle.BundleReader;
import com.processpuzzle.starter.bundle.StarterBundle;
import com.processpuzzle.starter.bundle.TestBundles;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

/** The export check of the publish gate: what the export of the installed drafts reproduces, and what it does not. */
class ExportCheckTest {

    private static final String MANIFEST = """
            manifestVersion: 3
            id: inv
            name: Inventory
            version: 0.1.0
            description: Stock.
            category: logistics
            definitionSchemaVersion: 1
            keyPrefix: inv
            contents:
              entities:
                - entities/inv-a.yaml
            integrity:
              algorithm: sha256
              files: {}
            """;

    @Test
    void anExportThatAddsWhatTheFileLeavesOutReproducesIt() {
        assertThat(ExportCheck.compare("entities/a.yaml", bytes("name: 470\nyardstick: 103\n"),
                bytes("name: 470\nyardstick: 103\nopen: true\n"))).isEmpty();
    }

    @Test
    void aFieldTheExportLacksIsADifference() {
        assertThat(ExportCheck.compare("entities/a.yaml", bytes("name: 470\nyardstick: 103\n"), bytes("name: 470\n")))
                .singleElement().satisfies(message -> assertThat(message).contains("yardstick").contains("missing from the export"));
    }

    @Test
    void aValueTheExportChangedIsADifferenceAndAStringIsNotANumber() {
        assertThat(ExportCheck.compare("entities/a.yaml", bytes("name: \"470\"\n"), bytes("name: 470\n")))
                .singleElement().satisfies(message -> assertThat(message).contains("\"470\"").contains("470"));
    }

    @Test
    void aListMustHaveTheSameItemsInTheSameOrder() {
        assertThat(ExportCheck.compare("entities/a.yaml", bytes("tags: [a, b]\n"), bytes("tags: [a, b, c]\n")))
                .singleElement().satisfies(message -> assertThat(message).contains("list of 2 in the file but 3 in the export"));
        assertThat(ExportCheck.compare("entities/a.yaml", bytes("tags: [a, b]\n"), bytes("tags: [b, a]\n")))
                .anySatisfy(message -> assertThat(message).contains("tags[0]"));
    }

    @Test
    void aJsonTranslationIsComparedByContent() {
        assertThat(ExportCheck.compare("translations/en.json", bytes("{\"a\":\"x\"}"), bytes("{\"b\":1,\"a\":\"x\"}"))).isEmpty();
        assertThat(ExportCheck.compare("translations/en.json", bytes("{\"a\":\"x\"}"), bytes("{\"a\":\"y\"}"))).hasSize(1);
    }

    @Test
    void aBinaryFileIsComparedByItsBytes() {
        assertThat(ExportCheck.compare("assets/icon.svg", bytes("<svg/>"), bytes("<svg/>"))).isEmpty();
        assertThat(ExportCheck.compare("assets/icon.svg", bytes("<svg/>"), bytes("<svg />"))).singleElement()
                .satisfies(message -> assertThat(message).contains("bytes differ"));
    }

    @Test
    void aDefinitionInAGroupedBundleFileMatchesItsPerDefinitionExport() {
        String bundle = """
                entityDefinitions:
                  - code: inv-a
                    name: Alpha
                  - code: inv-b
                    name: Beta
                    attributes:
                      - code: field
                        required: false
                """;
        String exported = """
                entityDefinitions:
                  - code: inv-b
                    name: Beta
                    attributes:
                      - code: field
                        required: false
                        indexed: false
                """;

        assertThat(ExportCheck.sameDefinition("entities/race.yaml", "inv-b", bytes(bundle), bytes(exported))).isTrue();
        assertThat(ExportCheck.sameDefinition("entities/race.yaml", "inv-a", bytes(bundle), bytes(exported))).isFalse();
    }

    @Test
    void anUnreadableFileIsADifferenceNotAnError() {
        assertThat(ExportCheck.compare("entities/a.yaml", bytes("entities: [unclosed"), bytes("a: 1\n")))
                .singleElement().satisfies(message -> assertThat(message).contains("not readable"));
    }

    @Test
    void aBundleKeyTheDraftExportHasNoRevisionOfIsNamed() {
        ExportableParticipant entities = new ExportableParticipant(DefinitionKinds.ENTITY, DefinitionKinds.ENTITY_ORDER, List.of());
        entities.released("inv-a");
        entities.draftOnly.add("inv-b");
        StarterBundle bundle = bundle("inv-b\n");

        List<ImportReport.Error> errors = ExportCheck.differences("acme", bundle, participants(entities));

        assertThat(errors).singleElement().satisfies(error -> assertThat(error.message()).contains("'inv-b'").contains("has no revision"));
    }

    @Test
    void aBundleThatTheDraftExportReproducesHasNoDifference() {
        ExportableParticipant entities = new ExportableParticipant(DefinitionKinds.ENTITY, DefinitionKinds.ENTITY_ORDER, List.of());
        entities.released("inv-a");

        assertThat(ExportCheck.differences("acme", bundle("inv-a\n"), participants(entities))).isEmpty();
    }

    private static ImportParticipants participants(ExportableParticipant... participants) {
        StaticListableBeanFactory factory = new StaticListableBeanFactory();
        for (ExportableParticipant participant : participants) {
            factory.addBean(participant.kind(), participant);
        }
        return new ImportParticipants(factory.getBeanProvider(com.processpuzzle.core.definition.DefinitionImportParticipant.class),
                factory.getBeanProvider(com.processpuzzle.core.definition.InstanceDataProbe.class));
    }

    private static StarterBundle bundle(String entityFile) {
        byte[] zip = TestBundles.zip(Map.of("manifest.yaml", MANIFEST, "entities/inv-a.yaml", entityFile));
        return new BundleReader(new StarterProperties()).read(new ByteArrayInputStream(zip));
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
