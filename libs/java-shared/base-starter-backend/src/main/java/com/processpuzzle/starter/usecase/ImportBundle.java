package com.processpuzzle.starter.usecase;

import com.processpuzzle.core.definition.DefinitionImportParticipant;
import com.processpuzzle.core.definition.DefinitionKinds;
import com.processpuzzle.core.definition.ImportedItem;
import com.processpuzzle.core.definition.InstanceDataProbe;
import com.processpuzzle.core.definition.ModuleMountPort;
import com.processpuzzle.core.definition.ParticipantResult;
import com.processpuzzle.core.definition.PendingRecordQueue;
import com.processpuzzle.core.definition.RecordLoad;
import com.processpuzzle.core.definition.RecordProvenancePort;
import com.processpuzzle.core.definition.ReleasePreview;
import com.processpuzzle.core.definition.ReleaseProblem;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import com.processpuzzle.starter.bundle.BundleReader;
import com.processpuzzle.starter.bundle.BundleRejectedException;
import com.processpuzzle.starter.bundle.ContentGroups;
import com.processpuzzle.starter.bundle.StarterBundle;
import com.processpuzzle.starter.bundle.StarterManifest;
import com.processpuzzle.starter.domain.DefinitionProvenance;
import com.processpuzzle.starter.domain.DefinitionProvenanceRepository;
import com.processpuzzle.starter.domain.InstalledStarter;
import com.processpuzzle.starter.domain.InstalledStarterRepository;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Installs one Business Starter bundle into one organization.
 *
 * <p>A <em>domain starter</em> ({@code manifestVersion: 3}, not a common) is added to the organization: its
 * definitions are written next to what the organization and its other starters hold and nothing is removed. A definition
 * that exists already is never replaced: the organization's version is kept and reported, and the install is refused
 * (409) only when a kept version breaks a reference of the starter, or when the starter is installed already — upgrade
 * it then. Nothing existing is touched, so no instance data can be orphaned and none is checked.
 *
 * <p>Any other bundle replaces: it is all or nothing, so every participant first removes its kind's definitions, in
 * reverse import order, and then the bundle is applied. That is only safe while nothing refers to a definition, so
 * an organization for which any {@link InstanceDataProbe} counts instance data is refused before anything is
 * touched — and so is one that holds a domain starter, which the replacement would remove.
 *
 * <p>Every definition kind is written by the feature that owns it, through its
 * {@link DefinitionImportParticipant}, in the participants' {@code order()} and inside one
 * transaction: a bundle is applied completely or not at all. A dry run is that same transaction rolled
 * back, not a separate validation pass, because a later kind validates against an earlier one — a
 * state machine names an attribute of an entity the same bundle creates — and only writing the entity
 * makes that check pass.
 */
@Service
public class ImportBundle {

    private final OrganizationGuard guard;
    private final BundleReader reader;
    private final ImportParticipants participants;
    private final DefinitionProvenanceRepository provenanceRepository;
    private final InstalledStarterRepository installedStarterRepository;
    private final CommonRules commonRules;
    private final KeyPrefixRules keyPrefixRules;
    private final ObjectProvider<ModuleMountPort> mountPort;
    private final ObjectProvider<ReleasePreview> preview;
    private final ObjectProvider<RecordProvenancePort> recordProvenance;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    /** For a caller that cannot preview a release, such as a test or a host without base-release. */
    public ImportBundle(OrganizationGuard guard,
                        BundleReader reader,
                        ImportParticipants participants,
                        DefinitionProvenanceRepository provenanceRepository,
                        InstalledStarterRepository installedStarterRepository,
                        CommonRules commonRules,
                        KeyPrefixRules keyPrefixRules,
                        ObjectProvider<ModuleMountPort> mountPort,
                        PlatformTransactionManager transactionManager,
                        ObjectProvider<Clock> clock) {
        this(guard, reader, participants, provenanceRepository, installedStarterRepository, commonRules, keyPrefixRules,
                mountPort, transactionManager, clock, null);
    }

