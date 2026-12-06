package com.processpuzzle.rule.usecase.service;

import com.processpuzzle.rule.domain.PlatformRules;
import com.processpuzzle.rule.usecase.ImportOutcome;
import com.processpuzzle.rule.usecase.ImportRules;
import com.processpuzzle.rule.usecase.RuleReleaser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;

/**
 * Loads the platform's own rules — {@code platform-rules/*.yaml}, the reserved {@code _global} organization — into every
 * stack on start, and releases them, so that what the repository says is what every stack evaluates.
 *
 * <p>Unlike {@link SampleRuleLoader}, this is not a development convenience and is not gated on a property: a tenant
 * stack has no other way to receive the platform's rules, and the reference data beside them is seeded the same way.
 * The import upserts, so a corrected rule reaches a stack on its next deploy. The release touches only the rules the
 * file wrote, so a platform staff member's unreleased draft of some other platform rule is left as a draft.
 *
 * <p>Never fails startup. A file that does not import is logged at ERROR and nothing from it is released.
 */
@Component
public class PlatformRuleLoader {

    static final String LOCATION = "classpath:platform-rules/*.yaml";
    private static final Logger LOG = LoggerFactory.getLogger(PlatformRuleLoader.class);

    private final ImportRules importRules;
    private final ResourcePatternResolver resourceResolver;
    private final RuleReleaser releaser;

    public PlatformRuleLoader(ImportRules importRules, ResourcePatternResolver resourceResolver, RuleReleaser releaser) {
        this.importRules = importRules;
        this.resourceResolver = resourceResolver;
        this.releaser = releaser;
    }

    /** After the rule channels are migrated ({@code RuleChannelBackfill} is ordered 5), so the widened keys exist. */
    @Order(10)
    @EventListener(ApplicationReadyEvent.class)
    public void loadPlatformRules() {
        Resource[] resources;
        try {
            resources = resourceResolver.getResources(LOCATION);
        } catch (IOException e) {
            LOG.error("Unable to scan for platform rule files at {}; the platform's rules are not loaded.", LOCATION, e);
            return;
        }
        if (resources.length == 0) {
            LOG.warn("No platform rule files found at {}; no platform rules apply.", LOCATION);
            return;
        }
        for (Resource resource : resources) {
            importFile(resource);
        }
    }

    private void importFile(Resource resource) {
        String name = resource.getFilename();
        try (InputStream input = resource.getInputStream()) {
            ImportOutcome outcome = importRules.execute(PlatformRules.ORG_KEY, input);
            if (!outcome.errors().isEmpty()) {
                outcome.errors().forEach(error -> LOG.error("Platform rule import error in {}: {}", name, error));
                return;
            }
            outcome.written().forEach(ruleId -> releaser.release(PlatformRules.ORG_KEY, ruleId));
            LOG.info("Loaded platform rules from {}: created={}, updated={}.", name, outcome.created(), outcome.updated());
        } catch (IOException | RuntimeException e) {
            LOG.error("Failed to load platform rules from {}; they are not released.", name, e);
        }
    }
}
