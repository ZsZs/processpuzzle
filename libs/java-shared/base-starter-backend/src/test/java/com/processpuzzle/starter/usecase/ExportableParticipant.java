package com.processpuzzle.starter.usecase;

import com.processpuzzle.core.definition.ExportResult;
import com.processpuzzle.core.definition.ExportedFile;
import com.processpuzzle.starter.bundle.ContentGroups;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * A {@link FakeParticipant} that also exports: some keys are released (with the content their file holds), some exist
 * only as drafts. A file holds its key on one line, which is what {@link FakeParticipant#keysIn} reads back.
 */
class ExportableParticipant extends FakeParticipant {

    /** Released definitions: key to the text of its file. */
    final Map<String, String> released = new LinkedHashMap<>();
    /** Definitions that exist but were never released. */
    final Set<String> draftOnly = new LinkedHashSet<>();
    /** Whether the kind can be exported at all. */
    boolean exportable = true;
    /** Whether the last export ran in a read-only transaction, which is how the exporter reads the organization. */
    Boolean exportedInReadOnlyTransaction;

    private final String kind;

    ExportableParticipant(String kind, int order, List<String> calls) {
        super(kind, order, calls);
        this.kind = kind;
    }

    ExportableParticipant released(String... keys) {
        for (String key : keys) {
            released.put(key, key + "\n");
        }
        return this;
    }

    @Override
    public boolean supportsExport() {
        return exportable;
    }

    @Override
    public Set<String> allKeys(String orgKey) {
        Set<String> all = new LinkedHashSet<>(released.keySet());
        all.addAll(draftOnly);
        return all;
    }

    /** Released keys export their released text; draft-only keys are not released, in either channel's answer. */
    @Override
    public ExportResult export(String orgKey, Set<String> keys, com.processpuzzle.core.definition.Channel channel) {
        exportedInReadOnlyTransaction = org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
                && org.springframework.transaction.support.TransactionSynchronizationManager.isCurrentTransactionReadOnly();
        List<ExportedFile> files = new ArrayList<>();
        Set<String> notReleased = new LinkedHashSet<>();
        for (String key : new TreeSet<>(keys)) {
            if (released.containsKey(key)) {
                files.add(new ExportedFile(path(key), released.get(key).getBytes(StandardCharsets.UTF_8)));
            } else {
                notReleased.add(key);
            }
        }
        return new ExportResult(files, notReleased);
    }

    private String path(String key) {
        String group = ContentGroups.groupOf(kind).orElseThrow();
        return "translation".equals(kind) ? group + "/" + key + ".json" : group + "/" + ExportedFile.fileName(key) + ".yaml";
    }
}
