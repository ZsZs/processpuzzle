package com.processpuzzle.starter.usecase;

import com.processpuzzle.core.definition.DefinitionImportParticipant;
import com.processpuzzle.core.definition.DefinitionRemoval;
import com.processpuzzle.core.definition.MigrationStep;
import com.processpuzzle.core.definition.MigrationStepQueue;
import com.processpuzzle.core.definition.ParticipantResult;
import com.processpuzzle.core.definition.PendingChange;
import com.processpuzzle.core.definition.ReleasePreview;
import com.processpuzzle.core.definition.ReleaseProblem;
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
import java.io.InputStream;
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
 * Imports an export file into the <em>draft</em> of an organization (design §12.5): what the file holds becomes the
 * drafts, and the next release carries it live, after every check. Nothing goes live here.
 *
 * <p>The file's manifest names its scope: an {@code export} of the organization, or the starter it was exported from.
 * Inside the scope the file is authoritative, outside it nothing is touched. Per definition: not in the organization,
 * added; the same, left alone; different, its draft replaced by the file's; in the scope but not in the file, removed as
 * a draft. A definition is the same when writing the file's version leaves what the organization holds as it was, which
 * is compared on the stored form (two spellings of one definition are one definition).
 *
 * <p>Unreleased work in the scope — a draft that differs from its released row, or a queued migration step — refuses the
 * import (409) with the list, unless the caller asks to discard it: an import never merges into a draft a designer is
 * working on.
 *
 * <p>The decisions come from a first pass that writes everything and is rolled back, so the report is the real import's;
 * the second pass writes only what differs. A dry run is the first pass alone.
 */
@Service
public class ImportDefinitions {

    private static final String STARTER_SCOPE = "starter:";

    private final OrganizationGuard guard;
    private final BundleReader reader;
    private final ImportParticipants participants;
    private final KeyPrefixRules keyPrefixRules;
    private final DefinitionProvenanceRepository provenanceRepository;
    private final InstalledStarterRepository installedStarterRepository;
    private final ObjectProvider<ReleasePreview> preview;
    private final ObjectProvider<MigrationStepQueue> stepQueue;
    private final TransactionTemplate transactionTemplate;

