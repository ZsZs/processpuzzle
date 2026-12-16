package com.processpuzzle.app.usecase.service;

import com.processpuzzle.app.domain.AppGraph;
import com.processpuzzle.app.domain.AppRoute;
import com.processpuzzle.app.domain.ModuleMount;
import com.processpuzzle.app.domain.NavNode;
import com.processpuzzle.app.domain.Region;
import com.processpuzzle.app.domain.WorkingContext;
import com.processpuzzle.core.definition.ModuleMountPort.Launcher;
import com.processpuzzle.core.definition.ModuleMountPort.MountHint;
import com.processpuzzle.core.definition.ModuleMountPort.NavItem;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Adds a domain starter's module mounts and newer navigation entries to an application graph, and takes mounts out again
 * — the pure part of {@code ModuleMountPort}, with no repository in it (business-starters design §11.3).
 *
 * <p>An initial mount adds only what the hint asks for: a {@link ModuleMount} carrying the launcher card, and a sidenav
 * entry named for the module. On upgrade, missing nested navigation is added to an existing entry without replacing its
 * existing nodes. Theme, routes, other regions and every other mount are copied as they are, so a customer's design is
 * never rewritten. A hint that cannot be honoured is skipped with its reason, not refused: the starter's modules are
 * installed either way.
 */
public final class ModuleMountMerger {

    /** What the merger needs to know of a module: its name, translation scope, and first route path. */
    /** @param contexts the working contexts the module's routes may require; mounting adds the ones the application lacks */
    public record ModuleInfo(String name, String translocoScope, String landingPath, List<WorkingContext> contexts) {

        public ModuleInfo {
            contexts = contexts == null ? List.of() : List.copyOf(contexts);
        }

        public ModuleInfo(String name, String translocoScope, String landingPath) {
            this(name, translocoScope, landingPath, List.of());
        }

        public ModuleInfo(String name, String landingPath) {
            this(name, null, landingPath, List.of());
        }
    }

    public record Result(AppGraph graph, List<String> done, Map<String, String> skipped) {
    }

    private ModuleMountMerger() {
    }

    /** The id of the sidenav entry made for a mount; unmounting removes exactly that. */
    public static String navIdOf(String moduleKey) {
        return "nav-" + moduleKey;
    }

    /** The first route of a module as {@link ModuleInfo} wants it. */
    public static ModuleInfo infoOf(String name, List<AppRoute> routes) {
        return new ModuleInfo(name, routes == null || routes.isEmpty() ? null : routes.getFirst().path());
    }

    /** The same module information, including its scope for the mounted navigation's labels. */
    public static ModuleInfo infoOf(String name, String translocoScope, List<AppRoute> routes) {
        return infoOf(name, translocoScope, routes, List.of());
    }

    /** The module information with the working contexts its routes may require. */
    public static ModuleInfo infoOf(String name, String translocoScope, List<AppRoute> routes, List<WorkingContext> contexts) {
        return new ModuleInfo(name, translocoScope, routes == null || routes.isEmpty() ? null : routes.getFirst().path(), contexts);
    }

    /**
     * The application's contexts with the module's added by name: a context the application already declares keeps its
     * own declaration, so a starter never overwrites what the organization authored.
     */
    static List<WorkingContext> withMissingContexts(List<WorkingContext> current, List<WorkingContext> incoming) {
        List<WorkingContext> merged = new ArrayList<>(current);
        Set<String> names = new LinkedHashSet<>();
        merged.forEach(context -> names.add(context.name()));
        for (WorkingContext context : incoming) {
            if (names.add(context.name())) {
                merged.add(context);
            }
        }
        return merged;
    }

