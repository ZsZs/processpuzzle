package com.processpuzzle.chat.definition.adapters.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.processpuzzle.chat.definition.domain.ChatDefinition;
import com.processpuzzle.chat.definition.domain.ChatDefinitionRepository;
import com.processpuzzle.chat.definition.domain.ChatLifecycle;
import com.processpuzzle.chat.definition.domain.Multiplicity;
import com.processpuzzle.chat.definition.domain.SubjectType;
import com.processpuzzle.chat.definition.usecases.inbound.ImportChatDefinitions;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.ExportResult;
import com.processpuzzle.core.definition.ExportedFile;
import com.processpuzzle.core.definition.ParticipantResult;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/**
 * Exporting released chat definitions and importing the files into another organization, with the real importer and
 * release participant over an in-memory repository, as this module's other participant tests do not use a database.
 */
class ChatDefinitionExportRoundTripTest {

    private static final String SOURCE = "source-org";
    private static final String TARGET = "target-org";

    private final Map<String, ChatDefinition> rows = new LinkedHashMap<>();
    private ChatDefinitionImportParticipant participant;
    private ChatDefinitionReleaseParticipant releaser;

    @BeforeEach
    void setUp() {
        ChatDefinitionRepository repository = repository();
        participant = new ChatDefinitionImportParticipant(new ImportChatDefinitions(repository), repository);
        @SuppressWarnings("unchecked")
        ObjectProvider<com.processpuzzle.chat.definition.usecases.outbound.SubjectStatesPort> states = mock(ObjectProvider.class);
        releaser = new ChatDefinitionReleaseParticipant(repository, states);
    }

    @Test
    void importingTheExportIntoAnotherOrganizationGivesTheSameChatDefinitions() {
        saveAndRelease(definition("order-discussion", ChatLifecycle.ON_DEMAND, List.of()));
        ChatDefinition stateBound = definition("order-review", ChatLifecycle.STATE_BOUND, List.of("OPEN", "REVIEW"));
        stateBound.setMultiplicity(Multiplicity.SINGLE);
        stateBound.setDescription("Talk while the order is under review");
        stateBound.setReadRoles(new ArrayList<>(List.of("sales", "buyer")));
        stateBound.setWriteRoles(new ArrayList<>(List.of("sales")));
        stateBound.setCreateRoles(new ArrayList<>(List.of("buyer")));
        stateBound.setIncludeSubjectOwner(true);
        stateBound.setRetentionDays(90);
        saveAndRelease(stateBound);
        Set<String> keys = Set.of("order-discussion", "order-review");

        ExportResult export = participant.export(SOURCE, keys);
        for (ExportedFile file : export.files()) {
            ParticipantResult result = participant.apply(TARGET, file.path(), file.content());
            assertThat(result.isRejected()).as(file.path() + " " + result.errors()).isFalse();
        }

        assertThat(export.files()).hasSize(2);
        assertThat(participant.fingerprints(TARGET, keys)).isEqualTo(participant.fingerprints(SOURCE, keys)).hasSize(2);
    }

    @Test
    void exportingTwiceGivesTheSameBytesAndTheFileIsNamedAfterTheKey() {
        saveAndRelease(definition("order-discussion", ChatLifecycle.ON_DEMAND, List.of()));

        ExportResult first = participant.export(SOURCE, Set.of("order-discussion"));
        ExportResult second = participant.export(SOURCE, Set.of("order-discussion"));

        assertThat(first.files()).isEqualTo(second.files()).extracting(ExportedFile::path)
                .containsExactly("chats/order-discussion.yaml");
    }

    @Test
    void aChatDefinitionThatWasNeverReleasedIsNotWrittenButNamed() {
        saveAndRelease(definition("released-one", ChatLifecycle.ON_DEMAND, List.of()));
        ChatDefinition draftOnly = definition("draft-only", ChatLifecycle.ON_DEMAND, List.of());
        rows.put(key(SOURCE, "draft-only", Channel.DRAFT), draftOnly);

        ExportResult export = participant.export(SOURCE, Set.of("released-one", "draft-only", "missing"));

        assertThat(export.files()).extracting(ExportedFile::path).containsExactly("chats/released-one.yaml");
        assertThat(export.notReleased()).containsExactlyInAnyOrder("draft-only", "missing");
    }

    @Test
    void exportsTheReleasedRevisionNotALaterDraft() {
        saveAndRelease(definition("order-discussion", ChatLifecycle.ON_DEMAND, List.of()));
        rows.get(key(SOURCE, "order-discussion", Channel.DRAFT)).setName("Renamed since");

        String yaml = new String(participant.export(SOURCE, Set.of("order-discussion")).files().get(0).content(),
                StandardCharsets.UTF_8);

        assertThat(yaml).contains("name: Order discussion").doesNotContain("Renamed since");
    }