    public ImportDefinitions(OrganizationGuard guard, BundleReader reader, ImportParticipants participants,
                             KeyPrefixRules keyPrefixRules, DefinitionProvenanceRepository provenanceRepository,
                             InstalledStarterRepository installedStarterRepository, ObjectProvider<ReleasePreview> preview,
                             ObjectProvider<MigrationStepQueue> stepQueue, PlatformTransactionManager transactionManager) {
        this.guard = guard;
        this.reader = reader;
        this.participants = participants;
        this.keyPrefixRules = keyPrefixRules;
        this.provenanceRepository = provenanceRepository;
        this.installedStarterRepository = installedStarterRepository;
        this.preview = preview;
        this.stepQueue = stepQueue;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * @param discardDrafts whether unreleased work in the scope may be thrown away; without it such work refuses the import
     * @throws DraftImportRefusedException if the file is refused, or unreleased work is in the way; nothing is written then
     */
    public DraftImportReport execute(String orgKey, InputStream input, boolean dryRun, boolean discardDrafts) {
        guard.requireAdministration(orgKey);
        StarterBundle bundle = read(input, dryRun);
        StarterManifest manifest = bundle.manifest();
        Scope scope = scopeOf(orgKey, manifest, dryRun);

        List<ImportReport.Error> errors = new ArrayList<>();
        List<KindPlan> plan = plan(orgKey, bundle, scope, errors);
        if (scope.starterId() != null) {
            errors.addAll(keyPrefixRules.check(bundle));
        }
        List<MigrationStep> steps = errors.isEmpty() ? migrationSteps(bundle, scope) : List.of();
        if (!errors.isEmpty()) {
            throw refused(dryRun, scope, errors, List.of(), DraftImportRefusedException.Reason.INVALID);
        }

        List<DraftImportReport.Pending> pending = pendingWork(orgKey, plan);
        if (!pending.isEmpty() && !discardDrafts) {
            throw refused(dryRun, scope, List.of(new ImportReport.Error(null, "The scope holds unreleased work: "
                    + "release or discard it first, or ask for it to be discarded.")), pending,
                    DraftImportRefusedException.Reason.PENDING_DRAFTS);
        }

        Pass probe = transactionTemplate.execute(status -> run(orgKey, bundle, plan, steps, null, true, status));
        if (!probe.errors().isEmpty()) {
            throw refused(dryRun, scope, probe.errors(), pending, DraftImportRefusedException.Reason.INVALID);
        }
        List<String> warnings = warnings(manifest);
        if (dryRun) {
            return new DraftImportReport(true, DraftImportReport.Status.WOULD_APPLY, scope.name(), probe.items(), pending,
                    probe.problems(), steps.size(), List.of(), warnings);
        }
        Set<String> unchanged = probe.items().stream().filter(item -> item.action() == DraftImportReport.Action.UNCHANGED)
                .map(item -> id(item.kind(), item.key())).collect(Collectors.toSet());
        Pass applied = transactionTemplate.execute(status -> run(orgKey, bundle, plan, steps, unchanged, false, status));
        if (!applied.errors().isEmpty()) {
            throw refused(dryRun, scope, applied.errors(), pending, DraftImportRefusedException.Reason.INVALID);
        }
        return new DraftImportReport(false, DraftImportReport.Status.APPLIED, scope.name(), applied.items(), pending,
                List.of(), steps.size(), List.of(), warnings);
    }

    private StarterBundle read(InputStream input, boolean dryRun) {
        try {
            return reader.read(input);
        } catch (BundleRejectedException e) {
            throw refused(dryRun, null, List.of(new ImportReport.Error(e.getFile(), e.getMessage())), List.of(),
                    e.getReason() == BundleRejectedException.Reason.TOO_LARGE
                            ? DraftImportRefusedException.Reason.TOO_LARGE : DraftImportRefusedException.Reason.INVALID);
        }
    }

    /** The scope the manifest names; an export of the organization, or a domain starter installed here. */
    private Scope scopeOf(String orgKey, StarterManifest manifest, boolean dryRun) {
        if (manifest.isExport()) {
            return new Scope(StarterManifest.SCOPE_ORGANIZATION, null, null);
        }
        String name = STARTER_SCOPE + manifest.id();
        if (!manifest.isDomainStarter() || manifest.isCommon()) {
            throw refused(dryRun, new Scope(name, manifest.id(), null), List.of(new ImportReport.Error(BundleReader.MANIFEST,
                    "Only an export of the organization or of a domain starter can be imported into the draft.")), List.of(),
                    DraftImportRefusedException.Reason.INVALID);
        }
        Optional<InstalledStarter> installed = installedStarterRepository.findByOrgKeyAndStarterId(orgKey, manifest.id());
        if (installed.isEmpty() || !installed.get().isDomainStarter()) {
            throw refused(dryRun, new Scope(name, manifest.id(), null), List.of(new ImportReport.Error(BundleReader.MANIFEST,
                    "The starter '" + manifest.id() + "' is not installed here as modules added to the organization, so its "
                            + "file has no scope to import into. Install it, or import an export of the organization.")),
                    List.of(), DraftImportRefusedException.Reason.INVALID);
        }
        return new Scope(name, manifest.id(), installed.get().getVersion());
    }

    /** What the file and the organization each hold, per kind, in participant order. Only kinds that can be exported and upgraded. */
    private List<KindPlan> plan(String orgKey, StarterBundle bundle, Scope scope, List<ImportReport.Error> errors) {
        Map<String, List<String>> filesByKind = filesByKind(bundle, errors);
        Map<String, Set<String>> known = knownKeys(orgKey, scope);
        List<KindPlan> plan = new ArrayList<>();
        for (DefinitionImportParticipant participant : participants.inOrder()) {
            if (!participant.supportsUpgrade()) {
                continue;
            }
            Map<String, Set<String>> keysByFile = keysByFile(participant, filesByKind, bundle);
            Set<String> inScope = keysInScope(orgKey, scope, participant, known);
            if (!keysByFile.isEmpty() || !inScope.isEmpty()) {
                plan.add(new KindPlan(participant, keysByFile, inScope));
            }
        }
        return plan;
    }

    private Map<String, List<String>> filesByKind(StarterBundle bundle, List<ImportReport.Error> errors) {
        Map<String, List<String>> filesByKind = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> contentGroup : bundle.manifest().contents().entrySet()) {
            addFilesForGroup(contentGroup.getKey(), contentGroup.getValue(), filesByKind, errors);
        }
        return filesByKind;
    }

