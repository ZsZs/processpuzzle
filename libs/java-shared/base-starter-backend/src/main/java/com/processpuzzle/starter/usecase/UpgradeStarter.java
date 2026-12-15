package com.processpuzzle.starter.usecase;

import com.processpuzzle.core.definition.DefinitionRemoval;
import com.processpuzzle.core.definition.MigrationStep;
import com.processpuzzle.core.definition.MigrationStepQueue;
import com.processpuzzle.core.definition.ModuleMountPort;
import com.processpuzzle.core.definition.ModuleMountPort.Launcher;
import com.processpuzzle.core.definition.ModuleMountPort.MountHint;
import com.processpuzzle.core.definition.ModuleMountPort.Nav;
import com.processpuzzle.core.definition.ModuleMountPort.NavItem;
import com.processpuzzle.core.definition.ParticipantResult;
import com.processpuzzle.core.definition.RecordLoad;
import com.processpuzzle.core.definition.RecordProvenancePort;
import com.processpuzzle.core.definition.PendingRecordQueue;
import com.processpuzzle.core.definition.RecordImportParticipant;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import com.processpuzzle.starter.bundle.BundleReader;
import com.processpuzzle.starter.bundle.BundleRejectedException;
import com.processpuzzle.starter.bundle.ContentGroups;
import com.processpuzzle.starter.bundle.MigrationFile;
import com.processpuzzle.starter.bundle.StarterBundle;
import com.processpuzzle.starter.bundle.StarterManifest;
import com.processpuzzle.starter.domain.DefinitionProvenance;
import com.processpuzzle.starter.domain.DefinitionProvenanceRepository;
import com.processpuzzle.starter.domain.InstalledStarter;
import com.processpuzzle.starter.domain.InstalledStarterRepository;
import com.processpuzzle.starter.domain.OfferedVersion;
import com.processpuzzle.starter.domain.OfferedVersionRepository;
import com.processpuzzle.starter.registry.StarterCatalog;
import com.processpuzzle.starter.registry.StarterRegistry;
import com.processpuzzle.starter.registry.StarterVersions;
import java.io.ByteArrayInputStream;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Upgrades an organization to a newer version of the starter it has installed, definition by definition — see
 * {@link UpgradePlanner} for what happens to each. The result is <em>drafts</em>: the definitions are written the way
 * the designer would write them, and the organization's administrator reviews and releases. Unlike a replace-install,
 * an upgrade does not need an empty organization: it keeps what the organization customized, and its data stays.
 * A domain starter's new nested navigation entries are added to modules that remain mounted, without replacing existing
 * navigation or recreating a mount the customer removed. Application changes follow the mount release rule: only an
 * untouched default shell is released; every other application's changes remain in its draft.
 *
 * <p>A bundle may carry `migrations/<installed>-to-<target>.yaml`: the steps that change the organization's existing
 * objects to fit the new definitions. They are queued with the drafts, in the same transaction, and run when the
 * organization releases — the release checks the data as the steps leave it.
 *
 * <p>The target is the version asked for, or the next one offered. One version at a time: the target must be the next published version after the installed one, so that a
 * bundle's migrations only ever step from the version before it. A skipped version is a chain of upgrades.
 *
 * <p>Everything is written in one transaction, which a dry run rolls back.
 */
@Service
public class UpgradeStarter {

    private final OrganizationGuard guard;
    private final InstallStarter installer;
    private final StarterRegistry registry;
    private final BundleReader reader;
    private final UpgradePlanner planner;
    private final CommonRules commonRules;
    private final KeyPrefixRules keyPrefixRules;
    private final DefinitionProvenanceRepository provenanceRepository;
    private final InstalledStarterRepository installedRepository;
    private final OfferedVersionRepository offered;
    private final ObjectProvider<MigrationStepQueue> queue;
    private final ObjectProvider<RecordImportParticipant> records;
    private final ObjectProvider<PendingRecordQueue> pendingRecords;
    private final ObjectProvider<RecordProvenancePort> recordProvenance;
    private final ObjectProvider<ModuleMountPort> moduleMountPort;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    /** For a caller whose records load at once, such as a test or a deployment that cannot release. */
    public UpgradeStarter(OrganizationGuard guard, InstallStarter installer, StarterRegistry registry, BundleReader reader,
                          UpgradePlanner planner, CommonRules commonRules, KeyPrefixRules keyPrefixRules,
                          DefinitionProvenanceRepository provenanceRepository, InstalledStarterRepository installedRepository,
                          OfferedVersionRepository offered, ObjectProvider<MigrationStepQueue> queue,
                          ObjectProvider<RecordImportParticipant> records,
                          PlatformTransactionManager transactionManager, ObjectProvider<Clock> clock) {
        this(guard, installer, registry, reader, planner, commonRules, keyPrefixRules, provenanceRepository, installedRepository,
            offered, queue, records, null, transactionManager, clock, null);
    }