    @Test
    void theFileCarriesNoOrganizationVersionOrTimestamp() {
        saveAndRelease(definition("order-discussion", ChatLifecycle.ON_DEMAND, List.of()));

        String yaml = new String(participant.export(SOURCE, Set.of("order-discussion")).files().get(0).content(),
                StandardCharsets.UTF_8);

        assertThat(yaml).startsWith("chat-definitions:\n").contains("key: order-discussion").doesNotContain(SOURCE)
                .doesNotContain("version").doesNotContain("createdAt").doesNotContain("updatedAt").doesNotContain("channel");
    }

    @Test
    void allKeysListsEveryChatOnceWhateverItsRevisions() {
        saveAndRelease(definition("both", ChatLifecycle.ON_DEMAND, List.of()));
        saveAndRelease(definition("released-only", ChatLifecycle.ON_DEMAND, List.of()));
        rows.remove(key(SOURCE, "released-only", Channel.DRAFT));
        rows.put(key(SOURCE, "draft-only", Channel.DRAFT), definition("draft-only", ChatLifecycle.ON_DEMAND, List.of()));
        ChatDefinition foreign = definition("other-orgs", ChatLifecycle.ON_DEMAND, List.of());
        foreign.setOrgKey(TARGET);
        rows.put(key(TARGET, "other-orgs", Channel.DRAFT), foreign);

        assertThat(rows).containsKey(key(SOURCE, "released-only", Channel.RELEASED));
        assertThat(participant.allKeys(SOURCE)).containsExactly("both", "draft-only", "released-only");
        assertThat(participant.allKeys(TARGET)).containsExactly("other-orgs");
        assertThat(participant.allKeys("nobody")).isEmpty();
    }

    @Test
    void allKeysIncludesWhatTheFingerprintsKnow() {
        saveAndRelease(definition("order-discussion", ChatLifecycle.ON_DEMAND, List.of()));

        assertThat(participant.allKeys(SOURCE)).containsAll(participant.fingerprints(SOURCE, Set.of("order-discussion")).keySet());
    }

    @Test
    void announcesThatItExports() {
        assertThat(participant.supportsExport()).isTrue();
    }

    private void saveAndRelease(ChatDefinition draft) {
        rows.put(key(SOURCE, draft.getDefinitionKey(), Channel.DRAFT), draft);
        releaser.release(SOURCE);
    }

    private static ChatDefinition definition(String key, ChatLifecycle lifecycle, List<String> writableStates) {
        return ChatDefinition.builder().orgKey(SOURCE).definitionKey(key).name("Order discussion")
                .subjectType(SubjectType.ENTITY).subjectDefinition("order").lifecycle(lifecycle)
                .writableStates(new ArrayList<>(writableStates)).build();
    }

    private static String key(String orgKey, String definitionKey, Channel channel) {
        return orgKey + "|" + definitionKey + "|" + channel;
    }

    /** A repository over {@link #rows}, with the few queries the importer and the release participant use. */
    private ChatDefinitionRepository repository() {
        ChatDefinitionRepository repository = mock(ChatDefinitionRepository.class);
        when(repository.findByOrgKeyAndDefinitionKeyAndChannel(anyString(), anyString(), any(Channel.class))).thenAnswer(call ->
                Optional.ofNullable(rows.get(key(call.getArgument(0), call.getArgument(1), call.getArgument(2)))));
        when(repository.findByOrgKeyAndChannelOrderByDefinitionKeyAsc(anyString(), any(Channel.class))).thenAnswer(call ->
                rows.values().stream()
                        .filter(row -> row.getOrgKey().equals(call.getArgument(0)) && row.getChannel() == call.getArgument(1))
                        .sorted(Comparator.comparing(ChatDefinition::getDefinitionKey)).toList());
        when(repository.save(any(ChatDefinition.class))).thenAnswer(call -> {
            ChatDefinition row = call.getArgument(0);
            rows.put(key(row.getOrgKey(), row.getDefinitionKey(), row.getChannel()), row);
            return row;
        });
        doAnswer(call -> {
            Iterable<ChatDefinition> gone = call.getArgument(0);
            gone.forEach(row -> rows.remove(key(row.getOrgKey(), row.getDefinitionKey(), row.getChannel())));
            return null;
        }).when(repository).deleteAll(any(Iterable.class));
        return repository;
    }
}
