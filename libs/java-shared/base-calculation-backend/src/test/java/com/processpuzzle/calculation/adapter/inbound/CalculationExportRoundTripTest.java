package com.processpuzzle.calculation.adapter.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.processpuzzle.calculation.adapter.outbound.CamundaFeelExpressionEngine;
import com.processpuzzle.calculation.domain.CalculationDefinition;
import com.processpuzzle.calculation.domain.CalculationDefinitionRepository;
import com.processpuzzle.calculation.engine.Calculations;
import com.processpuzzle.calculation.usecase.CalculationValidator;
import com.processpuzzle.calculation.usecase.DeleteCalculationDefinition;
import com.processpuzzle.calculation.usecase.FindCalculationDefinition;
import com.processpuzzle.calculation.usecase.ImportCalculationDefinitions;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.ExportResult;
import com.processpuzzle.core.definition.ExportedFile;
import com.processpuzzle.core.definition.ParticipantResult;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/**
 * Exporting released calculations and importing the files into another organization, with the real importer, release
 * participant and validator over an in-memory repository: the table of a calculation carries a {@code jsonb} column that
 * the in-memory test database does not know, so this module's tests do not use a database.
 */
class CalculationExportRoundTripTest {

    private static final String SOURCE = "source-org";
    private static final String TARGET = "target-org";

    private final Map<String, CalculationDefinition> rows = new LinkedHashMap<>();
    private CalculationImportParticipant participant;
    private CalculationReleaseParticipant releaser;

    @BeforeEach
    void setUp() {
        CalculationDefinitionRepository repository = repository();
        CalculationValidator validator = new CalculationValidator(new CamundaFeelExpressionEngine());
        participant = new CalculationImportParticipant(new ImportCalculationDefinitions(repository, validator),
                new FindCalculationDefinition(repository), mock(DeleteCalculationDefinition.class));
        releaser = new CalculationReleaseParticipant(repository, validator, mock(ApplicationEventPublisher.class));
    }

    @Test
    void importingTheExportIntoAnotherOrganizationGivesTheSameCalculations() {
        importAndRelease(Calculations.source("order-total"));
        importAndRelease(Calculations.source("sail-series-ranking"));
        Set<String> keys = Set.of("order-total", "sail-series-ranking");

        ExportResult export = participant.export(SOURCE, keys);
        for (ExportedFile file : export.files()) {
            ParticipantResult result = participant.apply(TARGET, file.path(), file.content());
            assertThat(result.isRejected()).as(file.path() + " " + result.errors()).isFalse();
        }

        assertThat(export.files()).hasSize(2);
        assertThat(participant.fingerprints(TARGET, keys)).isEqualTo(participant.fingerprints(SOURCE, keys)).hasSize(2);
    }

    @Test
    void theSourceIsWrittenAsItIsCommentsIncluded() {
        importAndRelease(Calculations.source("order-total"));

        String yaml = new String(participant.export(SOURCE, Set.of("order-total")).files().get(0).content(), StandardCharsets.UTF_8);

        assertThat(yaml).startsWith("# The proposal's sales example").contains("calculation: order-total").endsWith("\n")
                .doesNotEndWith("\n\n");
    }

    @Test
    void exportingTwiceGivesTheSameBytesAndTheFileIsNamedAfterTheId() {
        importAndRelease(Calculations.source("order-total"));

        ExportResult first = participant.export(SOURCE, Set.of("order-total"));
        ExportResult second = participant.export(SOURCE, Set.of("order-total"));

        assertThat(first.files()).isEqualTo(second.files()).extracting(ExportedFile::path)
                .containsExactly("calculations/order-total.yaml");
    }

    @Test
    void aCalculationThatWasNeverReleasedIsNotWrittenButNamed() {
        importAndRelease(Calculations.source("order-total"));
        participant.apply(SOURCE, "x.yaml", Calculations.source("sail-series-ranking").getBytes(StandardCharsets.UTF_8));

        ExportResult export = participant.export(SOURCE, Set.of("order-total", "sail-series-ranking", "missing"));

        assertThat(export.files()).extracting(ExportedFile::path).containsExactly("calculations/order-total.yaml");
        assertThat(export.notReleased()).containsExactlyInAnyOrder("sail-series-ranking", "missing");
    }

    @Test
    void exportsTheReleasedSourceNotALaterDraft() {
        importAndRelease(Calculations.source("order-total"));
        participant.apply(SOURCE, "x.yaml",
                Calculations.source("order-total").replace("name: Order total", "name: Renamed draft").getBytes(StandardCharsets.UTF_8));

        String yaml = new String(participant.export(SOURCE, Set.of("order-total")).files().get(0).content(), StandardCharsets.UTF_8);

        assertThat(yaml).contains("name: Order total").doesNotContain("Renamed draft");
    }

