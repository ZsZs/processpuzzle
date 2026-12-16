package com.processpuzzle.app.usecase.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.processpuzzle.app.domain.AppGraph;
import com.processpuzzle.app.domain.AppRoute;
import com.processpuzzle.app.domain.ModuleMount;
import com.processpuzzle.app.domain.NavNode;
import com.processpuzzle.app.domain.Region;
import com.processpuzzle.app.domain.WorkingContext;
import com.processpuzzle.app.domain.RouteTarget;
import com.processpuzzle.app.usecase.service.ModuleMountMerger.ModuleInfo;
import com.processpuzzle.core.definition.ModuleMountPort.Launcher;
import com.processpuzzle.core.definition.ModuleMountPort.MountHint;
import com.processpuzzle.core.definition.ModuleMountPort.Nav;
import com.processpuzzle.core.definition.ModuleMountPort.NavItem;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class ModuleMountMergerTest {

    private static final Function<String, ModuleInfo> MODULES = key -> switch (key) {
        case "inv-stock" -> new ModuleInfo("Stock", "inventory", "overview");
        case "inv-orders" -> new ModuleInfo("Orders", null);
        default -> null;
    };

    private static MountHint stock() {
        return new MountHint("inv-stock", "stock", new Nav("inventory", "nav.title"),
                new Launcher("module:launcher.svg", "launcher.title", "launcher.subtitle", List.of("launcher.content"), "overview"));
    }

    private static AppGraph shell() {
        return new AppGraph(null, null, List.of(
                new Region("header", List.of(), List.of()),
                new Region("sidenav", List.of(new NavNode("nav-home", "Home", null, "home", "home", List.of(), List.of())), List.of())),
                List.of(new AppRoute("home", "Home", null, null, List.of(), RouteTarget.ofWidgets(List.of()))), List.of());
    }

    private static List<NavNode> sidenav(AppGraph graph) {
        return graph.regions().stream().filter(region -> "sidenav".equals(region.type())).findFirst().orElseThrow().navItems();
    }

    @Test
    void mountsTheModuleWithItsLauncherAndAnEntryInTheSidenav() {
        ModuleMountMerger.Result result = ModuleMountMerger.mount(shell(), List.of(stock()), MODULES);

        assertThat(result.done()).containsExactly("inv-stock");
        assertThat(result.skipped()).isEmpty();
        assertThat(result.graph().modules()).singleElement().satisfies(mount -> {
            assertThat(mount.moduleKey()).isEqualTo("inv-stock");
            assertThat(mount.basePath()).isEqualTo("stock");
            assertThat(mount.launcher()).isEqualTo(new ModuleMount.Launcher("module:launcher.svg", "launcher.title", "launcher.subtitle",
                    List.of("launcher.content"), "overview"));
        });
        assertThat(sidenav(result.graph())).extracting(NavNode::id, NavNode::label, NavNode::icon, NavNode::routePath)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("nav-home", "Home", "home", "home"),
                        org.assertj.core.groups.Tuple.tuple("nav-inv-stock", "Stock", "inventory", "stock/overview"));
    }

    @Test
    void mountsNestedNavigationWithScopedLabelsAndModuleRelativeRoutes() {
        NavItem route = new NavItem("races", "Races", "route.race", null, "race", List.of());
        NavItem group = new NavItem("plan-race", "Plan Race", "route.plan-race", null, "plan-race", List.of(route));
        MountHint hint = new MountHint("inv-stock", "stock", new Nav("inventory", "module.name", List.of(group)), null);

        NavNode mounted = sidenav(ModuleMountMerger.mount(shell(), List.of(hint), MODULES).graph()).get(1);

        assertThat(mounted.translocoId()).isEqualTo("inventory.module.name");
        assertThat(mounted.routePath()).isEqualTo("stock/overview");
        assertThat(mounted.children()).singleElement().satisfies(plan -> {
            assertThat(plan.id()).isEqualTo("nav-inv-stock-plan-race");
            assertThat(plan.translocoId()).isEqualTo("inventory.route.plan-race");
            assertThat(plan.routePath()).isEqualTo("stock/plan-race");
            assertThat(plan.children()).singleElement().satisfies(races -> {
                assertThat(races.id()).isEqualTo("nav-inv-stock-races");
                assertThat(races.translocoId()).isEqualTo("inventory.route.race");
                assertThat(races.routePath()).isEqualTo("stock/race");
            });
        });
    }

    @Test
    void refreshesNewNestedNavigationWithoutReplacingExistingCustomerEntries() {
        NavItem customizedPlan = new NavItem("plan-race", "My Plan", "custom.plan", null, "my-plan", List.of());
        NavItem customEntry = new NavItem("custom", "Custom", null, null, "custom", List.of());
        MountHint original = new MountHint("inv-stock", "stock", new Nav("inventory", "module.name", List.of(customizedPlan, customEntry)), null);
        AppGraph mounted = ModuleMountMerger.mount(shell(), List.of(original), MODULES).graph();
        NavItem plan = new NavItem("plan-race", "Plan Race", "route.plan-race", null, "plan-race",
                List.of(new NavItem("races", "Races", "route.race", null, "race", List.of())));
        NavItem conduct = new NavItem("conduct-race", "Conduct Race", "route.conduct-race", null, "conduct-race", List.of());
        MountHint upgraded = new MountHint("inv-stock", "stock", new Nav("inventory", "module.name", List.of(plan, conduct)), null);

        ModuleMountMerger.Result result = ModuleMountMerger.refreshNavigation(mounted, List.of(upgraded), MODULES);
        NavNode nav = sidenav(result.graph()).get(1);

        assertThat(result.done()).containsExactly("inv-stock");
        assertThat(nav.routePath()).isEqualTo("stock/overview");
        assertThat(nav.children()).extracting(NavNode::id).containsExactly("nav-inv-stock-plan-race", "nav-inv-stock-custom", "nav-inv-stock-conduct-race");
        assertThat(nav.children().getFirst()).satisfies(existing -> {
            assertThat(existing.label()).isEqualTo("My Plan");
            assertThat(existing.translocoId()).isEqualTo("inventory.custom.plan");
            assertThat(existing.routePath()).isEqualTo("stock/my-plan");
            assertThat(existing.children()).singleElement().satisfies(races -> {
                assertThat(races.id()).isEqualTo("nav-inv-stock-races");
                assertThat(races.routePath()).isEqualTo("stock/race");
            });
        });
        assertThat(ModuleMountMerger.refreshNavigation(result.graph(), List.of(upgraded), MODULES).done()).isEmpty();
    }

    @Test
    void refreshDoesNotRecreateAnUnmountedModuleOrRemovedSidenavEntry() {
        NavItem races = new NavItem("races", "Races", "route.race", null, "race", List.of());
        MountHint hint = new MountHint("inv-stock", "stock", new Nav("inventory", "module.name", List.of(races)), null);
        AppGraph mounted = ModuleMountMerger.mount(shell(), List.of(stock()), MODULES).graph();
        AppGraph withoutEntry = new AppGraph(mounted.theme(), mounted.layout(),
                mounted.regions().stream().map(region -> "sidenav".equals(region.type()) ? region.withNavItems(List.of()) : region).toList(),
                mounted.routes(), mounted.modules(), mounted.contexts());

        assertThat(ModuleMountMerger.refreshNavigation(shell(), List.of(hint), MODULES).done()).isEmpty();
        assertThat(ModuleMountMerger.refreshNavigation(withoutEntry, List.of(hint), MODULES).done()).isEmpty();
        assertThat(sidenav(withoutEntry)).isEmpty();
    }

    @Test
    void moduleInfoHandlesNullEmptyAndPresentRoutes() {
        AppRoute route = new AppRoute("race", "Races", null, null, List.of(), RouteTarget.ofWidgets(List.of()));

        assertThat(ModuleMountMerger.infoOf("Stock", "inventory", null)).isEqualTo(new ModuleInfo("Stock", "inventory", null));
        assertThat(ModuleMountMerger.infoOf("Stock", "inventory", List.of())).isEqualTo(new ModuleInfo("Stock", "inventory", null));
        assertThat(ModuleMountMerger.infoOf("Stock", "inventory", List.of(route))).isEqualTo(new ModuleInfo("Stock", "inventory", "race"));
    }

    @Test
    void blankOptionalLabelsAndRoutesAreNotMounted() {
        NavItem withoutLabel = new NavItem("without-label", "Without Label", null, null, null, List.of());
        NavItem blankLabelAndRoute = new NavItem("blank-label", "Blank Label", " ", null, "", List.of());
        MountHint hint = new MountHint("inv-stock", "stock", new Nav("inventory", "module.name", List.of(withoutLabel, blankLabelAndRoute)), null);

        NavNode mounted = sidenav(ModuleMountMerger.mount(shell(), List.of(hint),
                key -> new ModuleInfo("Stock", " ", "overview")).graph()).get(1);

        assertThat(mounted.translocoId()).isEqualTo("module.name");
        assertThat(mounted.children()).extracting(NavNode::translocoId).containsExactly(null, null);
        assertThat(mounted.children()).extracting(NavNode::routePath).containsExactly(null, null);
    }

    @Test
    void theEntryLeadsToTheModulesFirstRouteWhenTheHintNamesNone() {
        MountHint orders = new MountHint("inv-orders", "orders", new Nav("list", "nav.title"), null);
        MountHint stockWithoutLink = new MountHint("inv-stock", "stock", new Nav("inventory", "nav.title"),
                new Launcher(null, "launcher.title", null, null, null));

        AppGraph graph = ModuleMountMerger.mount(shell(), List.of(orders, stockWithoutLink), MODULES).graph();

        assertThat(sidenav(graph)).extracting(NavNode::routePath).containsExactly("home", "orders", "stock/overview");
    }

    @Test
    void nothingElseOfTheApplicationIsTouched() {
        AppGraph before = shell();

        AppGraph after = ModuleMountMerger.mount(before, List.of(stock()), MODULES).graph();

        assertThat(after.theme()).isEqualTo(before.theme());
        assertThat(after.routes()).isEqualTo(before.routes());
        assertThat(after.regions().getFirst()).isEqualTo(before.regions().getFirst());
        assertThat(sidenav(after).getFirst()).isEqualTo(sidenav(before).getFirst());
    }

    @Test
    void aHintThatCannotBeHonouredIsSkippedWithItsReasonAndTheRestIsMounted() {
        AppGraph withTaken = new AppGraph(null, null, shell().regions(), shell().routes(),
                List.of(new ModuleMount("inv-orders", "orders"), new ModuleMount("other", "taken")));
        List<MountHint> hints = List.of(
                new MountHint("inv-stock", "taken", null, null),     // path taken by another mount
                new MountHint("inv-orders", "orders-2", null, null), // mounted already
                new MountHint("missing", "missing", null, null),     // no such module
                new MountHint("inv-stock", "home", null, null),      // path taken by an app route
                stock());

        ModuleMountMerger.Result result = ModuleMountMerger.mount(withTaken, hints, MODULES);

        assertThat(result.done()).containsExactly("inv-stock");
        assertThat(result.skipped()).containsEntry("inv-orders", "the module is mounted already")
                .containsEntry("missing", "the module does not exist");
        assertThat(result.graph().modules()).extracting(ModuleMount::moduleKey).containsExactly("inv-orders", "other", "inv-stock");
    }

    @Test
    void aTakenPathIsReportedAndNothingIsMounted() {
        AppGraph withTaken = new AppGraph(null, null, shell().regions(), shell().routes(), List.of(new ModuleMount("other", "stock")));

        ModuleMountMerger.Result result = ModuleMountMerger.mount(withTaken, List.of(stock()), MODULES);

        assertThat(result.done()).isEmpty();
        assertThat(result.skipped()).containsEntry("inv-stock", "the path 'stock' is taken");
        assertThat(result.graph()).isEqualTo(withTaken);
    }

    @Test
    void anApplicationWithoutASidenavGetsTheMountButNoRegion() {
        AppGraph noSidenav = new AppGraph(null, null, List.of(new Region("header", List.of(), List.of())), List.of(), List.of());

        AppGraph after = ModuleMountMerger.mount(noSidenav, List.of(stock()), MODULES).graph();

        assertThat(after.modules()).hasSize(1);
        assertThat(after.regions()).extracting(Region::type).containsExactly("header");
    }

    @Test
    void aHintWithoutNavMakesNoSidenavEntry() {
        AppGraph after = ModuleMountMerger.mount(shell(), List.of(new MountHint("inv-stock", "stock", null, null)), MODULES).graph();

        assertThat(sidenav(after)).extracting(NavNode::id).containsExactly("nav-home");
    }

    @Test
    void anEntryTheCustomerAlreadyHasUnderTheSameIdIsNotDuplicated() {
        AppGraph first = ModuleMountMerger.mount(shell(), List.of(stock()), MODULES).graph();
        AppGraph withoutMount = new AppGraph(null, null, first.regions(), first.routes(), List.of());

        AppGraph again = ModuleMountMerger.mount(withoutMount, List.of(stock()), MODULES).graph();

        assertThat(sidenav(again)).extracting(NavNode::id).containsExactly("nav-home", "nav-inv-stock");
    }

    @Test
    void unmountingRemovesTheMountAndItsEntityAndNothingElse() {
        AppGraph mounted = ModuleMountMerger.mount(shell(), List.of(stock()), MODULES).graph();
        AppGraph withOthers = new AppGraph(null, null, mounted.regions(), mounted.routes(),
                List.of(mounted.modules().getFirst(), new ModuleMount("other", "other")));

        ModuleMountMerger.Result result = ModuleMountMerger.unmount(withOthers, List.of("inv-stock", "never-mounted"));

        assertThat(result.done()).containsExactly("inv-stock");
        assertThat(result.skipped()).isEqualTo(Map.of("never-mounted", "the module is not mounted"));
        assertThat(result.graph().modules()).extracting(ModuleMount::moduleKey).containsExactly("other");
        assertThat(sidenav(result.graph())).extracting(NavNode::id).containsExactly("nav-home");
    }

    @Test
    void unmountingReachesAnEntryTheCustomerMovedIntoAGroup() {
        AppGraph mounted = ModuleMountMerger.mount(shell(), List.of(stock()), MODULES).graph();
        NavNode entry = sidenav(mounted).get(1);
        Region grouped = new Region("sidenav", List.of(new NavNode("group", "Apps", null, null, null, List.of(), List.of(entry))), List.of());
        AppGraph moved = new AppGraph(null, null, List.of(grouped), mounted.routes(), mounted.modules());

        AppGraph after = ModuleMountMerger.unmount(moved, List.of("inv-stock")).graph();

        assertThat(sidenav(after)).singleElement().satisfies(group -> assertThat(group.children()).isEmpty());
    }

    private static MountHint stockWith(String image, String link, List<String> content) {
        return new MountHint("inv-stock", "stock", new Nav("inventory", "nav.title"),
                new Launcher(image, "launcher.title", "launcher.subtitle", content, link));
    }

    @Test
    void refreshBringsAnUntouchedLauncherCardAndLandingRouteUpToDate() {
        MountHint previous = stockWith("module:launcher.svg", "items", List.of("launcher.content"));
        MountHint upgraded = stockWith("module:card.svg", "overview", List.of("launcher.content", "launcher.more"));
        AppGraph mounted = ModuleMountMerger.mount(shell(), List.of(previous), MODULES).graph();

        ModuleMountMerger.Result result = ModuleMountMerger.refreshNavigation(mounted, List.of(upgraded), List.of(previous), MODULES);

        assertThat(result.done()).containsExactly("inv-stock");
        assertThat(result.graph().modules()).singleElement().satisfies(mount -> assertThat(mount.launcher())
                .isEqualTo(new ModuleMount.Launcher("module:card.svg", "launcher.title", "launcher.subtitle", List.of("launcher.content", "launcher.more"), "overview")));
        assertThat(sidenav(result.graph()).get(1).routePath()).isEqualTo("stock/overview");
        assertThat(ModuleMountMerger.refreshNavigation(result.graph(), List.of(upgraded), List.of(previous), MODULES).done()).isEmpty();
    }

    @Test
    void refreshLeavesACardAndLandingRouteTheCustomerChanged() {
        MountHint previous = stockWith("module:launcher.svg", "items", List.of("launcher.content"));
        MountHint upgraded = stockWith("module:card.svg", "overview", List.of("launcher.content"));
        AppGraph mounted = ModuleMountMerger.mount(shell(), List.of(previous), MODULES).graph();
        ModuleMount customCard = new ModuleMount("inv-stock", "stock",
                new ModuleMount.Launcher("module:mine.svg", "launcher.title", "launcher.subtitle", List.of("launcher.content"), "items"));
        AppGraph customized = new AppGraph(mounted.theme(), mounted.layout(),
                mounted.regions().stream().map(region -> "sidenav".equals(region.type())
                        ? region.withNavItems(region.navItems().stream().map(node -> "nav-inv-stock".equals(node.id())
                                ? new NavNode(node.id(), node.label(), node.translocoId(), node.icon(), "stock/mine", node.roles(), node.children()) : node).toList())
                        : region).toList(),
                mounted.routes(), List.of(customCard), mounted.contexts());

        ModuleMountMerger.Result result = ModuleMountMerger.refreshNavigation(customized, List.of(upgraded), List.of(previous), MODULES);

        assertThat(result.done()).isEmpty();
        assertThat(result.graph().modules()).containsExactly(customCard);
        assertThat(sidenav(result.graph()).get(1).routePath()).isEqualTo("stock/mine");
    }

    @Test
    void refreshChangesNoCardWhenThePreviousVersionIsUnknownOrNamedNoLink() {
        MountHint previous = stockWith("module:launcher.svg", "items", List.of("launcher.content"));
        MountHint upgraded = stockWith("module:card.svg", "overview", List.of("launcher.content"));
        AppGraph mounted = ModuleMountMerger.mount(shell(), List.of(previous), MODULES).graph();

        assertThat(ModuleMountMerger.refreshNavigation(mounted, List.of(upgraded), List.of(), MODULES).done()).isEmpty();

        MountHint noLink = stockWith("module:launcher.svg", null, List.of("launcher.content"));
        AppGraph first = ModuleMountMerger.mount(shell(), List.of(noLink), MODULES).graph();
        ModuleMountMerger.Result result = ModuleMountMerger.refreshNavigation(first, List.of(upgraded), List.of(noLink), MODULES);

        assertThat(result.graph().modules().getFirst().launcher().image()).isEqualTo("module:card.svg");
        assertThat(sidenav(result.graph()).get(1).routePath()).isEqualTo("stock/overview");
    }

    @Test
    void mountingAModuleAddsTheContextsItsRoutesRequireWhenTheApplicationLacksThem() {
        WorkingContext race = new WorkingContext("race", "Race", null, null, null, null, null, null);
        Function<String, ModuleInfo> modules = key -> new ModuleInfo("Stock", "inventory", "stock/overview", List.of(race));

        ModuleMountMerger.Result result = ModuleMountMerger.mount(shell(), List.of(stock()), modules);

        assertThat(result.graph().contexts()).extracting(WorkingContext::name).containsExactly("race");
    }

    @Test
    void mountingAModuleKeepsTheApplicationsOwnContextOfTheSameName() {
        WorkingContext own = new WorkingContext("race", "Regatta", null, null, null, null, null, null);
        WorkingContext fromModule = new WorkingContext("race", "Race", null, null, null, null, null, null);
        AppGraph withOwn = new AppGraph(null, null, shell().regions(), shell().routes(), shell().modules(), List.of(own));
        Function<String, ModuleInfo> modules = key -> new ModuleInfo("Stock", "inventory", "stock/overview", List.of(fromModule));

        ModuleMountMerger.Result result = ModuleMountMerger.mount(withOwn, List.of(stock()), modules);

        assertThat(result.graph().contexts()).singleElement().extracting(WorkingContext::entityName).isEqualTo("Regatta");
    }
}