    private void addFilesForGroup(String group, List<String> files, Map<String, List<String>> filesByKind,
                                  List<ImportReport.Error> errors) {
        if (ContentGroups.RECORDS.equals(group) || ContentGroups.CALENDAR_DEFINITIONS.equals(group)) {
            return;
        }
        Optional<String> kind = ContentGroups.kindOf(group);
        if (kind.isEmpty()) {
            errors.add(new ImportReport.Error(BundleReader.MANIFEST, "Unknown contents group '" + group + "'."));
        } else if (!files.isEmpty() && !canImport(kind.get())) {
            errors.add(new ImportReport.Error(BundleReader.MANIFEST,
                    "This platform cannot import '" + group + "' definitions into the draft yet."));
        } else {
            filesByKind.computeIfAbsent(kind.get(), ignored -> new ArrayList<>()).addAll(files);
        }
    }

    private Map<String, Set<String>> knownKeys(String orgKey, Scope scope) {
        if (scope.starterId() == null) {
            return Map.of();
        }
        return provenanceRepository.findByOrgKeyAndStarterId(orgKey, scope.starterId()).stream()
                .collect(Collectors.groupingBy(DefinitionProvenance::getKind,
                        Collectors.mapping(DefinitionProvenance::getKey, Collectors.toSet())));
    }

    private Map<String, Set<String>> keysByFile(DefinitionImportParticipant participant,
                                                Map<String, List<String>> filesByKind, StarterBundle bundle) {
        Map<String, Set<String>> keysByFile = new LinkedHashMap<>();
        for (String file : filesByKind.getOrDefault(participant.kind(), List.of())) {
            keysByFile.put(file, new LinkedHashSet<>(participant.keysIn(file, bundle.file(file))));
        }
        return keysByFile;
    }

    private Set<String> keysInScope(String orgKey, Scope scope, DefinitionImportParticipant participant,
                                    Map<String, Set<String>> known) {
        Set<String> keys = scope.starterId() == null && participant.supportsExport()
                ? participant.allKeys(orgKey) : known.getOrDefault(participant.kind(), Set.of());
        return new LinkedHashSet<>(keys);
    }

    private boolean canImport(String kind) {
        return participants.forKind(kind).filter(DefinitionImportParticipant::supportsUpgrade).isPresent();
    }

    /** Unreleased work inside the scope: drafts that differ from their released rows, and the queued steps. */
    private List<DraftImportReport.Pending> pendingWork(String orgKey, List<KindPlan> plan) {
        ReleasePreview releasePreview = preview.getIfAvailable();
        if (releasePreview == null) {
            return List.of();
        }
        Set<String> inScope = plan.stream().flatMap(kind -> kind.touched().stream().map(key -> id(kind.participant().kind(), key)))
                .collect(Collectors.toSet());
        List<DraftImportReport.Pending> pending = new ArrayList<>();
        for (PendingChange change : releasePreview.pendingChanges(orgKey)) {
            if (inScope.contains(id(change.kind(), change.key()))) {
                pending.add(new DraftImportReport.Pending(change.kind(), change.key(), change.change().name()));
            }
        }
        int steps = releasePreview.pendingSteps(orgKey);
        if (steps > 0) {
            pending.add(new DraftImportReport.Pending("migration-steps", String.valueOf(steps), "PENDING"));
        }
        return pending;
    }