    public ImportBundle(OrganizationGuard guard,
                        BundleReader reader,
                        ImportParticipants participants,
                        DefinitionProvenanceRepository provenanceRepository,
                        InstalledStarterRepository installedStarterRepository,
                        CommonRules commonRules,
                        KeyPrefixRules keyPrefixRules,
                        ObjectProvider<ModuleMountPort> mountPort,
                        PlatformTransactionManager transactionManager,
                        ObjectProvider<Clock> clock,
                        ObjectProvider<ReleasePreview> preview) {
        this(guard, reader, participants, provenanceRepository, installedStarterRepository, commonRules, keyPrefixRules,
                mountPort, transactionManager, clock, preview, null);
    }

    /**
     * @param recordProvenance what each starter wrote of the seed records; null for a host that does not track them, whose
     *                         records are loaded without a baseline and not recorded
     */
    @org.springframework.beans.factory.annotation.Autowired
    public ImportBundle(OrganizationGuard guard,
                        BundleReader reader,
                        ImportParticipants participants,
                        DefinitionProvenanceRepository provenanceRepository,
                        InstalledStarterRepository installedStarterRepository,
                        CommonRules commonRules,
                        KeyPrefixRules keyPrefixRules,
                        ObjectProvider<ModuleMountPort> mountPort,
                        PlatformTransactionManager transactionManager,
                        ObjectProvider<Clock> clock,
                        ObjectProvider<ReleasePreview> preview,
                        ObjectProvider<RecordProvenancePort> recordProvenance) {
        this.recordProvenance = recordProvenance;
        this.preview = preview;
        this.guard = guard;
        this.reader = reader;
        this.participants = participants;
        this.provenanceRepository = provenanceRepository;
        this.installedStarterRepository = installedStarterRepository;
        this.commonRules = commonRules;
        this.keyPrefixRules = keyPrefixRules;
        this.mountPort = mountPort;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = clock.getIfAvailable(Clock::systemUTC);
    }

    /**
     * @param importedBy who is importing, recorded in provenance; may be null
     * @throws ImportRejectedException if the bundle or any of its definitions is refused, or the
     *                                 organization holds instance data; nothing is written then
     */
    public ImportReport execute(String orgKey, InputStream input, boolean dryRun, String importedBy) {
        return execute(orgKey, input, dryRun, importedBy, null);
    }

    /**
     * As {@link #execute(String, InputStream, boolean, String)}, refusing a bundle whose manifest is
     * not the starter the caller asked for — a catalog entry that names the wrong bundle.
     *
     * @param expected the starter id and version the bundle must declare; null to accept any
     */
    public ImportReport execute(String orgKey, InputStream input, boolean dryRun, String importedBy, Expected expected) {
        return execute(orgKey, input, dryRun, importedBy, expected, false);
    }

    /**
     * As {@link #execute(String, InputStream, boolean, String, Expected)}, and with {@code checkExport} the export check of the
     * publish gate (design §12.10, 4): a dry run then reports what the export of the installed drafts would not reproduce. Only
     * a dry run checks; for a real import the flag is ignored.
     */
    public ImportReport execute(String orgKey, InputStream input, boolean dryRun, String importedBy, Expected expected, boolean checkExport) {
        guard.requireDesign(orgKey);
        return importAuthorized(orgKey, input, dryRun, importedBy, expected, checkExport);
    }

    /**
     * The import without the design-rights check, for {@link InstallStarter}, which has made the check
     * itself, or deliberately skips it for a provisioning call. Package-private so no other feature can
     * import bytes unchecked.
     */
    ImportReport importAuthorized(String orgKey, InputStream input, boolean dryRun, String importedBy, Expected expected) {
        return importAuthorized(orgKey, input, dryRun, importedBy, expected, false);
    }