    /** For a caller whose host has pending records but tracks no starter's records: they load with nothing recorded. */
    public UpgradeStarter(OrganizationGuard guard, InstallStarter installer, StarterRegistry registry, BundleReader reader,
                          UpgradePlanner planner, CommonRules commonRules, KeyPrefixRules keyPrefixRules,
                          DefinitionProvenanceRepository provenanceRepository, InstalledStarterRepository installedRepository,
                          OfferedVersionRepository offered, ObjectProvider<MigrationStepQueue> queue,
                          ObjectProvider<RecordImportParticipant> records, ObjectProvider<PendingRecordQueue> pendingRecords,
                          PlatformTransactionManager transactionManager, ObjectProvider<Clock> clock) {
        this(guard, installer, registry, reader, planner, commonRules, keyPrefixRules, provenanceRepository, installedRepository,
            offered, queue, records, pendingRecords, transactionManager, clock, null);
    }

    public UpgradeStarter(OrganizationGuard guard, InstallStarter installer, StarterRegistry registry, BundleReader reader,
                          UpgradePlanner planner, CommonRules commonRules, KeyPrefixRules keyPrefixRules,
                          DefinitionProvenanceRepository provenanceRepository, InstalledStarterRepository installedRepository,
                          OfferedVersionRepository offered, ObjectProvider<MigrationStepQueue> queue,
                          ObjectProvider<RecordImportParticipant> records, ObjectProvider<PendingRecordQueue> pendingRecords,
                          PlatformTransactionManager transactionManager, ObjectProvider<Clock> clock,
                          ObjectProvider<RecordProvenancePort> recordProvenance) {
        this(guard, installer, registry, reader, planner, commonRules, keyPrefixRules, provenanceRepository, installedRepository,
                offered, queue, records, pendingRecords, transactionManager, clock, recordProvenance, null);
    }

    @Autowired
    public UpgradeStarter(OrganizationGuard guard, InstallStarter installer, StarterRegistry registry, BundleReader reader,
                          UpgradePlanner planner, CommonRules commonRules, KeyPrefixRules keyPrefixRules,
                          DefinitionProvenanceRepository provenanceRepository, InstalledStarterRepository installedRepository,
                          OfferedVersionRepository offered, ObjectProvider<MigrationStepQueue> queue,
                          ObjectProvider<RecordImportParticipant> records, ObjectProvider<PendingRecordQueue> pendingRecords,
                          PlatformTransactionManager transactionManager, ObjectProvider<Clock> clock,
                          ObjectProvider<RecordProvenancePort> recordProvenance, ObjectProvider<ModuleMountPort> moduleMountPort) {
        this.recordProvenance = recordProvenance;
        this.moduleMountPort = moduleMountPort;
        this.pendingRecords = pendingRecords;
        this.guard = guard;
        this.installer = installer;
        this.registry = registry;
        this.reader = reader;
        this.planner = planner;
        this.commonRules = commonRules;
        this.keyPrefixRules = keyPrefixRules;
        this.provenanceRepository = provenanceRepository;
        this.installedRepository = installedRepository;
        this.offered = offered;
        this.queue = queue;
        this.records = records;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = clock.getIfAvailable(Clock::systemUTC);
    }

    /** An organization's administrator upgrading their own organization. */
    public UpgradeReport execute(String orgKey, String starterId, String version, boolean dryRun, String by) {
        guard.requireDesign(orgKey);
        return upgrade(orgKey, starterId, version, dryRun, by, false);
    }

    /**
     * An upgrade with no principal's design rights to check, for server-side code that has authorized its caller
     * itself: the rollout of a common's new version.
     */
    public UpgradeReport provision(String orgKey, String starterId, String version, String by) {
        return provision(orgKey, starterId, version, by, false);
    }

