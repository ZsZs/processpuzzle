package com.processpuzzle.rule.usecase.service;

import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.rule.domain.PlatformRules;
import com.processpuzzle.rule.domain.RuleDefinition;
import com.processpuzzle.rule.domain.RuleDefinitionRepository;
import com.processpuzzle.rule.usecase.ImportOutcome;
import com.processpuzzle.rule.usecase.ImportRules;
import com.processpuzzle.rule.usecase.service.RuleEngineSync;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The platform rules this repository ships must import without a single error: {@code PlatformRuleLoader} runs them on
 * every stack's start, and a broken file there would otherwise surface only at run time, as an ERROR in every log.
 */
class ShippedPlatformRulesTest {

    @Test
    void theShippedPlatformRulesImportCleanly() throws Exception {
        RuleDefinitionRepository repository = mock(RuleDefinitionRepository.class);
        when(repository.findByOrgKeyAndChannel(anyString(), eq(Channel.DRAFT))).thenReturn(List.of());
        when(repository.findByOrgKeyAndIdAndChannel(anyString(), anyString(), eq(Channel.DRAFT))).thenReturn(Optional.<RuleDefinition>empty());
        ImportRules importRules = new ImportRules(repository, mock(RuleEngineSync.class));

        try (InputStream shipped = getClass().getClassLoader().getResourceAsStream("platform-rules/platform-rules.yaml")) {
            assertThat(shipped).as("platform-rules/platform-rules.yaml is on the classpath").isNotNull();
            ImportOutcome outcome = importRules.execute(PlatformRules.ORG_KEY, shipped);

            assertThat(outcome.errors()).isEmpty();
            assertThat(outcome.written()).isNotEmpty();
        }
    }
}