    ImportReport importAuthorized(String orgKey, InputStream input, boolean dryRun, String importedBy, Expected expected,
                                  boolean checkExport) {
        StarterBundle bundle;
        try {
            bundle = reader.read(input);
        } catch (BundleRejectedException e) {
            throw new ImportRejectedException(
                    ImportReport.rejected(dryRun, null, null, List.of(new ImportReport.Error(e.getFile(), e.getMessage()))),
                    e.getReason() == BundleRejectedException.Reason.TOO_LARGE
                            ? ImportRejectedException.Reason.TOO_LARGE
                            : ImportRejectedException.Reason.INVALID);
        }
        StarterManifest manifest = bundle.manifest();

        List<ImportReport.Error> errors = new ArrayList<>();
        refuseExport(manifest, errors);
        checkExpected(manifest, expected, errors);
        errors.addAll(commonRules.check(orgKey, manifest));
        Map<DefinitionImportParticipant, List<String>> plan = plan(manifest, errors);
        errors.addAll(keyPrefixRules.check(bundle));
        if (!errors.isEmpty()) {
            throw rejected(dryRun, manifest, errors, ImportRejectedException.Reason.INVALID);
        }
        boolean additive = isAdditive(manifest);
        List<ImportReport.Error> conflicts = new ArrayList<>(additive ? conflicts(orgKey, bundle) : replacesDomainStarters(orgKey));
        Map<String, Map<String, String>> kept = additive ? collisions(orgKey, bundle, plan, conflicts) : Map.of();
        if (!conflicts.isEmpty()) {
            throw rejected(dryRun, manifest, conflicts, ImportRejectedException.Reason.CONFLICT);
        }
        List<ImportReport.Error> instanceData = additive ? List.of() : instanceData(orgKey);
        if (!instanceData.isEmpty()) {
            throw rejected(dryRun, manifest, instanceData, ImportRejectedException.Reason.HOLDS_INSTANCE_DATA);
        }

        ImportReport report = transactionTemplate.execute(status ->
                apply(orgKey, bundle, plan, kept, additive, dryRun, checkExport, importedBy, status));
        if (report.status() == ImportReport.Status.REJECTED) {
            throw new ImportRejectedException(report, ImportRejectedException.Reason.INVALID);
        }
        return report;
    }

    /**
     * Applies the bundle's files kind by kind, then its record files, appending what each wrote to {@code items}. Stops at
     * the first refusal and answers its errors: a participant that failed mid-write may have left the persistence context
     * in a state later participants should not build on. Empty when every file was written.
     */
    private Optional<List<ImportReport.Error>> write(String orgKey, StarterBundle bundle,
                                                     Map<DefinitionImportParticipant, List<String>> plan,
                                                     List<String> recordFiles, Map<String, Map<String, String>> kept,
                                                     Map<String, Set<String>> removed, List<ImportReport.Item> items, String importedBy) {
        for (Map.Entry<DefinitionImportParticipant, List<String>> step : plan.entrySet()) {
            Optional<List<ImportReport.Error>> refusal = writeDefinitions(orgKey, bundle, step.getKey(), step.getValue(), kept, removed, items);
            if (refusal.isPresent()) {
                return refusal;
            }
        }
        return writeRecords(orgKey, bundle, recordFiles, items, importedBy);
    }

    private Optional<List<ImportReport.Error>> writeDefinitions(String orgKey, StarterBundle bundle,
                                                               DefinitionImportParticipant participant, List<String> files,
                                                               Map<String, Map<String, String>> kept,
                                                               Map<String, Set<String>> removed, List<ImportReport.Item> items) {
        Set<String> removedOfKind = removed.computeIfAbsent(participant.kind(), kind -> new LinkedHashSet<>());
        Set<String> keptOfKind = kept.getOrDefault(participant.kind(), Map.of()).keySet();
        for (String file : files) {
            ParticipantResult result = keptOfKind.isEmpty()
                    ? participant.apply(orgKey, file, bundle.file(file))
                    : applyAround(orgKey, participant, file, bundle.file(file), keptOfKind, items);

            if (result.isRejected()) {
                return Optional.of(result.errors().stream().map(message -> new ImportReport.Error(file, message)).toList());
            }
            for (ImportedItem item : result.items()) {
                boolean existed = removedOfKind.remove(item.key()) || item.action() == ImportedItem.Action.UPDATE;
                items.add(new ImportReport.Item(participant.kind(), item.key(),
                        existed ? ImportReport.Action.UPDATE : ImportReport.Action.CREATE));
            }
        }
        return Optional.empty();
    }