    /** @param modules the module of a key as the draft holds it, or null when there is none */
    public static Result mount(AppGraph graph, List<MountHint> hints, Function<String, ModuleInfo> modules) {
        List<ModuleMount> mounts = new ArrayList<>(graph.modules());
        Set<String> mountedKeys = new LinkedHashSet<>();
        Set<String> takenPaths = new LinkedHashSet<>();
        mounts.forEach(mount -> {
            mountedKeys.add(mount.moduleKey());
            takenPaths.add(mount.basePath());
        });
        graph.routes().forEach(route -> takenPaths.add(route.path()));

        List<NavNode> navNodes = new ArrayList<>();
        List<WorkingContext> addedContexts = new ArrayList<>();
        List<String> done = new ArrayList<>();
        Map<String, String> skipped = new LinkedHashMap<>();
        for (MountHint hint : hints) {
            ModuleInfo module = modules.apply(hint.moduleKey());
            if (module == null) {
                skipped.put(hint.moduleKey(), "the module does not exist");
            } else if (mountedKeys.contains(hint.moduleKey())) {
                skipped.put(hint.moduleKey(), "the module is mounted already");
            } else if (takenPaths.contains(hint.basePath())) {
                skipped.put(hint.moduleKey(), "the path '" + hint.basePath() + "' is taken");
            } else {
                mounts.add(new ModuleMount(hint.moduleKey(), hint.basePath(), launcherOf(hint.launcher())));
                mountedKeys.add(hint.moduleKey());
                takenPaths.add(hint.basePath());
                if (hint.nav() != null) {
                    navNodes.add(new NavNode(navIdOf(hint.moduleKey()), module.name(), translocoId(module.translocoScope(), hint.nav().labelKey()),
                            hint.nav().icon(), routePathOf(hint, module), List.of(), navChildren(hint.moduleKey(), module.translocoScope(), hint.basePath(), hint.nav().children())));
                }
                done.add(hint.moduleKey());
                addedContexts.addAll(module.contexts());
                skipped.remove(hint.moduleKey());
            }
        }
        List<Region> regions = withNavNodes(graph.regions(), navNodes);
        List<WorkingContext> contexts = withMissingContexts(graph.contexts(), addedContexts);
        return new Result(new AppGraph(graph.theme(), graph.layout(), regions, graph.routes(), mounts, contexts), done, skipped);
    }

    /** Adds missing entries from newer starter hints to mounts and sidenav entries that still exist. */
    public static Result refreshNavigation(AppGraph graph, List<MountHint> hints, Function<String, ModuleInfo> modules) {
        AppGraph refreshed = graph;
        List<String> done = new ArrayList<>();
        Map<String, String> skipped = new LinkedHashMap<>();
        for (MountHint hint : hints) {
            ModuleMount mount = refreshed.modules().stream().filter(each -> each.moduleKey().equals(hint.moduleKey())).findFirst().orElse(null);
            if (mount == null) {
                skipped.put(hint.moduleKey(), "the module is not mounted");
                continue;
            }
            ModuleInfo owner = modules.apply(hint.moduleKey());
            if (owner != null && !owner.contexts().isEmpty()) {
                refreshed = new AppGraph(refreshed.theme(), refreshed.layout(), refreshed.regions(), refreshed.routes(), refreshed.modules(),
                        withMissingContexts(refreshed.contexts(), owner.contexts()));
            }
            if (hint.nav() == null || hint.nav().children().isEmpty()) {
                continue;
            }
            ModuleInfo module = modules.apply(hint.moduleKey());
            if (module == null) {
                skipped.put(hint.moduleKey(), "the module does not exist");
                continue;
            }
            String navId = navIdOf(hint.moduleKey());
            NavNode navNode = findNavNodeInRegions(refreshed.regions(), navId);
            if (navNode == null) {
                skipped.put(hint.moduleKey(), "the module's sidenav entry is no longer present");
                continue;
            }
            List<NavNode> children = mergeMissingNavItems(navNode.children(),
                    navChildren(hint.moduleKey(), module.translocoScope(), mount.basePath(), hint.nav().children()));
            if (!children.equals(navNode.children())) {
                List<Region> regions = withNavChildrenInRegions(refreshed.regions(), navId, children);
                refreshed = new AppGraph(refreshed.theme(), refreshed.layout(), regions, refreshed.routes(), refreshed.modules(),
                        refreshed.contexts());
                done.add(hint.moduleKey());
            }
        }
        return new Result(refreshed, done, skipped);
    }

    /**
     * {@link #refreshNavigation(AppGraph, List, Function)}, after bringing the launcher card and the sidenav entry's landing
     * route of each mount up to date — but only where they are still exactly what the previous version's hint made. A card or
     * a route the customer changed is not touched, and a hint with no previous one (or none with a link) changes nothing.
     */
    public static Result refreshNavigation(AppGraph graph, List<MountHint> hints, List<MountHint> previousHints,
                                           Function<String, ModuleInfo> modules) {
        AppGraph current = graph;
        List<String> refreshed = new ArrayList<>();
        for (MountHint hint : hints) {
            MountHint previous = previousHints.stream().filter(each -> each.moduleKey().equals(hint.moduleKey())).findFirst().orElse(null);
            ModuleMount mount = current.modules().stream().filter(each -> each.moduleKey().equals(hint.moduleKey())).findFirst().orElse(null);
            ModuleInfo module = modules.apply(hint.moduleKey());
            if (previous == null || mount == null || module == null) {
                continue;
            }
            AppGraph next = withRefreshedLauncher(current, mount, hint, previous);
            next = withRefreshedLanding(next, mount, hint, previous, module);
            if (!next.equals(current)) {
                current = next;
                refreshed.add(hint.moduleKey());
            }
        }
        Result navigation = refreshNavigation(current, hints, modules);
        List<String> done = new ArrayList<>(refreshed);
        navigation.done().stream().filter(key -> !done.contains(key)).forEach(done::add);
        return new Result(navigation.graph(), done, navigation.skipped());
    }