    /**
     * @param force for a common: replace the definitions that were changed in the common's organization and are not in
     *              the bundle, instead of refusing the upgrade and naming them (design §13.4)
     */
    public UpgradeReport provision(String orgKey, String starterId, String version, String by, boolean force) {
        return upgrade(orgKey, starterId, version, false, by, force);
    }

    private UpgradeReport upgrade(String orgKey, String starterId, String requested, boolean dryRun, String by, boolean force) {
        InstalledStarter installed = installedRepository.findByOrgKeyAndStarterId(orgKey, starterId).orElse(null);
        if (installed == null) {
            return refused(dryRun, starterId, null, requested, "Starter '" + starterId + "' is not installed in '" + orgKey + "'.");
        }
        String version = requested != null ? requested : nextOffered(starterId, installed.getVersion());
        if (version == null) {
            return refused(dryRun, starterId, installed.getVersion(), null,
                "No newer version of '" + starterId + "' is offered than " + installed.getVersion() + ".");
        }
        String refusal = versionRefusal(starterId, installed.getVersion(), version);
        if (refusal != null) {
            return refused(dryRun, starterId, installed.getVersion(), version, refusal);
        }
        StarterBundle bundle;
        try {
            bundle = reader.read(new ByteArrayInputStream(installer.download(starterId, version, dryRun)));
        } catch (BundleRejectedException e) {
            return UpgradeReport.rejected(dryRun, starterId, installed.getVersion(), version,
                List.of(new ImportReport.Error(e.getFile(), e.getMessage())));
        }
        List<ImportReport.Error> problems = problems(orgKey, starterId, version, bundle.manifest(), installed);
        problems.addAll(keyPrefixRules.check(bundle));
        if (!problems.isEmpty()) {
            return UpgradeReport.rejected(dryRun, starterId, installed.getVersion(), version, problems);
        }
        UpgradePlanner.Plan plan = planner.plan(orgKey, bundle, force);
        List<UpgradeReport.Item> unexported = plan.kinds().stream().flatMap(kind -> kind.items().stream())
            .filter(item -> item.action() == UpgradeReport.Action.UNEXPORTED_EDIT).toList();
        if (!unexported.isEmpty()) {
            return new UpgradeReport(dryRun, UpgradeReport.Status.REJECTED, starterId, installed.getVersion(), version,
                plan.kinds().stream().flatMap(kind -> kind.items().stream()).toList(), plan.skippedKinds(),
                List.of(new ImportReport.Error(BundleReader.MANIFEST, unexported.size() + " definition(s) were changed in '" + orgKey
                    + "' and the change is not in version " + version + ": "
                    + unexported.stream().map(item -> item.kind() + " " + item.key()).collect(java.util.stream.Collectors.joining(", "))
                    + ". Export the edits into the bundle, or force the rollout to replace them.")));
        }
        return transactionTemplate.execute(status -> apply(orgKey, bundle, plan, installed.getVersion(), dryRun, by, status));
    }

    /**
     * With no version asked for, the next published version after the installed one — as far as the offered version,
     * which an organization never goes past; null when none is offered or the organization is up to date.
     */
    private String nextOffered(String starterId, String installedVersion) {
        String offeredVersion = offered.findById(starterId).map(OfferedVersion::getVersion).orElse(null);
        if (offeredVersion == null || StarterVersions.compare(offeredVersion, installedVersion) <= 0) {
            return null;
        }
        return registry.catalog().starter(starterId).map(StarterCatalog.Starter::versions).orElse(List.of()).stream()
            .filter(each -> each.version() != null && !StarterCatalog.Version.YANKED.equals(each.effectiveStatus()))
            .map(StarterCatalog.Version::version)
            .filter(each -> StarterVersions.compare(each, installedVersion) > 0 && StarterVersions.compare(each, offeredVersion) <= 0)
            .min(StarterVersions.ASCENDING).orElse(null);
    }

    /** The target must be newer than what is installed, and the next published version after it. */
    private String versionRefusal(String starterId, String installedVersion, String target) {
        if (StarterVersions.compare(target, installedVersion) <= 0) {
            return "Version " + installedVersion + " is installed; an upgrade goes to a newer one, not " + target + ".";
        }
        List<String> between = registry.catalog().starter(starterId).map(StarterCatalog.Starter::versions).orElse(List.of()).stream()
            .filter(each -> each.version() != null && !StarterCatalog.Version.YANKED.equals(each.effectiveStatus()))
            .map(StarterCatalog.Version::version)
            .filter(each -> StarterVersions.compare(each, installedVersion) > 0 && StarterVersions.compare(each, target) < 0)
            .sorted(StarterVersions.ASCENDING)
            .toList();
        return between.isEmpty() ? null : "Upgrade to " + between.getFirst() + " first; versions are applied one at a time.";
    }