    /**
     * Loads the record files after the definitions; the first refused file is the answer, as for a definition. When the
     * install wrote definitions — drafts, which a record cannot be validated against — and the deployment can release,
     * the files are queued for the release instead, which loads them once the drafts are released.
     */
    private Optional<List<ImportReport.Error>> writeRecords(String orgKey, StarterBundle bundle, List<String> recordFiles,
                                                            List<ImportReport.Item> items, String importedBy) {
        StarterManifest manifest = bundle.manifest();
        Optional<PendingRecordQueue> queue = participants.pendingRecords();
        if (!recordFiles.isEmpty() && wroteDefinitions(items) && queue.isPresent()) {
            recordFiles.forEach(file -> queue.get().enqueueFor(orgKey, manifest.id(), manifest.version(), file, bundle.file(file)));
            return Optional.empty();
        }
        RecordProvenancePort provenance = recordProvenance == null ? null : recordProvenance.getIfAvailable();
        for (String file : recordFiles) {
            // The first load of a starter: nothing recorded yet, so every record it finds is the organization's own.
            RecordLoad loaded = participants.records().orElseThrow().loadFor(orgKey, file, bundle.file(file), Map.of());
            ParticipantResult result = loaded.result();
            if (result.isRejected()) {
                return Optional.of(result.errors().stream().map(message -> new ImportReport.Error(file, message)).toList());
            }
            if (provenance != null) {
                provenance.record(orgKey, manifest.id(), manifest.version(), loaded.owned(), importedBy);
            }
            result.items().forEach(item ->
                    items.add(new ImportReport.Item(ImportReport.RECORD, item.key(), ImportReport.Action.CREATE)));
        }
        return Optional.empty();
    }

    /** A note for each record file {@link #writeRecords} queued for the release: it loaded none of them then. */
    private List<String> queuedRecords(StarterManifest manifest, List<ImportReport.Item> items) {
        if (participants.pendingRecords().isEmpty() || !wroteDefinitions(items)) {
            return List.of();
        }
        return recordFiles(manifest).stream()
                .map(file -> "The seed records of '" + file + "' are loaded when the organization releases.")
                .toList();
    }

    /** Whether the bundle is added to the organization rather than replacing its definitions. */
    static boolean isAdditive(StarterManifest manifest) {
        return manifest.isDomainStarter() && !manifest.isCommon();
    }

    private ImportReport apply(String orgKey, StarterBundle bundle, Map<DefinitionImportParticipant, List<String>> plan,
                               Map<String, Map<String, String>> kept, boolean additive, boolean dryRun, boolean checkExport,
                               String importedBy, TransactionStatus status) {
        StarterManifest manifest = bundle.manifest();
        Map<String, Set<String>> removed = additive ? new LinkedHashMap<>() : removeAll(orgKey);

        List<ImportReport.Item> items = new ArrayList<>();
        // A common's data space must exist before its definitions are written: a shared entity type is accepted only in a
        // common, so the first install of a common would refuse its own types. Rolled back with the rest on a refusal or dry run.
        commonRules.commonInstalled(manifest);
        Set<String> problemsBefore = kept.isEmpty() ? Set.of() : problemIds(orgKey);
        Optional<List<ImportReport.Error>> refusal = write(orgKey, bundle, plan, recordFiles(manifest), kept, removed, items, importedBy);
        if (refusal.isPresent()) {
            status.setRollbackOnly();
            return ImportReport.rejected(dryRun, manifest.id(), manifest.version(), refusal.get());
        }
        List<ImportReport.Error> broken = kept.isEmpty() ? List.of() : brokenByKept(orgKey, problemsBefore);
        if (!broken.isEmpty()) {
            // Thrown, not returned: the transaction rolls back with it, and the reason is a conflict, not an invalid file.
            throw rejected(dryRun, manifest, broken, ImportRejectedException.Reason.CONFLICT);
        }
        removed.forEach((kind, keys) -> keys.forEach(key -> items.add(new ImportReport.Item(kind, key, ImportReport.Action.DELETE))));
        List<String> warnings = new ArrayList<>(queuedRecords(manifest, items));
        kept.forEach((kind, keys) -> keys.forEach((key, owner) -> warnings.add("The " + kind + " '" + key
                + "' exists already; it belongs to " + owner + ", and its version is kept.")));
        if (additive) {
            warnings.addAll(mount(orgKey, manifest, items));
        }

        if (dryRun) {
            // Read while the drafts the install wrote are still in the transaction, then rolled back with them.
            List<ImportReport.Error> differences = checkExport ? ExportCheck.differences(orgKey, bundle, participants) : List.of();
            status.setRollbackOnly();
            return new ImportReport(true, ImportReport.Status.WOULD_APPLY, manifest.id(), manifest.version(), items, List.of(), warnings,
                    differences);
        }
        recordProvenance(orgKey, manifest, items, additive, importedBy);
        return new ImportReport(false, ImportReport.Status.APPLIED, manifest.id(), manifest.version(), items, List.of(), warnings);
    }

