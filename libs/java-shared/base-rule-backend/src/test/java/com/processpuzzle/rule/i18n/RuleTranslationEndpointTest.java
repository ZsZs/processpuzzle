package com.processpuzzle.rule.i18n;

import com.processpuzzle.core.i18n.AbstractTranslationBundle;
import com.processpuzzle.core.i18n.TranslationBundleKey;
import com.processpuzzle.core.tenancy.OrganizationAccessDeniedException;
import com.processpuzzle.rule.adapter.inbound.PlatformRuleAccess;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RuleTranslationEndpointTest {

    private static final String ORG = "processpuzzle-testbed";

    private RuleTranslationRepository repository;
    private PlatformRuleAccess platformAccess;
    private RuleTranslationEndpoint endpoint;

    @BeforeEach
    void setUp() {
        repository = mock(RuleTranslationRepository.class);
        platformAccess = mock(PlatformRuleAccess.class);
        endpoint = new RuleTranslationEndpoint(repository, platformAccess);
        when(repository.findById(any(TranslationBundleKey.class))).thenReturn(Optional.empty());
    }

    private void seeded(String scope, String locale, Map<String, Object> messages) {
        when(repository.findById(new TranslationBundleKey(ORG, scope, locale)))
                .thenReturn(Optional.of(new RuleTranslationBundle(ORG, scope, locale, messages)));
    }

    @Test
    void servesASeededScopedBundleAsItWasStored() {
        seeded("a_scope", "en", Map.of("module", Map.of("name", "Administration")));

        assertThat(endpoint.getRuleScopedTranslations(ORG, "a_scope", "en").getBody())
                .isEqualTo(Map.of("module", Map.of("name", "Administration")));
    }

    /** The root bundle is the one with no scope segment; it is stored under the ROOT_SCOPE sentinel. */
    @Test
    void servesTheRootBundleFromTheRootScopeSentinel() {
        seeded(AbstractTranslationBundle.ROOT_SCOPE, "en", Map.of("home", "Home"));

        assertThat(endpoint.getRuleTranslations(ORG, "en").getBody()).isEqualTo(Map.of("home", "Home"));
    }

    // 200-with-empty rather than 404: the loader falls back to an empty bundle either way, and a 404 per
    // unseeded scope would make a broken backend indistinguishable from an untranslated locale.
    @Test
    void answersAnUnseededScopeWithAnEmptyBundleRatherThanNotFound() {
        var response = endpoint.getRuleScopedTranslations(ORG, "never_seeded", "en");

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isEmpty();
    }

    @Test
    void keepsTheLocalesOfOneScopeApart() {
        seeded("a_scope", "en", Map.of("k", "English"));
        seeded("a_scope", "de", Map.of("k", "Deutsch"));

        assertThat(endpoint.getRuleScopedTranslations(ORG, "a_scope", "en").getBody()).containsEntry("k", "English");
        assertThat(endpoint.getRuleScopedTranslations(ORG, "a_scope", "de").getBody()).containsEntry("k", "Deutsch");
    }

    @Test
    void refusesThePlatformsBundlesToAnyoneTheAccessCheckRefuses() {
        doThrow(new OrganizationAccessDeniedException("platform")).when(platformAccess).require("_global");

        assertThatThrownBy(() -> endpoint.getRuleTranslations("_global", "en"))
                .isInstanceOf(OrganizationAccessDeniedException.class);
        assertThatThrownBy(() -> endpoint.getRuleScopedTranslations("_global", "a_scope", "en"))
                .isInstanceOf(OrganizationAccessDeniedException.class);
        verifyNoInteractions(repository);
    }
}
