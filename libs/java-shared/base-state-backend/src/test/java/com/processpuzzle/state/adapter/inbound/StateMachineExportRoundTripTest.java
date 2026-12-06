package com.processpuzzle.state.adapter.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.ExportResult;
import com.processpuzzle.core.definition.ExportedFile;
import com.processpuzzle.core.definition.ParticipantResult;
import com.processpuzzle.state.domain.State;
import com.processpuzzle.state.domain.StateMachineDefinition;
import com.processpuzzle.state.domain.StateMachineDefinitionRepository;
import com.processpuzzle.state.domain.Transition;
import com.processpuzzle.state.usecase.DeleteStateMachineDefinition;
import com.processpuzzle.state.usecase.ExportStateMachineDefinitions;
import com.processpuzzle.state.usecase.ImportStateMachineDefinitions;
import com.processpuzzle.state.usecase.StateMachineReleaser;
import com.processpuzzle.state.usecase.StateMachineTopologyValidator;
import com.processpuzzle.state.usecase.port.EntityObjectGateway;
import com.processpuzzle.state.usecase.port.EntityObjectSnapshot;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Exporting released state machines and importing the files into another organization, over real repositories and
 * real transactions. The topology validator is a stub: it needs the entity and guard services of other modules, and
 * what it checks is not what is under test here.
 */