    /**
     * Mounts the modules the manifest's {@code mounts} name into the organization's application, through the port
     * {@code base-app} provides. Never a refusal: the modules are installed either way, so what could not be mounted, and
     * what is left for the application's owner to release, comes back as warnings.
     */
    private List<String> mount(String orgKey, StarterManifest manifest, List<ImportReport.Item> items) {
        if (manifest.mounts().isEmpty()) {
            return List.of();
        }
        ModuleMountPort port = mountPort.getIfAvailable();
        if (port == null) {
            return List.of("The starter's modules are installed but not mounted: this application cannot mount modules.");
        }
        List<ModuleMountPort.MountHint> hints = manifest.mounts().stream().map(ImportBundle::hintOf).toList();
        ModuleMountPort.MountOutcome outcome = port.mount(orgKey, hints);
        outcome.done().forEach(key -> items.add(new ImportReport.Item(ImportReport.MOUNT, key, ImportReport.Action.CREATE)));
        List<String> warnings = new ArrayList<>();
        outcome.skipped().forEach((key, reason) ->
                warnings.add("The module '" + key + "' is installed but not mounted: " + reason + "."));
        if (!outcome.done().isEmpty() && !outcome.released()) {
            warnings.add("The mounts are drafts of the application; release it to show them.");
        }
        return warnings;
    }

    private static ModuleMountPort.MountHint hintOf(StarterManifest.Mount mount) {
        ModuleMountPort.Nav nav = mount.nav() == null ? null : new ModuleMountPort.Nav(mount.nav().icon(), mount.nav().labelKey(),
                mount.nav().children().stream().map(ImportBundle::navItemOf).toList());
        StarterManifest.Launcher launcher = mount.launcher();
        return new ModuleMountPort.MountHint(mount.moduleKey(), mount.basePath(), nav, launcher == null ? null
                : new ModuleMountPort.Launcher(launcher.image(), launcher.titleKey(), launcher.subtitleKey(), launcher.contentKeys(), launcher.link()));
    }

    private static ModuleMountPort.NavItem navItemOf(StarterManifest.NavItem item) {
        return new ModuleMountPort.NavItem(item.id(), item.label(), item.labelKey(), item.icon(), item.routePath(),
                item.children().stream().map(ImportBundle::navItemOf).toList());
    }

    /** Every participant's definitions, dependents first; by kind, the keys that were removed. */
    private Map<String, Set<String>> removeAll(String orgKey) {
        Map<String, Set<String>> removed = new LinkedHashMap<>();
        for (DefinitionImportParticipant participant : participants.inRemovalOrder()) {
            removed.put(participant.kind(), new LinkedHashSet<>(participant.removeAll(orgKey)));
        }
        return removed;
    }

    /**
     * Writes the file's definitions except those the organization holds already, whose version is kept, and reports the
     * kept ones. A file with none of them is written whole.
     */
    private ParticipantResult applyAround(String orgKey, DefinitionImportParticipant participant, String file, byte[] content,
                                          Set<String> kept, List<ImportReport.Item> items) {
        Set<String> keys = new LinkedHashSet<>(KeyPrefixRules.keysIn(participant, file, content));
        Set<String> keeping = new LinkedHashSet<>(keys);
        keeping.retainAll(kept);
        if (keeping.isEmpty()) {
            return participant.apply(orgKey, file, content);
        }
        keeping.forEach(key -> items.add(new ImportReport.Item(participant.kind(), key, ImportReport.Action.KEEP)));
        keys.removeAll(keeping);
        return keys.isEmpty() ? new ParticipantResult(List.of(), List.of()) : participant.applyOnly(orgKey, file, content, keys);
    }