    private List<ImportReport.Error> problems(String orgKey, String starterId, String version, StarterManifest manifest,
                                              InstalledStarter installed) {
        List<ImportReport.Error> problems = new ArrayList<>();
        boolean domainKind = manifest.isDomainStarter() && !manifest.isCommon();
        if (domainKind != installed.isDomainStarter()) {
            // Upgrade works within one set of keys. The two kinds do not share one: an application of its own is not a set of
            // modules added to the customer's, whichever way the change goes.
            problems.add(new ImportReport.Error(BundleReader.MANIFEST, "'" + starterId + "' " + installed.getVersion() + " is installed here as "
                + (installed.isDomainStarter() ? "modules added to the organization's own application" : "an application of its own")
                + ", and version " + version + " is " + (domainKind ? "the modules form" : "an application of its own")
                + ": the two cannot be exchanged by an upgrade."));
        }
        if (!starterId.equals(manifest.id()) || !version.equals(manifest.version())) {
            problems.add(new ImportReport.Error(BundleReader.MANIFEST, "The bundle is starter '" + manifest.id() + "' "
                + manifest.version() + ", not '" + starterId + "' " + version + "."));
        }
        problems.addAll(commonRules.check(orgKey, manifest));
        return problems;
    }

    private UpgradeReport apply(String orgKey, StarterBundle bundle, UpgradePlanner.Plan plan, String from, boolean dryRun,
                                String by, TransactionStatus status) {
        StarterManifest manifest = bundle.manifest();
        List<UpgradeReport.Item> items = new ArrayList<>();
        for (UpgradePlanner.KindPlan kind : plan.kinds()) {
            items.addAll(kind.items());
            List<ImportReport.Error> errors = write(orgKey, bundle, kind);
            if (!errors.isEmpty()) {
                status.setRollbackOnly();
                return UpgradeReport.rejected(dryRun, manifest.id(), from, manifest.version(), errors);
            }
        }
        List<ImportReport.Error> recordErrors = wroteDefinitions(plan) && queueRecords(orgKey, bundle, items)
            ? List.of()
            : loadRecords(orgKey, bundle, items, by);
        if (!recordErrors.isEmpty()) {
            status.setRollbackOnly();
            return UpgradeReport.rejected(dryRun, manifest.id(), from, manifest.version(), recordErrors);
        }
        Map<String, Set<String>> removed = remove(orgKey, plan, items);
        List<MigrationStep> steps = migrationSteps(bundle, from);
        String queueProblem = queue(orgKey, steps);
        if (queueProblem != null) {
            status.setRollbackOnly();
            return UpgradeReport.rejected(dryRun, manifest.id(), from, manifest.version(),
                List.of(new ImportReport.Error(MigrationFile.pathOf(from, manifest.version()), queueProblem)));
        }
        List<String> warnings = refreshNavigation(orgKey, manifest, from);
        if (dryRun) {
            status.setRollbackOnly();
        } else {
            recordProvenance(orgKey, manifest, plan, removed, by);
        }
        return new UpgradeReport(dryRun, dryRun ? UpgradeReport.Status.WOULD_APPLY : UpgradeReport.Status.APPLIED,
            manifest.id(), from, manifest.version(), items, plan.skippedKinds(), List.of(),
            steps.stream().map(step -> new UpgradeReport.MigrationStepInfo(step.kind(), step.key(), step.operation(), step.subject())).toList(), warnings);
    }

    private List<String> refreshNavigation(String orgKey, StarterManifest manifest, String from) {
        if (!manifest.isDomainStarter() || manifest.isCommon() || manifest.mounts().isEmpty() || moduleMountPort == null) {
            return List.of();
        }
        ModuleMountPort port = moduleMountPort.getIfAvailable();
        if (port == null) {
            return List.of();
        }
        ModuleMountPort.MountOutcome outcome = port.refreshNavigation(orgKey,
            manifest.mounts().stream().map(UpgradeStarter::mountHintOf).toList(), previousHints(manifest.id(), from));
        return !outcome.done().isEmpty() && !outcome.released()
                ? List.of("Navigation changes are in the application's draft; release the application to make them visible.")
                : List.of();
    }

