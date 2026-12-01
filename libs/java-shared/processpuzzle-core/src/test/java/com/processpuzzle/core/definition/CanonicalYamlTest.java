package com.processpuzzle.core.definition;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CanonicalYamlTest {

    private static String yaml(Object value, Set<String> volatileFields) {
        return new String(CanonicalYaml.of(value, volatileFields), StandardCharsets.UTF_8);
    }

    @Test
    void sortsKeysAtEveryDepthSoTheInsertionOrderDoesNotShow() {
        Map<String, Object> inner = new LinkedHashMap<>();
        inner.put("b", 1);
        inner.put("a", 2);
        Map<String, Object> first = new LinkedHashMap<>();
        first.put("z", inner);
        first.put("name", "x");
        Map<String, Object> second = new LinkedHashMap<>();
        second.put("name", "x");
        second.put("z", Map.of("a", 2, "b", 1));

        assertThat(CanonicalYaml.of(first, Set.of())).isEqualTo(CanonicalYaml.of(second, Set.of()));
        assertThat(yaml(first, Set.of())).isEqualTo("name: x\nz:\n  a: 2\n  b: 1\n");
    }

    @Test
    void dropsNullsAndVolatileFieldsWhereverTheyOccur() {
        Map<String, Object> child = new LinkedHashMap<>();
        child.put("id", "child-id");
        child.put("name", "kept");
        child.put("note", null);
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("id", "root-id");
        root.put("version", 3);
        root.put("children", List.of(child));

        assertThat(yaml(root, Set.of("id", "version"))).isEqualTo("children:\n  - name: kept\n");
    }

    @Test
    void keepsTheOrderOfAList() {
        assertThat(yaml(Map.of("items", List.of("b", "a", "c")), Set.of())).isEqualTo("items:\n  - b\n  - a\n  - c\n");
    }

    @Test
    void writesOneTrailingNewlineAndNoDocumentMarkerOrCarriageReturn() {
        String text = yaml(Map.of("a", "line one\nline two\n"), Set.of());

        assertThat(text).doesNotStartWith("---").doesNotContain("\r").endsWith("\n").doesNotEndWith("\n\n");
    }

    @Test
    void doesNotFoldALongLine() {
        String longText = "word ".repeat(60).trim();

        assertThat(yaml(Map.of("text", longText), Set.of())).isEqualTo("text: " + longText + "\n");
    }

    @Test
    void quotesAStringThatWouldReadBackAsAnotherType() throws Exception {
        Map<String, Object> source = new LinkedHashMap<>();
        source.put("flag", "true");
        source.put("number", "1.0");
        source.put("answer", "no");
        source.put("empty", "");

        Object back = new ObjectMapper(new YAMLFactory()).readValue(CanonicalYaml.of(source, Set.of()), Object.class);

        assertThat(back).isEqualTo(source);
    }

    @Test
    void readsBackAsTheSameStructure() throws Exception {
        Map<String, Object> source = Map.of("name", "Race", "tags", List.of("a", "b"), "nested", Map.of("depth", 2));

        Object back = new ObjectMapper(new YAMLFactory()).readValue(CanonicalYaml.of(source, Set.of()), Object.class);

        assertThat(back).isEqualTo(new ObjectMapper().readValue("{\"name\":\"Race\",\"tags\":[\"a\",\"b\"],\"nested\":{\"depth\":2}}", Object.class));
    }

    @Test
    void exportedFileRefusesAPathThatLeavesItsDirectory() {
        assertThatThrownBy(() -> new ExportedFile("../x.yaml", new byte[0])).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ExportedFile("/x.yaml", new byte[0])).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ExportedFile("a\\b.yaml", new byte[0])).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void fileNameKeepsSafeCharactersAndEncodesTheRest() {
        assertThat(ExportedFile.fileName("sailrc-race_2.v1")).isEqualTo("sailrc-race_2.v1");
        assertThat(ExportedFile.fileName("a/b c")).isEqualTo("a%2Fb%20c");
        assertThat(ExportedFile.fileName("..")).isEqualTo("%2E.");
        assertThat(ExportedFile.fileName("Straße")).isEqualTo("Stra%C3%9Fe");
        assertThat(ExportedFile.fileName("a/b")).isNotEqualTo(ExportedFile.fileName("a%2Fb"));
    }

    @Test
    void exportedFilesCompareByContent() {
        assertThat(new ExportedFile("a.yaml", new byte[] {1})).isEqualTo(new ExportedFile("a.yaml", new byte[] {1}));
        assertThat(new ExportedFile("a.yaml", new byte[] {1})).isNotEqualTo(new ExportedFile("a.yaml", new byte[] {2}));
    }
}
