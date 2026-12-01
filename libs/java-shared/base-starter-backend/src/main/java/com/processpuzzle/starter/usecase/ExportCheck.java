package com.processpuzzle.starter.usecase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.DefinitionImportParticipant;
import com.processpuzzle.core.definition.ExportResult;
import com.processpuzzle.core.definition.ExportedFile;
import com.processpuzzle.starter.bundle.ContentGroups;
import com.processpuzzle.starter.bundle.StarterBundle;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The export check of the publish gate (design §12.10, 4): whether the export of the definitions a bundle installed reproduces
 * the bundle. It runs inside the dry run's transaction, after the install wrote the drafts and before the rollback, and reads
 * the draft revision, because that is what the install wrote.
 *
 * <p>The comparison is of parsed content, never of bytes. The export may write what a file leaves out (the defaults a mapper
 * fills in, keys it sorts), so a file is checked for what it says: every field and every list item the bundle's file holds must
 * be in the export with the same value. A difference is a change the importer and the exporter disagree on, which the gate must
 * stop. A file the export holds and the bundle does not is a difference too.
 */
final class ExportCheck {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());
    private static final ObjectMapper JSON = new ObjectMapper();

    private ExportCheck() {
    }

    /** What the export of the bundle's definitions would not reproduce, one error per difference; empty when it reproduces all. */
    static List<ImportReport.Error> differences(String orgKey, StarterBundle bundle, ImportParticipants participants) {
        List<ImportReport.Error> errors = new ArrayList<>();
        for (DefinitionImportParticipant participant : participants.inOrder()) {
            if (!participant.supportsExport()) {
                continue;
            }
            Set<String> keys = new LinkedHashSet<>();
            bundle.manifest().contents().forEach((group, files) -> ContentGroups.kindOf(group)
                    .filter(participant.kind()::equals)
                    .ifPresent(kind -> files.forEach(path -> keys.addAll(KeyPrefixRules.keysIn(participant, path, bundle.file(path))))));
            if (keys.isEmpty()) {
                continue;
            }
            ExportResult exported = participant.export(orgKey, keys, Channel.DRAFT);
            exported.notReleased().forEach(key -> errors.add(new ImportReport.Error(null, "The " + participant.kind() + " '" + key
                    + "' is in the bundle, but the export of the installed drafts has no revision of it.")));
            for (ExportedFile file : exported.files()) {
                byte[] in = bundle.file(file.path());
                if (in == null) {
                    errors.add(new ImportReport.Error(file.path(), "The export holds a file the bundle does not."));
                    continue;
                }
                compare(file.path(), in, file.content()).forEach(message -> errors.add(new ImportReport.Error(file.path(), message)));
            }
        }
        return errors;
    }

    /** What differs between the bundle's file and its export, as messages; empty when the export says what the file says. */
    static List<String> compare(String path, byte[] bundleFile, byte[] exported) {
        List<String> differences = new ArrayList<>();
        try {
            if (path.endsWith(".yaml") || path.endsWith(".yml")) {
                subset(YAML.readTree(bundleFile), YAML.readTree(exported), "", differences);
            } else if (path.endsWith(".json")) {
                subset(JSON.readTree(bundleFile), JSON.readTree(exported), "", differences);
            } else if (!Arrays.equals(bundleFile, exported)) {
                differences.add("The file's bytes differ from the export's.");
            }
        } catch (IOException e) {
            differences.add("The file or its export is not readable: " + e.getMessage() + ".");
        }
        return differences;
    }

    /** Every part of {@code want} is in {@code got}, with the same value. What {@code got} adds is not a difference. */
    private static void subset(JsonNode want, JsonNode got, String at, List<String> out) {
        String where = at.isEmpty() ? "the file" : at;
        if (want.isObject()) {
            if (!got.isObject()) {
                out.add(where + " is an object in the file but not in the export.");
                return;
            }
            want.fields().forEachRemaining(field -> {
                String name = at + "." + field.getKey();
                if (!got.has(field.getKey())) {
                    out.add(name + " is in the file but missing from the export.");
                } else {
                    subset(field.getValue(), got.get(field.getKey()), name, out);
                }
            });
        } else if (want.isArray()) {
            if (!got.isArray() || got.size() != want.size()) {
                out.add(where + " is a list of " + want.size() + " in the file but " + (got.isArray() ? got.size() + " in the export." : "not a list in the export."));
                return;
            }
            for (int index = 0; index < want.size(); index++) {
                subset(want.get(index), got.get(index), at + "[" + index + "]", out);
            }
        } else if (!want.equals(got)) {
            out.add(where + " is " + want + " in the file but " + got + " when exported.");
        }
    }
}
