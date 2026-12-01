package com.processpuzzle.rule.adapter.inbound;

import static org.assertj.core.api.Assertions.assertThat;

import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.ExportResult;
import com.processpuzzle.core.definition.ExportedFile;
import com.processpuzzle.core.definition.ParticipantResult;
import com.processpuzzle.rule.domain.RuleDefinition;
import com.processpuzzle.rule.domain.RuleDefinitionRepository;
import com.processpuzzle.rule.domain.Severity;
import com.processpuzzle.rule.usecase.DeleteRule;
import com.processpuzzle.rule.usecase.ExportRules;
import com.processpuzzle.rule.usecase.ImportRules;
import com.processpuzzle.rule.usecase.RuleReleaser;
import com.processpuzzle.rule.usecase.engine.RuleEngine;
import com.processpuzzle.rule.usecase.service.RuleEngineSync;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Exporting released rules and importing the files into another organization, over a real repository and real
 * transactions: the rules come back as they were.
 */
@DataJpaTest(showSql = false)
@EntityScan("com.processpuzzle.rule.domain")
@EnableJpaRepositories("com.processpuzzle.rule.domain")
@Import({RuleImportParticipant.class, ImportRules.class, ExportRules.class, DeleteRule.class, RuleReleaseParticipant.class,
        RuleReleaser.class, RuleEngineSync.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RuleExportRoundTripTest {

    private static final String SOURCE = "source-org";
    private static final String TARGET = "target-org";

    @Configuration
    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestConfig {
        @Bean
        RuleEngine ruleEngine() {
            return new RuleEngine();
        }

        @Bean
        TransactionTemplate transactionTemplate(PlatformTransactionManager transactionManager) {
            return new TransactionTemplate(transactionManager);
        }
    }

    @Autowired
    private RuleImportParticipant participant;
    @Autowired
    private RuleReleaseParticipant releaser;
    @Autowired
    private RuleDefinitionRepository repository;
    @Autowired
    private TransactionTemplate transaction;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
    }

    @Test
    void importingTheExportIntoAnotherOrganizationGivesTheSameRules() {
        RuleDefinition base = rule("base", "entity.quantity <= 5", List.of("quantity"));
        base.setTranslocoId("rules.base");
        RuleDefinition child = rule("child", "entity.quantity <= 3", List.of("quantity", "unit"));
        child.setExtendsRuleId("base");
        child.setOverride(true);
        child.setEnabled(false);
        releaseAll(base, child);

        ExportResult export = participant.export(SOURCE, Set.of("base", "child"));
        for (ExportedFile file : export.files()) {
            ParticipantResult result = participant.apply(TARGET, file.path(), file.content());
            assertThat(result.isRejected()).as(file.path()).isFalse();
        }

        Set<String> keys = Set.of("base", "child");
        assertThat(participant.fingerprints(TARGET, keys)).isEqualTo(participant.fingerprints(SOURCE, keys)).hasSize(2);
    }

    @Test
    void aRuleComesAfterTheRuleItExtendsEvenWhenItsNameSortsFirst() {
        RuleDefinition parent = rule("zeta-base", "true", List.of());
        RuleDefinition child = rule("alpha-child", "true", List.of());
        child.setExtendsRuleId("zeta-base");
        releaseAll(parent, child);

        ExportResult export = participant.export(SOURCE, Set.of("zeta-base", "alpha-child"));

        assertThat(export.files()).extracting(ExportedFile::path)
                .containsExactly("rules/zeta-base.yaml", "rules/alpha-child.yaml");
    }

    @Test
    void exportingTwiceGivesTheSameBytes() {
        releaseAll(rule("base", "true", List.of("quantity")));

        ExportResult first = participant.export(SOURCE, Set.of("base"));
        ExportResult second = participant.export(SOURCE, Set.of("base"));

        assertThat(first.files()).isEqualTo(second.files()).hasSize(1);
    }

    @Test
    void aRuleThatWasNeverReleasedIsNotWrittenButNamed() {
        releaseAll(rule("released", "true", List.of()));
        transaction.executeWithoutResult(status -> repository.save(rule("draft-only", "true", List.of())));

        ExportResult export = participant.export(SOURCE, Set.of("released", "draft-only", "missing"));

        assertThat(export.files()).extracting(ExportedFile::path).containsExactly("rules/released.yaml");
        assertThat(export.notReleased()).containsExactlyInAnyOrder("draft-only", "missing");
    }

    @Test
    void exportsTheReleasedRevisionNotALaterDraft() {
        releaseAll(rule("base", "entity.quantity <= 5", List.of()));
        transaction.executeWithoutResult(status -> {
            RuleDefinition draft = repository.findByOrgKeyAndIdAndChannel(SOURCE, "base", Channel.DRAFT).orElseThrow();
            draft.setExpression("entity.quantity <= 99");
            repository.save(draft);
        });

        assertThat(yamlOf("base")).contains("entity.quantity <= 5").doesNotContain("99");
    }

    @Test
    void theFileCarriesNoOrganizationVersionOrTimestamp() {
        releaseAll(rule("base", "true", List.of()));

        assertThat(yamlOf("base")).startsWith("rules:\n").contains("id: base").doesNotContain(SOURCE)
                .doesNotContain("version").doesNotContain("createdAt").doesNotContain("updatedAt");
    }

    @Test
    void allKeysListsEveryRuleOnceWhateverItsRevisions() {
        releaseAll(rule("both", "true", List.of()), rule("released-only", "true", List.of()));
        transaction.executeWithoutResult(status -> {
            repository.delete(repository.findByOrgKeyAndIdAndChannel(SOURCE, "released-only", Channel.DRAFT).orElseThrow());
            repository.save(rule("draft-only", "true", List.of()));
            repository.save(new RuleDefinition(TARGET, "other-orgs", "other-orgs", "A description", "Order", "true", Severity.ERROR,
                    "violated", null, null, false, true, List.of()));
        });

        assertThat(participant.allKeys(SOURCE)).containsExactly("both", "draft-only", "released-only");
        assertThat(participant.allKeys(TARGET)).containsExactly("other-orgs");
        assertThat(participant.allKeys("nobody")).isEmpty();
    }

    @Test
    void allKeysIncludesWhatTheFingerprintsKnow() {
        releaseAll(rule("base", "true", List.of()));

        assertThat(participant.allKeys(SOURCE)).containsAll(participant.fingerprints(SOURCE, Set.of("base")).keySet());
    }

    @Test
    void announcesThatItExports() {
        assertThat(participant.supportsExport()).isTrue();
    }

    private String yamlOf(String id) {
        return new String(participant.export(SOURCE, Set.of(id)).files().get(0).content(), StandardCharsets.UTF_8);
    }

    private void releaseAll(RuleDefinition... rules) {
        transaction.executeWithoutResult(status -> {
            for (RuleDefinition rule : rules) {
                repository.save(rule);
            }
            releaser.release(SOURCE);
        });
    }

    private static RuleDefinition rule(String id, String expression, List<String> fields) {
        return new RuleDefinition(SOURCE, id, id, "A description", "Order", expression, Severity.ERROR, "violated: " + id,
                null, null, false, true, fields);
    }
}