    /** The problems the next release finds on the drafts now, by what they are about; none when releases cannot be previewed. */
    private Set<String> problemIds(String orgKey) {
        ReleasePreview releasePreview = preview == null ? null : preview.getIfAvailable();
        if (releasePreview == null) {
            return Set.of();
        }
        Set<String> ids = new LinkedHashSet<>();
        releasePreview.problemsNow(orgKey).stream().filter(ReleaseProblem::isError).map(ImportBundle::problemId).forEach(ids::add);
        return ids;
    }

    /**
     * The errors the next release would find that were not there before the install: a kept definition no longer fits a
     * reference of the starter, such as a module showing an attribute the organization removed. This is the only refusal
     * left for a definition that exists (design §12.10, 2).
     */
    private List<ImportReport.Error> brokenByKept(String orgKey, Set<String> before) {
        ReleasePreview releasePreview = preview == null ? null : preview.getIfAvailable();
        if (releasePreview == null) {
            return List.of();
        }
        return releasePreview.problemsNow(orgKey).stream()
                .filter(ReleaseProblem::isError)
                .filter(problem -> !before.contains(problemId(problem)))
                .map(problem -> new ImportReport.Error(null, "The organization's own definitions that are kept do not fit this starter: the "
                        + problem.kind() + " '" + problem.key() + "' " + problem.message()))
                .toList();
    }

    private static String problemId(ReleaseProblem problem) {
        return problem.kind() + '\u0000' + problem.key() + '\u0000' + problem.errorId() + '\u0000' + problem.subject();
    }

    /** Whether any definition was written, which is what loading the seed records has to wait for. */
    private static boolean wroteDefinitions(List<ImportReport.Item> items) {
        return items.stream().anyMatch(item -> !ImportReport.RECORD.equals(item.kind())
                && item.action() != ImportReport.Action.DELETE && item.action() != ImportReport.Action.KEEP);
    }

    /** What stops a domain starter from being added: it is installed already, here or as an application of its own. */
    private List<ImportReport.Error> conflicts(String orgKey, StarterBundle bundle) {
        String starterId = bundle.manifest().id();
        Optional<InstalledStarter> installed = installedStarterRepository.findByOrgKeyAndStarterId(orgKey, starterId);
        if (installed.isPresent()) {
            return List.of(new ImportReport.Error(BundleReader.MANIFEST, installed.get().isDomainStarter()
                    ? "The starter '" + starterId + "' is installed already; upgrade it instead."
                    : "The starter '" + starterId + "' is installed here as an application of its own (version " + installed.get().getVersion()
                            + "), which version " + bundle.manifest().version() + " no longer is: its modules are added to the organization's own application. "
                            + "The two cannot be exchanged by an upgrade; use a new organization for version " + bundle.manifest().version() + "."));
        }
        return List.of();
    }

    /**
     * The definitions the bundle brings that exist already, by kind and key, with whose they are — the customer's own, or
     * another starter's. An install never replaces them (design §12.10, 2): they are kept, and only the rest is written.
     * A kind that cannot write definition by definition cannot keep one, so a collision there is a refusal, added to
     * {@code errors}. Translations and assets belong to a module, whose key is what collides, and are written as before.
     */
    private Map<String, Map<String, String>> collisions(String orgKey, StarterBundle bundle,
                                                        Map<DefinitionImportParticipant, List<String>> plan,
                                                        List<ImportReport.Error> errors) {
        Map<String, Map<String, String>> kept = new LinkedHashMap<>();
        plan.forEach((participant, files) -> {
            if (DefinitionKinds.TRANSLATION.equals(participant.kind()) || DefinitionKinds.ASSET.equals(participant.kind())) {
                return;
            }
            keepCollisions(orgKey, bundle, participant, files, errors, kept);
        });
        return kept;
    }

