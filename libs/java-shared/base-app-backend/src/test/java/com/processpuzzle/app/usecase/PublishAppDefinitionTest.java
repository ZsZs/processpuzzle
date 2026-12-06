package com.processpuzzle.app.usecase;

import com.processpuzzle.app.AppTestFixtures;
import com.processpuzzle.app.usecase.port.RuleEvaluator;
import com.processpuzzle.app.adapter.inbound.AppMapper;
import com.processpuzzle.app.domain.AppDefinition;
import com.processpuzzle.app.usecase.service.AppAssetReleases;
import com.processpuzzle.app.usecase.service.AppTranslationReleases;
import com.processpuzzle.app.usecase.service.ModuleAssetSweeper;
import java.util.Set;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import com.processpuzzle.app.domain.AppDefinitionRepository;
import com.processpuzzle.app.domain.AppGraph;
import com.processpuzzle.app.domain.AppRoute;
import com.processpuzzle.app.domain.NavNode;
import com.processpuzzle.app.domain.Region;
import com.processpuzzle.app.domain.RouteTarget;
import com.processpuzzle.app.model.AppDefinitionInput;
import com.processpuzzle.app.model.AppDefinitionStatus;
import com.processpuzzle.app.model.RouteDefinition;
import com.processpuzzle.app.model.RegionDefinition;
import com.processpuzzle.app.model.RegionType;
import com.processpuzzle.app.usecase.exception.AppDefinitionInvalidException;
import com.processpuzzle.app.usecase.exception.AppDefinitionNotFoundException;
import com.processpuzzle.app.usecase.port.EntityNameRegistry;
import com.processpuzzle.core.tenancy.OrganizationAccessPolicy;
import com.processpuzzle.core.tenancy.PermitAllOrganizationAccessPolicy;
import com.processpuzzle.app.usecase.service.AppDefinitionValidator;
import com.processpuzzle.app.usecase.service.AppRuleValidator;
import com.processpuzzle.app.usecase.Severity;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Guards the two decisions the draft/publish design rests on: publishing must not advance the
 * revision counter (or {@code status} stops meaning anything), and editing must not disturb the
 * published snapshot (or serving the previous revision to end users stops working).
 */
class PublishAppDefinitionTest {

    private AppDefinitionRepository repository;
    private PublishAppDefinition publishAppDefinition;
    private AppAssetReleases assetReleases;
    private AppTranslationReleases textReleases;
    private ModuleAssetSweeper sweeper;
    private UpdateAppDefinition updateAppDefinition;
    private AppMapper mapper;
    private ObjectProvider<RuleEvaluator> ruleEvaluatorProvider;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        repository = mock(AppDefinitionRepository.class);
        assetReleases = mock(AppAssetReleases.class);
        textReleases = mock(AppTranslationReleases.class);
        sweeper = mock(ModuleAssetSweeper.class);
        when(repository.save(any(AppDefinition.class))).thenAnswer(call -> call.getArgument(0));

        ObjectProvider<EntityNameRegistry> entityRegistryProvider = mock(ObjectProvider.class);
        when(entityRegistryProvider.getIfAvailable()).thenReturn(null);
        ObjectProvider<OrganizationAccessPolicy> policyProvider = mock(ObjectProvider.class);
        when(policyProvider.getObject()).thenReturn(new PermitAllOrganizationAccessPolicy());

        // No rule module wired by default; the rule-aware tests below opt in.
        ruleEvaluatorProvider = AppTestFixtures.noRuleEvaluator();

        AppDefinitionValidator validator = new AppDefinitionValidator(
                entityRegistryProvider, new AppRuleValidator(ruleEvaluatorProvider));
        OrganizationGuard guard = new OrganizationGuard(policyProvider);
        mapper = new AppMapper();

