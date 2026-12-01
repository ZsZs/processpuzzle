package com.processpuzzle.chat.definition.adapters.inbound;

import com.processpuzzle.chat.definition.domain.ChatDefinition;
import com.processpuzzle.chat.definition.domain.ChatDefinitionRepository;
import com.processpuzzle.chat.definition.usecases.inbound.ImportChatDefinitions;
import com.processpuzzle.chat.definition.usecases.inbound.ImportOutcome;
import com.processpuzzle.core.definition.CanonicalYaml;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.DefinitionImportParticipant;
import com.processpuzzle.core.definition.DefinitionRemoval;
import com.processpuzzle.core.definition.DefinitionYaml;
import com.processpuzzle.core.definition.DefinitionKinds;
import com.processpuzzle.core.definition.ExportResult;
import com.processpuzzle.core.definition.ExportedFile;
import com.processpuzzle.core.definition.ImportedItem;
import com.processpuzzle.core.definition.ParticipantResult;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Imports a Business Starter's chat files — the {@code chat-definitions:} format of the seed files — through
 * {@link ImportChatDefinitions}. The key is the definition key.
 *
 * <p>The import writes drafts only: a starter is released as a whole afterwards, by the same release that releases
 * everything else it brought, so that its chats go live together with the entities and states they name.
 */
@Component
public class ChatDefinitionImportParticipant implements DefinitionImportParticipant {

    private final ImportChatDefinitions importer;
    private final ChatDefinitionRepository repository;

    public ChatDefinitionImportParticipant(ImportChatDefinitions importer, ChatDefinitionRepository repository) {
        this.importer = importer;
        this.repository = repository;
    }

    @Override
    public String kind() {
        return DefinitionKinds.CHAT;
    }

    @Override
    public int order() {
        return DefinitionKinds.CHAT_ORDER;
    }

    @Override
    public ParticipantResult apply(String orgKey, String fileName, byte[] yaml) {
        ImportOutcome outcome;
        try {
            outcome = importer.execute(orgKey, new ByteArrayInputStream(yaml), false);
        } catch (IOException | RuntimeException e) {
            return ParticipantResult.rejected(List.of(fileName + ": not a readable chat definition file: " + e.getMessage()));
        }
        if (!outcome.errors().isEmpty()) {
            return ParticipantResult.rejected(outcome.errors().stream().map(error -> fileName + ": " + error).toList());
        }
        List<ImportedItem> items = outcome.written().stream()
                .map(key -> new ImportedItem(key, outcome.updatedKeys().contains(key) ? ImportedItem.Action.UPDATE : ImportedItem.Action.CREATE))
                .toList();
        return new ParticipantResult(items, List.of());
    }

    private static final String LIST = "chat-definitions";
    private static final String KEY = "key";

    @Override
    public boolean supportsUpgrade() {
        return true;
    }

    @Override
    public Set<String> keysIn(String fileName, byte[] yaml) {
        return DefinitionYaml.keys(yaml, LIST, KEY);
    }

    @Override
    public ParticipantResult applyOnly(String orgKey, String fileName, byte[] yaml, Set<String> keys) {
        return keysIn(fileName, yaml).stream().noneMatch(keys::contains)
                ? new ParticipantResult(List.of(), List.of())
                : apply(orgKey, fileName, DefinitionYaml.only(yaml, LIST, KEY, keys));
    }

    /** The draft rows go; the designer's delete would too, and conversations are kept either way. */
    @Override
    public DefinitionRemoval removeDrafts(String orgKey, Set<String> keys) {
        return DefinitionRemoval.removing(keys, key -> repository.delete(
                repository.findByOrgKeyAndDefinitionKeyAndChannel(orgKey, key, Channel.DRAFT).orElseThrow(
                        () -> new IllegalStateException("No draft of chat definition '" + key + "'"))));
    }

    @Override
    public List<String> removeAll(String orgKey) {
        return importer.removeAll(orgKey);
    }

    @Override
    public boolean supportsExport() {
        return true;
    }

    /** Every definition key the organization holds, in either revision, so a never-released chat is named too. */
    @Override
    public Set<String> allKeys(String orgKey) {
        Set<String> keys = new java.util.TreeSet<>();
        for (Channel channel : Channel.values()) {
            repository.findByOrgKeyAndChannelOrderByDefinitionKeyAsc(orgKey, channel)
                    .forEach(definition -> keys.add(definition.getDefinitionKey()));
        }
        return keys;
    }

    /**
     * One file per released chat definition, {@code chats/<key>.yaml}, in the {@code chat-definitions:} format. The role
     * and state lists keep the order they are stored in, as the fingerprint does.
     */
    @Override
    public ExportResult export(String orgKey, Set<String> keys) {
        return export(orgKey, keys, Channel.RELEASED);
    }

    public ExportResult export(String orgKey, Set<String> keys, Channel channel) {
        Map<String, ChatDefinition> released = new LinkedHashMap<>();
        repository.findByOrgKeyAndChannelOrderByDefinitionKeyAsc(orgKey, channel)
                .forEach(definition -> released.put(definition.getDefinitionKey(), definition));

        List<ExportedFile> files = new ArrayList<>();
        keys.stream().sorted().filter(released::containsKey).forEach(key -> {
            Map<String, Object> document = Map.of("chat-definitions", List.of(entryOf(released.get(key))));
            files.add(new ExportedFile("chats/" + ExportedFile.fileName(key) + ".yaml", CanonicalYaml.of(document, Set.of())));
        });
        Set<String> notReleased = new LinkedHashSet<>(keys);
        notReleased.removeAll(released.keySet());
        return new ExportResult(files, notReleased);
    }

    /** The authored content only: what {@link ChatDefinition#fingerprint()} covers, plus the key. */
    private static Map<String, Object> entryOf(ChatDefinition definition) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("key", definition.getDefinitionKey());
        entry.put("name", definition.getName());
        entry.put("description", definition.getDescription());
        entry.put("subjectType", definition.getSubjectType());
        entry.put("subjectDefinition", definition.getSubjectDefinition());
        entry.put("multiplicity", definition.getMultiplicity());
        entry.put("lifecycle", definition.getLifecycle());
        entry.put("writableStates", List.copyOf(definition.getWritableStates()));
        entry.put("readRoles", List.copyOf(definition.getReadRoles()));
        entry.put("writeRoles", List.copyOf(definition.getWriteRoles()));
        entry.put("createRoles", List.copyOf(definition.getCreateRoles()));
        entry.put("includeSubjectOwner", definition.isIncludeSubjectOwner());
        entry.put("retentionDays", definition.getRetentionDays());
        return entry;
    }

    @Override
    public Map<String, String> fingerprints(String orgKey, Set<String> keys) {
        Map<String, String> fingerprints = new LinkedHashMap<>();
        for (ChatDefinition draft : repository.findByOrgKeyAndChannelOrderByDefinitionKeyAsc(orgKey, Channel.DRAFT)) {
            if (keys.contains(draft.getDefinitionKey())) {
                fingerprints.put(draft.getDefinitionKey(), draft.fingerprint());
            }
        }
        return fingerprints;
    }
}