    /** The steps the file brings for the step from the installed version to its own; starter scope only. */
    private static List<MigrationStep> migrationSteps(StarterBundle bundle, Scope scope) {
        if (scope.installedVersion() == null) {
            return List.of();
        }
        String path = MigrationFile.pathOf(scope.installedVersion(), bundle.manifest().version());
        return bundle.manifest().migrations().contains(path) ? MigrationFile.read(path, bundle.file(path)).steps() : List.of();
    }

    private static List<String> warnings(StarterManifest manifest) {
        List<String> warnings = new ArrayList<>();
        if (!manifest.contents().getOrDefault(ContentGroups.RECORDS, List.of()).isEmpty()) {
            warnings.add("The file's records are not imported here; records have their own import.");
        }
        if (!manifest.contents().getOrDefault(ContentGroups.CALENDAR_DEFINITIONS, List.of()).isEmpty()) {
            warnings.add("The file's calendar definitions are shared starter content and are not imported into an organization.");
        }
        return warnings;
    }

    /**
     * One pass over the plan inside a transaction. A probe writes every definition of the file, so that the stored form
     * can be compared, and is rolled back; the real pass skips what the probe found unchanged.
     */
    private Pass run(String orgKey, StarterBundle bundle, List<KindPlan> plan, List<MigrationStep> steps, Set<String> skip,
                     boolean probe, TransactionStatus status) {
        if (probe) {
            status.setRollbackOnly();
        }
        List<DraftImportReport.Item> items = new ArrayList<>();
        for (KindPlan kind : plan) {
            List<ImportReport.Error> errors = write(orgKey, bundle, kind, skip, items);
            if (!errors.isEmpty()) {
                status.setRollbackOnly();
                return new Pass(items, List.of(), errors);
            }
        }
        for (KindPlan kind : plan.reversed()) {
            remove(orgKey, kind, items);
        }
        String stepProblem = queue(orgKey, steps);
        if (stepProblem != null) {
            status.setRollbackOnly();
            return new Pass(items, List.of(), List.of(new ImportReport.Error(null, stepProblem)));
        }
        List<DraftImportReport.Problem> problems = probe ? releaseProblems(orgKey) : List.of();
        return new Pass(items, problems, List.of());
    }

    private List<ImportReport.Error> write(String orgKey, StarterBundle bundle, KindPlan kind, Set<String> skip,
                                           List<DraftImportReport.Item> items) {
        String name = kind.participant().kind();
        Map<String, String> before = kind.participant().fingerprints(orgKey, kind.touched());
        List<ImportReport.Error> errors = new ArrayList<>();
        for (Map.Entry<String, Set<String>> file : kind.keysByFile().entrySet()) {
            Set<String> write = new LinkedHashSet<>(file.getValue());
            if (skip != null) {
                write.removeIf(key -> skip.contains(id(name, key)));
            }
            if (!write.isEmpty()) {
                ParticipantResult result = kind.participant().applyOnly(orgKey, file.getKey(), bundle.file(file.getKey()), write);
                result.errors().forEach(message -> errors.add(new ImportReport.Error(file.getKey(), message)));
            }
        }
        if (!errors.isEmpty()) {
            return errors;
        }
        Map<String, String> after = kind.participant().fingerprints(orgKey, kind.fileKeys());
        for (String key : kind.fileKeys()) {
            items.add(new DraftImportReport.Item(name, key, action(skip, name, key, before.get(key), after.get(key)), null));
        }
        return errors;
    }