        publishAppDefinition = new PublishAppDefinition(repository, validator, assetReleases, textReleases, sweeper, guard, mapper);
        updateAppDefinition = new UpdateAppDefinition(repository, validator, guard, mapper);
    }

    @Test
    void publish_doesNotAdvanceTheRevisionCounter() {
        AppDefinition definition = stored(validGraph());
        when(repository.findByOrgKeyAndId("my-org", "claims-app")).thenReturn(Optional.of(definition));

        AppDefinition published = publishAppDefinition.execute("my-org", "claims-app");

        assertThat(published.getRevision()).isEqualTo(1L);
        assertThat(published.getPublishedRevision()).isEqualTo(1L);
        assertThat(published.isPublished()).isTrue();
        assertThat(mapper.toModelStatus(published)).isEqualTo(AppDefinitionStatus.PUBLISHED);
    }

    @SuppressWarnings("unchecked")
    @Test
    void publish_releasesTheAppsAssetsAndSweepsWhatTheReleasedRecordsStoppedNaming() {
        AppDefinition definition = stored(validGraph());
        when(repository.findByOrgKeyAndId("my-org", "claims-app")).thenReturn(Optional.of(definition));
        doAnswer(call -> ((Set<String>) call.getArgument(2)).add("old-image")).when(assetReleases)
                .release(eq("my-org"), eq("claims-app"), anySet());

        publishAppDefinition.execute("my-org", "claims-app");

        verify(sweeper).sweep("my-org", Set.of("old-image"));
    }

    @Test
    void publish_releasesTheAppsTranslationsToo() {
        AppDefinition definition = stored(validGraph());
        when(repository.findByOrgKeyAndId("my-org", "claims-app")).thenReturn(Optional.of(definition));

        publishAppDefinition.execute("my-org", "claims-app");

        verify(textReleases).release("my-org", "claims-app");
    }

    @Test
    void editAfterPublish_returnsToDraftButKeepsServingThePublishedGraph() {
        AppDefinition definition = stored(validGraph());
        when(repository.findByOrgKeyAndId("my-org", "claims-app")).thenReturn(Optional.of(definition));
        publishAppDefinition.execute("my-org", "claims-app");

        AppDefinition edited = updateAppDefinition.execute("my-org", "claims-app", emptyishInput());

        assertThat(edited.getRevision()).isEqualTo(2L);
        assertThat(edited.getPublishedRevision()).isEqualTo(1L);
        assertThat(edited.isPublished()).isFalse();
        assertThat(mapper.toModelStatus(edited)).isEqualTo(AppDefinitionStatus.DRAFT);

        assertThat(edited.graphFor(true).routes()).isEmpty();
        assertThat(edited.graphFor(false).routes()).hasSize(1);
    }

    @Test
    void republishAfterEdit_promotesTheNewGraph() {
        AppDefinition definition = stored(validGraph());
        when(repository.findByOrgKeyAndId("my-org", "claims-app")).thenReturn(Optional.of(definition));
        publishAppDefinition.execute("my-org", "claims-app");
        updateAppDefinition.execute("my-org", "claims-app", emptyishInput());

        AppDefinition republished = publishAppDefinition.execute("my-org", "claims-app");

        assertThat(republished.getRevision()).isEqualTo(2L);
        assertThat(republished.getPublishedRevision()).isEqualTo(2L);
        assertThat(republished.isPublished()).isTrue();
        assertThat(republished.graphFor(false).routes()).isEmpty();
    }

    @Test
    void publishingTwiceWithoutEditing_isIdempotent() {
        AppDefinition definition = stored(validGraph());
        when(repository.findByOrgKeyAndId("my-org", "claims-app")).thenReturn(Optional.of(definition));

        publishAppDefinition.execute("my-org", "claims-app");
        AppDefinition again = publishAppDefinition.execute("my-org", "claims-app");

        assertThat(again.getRevision()).isEqualTo(1L);
        assertThat(again.getPublishedRevision()).isEqualTo(1L);
    }

    @Test
    void publishingAnInvalidDefinition_isRejectedSoItCannotGoLive() {
        AppRoute duplicate = new AppRoute("claims-list", "Claims", null, null, List.of(),
                RouteTarget.ofWidgets(List.of()));
        AppGraph brokenGraph = new AppGraph(null, null,
                List.of(new Region("sidenav",
                        List.of(new NavNode("nav-1", "Broken", null, null, "claims-list", List.of(), List.of())),
                        List.of())),
                List.of(duplicate, duplicate), List.of());
        AppDefinition definition = stored(brokenGraph);
        when(repository.findByOrgKeyAndId("my-org", "claims-app")).thenReturn(Optional.of(definition));

        assertThatThrownBy(() -> publishAppDefinition.execute("my-org", "claims-app"))
                .isInstanceOf(AppDefinitionInvalidException.class);
        assertThat(definition.hasPublishedRevision()).isFalse();
    }

    /**
     * The reason severity is threaded through at all: several of the rules ProcessPuzzle ships are
     * WARNING or INFO, and a draft is expected to trip them. If any problem blocked the write, an app
     * could not be saved on its way to conforming — and a tenant that wants a convention enforced
     * strictly says so by giving its rule ERROR severity.
     */
    @Test
    void aDefinitionTrippingOnlyAWarningRule_isStillSavedAndPublished() {
        givenRuleViolations(new RuleEvaluator.Violation("app-declares-a-populated-sidenav", "This app declares no sidenav navigation.", null, Severity.WARNING));
        AppDefinition definition = stored(validGraph());
        when(repository.findByOrgKeyAndId("my-org", "claims-app")).thenReturn(Optional.of(definition));

        assertThat(updateAppDefinition.execute("my-org", "claims-app", emptyishInput())).isNotNull();
        assertThat(publishAppDefinition.execute("my-org", "claims-app").isPublished()).isTrue();
    }

    @Test
    void aDefinitionTrippingAnErrorRule_isSavedAsADraftButNotPublished() {
        givenRuleViolations(new RuleEvaluator.Violation("app-id-is-route-safe", "An app id is lowercase letters, digits and single hyphens.", null, Severity.ERROR));
        AppDefinition definition = stored(validGraph());
        when(repository.findByOrgKeyAndId("my-org", "claims-app")).thenReturn(Optional.of(definition));

        // A draft may be unfinished: the rule only warns while it is being saved...
        assertThat(updateAppDefinition.execute("my-org", "claims-app", emptyishInput())).isNotNull();
        // ...and blocks where it matters, when the definition goes live.
        assertThatThrownBy(() -> publishAppDefinition.execute("my-org", "claims-app"))
                .isInstanceOf(AppDefinitionInvalidException.class);
        assertThat(definition.hasPublishedRevision()).isFalse();
    }

    @Test
    void publishingAnUnknownDefinition_is404() {
        when(repository.findByOrgKeyAndId("my-org", "nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> publishAppDefinition.execute("my-org", "nope"))
                .isInstanceOf(AppDefinitionNotFoundException.class);
    }

    /** An update is a replace of an existing draft, not an upsert — there is no id to assign. */
    @Test
    void updatingAnUnknownDefinition_is404RatherThanCreatingIt() {
        when(repository.findByOrgKeyAndId("my-org", "nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> updateAppDefinition.execute("my-org", "nope", emptyishInput()))
                .isInstanceOf(AppDefinitionNotFoundException.class)
                .hasMessageContaining("my-org/nope");
    }

    /** Wires the rule module in for this test, with the given violations on every evaluation. */
    private void givenRuleViolations(RuleEvaluator.Violation... violations) {
        // Built before the stubbing call: AppTestFixtures.ruleEvaluator() itself mocks and stubs, and
        // Mockito rejects that nested inside a when(...) argument as an unfinished stubbing.
        RuleEvaluator evaluator = AppTestFixtures.ruleEvaluator(violations).getIfAvailable();
        when(ruleEvaluatorProvider.getIfAvailable()).thenReturn(evaluator);
    }

    private static AppDefinition stored(AppGraph graph) {
        return new AppDefinition("my-org", "claims-app", "Claims Management", null, null, graph);
    }

    private static AppGraph validGraph() {
        AppRoute route = new AppRoute("claims-list", "Claims", null, null, List.of(), RouteTarget.ofWidgets(List.of()));
        NavNode nav = new NavNode("nav-claims", "Claims", null, null, "claims-list", List.of(), List.of());
        return new AppGraph(null, null, List.of(new Region("sidenav", List.of(nav), List.of())), List.of(route), List.of());
    }

    /** A valid but route-less revision, so draft and published snapshots are distinguishable. */
    private static AppDefinitionInput emptyishInput() {
        AppDefinitionInput input = new AppDefinitionInput("claims-app", "Claims Management");
        input.setRegions(List.of(new RegionDefinition(RegionType.HEADER)));
        input.setRoutes(List.<RouteDefinition>of());
        input.setTheme(null);
        return input;
    }
}