    @Test
    void writesLfLineEndingsAndOneTrailingNewlineWhateverTheStoredSourceHas() {
        String source = "calculation: crlf-one\r\nname: Crlf\r\ndecisions: { x: { expr: \"1\" } }\r\n\r\n\r\n";
        CalculationDefinition draft = CalculationDefinition.builder().orgKey(SOURCE).id("crlf-one")
                .channel(Channel.RELEASED).build();
        draft.setSource(source);
        rows.put(key(SOURCE, "crlf-one", Channel.RELEASED), draft);

        String yaml = new String(participant.export(SOURCE, Set.of("crlf-one")).files().get(0).content(), StandardCharsets.UTF_8);

        assertThat(yaml).isEqualTo("calculation: crlf-one\nname: Crlf\ndecisions: { x: { expr: \"1\" } }\n");
    }

    @Test
    void allKeysListsEveryCalculationOnceWhateverItsRevisions() {
        importAndRelease(Calculations.source("order-total"));
        importAndRelease(Calculations.source("sail-series-ranking"));
        rows.remove(key(SOURCE, "sail-series-ranking", Channel.DRAFT));
        participant.apply(SOURCE, "calculations/x.yaml", renamed("another").getBytes(StandardCharsets.UTF_8));
        participant.apply(TARGET, "calculations/x.yaml", renamed("other-orgs").getBytes(StandardCharsets.UTF_8));

        assertThat(rows).containsKeys(key(SOURCE, "sail-series-ranking", Channel.RELEASED), key(SOURCE, "order-total", Channel.DRAFT));
        assertThat(participant.allKeys(SOURCE)).containsExactly("another", "order-total", "sail-series-ranking");
        assertThat(participant.allKeys(TARGET)).containsExactly("other-orgs");
        assertThat(participant.allKeys("nobody")).isEmpty();
    }

    @Test
    void allKeysIncludesWhatTheFingerprintsKnow() {
        importAndRelease(Calculations.source("order-total"));

        assertThat(participant.allKeys(SOURCE)).containsAll(participant.fingerprints(SOURCE, Set.of("order-total")).keySet());
    }

    @Test
    void announcesThatItExports() {
        assertThat(participant.supportsExport()).isTrue();
    }

    private void importAndRelease(String source) {
        ParticipantResult result = participant.apply(SOURCE, "calculations/x.yaml", source.getBytes(StandardCharsets.UTF_8));
        assertThat(result.isRejected()).as(result.errors().toString()).isFalse();
        releaser.release(SOURCE);
    }

    /** The order total under another id: the module's fixtures hold two calculations only. */
    private static String renamed(String id) {
        return Calculations.source("order-total").replace("calculation: order-total", "calculation: " + id);
    }

    private static String key(String orgKey, String id, Channel channel) {
        return orgKey + "|" + id + "|" + channel;
    }

    /** A repository over {@link #rows}, with the few queries the importer, the finder and the releaser use. */
    private CalculationDefinitionRepository repository() {
        CalculationDefinitionRepository repository = mock(CalculationDefinitionRepository.class);
        when(repository.findByOrgKeyAndIdAndChannel(anyString(), anyString(), any(Channel.class))).thenAnswer(call ->
                Optional.ofNullable(rows.get(key(call.getArgument(0), call.getArgument(1), call.getArgument(2)))));
        when(repository.findByOrgKeyAndChannelOrderByIdAsc(anyString(), any(Channel.class))).thenAnswer(call ->
                rows.values().stream()
                        .filter(row -> row.getOrgKey().equals(call.getArgument(0)) && row.getChannel() == call.getArgument(1))
                        .sorted(Comparator.comparing(CalculationDefinition::getId)).toList());
        when(repository.save(any(CalculationDefinition.class))).thenAnswer(call -> {
            CalculationDefinition row = call.getArgument(0);
            rows.put(key(row.getOrgKey(), row.getId(), row.getChannel()), row);
            return row;
        });
        doAnswer(call -> {
            Collection<CalculationDefinition> gone = new ArrayList<>(call.getArgument(0));
            gone.forEach(row -> rows.remove(key(row.getOrgKey(), row.getId(), row.getChannel())));
            return null;
        }).when(repository).deleteAll(any(Iterable.class));
        return repository;
    }
}