    private static AppGraph withRefreshedLauncher(AppGraph graph, ModuleMount mount, MountHint hint, MountHint previous) {
        ModuleMount.Launcher wanted = launcherOf(hint.launcher());
        if (wanted == null || previous.launcher() == null || wanted.equals(mount.launcher())
                || !launcherOf(previous.launcher()).equals(mount.launcher())) {
            return graph;
        }
        List<ModuleMount> mounts = graph.modules().stream()
                .map(each -> each.moduleKey().equals(mount.moduleKey()) ? new ModuleMount(each.moduleKey(), each.basePath(), wanted) : each).toList();
        return new AppGraph(graph.theme(), graph.layout(), graph.regions(), graph.routes(), mounts, graph.contexts());
    }

    /** The old landing is only known when the previous hint named it, so an entry made from "the module's first route" stays. */
    private static AppGraph withRefreshedLanding(AppGraph graph, ModuleMount mount, MountHint hint, MountHint previous, ModuleInfo module) {
        if (previous.launcher() == null || previous.launcher().link() == null || hint.nav() == null) {
            return graph;
        }
        String navId = navIdOf(hint.moduleKey());
        NavNode node = findNavNodeInRegions(graph.regions(), navId);
        String wanted = routePathOf(hint, module);
        if (node == null || wanted.equals(node.routePath()) || !routePathOf(previous, module).equals(node.routePath())) {
            return graph;
        }
        return new AppGraph(graph.theme(), graph.layout(), withRoutePathInRegions(graph.regions(), navId, wanted), graph.routes(),
                graph.modules(), graph.contexts());
    }

    private static List<Region> withRoutePathInRegions(List<Region> regions, String id, String routePath) {
        return regions.stream().map(region -> "sidenav".equals(region.type())
                ? region.withNavItems(withRoutePathInItems(region.navItems(), id, routePath))
                : region).toList();
    }

    private static List<NavNode> withRoutePathInItems(List<NavNode> nodes, String id, String routePath) {
        return nodes.stream().map(node -> node.id().equals(id)
                ? new NavNode(node.id(), node.label(), node.translocoId(), node.icon(), routePath, node.roles(), node.children())
                : node.withChildren(withRoutePathInItems(node.children(), id, routePath))).toList();
    }

    /** Removes the mounts of {@code moduleKeys} and their sidenav entries; a key that is not mounted is skipped. */
    public static Result unmount(AppGraph graph, Collection<String> moduleKeys) {
        Set<String> mounted = new LinkedHashSet<>();
        graph.modules().forEach(mount -> mounted.add(mount.moduleKey()));
        List<String> done = new ArrayList<>();
        Map<String, String> skipped = new LinkedHashMap<>();
        for (String key : moduleKeys) {
            if (mounted.contains(key)) {
                done.add(key);
            } else {
                skipped.put(key, "the module is not mounted");
            }
        }
        Set<String> navIds = new LinkedHashSet<>();
        done.forEach(key -> navIds.add(navIdOf(key)));
        List<ModuleMount> mounts = graph.modules().stream().filter(mount -> !done.contains(mount.moduleKey())).toList();
        List<Region> regions = graph.regions().stream()
                .map(region -> region.withNavItems(without(region.navItems(), navIds)))
                .toList();
        return new Result(new AppGraph(graph.theme(), graph.layout(), regions, graph.routes(), mounts, graph.contexts()), done, skipped);
    }

    private static ModuleMount.Launcher launcherOf(Launcher launcher) {
        return launcher == null ? null
                : new ModuleMount.Launcher(launcher.image(), launcher.titleKey(), launcher.subtitleKey(), launcher.contentKeys(), launcher.link());
    }