    /**
     * What happened to a definition of the file. The probe writes everything, so it tells the same from the changed by
     * the stored form; the real pass did not write what the probe found unchanged ({@code skip}).
     */
    private static DraftImportReport.Action action(Set<String> skip, String kind, String key, String before, String after) {
        if (skip != null && skip.contains(id(kind, key))) {
            return DraftImportReport.Action.UNCHANGED;
        }
        if (before == null) {
            return DraftImportReport.Action.ADD;
        }
        return skip == null && before.equals(after) ? DraftImportReport.Action.UNCHANGED : DraftImportReport.Action.REPLACE;
    }

    /** Removes the drafts of the scope's definitions the file does not hold; what something depends on stays, with the reason. */
    private void remove(String orgKey, KindPlan kind, List<DraftImportReport.Item> items) {
        Set<String> gone = new LinkedHashSet<>(kind.inScope());
        gone.removeAll(kind.fileKeys());
        if (gone.isEmpty()) {
            return;
        }
        Set<String> existing = kind.participant().fingerprints(orgKey, gone).keySet();
        if (existing.isEmpty()) {
            return;
        }
        DefinitionRemoval removal = kind.participant().removeDrafts(orgKey, new LinkedHashSet<>(existing));
        String name = kind.participant().kind();
        removal.removed().forEach(key -> items.add(new DraftImportReport.Item(name, key, DraftImportReport.Action.REMOVE, null)));
        removal.refused().forEach((key, reason) -> items.add(new DraftImportReport.Item(name, key,
                DraftImportReport.Action.KEEP_IN_USE, "not in the file, but " + reason)));
    }

    private String queue(String orgKey, List<MigrationStep> steps) {
        if (steps.isEmpty()) {
            return null;
        }
        MigrationStepQueue queue = stepQueue.getIfAvailable();
        if (queue == null) {
            return "The file migrates existing objects, which this application cannot do.";
        }
        try {
            queue.enqueue(orgKey, steps);
            return null;
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }

    /** The problems the next release would have on the result. Runs the pending steps, so only inside a rolled-back pass. */
    private List<DraftImportReport.Problem> releaseProblems(String orgKey) {
        ReleasePreview releasePreview = preview.getIfAvailable();
        if (releasePreview == null) {
            return List.of();
        }
        List<DraftImportReport.Problem> problems = new ArrayList<>();
        for (ReleaseProblem problem : releasePreview.problemsAfter(orgKey)) {
            problems.add(new DraftImportReport.Problem(problem.severity().name(), problem.kind(), problem.key(),
                    problem.subject(), problem.message()));
        }
        return problems;
    }

    private static String id(String kind, String key) {
        return kind + '\u0000' + key;
    }

    private static DraftImportRefusedException refused(boolean dryRun, Scope scope, List<ImportReport.Error> errors,
                                                       List<DraftImportReport.Pending> pending,
                                                       DraftImportRefusedException.Reason reason) {
        return new DraftImportRefusedException(
                DraftImportReport.rejected(dryRun, scope == null ? null : scope.name(), errors, pending), reason);
    }

    /** @param starterId null for the whole organization; @param installedVersion the starter's installed version, else null */
    private record Scope(String name, String starterId, String installedVersion) {
    }

    /**
     * What one kind holds.
     *
     * @param keysByFile the keys of each file of the bundle
     * @param inScope    the keys the organization holds inside the scope: all of them, or the starter's own
     */
    private record KindPlan(DefinitionImportParticipant participant, Map<String, Set<String>> keysByFile, Set<String> inScope) {

        Set<String> fileKeys() {
            return keysByFile.values().stream().flatMap(Set::stream).collect(Collectors.toCollection(LinkedHashSet::new));
        }

        Set<String> touched() {
            Set<String> touched = fileKeys();
            touched.addAll(inScope);
            return touched;
        }
    }

    private record Pass(List<DraftImportReport.Item> items, List<DraftImportReport.Problem> problems,
                        List<ImportReport.Error> errors) {
    }
}