@DataJpaTest(showSql = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:state-export;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.jpa.hibernate.ddl-auto=create-drop"})
@EntityScan("com.processpuzzle.state.domain")
@EnableJpaRepositories("com.processpuzzle.state.domain")
@Import({StateMachineImportParticipant.class, ImportStateMachineDefinitions.class, ExportStateMachineDefinitions.class,
        DeleteStateMachineDefinition.class, StateMachineReleaseParticipant.class, StateMachineReleaser.class, StateMapper.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class StateMachineExportRoundTripTest {

    private static final String SOURCE = "source-org";
    private static final String TARGET = "target-org";

    @Configuration
    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestConfig {
        @Bean
        TransactionTemplate transactionTemplate(PlatformTransactionManager transactionManager) {
            return new TransactionTemplate(transactionManager);
        }

        @Bean
        StateMachineTopologyValidator validator() {
            return mock(StateMachineTopologyValidator.class);
        }

        @Bean
        EntityObjectGateway objects() {
            return new EntityObjectGateway() {
                @Override
                public EntityObjectSnapshot findObject(String orgKey, String entityName, UUID objectId) {
                    return null;
                }

                @Override
                public List<EntityObjectSnapshot> findObjects(String orgKey, String entityName) {
                    return List.of();
                }

                @Override
                public long updateStateAttribute(String orgKey, String entityName, UUID objectId, String attributeKey,
                                                 String stateKey, long expectedVersion) {
                    return 0;
                }
            };
        }
    }

    @Autowired
    private StateMachineImportParticipant participant;
    @Autowired
    private StateMachineReleaseParticipant releaser;
    @Autowired
    private StateMachineDefinitionRepository repository;
    @Autowired
    private TransactionTemplate transaction;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
    }

    @Test
    void importingTheExportIntoAnotherOrganizationGivesTheSameMachine() {
        saveAndRelease(machine("order", "NEW", "SHIPPED"));

        ExportResult export = participant.export(SOURCE, Set.of("order"));
        for (ExportedFile file : export.files()) {
            ParticipantResult result = participant.apply(TARGET, file.path(), file.content());
            assertThat(result.isRejected()).as(file.path()).isFalse();
        }

        assertThat(participant.fingerprints(TARGET, Set.of("order"))).isEqualTo(participant.fingerprints(SOURCE, Set.of("order")))
                .hasSize(1);
    }

    @Test
    void exportingTwiceGivesTheSameBytesAndTheFileIsNamedAfterTheEntity() {
        saveAndRelease(machine("order", "NEW", "SHIPPED"));

        ExportResult first = participant.export(SOURCE, Set.of("order"));
        ExportResult second = participant.export(SOURCE, Set.of("order"));

        assertThat(first.files()).isEqualTo(second.files()).extracting(ExportedFile::path).containsExactly("states/order.yaml");
    }

    @Test
    void aMachineThatWasNeverReleasedIsNotWrittenButNamed() {
        saveAndRelease(machine("order", "NEW", "SHIPPED"));
        transaction.executeWithoutResult(status -> repository.save(machine("invoice", "OPEN", "PAID")));

        ExportResult export = participant.export(SOURCE, Set.of("order", "invoice", "missing"));

        assertThat(export.files()).extracting(ExportedFile::path).containsExactly("states/order.yaml");
        assertThat(export.notReleased()).containsExactlyInAnyOrder("invoice", "missing");
    }

    @Test
    void exportsTheReleasedTopologyNotALaterDraft() {
        saveAndRelease(machine("order", "NEW", "SHIPPED"));
        transaction.executeWithoutResult(status -> {
            StateMachineDefinition draft = repository.findByOrgKeyAndEntityNameAndChannel(SOURCE, "order", Channel.DRAFT).orElseThrow();
            draft.replaceTopology("Order", null, "status", "NEW", List.of(state("NEW"), state("LOST")), List.of());
            repository.save(draft);
        });

        String yaml = new String(participant.export(SOURCE, Set.of("order")).files().get(0).content(), StandardCharsets.UTF_8);

        assertThat(yaml).contains("SHIPPED").doesNotContain("LOST");
    }

    @Test
    void theFileCarriesNoOrganizationVersionOrTimestamp() {
        saveAndRelease(machine("order", "NEW", "SHIPPED"));

        String yaml = new String(participant.export(SOURCE, Set.of("order")).files().get(0).content(), StandardCharsets.UTF_8);

        assertThat(yaml).startsWith("stateMachines:\n").contains("entityName: order").doesNotContain(SOURCE)
                .doesNotContain("version").doesNotContain("createdAt").doesNotContain("updatedAt");
    }

    @Test
    void allKeysListsEveryMachineOnceWhateverItsRevisions() {
        saveAndRelease(machine("released-and-draft", "NEW", "SHIPPED"));
        saveAndRelease(machine("released-only", "NEW", "SHIPPED"));
        transaction.executeWithoutResult(status -> repository.delete(
                repository.findByOrgKeyAndEntityNameAndChannel(SOURCE, "released-only", Channel.DRAFT).orElseThrow()));
        transaction.executeWithoutResult(status -> repository.save(machine("draft-only", "OPEN", "PAID")));
        transaction.executeWithoutResult(status -> repository.save(
                StateMachineDefinition.builder().orgKey(TARGET).entityName("other-orgs").name("Other").stateAttributeKey("status")
                        .initialStateKey("A").states(List.of(state("A"))).transitions(List.of()).build()));

        assertThat(participant.allKeys(SOURCE)).containsExactly("draft-only", "released-and-draft", "released-only");
        assertThat(participant.allKeys(TARGET)).containsExactly("other-orgs");
        assertThat(participant.allKeys("nobody")).isEmpty();
    }

    @Test
    void allKeysIncludesWhatTheFingerprintsKnow() {
        saveAndRelease(machine("order", "NEW", "SHIPPED"));

        assertThat(participant.allKeys(SOURCE)).containsAll(participant.fingerprints(SOURCE, Set.of("order")).keySet());
    }

    @Test
    void announcesThatItExports() {
        assertThat(participant.supportsExport()).isTrue();
    }

    private void saveAndRelease(StateMachineDefinition machine) {
        transaction.executeWithoutResult(status -> {
            repository.save(machine);
            releaser.release(SOURCE);
        });
    }

    private static StateMachineDefinition machine(String entityName, String first, String second) {
        return StateMachineDefinition.builder().orgKey(SOURCE).entityName(entityName).name("Order")
                .description("The life of an order").stateAttributeKey("status").initialStateKey(first)
                .states(List.of(
                        new State(first, first, null, false, false, Map.of("color", "blue", "icon", "star")),
                        new State(second, second, "Done", true, false, null)))
                .transitions(List.of(new Transition("go", "Go", first, second, "go", List.of(), List.of())))
                .build();
    }

    private static State state(String key) {
        return new State(key, key, null, false, false, null);
    }
}