    private void keepCollisions(String orgKey, StarterBundle bundle, DefinitionImportParticipant participant, List<String> files,
                                List<ImportReport.Error> errors, Map<String, Map<String, String>> kept) {
        for (String file : files) {
            Set<String> keys = KeyPrefixRules.keysIn(participant, file, bundle.file(file));
            if (keys.isEmpty()) {
                continue;
            }
            for (String key : participant.fingerprints(orgKey, keys).keySet()) {
                keepCollision(orgKey, participant, file, key, errors, kept);
            }
        }
    }

    private void keepCollision(String orgKey, DefinitionImportParticipant participant, String file, String key,
                               List<ImportReport.Error> errors, Map<String, Map<String, String>> kept) {
        String owner = provenanceRepository.findByOrgKeyAndKindAndKey(orgKey, participant.kind(), key)
                .map(provenance -> "the starter '" + provenance.getStarterId() + "'")
                .orElse("the organization");
        if (participant.supportsUpgrade()) {
            kept.computeIfAbsent(participant.kind(), kind -> new LinkedHashMap<>()).put(key, owner);
        } else {
            errors.add(new ImportReport.Error(file, "The " + participant.kind() + " '" + key
                    + "' exists already; it belongs to " + owner + ", and this kind cannot keep it."));
        }
    }

    /** A replacing install would remove the definitions of every domain starter the organization holds. */
    private List<ImportReport.Error> replacesDomainStarters(String orgKey) {
        List<String> held = installedStarterRepository.findByOrgKeyOrderByStarterId(orgKey).stream()
                .filter(InstalledStarter::isDomainStarter)
                .map(InstalledStarter::getStarterId)
                .toList();
        if (held.isEmpty()) {
            return List.of();
        }
        return List.of(new ImportReport.Error(BundleReader.MANIFEST, "This starter replaces the organization's definitions, "
                + "which would remove the domain starters " + String.join(", ", held) + "; uninstall them first."));
    }

    private List<ImportReport.Error> instanceData(String orgKey) {
        List<String> held = new ArrayList<>();
        for (InstanceDataProbe probe : participants.probes()) {
            long count = probe.count(orgKey);
            if (count > 0) {
                held.add(count + " " + probe.label());
            }
        }
        if (held.isEmpty()) {
            return List.of();
        }
        return List.of(new ImportReport.Error(null, "A starter replaces the organization's definitions, so it can only "
                + "be installed while the organization holds no instance data; it holds " + String.join(", ", held) + "."));
    }

    /** An export is not a starter: it is imported into the draft by {@link ImportDefinitions}, never installed. */
    private static void refuseExport(StarterManifest manifest, List<ImportReport.Error> errors) {
        if (manifest.isExport()) {
            errors.add(new ImportReport.Error(BundleReader.MANIFEST,
                    "This bundle is an export of an organization, not a starter, and cannot be installed; import it into the draft instead."));
        }
    }

    private void checkExpected(StarterManifest manifest, Expected expected, List<ImportReport.Error> errors) {
        if (expected != null && (!expected.starterId().equals(manifest.id()) || !expected.version().equals(manifest.version()))) {
            errors.add(new ImportReport.Error(BundleReader.MANIFEST, "The bundle is starter '" + manifest.id() + "' "
                    + manifest.version() + ", not '" + expected.starterId() + "' " + expected.version() + "."));
        }
    }

    /** The seed-record files, loaded after the definitions. Their group is checked by {@link #plan}. */
    private static List<String> recordFiles(StarterManifest manifest) {
        return manifest.contents().getOrDefault(ContentGroups.RECORDS, List.of());
    }