    /**
     * The mount hints of the version being upgraded from, which tell the port what an untouched launcher card and landing
     * route look like. Published versions are immutable, so the bundle is read again; when it cannot be, nothing is known
     * and the port leaves existing cards alone.
     */
    private List<MountHint> previousHints(String starterId, String from) {
        try {
            StarterBundle previous = reader.read(new ByteArrayInputStream(installer.download(starterId, from, true)));
            return previous.manifest().mounts().stream().map(UpgradeStarter::mountHintOf).toList();
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    private static MountHint mountHintOf(StarterManifest.Mount mount) {
        StarterManifest.Nav nav = mount.nav();
        Nav navHint = nav == null ? null : new Nav(nav.icon(), nav.labelKey(), nav.children().stream().map(UpgradeStarter::navItemOf).toList());
        StarterManifest.Launcher launcher = mount.launcher();
        Launcher launcherHint = launcher == null ? null
                : new Launcher(launcher.image(), launcher.titleKey(), launcher.subtitleKey(), launcher.contentKeys(), launcher.link());
        return new MountHint(mount.moduleKey(), mount.basePath(), navHint, launcherHint);
    }

    private static NavItem navItemOf(StarterManifest.NavItem item) {
        return new NavItem(item.id(), item.label(), item.labelKey(), item.icon(), item.routePath(),
                item.children().stream().map(UpgradeStarter::navItemOf).toList());
    }

    /** The steps the bundle brings for exactly this step of versions, from the installed one to the target. */
    private static List<MigrationStep> migrationSteps(StarterBundle bundle, String from) {
        String path = MigrationFile.pathOf(from, bundle.manifest().version());
        return bundle.manifest().migrations().contains(path) ? MigrationFile.read(path, bundle.file(path)).steps() : List.of();
    }

    /** Queues the steps for the organization's next release; what stops that, or null. */
    private String queue(String orgKey, List<MigrationStep> steps) {
        if (steps.isEmpty()) {
            return null;
        }
        MigrationStepQueue migrationQueue = queue.getIfAvailable();
        if (migrationQueue == null) {
            return "The bundle migrates existing objects, which this application cannot do.";
        }
        try {
            migrationQueue.enqueue(orgKey, steps);
            return null;
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }

    private List<ImportReport.Error> write(String orgKey, StarterBundle bundle, UpgradePlanner.KindPlan kind) {
        List<ImportReport.Error> errors = new ArrayList<>();
        kind.writeByFile().forEach((file, keys) -> {
            if (keys.isEmpty() || !errors.isEmpty()) {
                return;
            }
            ParticipantResult result = kind.participant().applyOnly(orgKey, file, bundle.file(file), keys);
            result.errors().forEach(message -> errors.add(new ImportReport.Error(file, message)));
        });
        return errors;
    }

    private static boolean wroteDefinitions(UpgradePlanner.Plan plan) {
        return plan.kinds().stream().anyMatch(kind -> !kind.written().isEmpty());
    }

    /**
     * Queues the bundle's records files for the organization's next release, which loads them once the drafts this
     * upgrade wrote are released — a record is validated against its released type. False when the deployment cannot
     * release, and the records are loaded at once as before.
     */
    private boolean queueRecords(String orgKey, StarterBundle bundle, List<UpgradeReport.Item> items) {
        PendingRecordQueue queue = pendingRecords == null ? null : pendingRecords.getIfAvailable();
        if (queue == null) {
            return false;
        }
        for (String file : bundle.manifest().contents().getOrDefault(ContentGroups.RECORDS, List.of())) {
            queue.enqueueFor(orgKey, bundle.manifest().id(), bundle.manifest().version(), file, bundle.file(file));
            items.add(new UpgradeReport.Item(ImportReport.RECORD, file, UpgradeReport.Action.ADD, "loaded when the organization releases"));
        }
        return true;
    }

    /**
     * Loads the bundle's seed records additively, as an install does: a record a stored one matches is left as it is, so
     * an upgrade that brings records the organization already has adds nothing for them. Empty when every file loaded.
     */
    private List<ImportReport.Error> loadRecords(String orgKey, StarterBundle bundle, List<UpgradeReport.Item> items, String by) {
        List<String> files = bundle.manifest().contents().getOrDefault(ContentGroups.RECORDS, List.of());
        if (files.isEmpty()) {
            return List.of();
        }
        RecordImportParticipant loader = records.getIfAvailable();
        if (loader == null) {
            return List.of(new ImportReport.Error(BundleReader.MANIFEST, "This platform cannot import 'records' yet."));
        }
        for (String file : files) {
            // The starter's own records are refreshed where the organization left them as the starter wrote them.
            RecordProvenancePort provenance = recordProvenance == null ? null : recordProvenance.getIfAvailable();
            String starterId = bundle.manifest().id();
            Map<String, String> baseline = provenance == null ? Map.of() : provenance.baselineOf(orgKey, starterId);
            RecordLoad loaded = loader.loadFor(orgKey, file, bundle.file(file), baseline);
            ParticipantResult result = loaded.result();
            if (provenance != null && !result.isRejected()) {
                provenance.record(orgKey, starterId, bundle.manifest().version(), loaded.owned(), by);
            }
            if (result.isRejected()) {
                return result.errors().stream().map(message -> new ImportReport.Error(file, message)).toList();
            }
            result.items().forEach(item ->
                    items.add(new UpgradeReport.Item(ImportReport.RECORD, item.key(), UpgradeReport.Action.ADD, null)));
        }
        return List.of();
    }

    /** Dependents first, as an install removes; what a definition still depends on stays, and is reported. */
    private Map<String, Set<String>> remove(String orgKey, UpgradePlanner.Plan plan, List<UpgradeReport.Item> items) {
        Map<String, Set<String>> removed = new java.util.LinkedHashMap<>();
        for (UpgradePlanner.KindPlan kind : plan.kinds().reversed()) {
            if (kind.remove().isEmpty()) {
                continue;
            }
            DefinitionRemoval removal = kind.participant().removeDrafts(orgKey, kind.remove());
            String name = kind.participant().kind();
            removal.removed().forEach(key -> items.add(new UpgradeReport.Item(name, key, UpgradeReport.Action.REMOVE, null)));
            removal.refused().forEach((key, reason) ->
                items.add(new UpgradeReport.Item(name, key, UpgradeReport.Action.KEEP_IN_USE, "no longer in the starter, but " + reason)));
            removed.put(name, Set.copyOf(removal.removed()));
        }
        return removed;
    }

    /**
     * What was written or adopted now has this version as its origin, with the hash of what the database holds; what was
     * kept keeps its old row, so it stays "customized" next time; what is gone loses its row.
     */
    private void recordProvenance(String orgKey, StarterManifest manifest, UpgradePlanner.Plan plan,
                                  Map<String, Set<String>> removed, String by) {
        Instant now = clock.instant();
        for (UpgradePlanner.KindPlan kind : plan.kinds()) {
            String name = kind.participant().kind();
            Set<String> tracked = new java.util.LinkedHashSet<>(kind.written());
            tracked.addAll(kind.adopted());
            Map<String, String> fingerprints = tracked.isEmpty() ? Map.of() : kind.participant().fingerprints(orgKey, tracked);
            for (String key : tracked) {
                String fingerprint = fingerprints.get(key);
                if (fingerprint == null) {
                    throw new IllegalStateException("The " + name + " participant wrote or adopted '" + key + "' but reports no fingerprint for it.");
                }
                DefinitionProvenance row = provenanceRepository.findByOrgKeyAndKindAndKey(orgKey, name, key)
                    .orElseGet(() -> new DefinitionProvenance(orgKey, name, key));
                row.recordImport(manifest.id(), manifest.version(), ImportBundle.hash(fingerprint), now, by);
                provenanceRepository.save(row);
            }
            Set<String> gone = new java.util.LinkedHashSet<>(kind.stale());
            gone.addAll(removed.getOrDefault(name, Set.of()));
            gone.forEach(key -> provenanceRepository.findByOrgKeyAndKindAndKey(orgKey, name, key).ifPresent(provenanceRepository::delete));
        }
        installedRepository.findByOrgKeyAndStarterId(orgKey, manifest.id()).ifPresent(installed -> {
            installed.recordInstall(manifest.version(), now, by);
            installedRepository.save(installed);
        });
    }

    private static UpgradeReport refused(boolean dryRun, String starterId, String from, String to, String message) {
        return UpgradeReport.rejected(dryRun, starterId, from, to, List.of(new ImportReport.Error(null, message)));
    }
}
