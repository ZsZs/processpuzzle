package com.processpuzzle.starter.usecase;

import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.DefinitionImportParticipant;
import com.processpuzzle.core.definition.ExportResult;
import com.processpuzzle.core.definition.ExportedFile;
import com.processpuzzle.core.definition.ImportedItem;
import com.processpuzzle.core.definition.ParticipantResult;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A participant over an in-memory store. Each non-blank line of a file is one definition key;
 * a line {@code !reason} makes the file be refused with that reason.
 */
class FakeParticipant implements DefinitionImportParticipant {

    final Map<String, Map<String, String>> store = new LinkedHashMap<>();
    final List<String> calls;
    private final String kind;
    private final int order;

    FakeParticipant(String kind, int order, List<String> calls) {
        this.kind = kind;
        this.order = order;
        this.calls = calls;
    }

    @Override
    public String kind() {
        return kind;
    }

    @Override
    public int order() {
        return order;
    }

    @Override
    public ParticipantResult apply(String orgKey, String fileName, byte[] yaml) {
        calls.add(kind + ":" + fileName);
        Map<String, String> org = store.computeIfAbsent(orgKey, k -> new LinkedHashMap<>());
        List<ImportedItem> items = new ArrayList<>();
        for (String line : new String(yaml, StandardCharsets.UTF_8).split("\n")) {
            String definition = line.trim();
            String key = keyOf(definition);
            if (key.startsWith("!")) {
                return ParticipantResult.rejected(List.of(key.substring(1)));
            }
            if (!key.isEmpty()) {
                items.add(new ImportedItem(key, org.containsKey(key) ? ImportedItem.Action.UPDATE : ImportedItem.Action.CREATE));
                int separator = definition.indexOf('|');
                org.put(key, separator < 0 ? "{\"key\":\"" + key + "\"}" : definition.substring(separator + 1));
            }
        }
        return new ParticipantResult(items, List.of());
    }

    /** Whether this kind can be upgraded; a test turns it on. */
    boolean upgradeable;
    /** Whether a test needs the common planner to compare the live draft with the bundle. */
    boolean exportable;
    /** Keys the removal refuses, with the reason. */
    final Map<String, String> refusals = new LinkedHashMap<>();

    @Override
    public boolean supportsUpgrade() {
        return upgradeable;
    }

    @Override
    public boolean supportsExport() {
        return exportable;
    }

    @Override
    public Set<String> keysIn(String fileName, byte[] yaml) {
        Set<String> keys = new java.util.LinkedHashSet<>();
        for (String line : new String(yaml, StandardCharsets.UTF_8).split("\n")) {
            String definition = line.trim();
            if (!definition.isBlank() && !definition.startsWith("!")) {
                keys.add(keyOf(definition));
            }
        }
        return keys;
    }

    @Override
    public ParticipantResult applyOnly(String orgKey, String fileName, byte[] yaml, Set<String> keys) {
        calls.add(kind + ":only:" + String.join(",", keys));
        StringBuilder narrowed = new StringBuilder();
        for (String line : new String(yaml, StandardCharsets.UTF_8).split("\n")) {
            String definition = line.trim();
            if (definition.startsWith("!") || keys.contains(keyOf(definition))) {
                narrowed.append(line).append('\n');
            }
        }
        return apply(orgKey, fileName, narrowed.toString().getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public com.processpuzzle.core.definition.DefinitionRemoval removeDrafts(String orgKey, Set<String> keys) {
        calls.add(kind + ":removeDrafts:" + String.join(",", keys));
        List<String> removed = new ArrayList<>();
        Map<String, String> refused = new LinkedHashMap<>();
        Map<String, String> org = store.computeIfAbsent(orgKey, k -> new LinkedHashMap<>());
        for (String key : keys) {
            if (refusals.containsKey(key)) {
                refused.put(key, refusals.get(key));
            } else {
                org.remove(key);
                removed.add(key);
            }
        }
        return new com.processpuzzle.core.definition.DefinitionRemoval(removed, refused);
    }

    @Override
    public List<String> removeAll(String orgKey) {
        calls.add(kind + ":removeAll");
        Map<String, String> org = store.computeIfAbsent(orgKey, k -> new LinkedHashMap<>());
        List<String> keys = List.copyOf(org.keySet());
        org.clear();
        return keys;
    }

    @Override
    public Map<String, String> fingerprints(String orgKey, Set<String> keys) {
        Map<String, String> result = new LinkedHashMap<>();
        store.getOrDefault(orgKey, Map.of()).forEach((key, value) -> {
            if (keys.contains(key)) {
                result.put(key, value);
            }
        });
        return result;
    }

    @Override
    public ExportResult export(String orgKey, Set<String> keys, Channel channel) {
        Map<String, String> org = store.getOrDefault(orgKey, Map.of());
        List<ExportedFile> files = new ArrayList<>();
        Set<String> notReleased = new java.util.LinkedHashSet<>();
        keys.stream().sorted().forEach(key -> {
            String fingerprint = org.get(key);
            if (fingerprint == null) {
                notReleased.add(key);
            } else {
                String path = "entities/" + ExportedFile.fileName(key) + ".yaml";
                String content = key + "|" + fingerprint + "\n";
                files.add(new ExportedFile(path, content.getBytes(StandardCharsets.UTF_8)));
            }
        });
        return new ExportResult(files, notReleased);
    }

    private static String keyOf(String definition) {
        int separator = definition.indexOf('|');
        return (separator < 0 ? definition : definition.substring(0, separator)).trim();
    }
}