    /** Participants in import order, each with the bundle files of its kind. */
    private Map<DefinitionImportParticipant, List<String>> plan(StarterManifest manifest, List<ImportReport.Error> errors) {
        Map<String, List<String>> filesByKind = new LinkedHashMap<>();
        manifest.contents().forEach((group, files) -> {
            if (ContentGroups.CALENDAR_DEFINITIONS.equals(group)) {
                return; // handled by the platform's starter-catalog rollout, not copied into an installing tenant
            }
            if (ContentGroups.RECORDS.equals(group)) {
                if (!files.isEmpty() && participants.records().isEmpty()) {
                    errors.add(new ImportReport.Error(BundleReader.MANIFEST, "This platform cannot import 'records' yet."));
                }
                return;
            }
            Optional<String> kind = ContentGroups.kindOf(group);
            if (kind.isEmpty()) {
                errors.add(new ImportReport.Error(BundleReader.MANIFEST, "Unknown contents group '" + group + "'."));
            } else if (!files.isEmpty() && participants.forKind(kind.get()).isEmpty()) {
                errors.add(new ImportReport.Error(BundleReader.MANIFEST,
                        "This platform cannot import '" + group + "' definitions yet."));
            } else {
                filesByKind.computeIfAbsent(kind.get(), k -> new ArrayList<>()).addAll(files);
            }
        });

        Map<DefinitionImportParticipant, List<String>> plan = new LinkedHashMap<>();
        participants.inOrder().stream()
                .filter(participant -> filesByKind.containsKey(participant.kind()))
                .forEach(participant -> plan.put(participant, filesByKind.get(participant.kind())));
        return plan;
    }

    /**
     * Replaces the organization's provenance with this starter's: the definitions an earlier starter
     * brought are gone. A domain starter only adds its own rows. Hashes each definition's fingerprint taken
     * <em>after</em> the write, so the stored hash describes what the database holds rather than the bundle's text —
     * two spellings of one definition are the same definition.
     */
    private void recordProvenance(String orgKey, StarterManifest manifest, List<ImportReport.Item> items, boolean additive,
                                  String importedBy) {
        if (!additive) {
            provenanceRepository.deleteByOrgKey(orgKey);
            installedStarterRepository.deleteByOrgKey(orgKey);
            // Flushed now: Hibernate orders inserts before deletes, and the rows below reuse the keys.
            provenanceRepository.flush();
        }

        Instant now = clock.instant();
        Map<String, Set<String>> keysByKind = items.stream()
                .filter(item -> item.action() != ImportReport.Action.DELETE && item.action() != ImportReport.Action.KEEP && !ImportReport.MOUNT.equals(item.kind())
                        && !ImportReport.RECORD.equals(item.kind()))
                .collect(Collectors.groupingBy(
                        ImportReport.Item::kind, LinkedHashMap::new,
                        Collectors.mapping(ImportReport.Item::key, Collectors.toCollection(LinkedHashSet::new))));

        keysByKind.forEach((kind, keys) -> {
            Map<String, String> fingerprints = participants.forKind(kind).orElseThrow().fingerprints(orgKey, keys);
            for (String key : keys) {
                String fingerprint = fingerprints.get(key);
                if (fingerprint == null) {
                    throw new IllegalStateException(
                            "The " + kind + " participant imported '" + key + "' but reports no fingerprint for it.");
                }
                // A row can outlive its definition when a designer deleted it; this install owns the key now.
                DefinitionProvenance provenance = provenanceRepository.findByOrgKeyAndKindAndKey(orgKey, kind, key)
                        .orElseGet(() -> new DefinitionProvenance(orgKey, kind, key));
                provenance.recordImport(manifest.id(), manifest.version(), hash(fingerprint), now, importedBy);
                provenanceRepository.save(provenance);
            }
        });

        InstalledStarter installed = new InstalledStarter(orgKey, manifest.id());
        if (additive) {
            installed.markDomainStarter();
        }
        installed.recordInstall(manifest.version(), now, importedBy);
        installedStarterRepository.save(installed);
    }

    static String hash(String fingerprint) {
        return BundleReader.sha256(fingerprint.getBytes(StandardCharsets.UTF_8));
    }

    private static ImportRejectedException rejected(boolean dryRun, StarterManifest manifest, List<ImportReport.Error> errors,
                                                    ImportRejectedException.Reason reason) {
        return new ImportRejectedException(ImportReport.rejected(dryRun, manifest.id(), manifest.version(), errors), reason);
    }

    /** The starter a caller asked for, which the bundle's manifest must declare. */
    public record Expected(String starterId, String version) {
    }
}
