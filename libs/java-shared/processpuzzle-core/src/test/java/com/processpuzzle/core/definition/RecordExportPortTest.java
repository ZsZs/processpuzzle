package com.processpuzzle.core.definition;

import static org.assertj.core.api.Assertions.assertThat;

import com.processpuzzle.core.definition.RecordExportPort.RecordExport;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class RecordExportPortTest {

    private static final byte[] FILE = "entities: []\n".getBytes(StandardCharsets.UTF_8);

    @Test
    void twoExportsOfTheSameContentAreEqualWhateverTheArrayInstance() {
        RecordExport first = new RecordExport(FILE.clone(), List.of("gone"));
        RecordExport second = new RecordExport(FILE.clone(), List.of("gone"));

        assertThat(first).isEqualTo(second).hasSameHashCodeAs(second);
    }

    @Test
    void anExportWithOtherContentOrOtherMissingKeysIsNotEqual() {
        RecordExport base = new RecordExport(FILE, List.of());

        assertThat(base).isNotEqualTo(new RecordExport("other: 1\n".getBytes(StandardCharsets.UTF_8), List.of()));
        assertThat(base).isNotEqualTo(new RecordExport(FILE, List.of("gone")));
        assertThat(base).isNotEqualTo("not an export");
    }

    @Test
    void theStringFormSaysWhatTheExportHoldsWithoutDumpingItsBytes() {
        assertThat(new RecordExport(FILE, List.of("gone")).toString()).isEqualTo("RecordExport[yaml=13 bytes, missing=[gone]]");
    }
}
