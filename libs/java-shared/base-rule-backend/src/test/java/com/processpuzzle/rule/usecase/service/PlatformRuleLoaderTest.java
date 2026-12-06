package com.processpuzzle.rule.usecase.service;

import com.processpuzzle.rule.domain.PlatformRules;
import com.processpuzzle.rule.usecase.ImportOutcome;
import com.processpuzzle.rule.usecase.ImportRules;
import com.processpuzzle.rule.usecase.RuleReleaser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PlatformRuleLoaderTest {

    private ImportRules importRules;
    private ResourcePatternResolver resolver;
    private RuleReleaser releaser;
    private PlatformRuleLoader loader;

    @BeforeEach
    void setUp() {
        importRules = mock(ImportRules.class);
        resolver = mock(ResourcePatternResolver.class);
        releaser = mock(RuleReleaser.class);
        loader = new PlatformRuleLoader(importRules, resolver, releaser);
    }

    private void givenFile() throws IOException {
        Resource resource = new ByteArrayResource("rules: []".getBytes(StandardCharsets.UTF_8)) {
            @Override
            public String getFilename() {
                return "platform-rules.yaml";
            }
        };
        when(resolver.getResources(PlatformRuleLoader.LOCATION)).thenReturn(new Resource[] {resource});
    }

    @Test
    void importsIntoThePlatformOrganizationAndReleasesWhatItWrote() throws IOException {
        givenFile();
        when(importRules.execute(anyString(), any())).thenReturn(new ImportOutcome(1, 1, List.of(), List.of("a", "b")));

        loader.loadPlatformRules();

        verify(importRules).execute(eq(PlatformRules.ORG_KEY), any());
        verify(releaser).release(PlatformRules.ORG_KEY, "a");
        verify(releaser).release(PlatformRules.ORG_KEY, "b");
    }

    @Test
    void aFileWithErrorsReleasesNothing() throws IOException {
        givenFile();
        when(importRules.execute(anyString(), any())).thenReturn(new ImportOutcome(0, 0, List.of("broken"), List.of()));

        loader.loadPlatformRules();

        verifyNoInteractions(releaser);
    }

    @Test
    void anImportThatThrowsDoesNotFailStartup() throws IOException {
        givenFile();
        when(importRules.execute(anyString(), any())).thenThrow(new IllegalStateException("database down"));

        loader.loadPlatformRules();

        verifyNoInteractions(releaser);
    }

    @Test
    void aMissingFileLeavesStartupAlone() throws IOException {
        when(resolver.getResources(PlatformRuleLoader.LOCATION)).thenReturn(new Resource[0]);

        loader.loadPlatformRules();

        verifyNoInteractions(importRules, releaser);
    }
}
