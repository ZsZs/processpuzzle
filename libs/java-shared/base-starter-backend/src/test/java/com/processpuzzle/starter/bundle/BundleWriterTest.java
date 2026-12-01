package com.processpuzzle.starter.bundle;

import static org.assertj.core.api.Assertions.assertThat;

import com.processpuzzle.starter.StarterProperties;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;

class BundleWriterTest {

    private static final byte[] MANIFEST = ("manifestVersion: 1\nid: inventory\nname: Inventory\nversion: 1.0.0\n"
            + "definitionSchemaVersion: 1\ncontents:\n  entities:\n    - entities/b.yaml\n    - entities/a.yaml\n")
            .getBytes(StandardCharsets.UTF_8);

    private static Map<String, byte[]> files(String first, String second) {
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put(first, "entityDefinitions: []\n".getBytes(StandardCharsets.UTF_8));
        files.put(second, "entityDefinitions: []\n".getBytes(StandardCharsets.UTF_8));
        return files;
    }

    @Test
    void theSameFilesGiveTheSameBytesWhateverTheirOrderOfInsertion() {
        assertThat(BundleWriter.write(MANIFEST, files("entities/a.yaml", "entities/b.yaml")))
                .isEqualTo(BundleWriter.write(MANIFEST, files("entities/b.yaml", "entities/a.yaml")));
    }

    @Test
    void theManifestComesFirstThenTheFilesInPathOrderEachWithTheSameTime() throws IOException {
        byte[] zip = BundleWriter.write(MANIFEST, files("entities/b.yaml", "entities/a.yaml"));

        Map<String, Long> times = new LinkedHashMap<>();
        try (ZipInputStream input = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry entry;
            while ((entry = input.getNextEntry()) != null) {
                times.put(entry.getName(), entry.getTime());
            }
        }

        assertThat(times.keySet()).containsExactly("manifest.yaml", "entities/a.yaml", "entities/b.yaml");
        assertThat(times.values()).doesNotContainNull().containsOnly(times.get("manifest.yaml"));
    }

    @Test
    void theBundleReadsBackThroughTheImportersReader() {
        byte[] zip = BundleWriter.write(MANIFEST, files("entities/a.yaml", "entities/b.yaml"));

        StarterBundle bundle = new BundleReader(new StarterProperties()).read(new ByteArrayInputStream(zip));

        assertThat(bundle.manifest().id()).isEqualTo("inventory");
        assertThat(bundle.files()).containsOnlyKeys("entities/a.yaml", "entities/b.yaml");
    }
}
