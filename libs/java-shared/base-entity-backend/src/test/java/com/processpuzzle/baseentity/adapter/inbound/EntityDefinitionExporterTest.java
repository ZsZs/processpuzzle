package com.processpuzzle.baseentity.adapter.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.processpuzzle.baseentity.adapter.inbound.dto.DefaultEntitiesDocument;
import com.processpuzzle.baseentity.definition.adapters.inbound.EntityDefinitionMapper;
import com.processpuzzle.baseentity.definition.domain.BaseEntityDefinition;
import com.processpuzzle.baseentity.definition.usecases.inbound.FindEntityDefinitionsByCodesUseCase;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.ExportResult;
import com.processpuzzle.core.definition.ExportedFile;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * The round trip of an export: a definition read the way the importer reads it, exported, and read again must be the
 * same definition. The fixtures are real ones — the shared types and the race with its embedded components of the Sail
 * Race Control starter (sections, grids, maps, quantities, natural keys, sharing) and the testbed's own file — so that
 * a field the export loses shows here, not in a customer's organization.
 */
@ExtendWith(MockitoExtension.class)
class EntityDefinitionExporterTest {

    private static final String ORG = "acme";

    private final EntityDefinitionMapper mapper = new EntityDefinitionMapper();
    private final EntityDefinitionFingerprint fingerprint = new EntityDefinitionFingerprint(mapper);
    private final ObjectMapper yaml = new ObjectMapper(new YAMLFactory()).disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    @Mock
    private FindEntityDefinitionsByCodesUseCase findByCodes;

    private EntityDefinitionExporter exporter;