    /** The app path the entry leads to: the mount, then the hint's landing route or else the module's first one. */
    private static String routePathOf(MountHint hint, ModuleInfo module) {
        String landing = hint.launcher() != null && hint.launcher().link() != null ? hint.launcher().link() : module.landingPath();
        return landing == null || landing.isBlank() ? hint.basePath() : hint.basePath() + "/" + landing;
    }

    private static List<NavNode> navChildren(String moduleKey, String translocoScope, String basePath, List<NavItem> items) {
        return items.stream().map(item -> new NavNode("nav-" + moduleKey + "-" + item.id(), item.label(),
                translocoId(translocoScope, item.labelKey()), item.icon(), mountedRoutePath(basePath, item.routePath()), List.of(),
                navChildren(moduleKey, translocoScope, basePath, item.children()))).toList();
    }

    private static List<NavNode> mergeMissingNavItems(List<NavNode> existing, List<NavNode> suggested) {
        List<NavNode> merged = new ArrayList<>(existing);
        for (NavNode suggestion : suggested) {
            int existingIndex = -1;
            for (int index = 0; index < merged.size(); index++) {
                if (merged.get(index).id().equals(suggestion.id())) {
                    existingIndex = index;
                    break;
                }
            }
            if (existingIndex < 0) {
                merged.add(suggestion);
            } else {
                NavNode current = merged.get(existingIndex);
                List<NavNode> children = mergeMissingNavItems(current.children(), suggestion.children());
                if (!children.equals(current.children())) {
                    merged.set(existingIndex, current.withChildren(children));
                }
            }
        }
        return List.copyOf(merged);
    }

    private static NavNode findNavNodeInRegions(List<Region> regions, String id) {
        return regions.stream().filter(region -> "sidenav".equals(region.type()))
                .map(region -> findNavNodeInItems(region.navItems(), id)).filter(node -> node != null).findFirst().orElse(null);
    }

    private static NavNode findNavNodeInItems(List<NavNode> nodes, String id) {
        for (NavNode node : nodes) {
            if (node.id().equals(id)) {
                return node;
            }
            NavNode nested = findNavNodeInItems(node.children(), id);
            if (nested != null) {
                return nested;
            }
        }
        return null;
    }

    private static List<Region> withNavChildrenInRegions(List<Region> regions, String id, List<NavNode> children) {
        return regions.stream().map(region -> "sidenav".equals(region.type())
                ? region.withNavItems(withNavChildrenInItems(region.navItems(), id, children))
                : region).toList();
    }

    private static List<NavNode> withNavChildrenInItems(List<NavNode> nodes, String id, List<NavNode> children) {
        List<NavNode> updated = new ArrayList<>(nodes.size());
        for (NavNode node : nodes) {
            updated.add(node.id().equals(id) ? node.withChildren(children)
                    : node.withChildren(withNavChildrenInItems(node.children(), id, children)));
        }
        List<NavNode> result = List.copyOf(updated);
        return result.equals(nodes) ? nodes : result;
    }

    private static String translocoId(String scope, String labelKey) {
        if (labelKey == null || labelKey.isBlank()) {
            return null;
        }
        if (scope == null || scope.isBlank()) {
            return labelKey;
        }
        return scope + "." + labelKey;
    }

    private static String mountedRoutePath(String basePath, String routePath) {
        return routePath == null || routePath.isBlank() ? null : basePath + "/" + routePath;
    }

    /** The sidenav gets the entries; an application without one — the customer removed it — gets none, and no region is made. */
    private static List<Region> withNavNodes(List<Region> regions, List<NavNode> navNodes) {
        if (navNodes.isEmpty()) {
            return regions;
        }
        return regions.stream().map(region -> {
            if (!"sidenav".equals(region.type())) {
                return region;
            }
            Set<String> present = new LinkedHashSet<>();
            collectIds(region.navItems(), present);
            List<NavNode> items = new ArrayList<>(region.navItems());
            navNodes.stream().filter(node -> !present.contains(node.id())).forEach(items::add);
            return region.withNavItems(items);
        }).toList();
    }

    private static void collectIds(List<NavNode> nodes, Set<String> ids) {
        for (NavNode node : nodes) {
            ids.add(node.id());
            collectIds(node.children(), ids);
        }
    }

    private static List<NavNode> without(List<NavNode> nodes, Set<String> ids) {
        return nodes.stream().filter(node -> !ids.contains(node.id()))
                .map(node -> node.withChildren(without(node.children(), ids)))
                .toList();
    }
}