    @BeforeEach
    void setUp() {
        exporter = new EntityDefinitionExporter(findByCodes, mapper);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "export-fixtures/sailing-area.yaml", "export-fixtures/boat-class.yaml", "export-fixtures/boat.yaml",
        "export-fixtures/race.yaml", "default-entities/processpuzzle-testbed-entities.yaml"})
    void anExportedDefinitionReadsBackAsTheSameDefinition(String resource) throws IOException {
        List<BaseEntityDefinition> original = definitionsOf(resource);
        releasedAre(original);

        ExportResult result = exporter.export(ORG, codes(original));

        assertThat(result.notReleased()).isEmpty();
        assertThat(result.files()).hasSameSizeAs(original);
        for (BaseEntityDefinition definition : original) {
            ExportedFile file = fileOf(result, definition.getCode());
            List<BaseEntityDefinition> back = definitionsIn(file.content());
            assertThat(back).hasSize(1);
            assertThat(fingerprint.of(back.getFirst())).as(definition.getCode()).isEqualTo(fingerprint.of(definition));
        }
    }

    /**
     * Stricter than the fingerprint, which reads both sides through the same mapper and so cannot see what the mapper
     * itself drops: every value the authored file states must be in the export, unless it is a default (null, false, an
     * empty list), which the mapper may write out or leave out.
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "export-fixtures/sailing-area.yaml", "export-fixtures/boat-class.yaml", "export-fixtures/boat.yaml",
        "export-fixtures/race.yaml", "default-entities/processpuzzle-testbed-entities.yaml"})
    void everythingTheAuthoredFileStatesIsInTheExport(String resource) throws IOException {
        List<BaseEntityDefinition> original = definitionsOf(resource);
        releasedAre(original);
        com.fasterxml.jackson.databind.JsonNode authored;
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(resource)) {
            authored = yaml.readTree(in).get("entityDefinitions");
        }

        ExportResult result = exporter.export(ORG, codes(original));

        for (com.fasterxml.jackson.databind.JsonNode definition : authored) {
            String code = definition.get("code").asText();
            com.fasterxml.jackson.databind.JsonNode exported = yaml.readTree(fileOf(result, code).content()).get("entityDefinitions").get(0);
            List<String> missing = new java.util.ArrayList<>();
            missingFrom(definition, exported, code, missing);
            assertThat(missing).as("stated in the file, absent from the export").isEmpty();
        }
    }

    private static void missingFrom(com.fasterxml.jackson.databind.JsonNode stated, com.fasterxml.jackson.databind.JsonNode exported,
                                    String path, List<String> missing) {
        if (isDefault(stated)) {
            return;
        }
        if (exported == null || exported.getNodeType() != stated.getNodeType() && !(stated.isNumber() && exported.isNumber())) {
            missing.add(path + " = " + stated);
        } else if (stated.isObject()) {
            stated.fields().forEachRemaining(field -> missingFrom(field.getValue(), exported.get(field.getKey()), path + "." + field.getKey(), missing));
        } else if (stated.isArray()) {
            for (int i = 0; i < stated.size(); i++) {
                com.fasterxml.jackson.databind.JsonNode element = stated.get(i);
                // Attributes are exported sorted by code, so they are matched by code, anything else by position.
                com.fasterxml.jackson.databind.JsonNode counterpart = element.isObject() && element.has("code")
                    ? byCode(exported, element.get("code").asText()) : exported.get(i);
                missingFrom(element, counterpart, path + "[" + i + "]", missing);
            }
        } else if (!stated.equals(exported) && !stated.asText().equals(exported.asText())) {
            missing.add(path + " = " + stated + " (exported as " + exported + ")");
        }
    }

    private static com.fasterxml.jackson.databind.JsonNode byCode(com.fasterxml.jackson.databind.JsonNode array, String code) {
        for (com.fasterxml.jackson.databind.JsonNode element : array) {
            if (element.has("code") && code.equals(element.get("code").asText())) {
                return element;
            }
        }
        return null;
    }

    private static boolean isDefault(com.fasterxml.jackson.databind.JsonNode value) {
        return value.isNull() || value.isBoolean() && !value.asBoolean() || value.isContainerNode() && value.isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"export-fixtures/race.yaml", "default-entities/processpuzzle-testbed-entities.yaml"})
    void exportingWhatWasExportedGivesTheSameBytes(String resource) throws IOException {
        List<BaseEntityDefinition> original = definitionsOf(resource);
        releasedAre(original);
        ExportResult first = exporter.export(ORG, codes(original));

        List<BaseEntityDefinition> reread = first.files().stream().flatMap(file -> definitionsIn(file.content()).stream()).toList();
        releasedAre(reread);
        ExportResult second = exporter.export(ORG, codes(reread));

        assertThat(second.files()).isEqualTo(first.files());
    }

    @Test
    void theFileLeavesOutWhatTheDatabaseAssigns() throws IOException {
        List<BaseEntityDefinition> original = definitionsOf("export-fixtures/race.yaml");
        original.forEach(definition -> definition.setOrgKey(ORG));
        releasedAre(original);

        String text = new String(exporter.export(ORG, codes(original)).files().getFirst().content(), StandardCharsets.UTF_8);

        assertThat(text).startsWith("entityDefinitions:\n").endsWith("\n").doesNotContain("\r");
        assertThat(text).doesNotContain("createdAt", "updatedAt", "createdBy", "updatedBy", "organizationId", "releaseState", "orgKey");
        assertThat(text).doesNotContainPattern("(?m)^\\s*(- )?id:").doesNotContainPattern("(?m)^\\s*version:");
    }

    @Test
    void theAttributesAreSortedByCodeWhateverOrderTheyWereLoadedIn() throws IOException {
        List<BaseEntityDefinition> original = definitionsOf("export-fixtures/race.yaml");
        BaseEntityDefinition race = original.getFirst();
        List<String> codes = race.getAttributes().stream().map(attribute -> attribute.getCode()).sorted().toList();
        java.util.Collections.reverse(race.getAttributes());
        releasedAre(original);

        List<BaseEntityDefinition> back = definitionsIn(exporter.export(ORG, codes(original)).files().getFirst().content());

        assertThat(back.getFirst().getAttributes().stream().map(attribute -> attribute.getCode()).collect(Collectors.toSet()))
            .containsExactlyInAnyOrderElementsOf(codes);
        assertThat(fingerprint.of(back.getFirst())).isEqualTo(fingerprint.of(race));
    }

    @Test
    void aFileIsNamedAfterTheCodeUnderTheEntitiesGroup() throws IOException {
        List<BaseEntityDefinition> original = definitionsOf("export-fixtures/sailing-area.yaml");
        releasedAre(original);

        ExportResult result = exporter.export(ORG, Set.of("sailrc-sailing-area"));

        assertThat(result.files()).singleElement().extracting(ExportedFile::path).isEqualTo("entities/sailrc-sailing-area.yaml");
    }

    @Test
    void aCodeWithoutAReleasedDefinitionIsNamedAndNotWritten() throws IOException {
        List<BaseEntityDefinition> original = definitionsOf("export-fixtures/sailing-area.yaml");
        releasedAre(original);

        ExportResult result = exporter.export(ORG, Set.of("sailrc-sailing-area", "never-released"));

        assertThat(result.files()).hasSize(1);
        assertThat(result.notReleased()).containsExactly("never-released");
    }

    @Test
    void aComponentComesAfterTheDefinitionsItMayBeNestedUnder() throws IOException {
        List<BaseEntityDefinition> original = definitionsOf("default-entities/processpuzzle-testbed-entities.yaml");
        original.addAll(definitionsOf("export-fixtures/race.yaml"));
        releasedAre(original);

        List<String> order = codesInOrder(exporter.export(ORG, codes(original)));

        List<BaseEntityDefinition> components = original.stream().filter(definition -> !definition.getComponentParents().isEmpty()).toList();
        assertThat(components).as("the fixtures have components").isNotEmpty();
        for (BaseEntityDefinition component : components) {
            for (String parent : component.getComponentParents()) {
                if (order.contains(parent)) {
                    assertThat(order.indexOf(parent)).as(parent + " before " + component.getCode()).isLessThan(order.indexOf(component.getCode()));
                }
            }
        }
    }

    @Test
    void theOrderDoesNotDependOnTheOrderTheDatabaseReturnsThem() throws IOException {
        List<BaseEntityDefinition> original = definitionsOf("default-entities/processpuzzle-testbed-entities.yaml");
        releasedAre(original);
        ExportResult forward = exporter.export(ORG, codes(original));
        releasedAre(original.reversed());

        ExportResult backward = exporter.export(ORG, codes(original));

        assertThat(backward.files()).isEqualTo(forward.files());
        assertThat(codesInOrder(forward)).hasSizeGreaterThan(1);
    }

    @Test
    void definitionsThatNameEachOtherAsParentsStillExportOnce() {
        BaseEntityDefinition first = definitionNamingParent("first-type", "second-type");
        BaseEntityDefinition second = definitionNamingParent("second-type", "first-type");
        releasedAre(List.of(first, second));

        assertThat(codesInOrder(exporter.export(ORG, Set.of("first-type", "second-type")))).containsExactlyInAnyOrder("first-type", "second-type");
    }

    @Test
    void aParentOutsideTheExportDoesNotHoldTheComponentBack() {
        releasedAre(List.of(definitionNamingParent("only-component", "shared-parent")));

        assertThat(codesInOrder(exporter.export(ORG, Set.of("only-component")))).containsExactly("only-component");
    }

    private static BaseEntityDefinition definitionNamingParent(String code, String parent) {
        BaseEntityDefinition definition = BaseEntityDefinition.builder().code(code).name(code).build();
        definition.setComponentParents(new java.util.ArrayList<>(List.of(parent)));
        return definition;
    }

    private static List<String> codesInOrder(ExportResult result) {
        return result.files().stream()
            .map(file -> file.path().substring("entities/".length(), file.path().length() - ".yaml".length()))
            .toList();
    }

    private void releasedAre(List<BaseEntityDefinition> definitions) {
        when(findByCodes.find(eq(ORG), any(), eq(Channel.RELEASED)))
            .thenAnswer(call -> definitions.stream().filter(definition -> ((Set<?>) call.getArgument(1)).contains(definition.getCode())).toList());
    }

    private static Set<String> codes(List<BaseEntityDefinition> definitions) {
        return definitions.stream().map(BaseEntityDefinition::getCode).collect(Collectors.toSet());
    }

    private static ExportedFile fileOf(ExportResult result, String code) {
        return result.files().stream().filter(file -> file.path().equals("entities/" + ExportedFile.fileName(code) + ".yaml")).findFirst().orElseThrow();
    }

    private List<BaseEntityDefinition> definitionsOf(String resource) throws IOException {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(resource)) {
            assertThat(in).as(resource).isNotNull();
            return definitionsIn(in.readAllBytes());
        }
    }

    /** The importer's own reading: the file's YAML into the API input, and that into the domain. */
    private List<BaseEntityDefinition> definitionsIn(byte[] content) {
        try {
            return yaml.readValue(content, DefaultEntitiesDocument.class).entityDefinitions().stream()
                .map(mapper::toDomain)
                .collect(Collectors.toCollection(java.util.ArrayList::new));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
