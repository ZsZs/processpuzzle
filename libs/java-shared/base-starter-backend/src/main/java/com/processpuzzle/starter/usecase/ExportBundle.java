package com.processpuzzle.starter.usecase;

import com.processpuzzle.core.definition.DefinitionImportParticipant;
import com.processpuzzle.core.definition.DefinitionKinds;
import com.processpuzzle.core.definition.ExportResult;
import com.processpuzzle.core.definition.ExportedFile;
import com.processpuzzle.core.definition.MigrationStep;
import com.processpuzzle.core.definition.RecordExportPort;
import com.processpuzzle.core.definition.RecordProvenancePort;
import com.processpuzzle.core.definition.ReleasedMigrationSteps;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import com.processpuzzle.starter.bundle.BundleReader;
import com.processpuzzle.starter.bundle.BundleRejectedException;
import com.processpuzzle.starter.bundle.BundleWriter;
import com.processpuzzle.starter.bundle.CommonKeys;
import com.processpuzzle.starter.bundle.ContentGroups;
import com.processpuzzle.starter.bundle.MigrationFile;
import com.processpuzzle.starter.bundle.StarterBundle;
import com.processpuzzle.starter.bundle.StarterManifest;
import com.processpuzzle.starter.domain.DefinitionProvenance;
import com.processpuzzle.starter.domain.DefinitionProvenanceRepository;
import com.processpuzzle.starter.domain.InstalledStarter;
import com.processpuzzle.starter.domain.InstalledStarterRepository;
import com.processpuzzle.starter.registry.StarterVersions;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Exports an organization's definitions as a bundle zip in a starter's own layout (design §12): what its designers
 * built, as it was <em>released</em>, ready to be unzipped over {@code business-starters/<id>/} and reviewed in Git.
 *
 * <p>Two scopes. {@code starter:<id>} exports one installed domain starter: the definitions its install wrote and the
 * ones added under its key prefix, as a manifest that starts from the installed version's, so what a person wrote there
 * carries over. {@code organization} exports every definition, the application included, as a manifest of kind
 * {@code export}, which is a backup and never publishable.
 *
 * <p>Each participant writes the files of its own kind ({@link DefinitionImportParticipant#export}); this class decides
 * which keys, lists the files in the order the importer must read them, writes the manifest and checks the result the way
 * an import would, so an export that could not be imported is refused here, not discovered later. Nothing is written to
 * the organization.
 *
 * <p>What no participant can rewrite is carried from the installed bundle as it was: seed records, the icon, earlier
 * migrations, and the files of a kind this deployment cannot export. The report names them.
 */
@Service
public class ExportBundle {

    static final String STARTER_SCOPE = "starter:";

    /** Where the records a starter's export writes go: beside the starter's other seed data. */
    static final String RECORDS_PATH = "seed/records.yaml";

    private final OrganizationGuard guard;
    private final InstalledStarterRepository installedRepository;
    private final DefinitionProvenanceRepository provenanceRepository;
    private final ImportParticipants participants;
    private final InstallStarter installer;
    private final BundleReader reader;
    private final KeyPrefixRules keyPrefixRules;
    private final TransactionTemplate readOnly;
    private final ObjectProvider<ReleasedMigrationSteps> history;
    private final ObjectProvider<RecordProvenancePort> recordProvenance;
    private final ObjectProvider<RecordExportPort> recordExport;

    /** For a caller whose host keeps no release history or tracked records, such as a test. */
    public ExportBundle(OrganizationGuard guard, InstalledStarterRepository installedRepository,
                        DefinitionProvenanceRepository provenanceRepository, ImportParticipants participants,
                        InstallStarter installer, BundleReader reader, KeyPrefixRules keyPrefixRules,
                        PlatformTransactionManager transactionManager) {
        this(guard, installedRepository, provenanceRepository, participants, installer, reader, keyPrefixRules,
                transactionManager, null, null, null);
    }

    /** For a host that keeps release history but tracks no records; the installed records are carried. */
    public ExportBundle(OrganizationGuard guard, InstalledStarterRepository installedRepository,
                        DefinitionProvenanceRepository provenanceRepository, ImportParticipants participants,
                        InstallStarter installer, BundleReader reader, KeyPrefixRules keyPrefixRules,
                        PlatformTransactionManager transactionManager, ObjectProvider<ReleasedMigrationSteps> history) {
        this(guard, installedRepository, provenanceRepository, participants, installer, reader, keyPrefixRules,
                transactionManager, history, null, null);
    }

    /**
     * @param recordProvenance what each starter wrote of the seed records; with {@code recordExport}, the records file the export
     *                         writes from them. Null for a host that does not track records: the installed records are carried.
     */
    @Autowired
    public ExportBundle(OrganizationGuard guard, InstalledStarterRepository installedRepository,
                        DefinitionProvenanceRepository provenanceRepository, ImportParticipants participants,
                        InstallStarter installer, BundleReader reader, KeyPrefixRules keyPrefixRules,
                        PlatformTransactionManager transactionManager, ObjectProvider<ReleasedMigrationSteps> history,
                        ObjectProvider<RecordProvenancePort> recordProvenance, ObjectProvider<RecordExportPort> recordExport) {
        this.history = history;
        this.recordProvenance = recordProvenance;
        this.recordExport = recordExport;
        this.guard = guard;
        this.installedRepository = installedRepository;
        this.provenanceRepository = provenanceRepository;
        this.participants = participants;
        this.installer = installer;
        this.reader = reader;
        this.keyPrefixRules = keyPrefixRules;
        this.readOnly = new TransactionTemplate(transactionManager);
        this.readOnly.setReadOnly(true);
    }

    /** The zip, its suggested file name, and what it holds and leaves out. */
    public record Result(byte[] zip, String fileName, ExportReport report) {
    }

    /**
     * @param scope   {@code organization} or {@code starter:<id>}
     * @param version for a starter, the version to propose (default: the installed one with its patch number raised);
     *                ignored for an organization
     * @throws ExportRefusedException   for a scope that does not exist, a starter that cannot be exported, a bundle that
     *                                  would not import
     * @throws StarterNotFoundException if the starter is not installed in the organization
     */
    public Result execute(String orgKey, String scope, String version) {
        guard.requireAdministration(orgKey);
        if (StarterManifest.SCOPE_ORGANIZATION.equals(scope)) {
            return organization(orgKey);
        }
        if (scope != null && scope.startsWith(STARTER_SCOPE) && scope.length() > STARTER_SCOPE.length()) {
            return starter(orgKey, scope.substring(STARTER_SCOPE.length()), version);
        }
        throw new ExportRefusedException("export.bad-scope",
                "The scope is 'organization' or 'starter:<starter id>', not '" + scope + "'.");
    }

    private Result organization(String orgKey) {
        Collected collected = inReadOnlyTransaction(() -> collect(orgKey, Selection.organization()));
        Map<String, List<String>> contents = collected.contents();
        byte[] manifest = ExportManifests.forOrganization(orgKey, contents);
        String id = ExportManifests.idOf(orgKey);
        return finish("organization", id, "0.0.0", manifest, collected.files(), collected, List.of(), List.of());
    }

    private Result starter(String orgKey, String starterId, String requestedVersion) {
        InstalledStarter installed = installedRepository.findByOrgKeyAndStarterId(orgKey, starterId)
                .orElseThrow(() -> new StarterNotFoundException("Starter '" + starterId + "' is not installed in '" + orgKey + "'."));
        // A common is installed the replacing way (it owns its organization) yet exports like a domain starter (design §13).
        boolean common = CommonKeys.isCommonId(starterId) && orgKey.equals(starterId);
        if (!installed.isDomainStarter() && !common) {
            throw new ExportRefusedException("export.not-a-domain-starter", "Starter '" + starterId + "' was installed the "
                    + "replacing way and carries an application of its own; export the whole organization instead.");
        }
        byte[] installedZip = installer.download(starterId, installed.getVersion(), false);
        StarterBundle original = read(installedZip);
        String version = proposedVersion(installed.getVersion(), requestedVersion);
        Collected collected = inReadOnlyTransaction(() -> collect(orgKey,
                Selection.starter(original.manifest().keyPrefix(), provenanceKeys(orgKey, starterId))));
        Optional<RecordExportPort.RecordExport> records = inReadOnlyTransaction(() -> ownedRecords(orgKey, starterId));
        Carried carried = carry(original, collected, records.isPresent());
        Map<String, List<String>> contents = new LinkedHashMap<>(collected.contents());
        contents.putAll(carried.contents());
        Map<String, byte[]> files = new LinkedHashMap<>(collected.files());
        files.putAll(carried.files());
        List<String> warnings = new ArrayList<>();
        List<ExportReport.FileEntry> generated = new ArrayList<>();
        records.ifPresent(owned -> {
            files.put(RECORDS_PATH, owned.yaml());
            contents.put(ContentGroups.RECORDS, List.of(RECORDS_PATH));
            generated.add(new ExportReport.FileEntry(RECORDS_PATH, "records"));
            owned.missing().forEach(key -> warnings.add("The record '" + key.replace('\u0001', ' ')
                    + "' the starter wrote is no longer in the organization, so it is not in the export."));
        });
        List<String> migrations = null;
        if (notNewer(version, installed.getVersion())) {
            warnings.add("Version " + version + " is not newer than the installed " + installed.getVersion()
                    + "; a published version is immutable, so CI refuses changed content under it.");
        } else {
            Optional<MigrationFile> migration = inReadOnlyTransaction(() ->
                    migration(orgKey, installed, original, version, provenanceKeys(orgKey, starterId), warnings));
            if (migration.isPresent()) {
                String path = MigrationFile.pathOf(installed.getVersion(), version);
                files.put(path, migration.get().toYaml());
                migrations = new ArrayList<>(original.manifest().migrations());
                migrations.add(path);
                generated.add(new ExportReport.FileEntry(path, "migration"));
            }
        }
        byte[] manifest = ExportManifests.forStarter(manifestOf(installedZip), version, contents, migrations);
        return finish(STARTER_SCOPE + starterId, starterId, version, manifest, files, collected, carried.paths(), generated, warnings);
    }

    /**
     * The migration from the installed version to {@code version}: the steps the workbench's releases ran since the
     * install or last upgrade (§12.6), in release order, only those on this starter's definitions, and not those the
     * migration into the installed version brought, which the organization ran already. A step a later release made
     * pointless is kept: it does no harm, and the author may remove it. Empty when the host keeps no history or no step
     * is left.
     */
    private Optional<MigrationFile> migration(String orgKey, InstalledStarter installed, StarterBundle original, String version,
                                              Map<String, Set<String>> installedKeys, List<String> warnings) {
        ReleasedMigrationSteps released = history == null ? null : history.getIfAvailable();
        if (released == null) {
            return Optional.empty();
        }
        String prefix = original.manifest().keyPrefix() + "-";
        Set<String> alreadyRun = stepsInto(original, installed.getVersion());
        List<MigrationStep> steps = released.appliedSince(orgKey, installed.getInstalledAt() == null ? java.time.Instant.EPOCH : installed.getInstalledAt()).stream()
                .filter(step -> installedKeys.getOrDefault(step.kind(), Set.of()).contains(step.key()) || step.key().startsWith(prefix))
                .filter(step -> !alreadyRun.contains(identity(step)))
                .toList();
        if (steps.isEmpty()) {
            return Optional.empty();
        }
        warnings.add(steps.size() + " migration step(s) from the releases since " + installed.getVersion()
                + " are written to the migration; review them before committing.");
        return Optional.of(new MigrationFile(installed.getVersion(), version, steps));
    }

    /** The steps of the migration file into {@code version}, which the organization ran when it upgraded to it. */
    private static Set<String> stepsInto(StarterBundle original, String version) {
        Set<String> identities = new LinkedHashSet<>();
        for (String path : original.manifest().migrations()) {
            Optional<String[]> versions = MigrationFile.versionsOf(path);
            if (versions.isPresent() && versions.get()[1].equals(version) && original.file(path) != null) {
                MigrationFile.read(path, original.file(path)).steps().forEach(step -> identities.add(identity(step)));
            }
        }
        return identities;
    }

    private static String identity(MigrationStep step) {
        return String.join("|", step.kind(), step.key(), step.operation(), String.valueOf(step.subject()),
                String.valueOf(new java.util.TreeMap<>(step.parameters())));
    }

    /**
     * One read-only transaction around everything read from the organization, so the kinds agree with each other, and
     * none around the registry download or the zip: a database connection is not held across an HTTP call.
     */
    private <T> T inReadOnlyTransaction(Supplier<T> work) {
        return readOnly.execute(status -> work.get());
    }

    private static boolean notNewer(String version, String installed) {
        return StarterVersions.compare(version, installed) <= 0;
    }

    private Result finish(String scope, String id, String version, byte[] manifest, Map<String, byte[]> files,
                          Collected collected, List<String> carriedPaths, List<String> extraWarnings) {
        return finish(scope, id, version, manifest, files, collected, carriedPaths, List.of(), extraWarnings);
    }

    private Result finish(String scope, String id, String version, byte[] manifest, Map<String, byte[]> files,
                          Collected collected, List<String> carriedPaths, List<ExportReport.FileEntry> generated,
                          List<String> extraWarnings) {
        byte[] zip = BundleWriter.write(manifest, files);
        List<String> warnings = new ArrayList<>(collected.warnings());
        warnings.addAll(extraWarnings);
        checkImportable(zip, warnings);
        List<ExportReport.FileEntry> entries = new ArrayList<>(collected.entries());
        carriedPaths.forEach(path -> entries.add(new ExportReport.FileEntry(path, "carried")));
        entries.addAll(generated);
        ExportReport report = new ExportReport(scope, id, version, entries, collected.notReleased(), carriedPaths, warnings);
        return new Result(zip, id + "-" + version + ".zip", report);
    }

    /** The checks an import makes of the bundle itself, so that what cannot be imported is not handed out. */
    private void checkImportable(byte[] zip, List<String> warnings) {
        StarterBundle bundle = read(zip);
        List<String> problems = keyPrefixRules.check(bundle).stream()
                .map(error -> error.file() + ": " + error.message()).toList();
        if (!problems.isEmpty()) {
            throw new ExportRefusedException("export.invalid", "The export would not import: " + String.join(" ", problems));
        }
        if (bundle.files().isEmpty()) {
            warnings.add("The export holds no definitions.");
        }
    }

    private StarterBundle read(byte[] zip) {
        try {
            return reader.read(new ByteArrayInputStream(zip));
        } catch (BundleRejectedException e) {
            throw new ExportRefusedException("export.invalid", "The export would not import: " + e.getMessage());
        }
    }

    private static String proposedVersion(String installedVersion, String requested) {
        if (requested != null && !requested.isBlank()) {
            return requested.trim();
        }
        try {
            return StarterVersions.nextPatch(installedVersion);
        } catch (IllegalArgumentException e) {
            throw new ExportRefusedException("export.no-next-version",
                    "Name the version: '" + installedVersion + "' has no obvious next version.");
        }
    }

    private Map<String, Set<String>> provenanceKeys(String orgKey, String starterId) {
        return provenanceRepository.findByOrgKeyAndStarterId(orgKey, starterId).stream()
                .collect(Collectors.groupingBy(DefinitionProvenance::getKind,
                        Collectors.mapping(DefinitionProvenance::getKey, Collectors.toSet())));
    }

    /** Asks every participant, in import order, for the files of the keys the scope selects. */
    private Collected collect(String orgKey, Selection selection) {
        Collected collected = new Collected();
        Set<String> owners = new LinkedHashSet<>();
        for (DefinitionImportParticipant participant : participants.inOrder()) {
            if (!selection.includes(participant.kind())) {
                continue;
            }
            if (!participant.supportsExport()) {
                collected.unsupported.add(participant.kind());
                continue;
            }
            // The group is the export's even when nothing is left in it: a copy of the installed bundle's files would
            // bring back what the designers deleted.
            ContentGroups.groupOf(participant.kind()).ifPresent(collected.exported::add);
            Set<String> keys = selection.keys(participant.kind(), participant.allKeys(orgKey), owners);
            if (!keys.isEmpty()) {
                ExportResult result = participant.export(orgKey, keys);
                collected.add(participant.kind(), result);
                rememberOwners(participant.kind(), keys, result, owners);
            }
        }
        return collected;
    }

    /** Translations and assets belong to the modules and apps that were exported: an owner left out takes them with it. */
    private static void rememberOwners(String kind, Set<String> keys, ExportResult result, Set<String> owners) {
        String prefix = DefinitionKinds.MODULE.equals(kind) ? "modules/" : DefinitionKinds.APP.equals(kind) ? "apps/" : null;
        if (prefix != null) {
            keys.stream().filter(key -> !result.notReleased().contains(key)).forEach(key -> owners.add(prefix + key));
        }
    }

    /**
     * Files of the installed bundle that nothing in the organization can rewrite: the icon, the earlier migrations, and
     * every group of the manifest that no participant here exports (seed records, a kind this deployment lacks).
     */
    private Carried carry(StarterBundle original, Collected collected, boolean recordsWritten) {
        Carried carried = new Carried();
        for (Map.Entry<String, List<String>> group : original.manifest().contents().entrySet()) {
            boolean replacedByRecords = recordsWritten && ContentGroups.RECORDS.equals(group.getKey());
            if (!collected.exported.contains(group.getKey()) && !replacedByRecords) {
                carried.addGroup(group.getKey(), group.getValue(), original);
            }
        }
        carried.addFiles(original.manifest().migrations(), original);
        if (original.manifest().icon() != null) {
            carried.addFiles(List.of(original.manifest().icon()), original);
        }
        return carried;
    }

    /**
     * The records a starter's export writes from what the starter wrote: the records it tracks, as they are stored now. Empty
     * for a starter installed before records were tracked, which has no rows: its installed records are carried unchanged.
     */
    private Optional<RecordExportPort.RecordExport> ownedRecords(String orgKey, String starterId) {
        RecordProvenancePort tracked = recordProvenance == null ? null : recordProvenance.getIfAvailable();
        RecordExportPort exporter = recordExport == null ? null : recordExport.getIfAvailable();
        if (tracked == null || exporter == null) {
            return Optional.empty();
        }
        Set<String> keys = tracked.baselineOf(orgKey, starterId).keySet();
        return keys.isEmpty() ? Optional.empty() : Optional.of(exporter.exportRecords(orgKey, keys));
    }

    private static byte[] manifestOf(byte[] zip) {
        try (ZipInputStream input = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry entry;
            while ((entry = input.getNextEntry()) != null) {
                if (BundleReader.MANIFEST.equals(entry.getName())) {
                    return input.readAllBytes();
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Unable to read the installed bundle", e);
        }
        throw new IllegalStateException("The installed bundle has no " + BundleReader.MANIFEST);
    }

    /** Which keys of each kind a scope exports. */
    private interface Selection {

        boolean includes(String kind);

        Set<String> keys(String kind, Set<String> all, Set<String> owners);

        static Selection organization() {
            return new Selection() {
                @Override
                public boolean includes(String kind) {
                    return true;
                }

                @Override
                public Set<String> keys(String kind, Set<String> all, Set<String> owners) {
                    return ownedOrAll(kind, all, owners);
                }
            };
        }

        /**
         * A domain starter carries no application. A definition is the starter's when its install wrote it (provenance)
         * or when it was added under the starter's key prefix; a definition the organization no longer holds is not
         * listed, so a deletion is not mistaken for "never released".
         */
        static Selection starter(String keyPrefix, Map<String, Set<String>> installedKeys) {
            return new Selection() {
                @Override
                public boolean includes(String kind) {
                    return !DefinitionKinds.APP.equals(kind);
                }

                @Override
                public Set<String> keys(String kind, Set<String> all, Set<String> owners) {
                    if (isOwned(kind)) {
                        return ownedOrAll(kind, all, owners);
                    }
                    Set<String> installed = installedKeys.getOrDefault(kind, Set.of());
                    return all.stream()
                            .filter(key -> installed.contains(key) || key.startsWith(keyPrefix + "-"))
                            .collect(Collectors.toCollection(LinkedHashSet::new));
                }
            };
        }

        private static boolean isOwned(String kind) {
            return DefinitionKinds.TRANSLATION.equals(kind) || DefinitionKinds.ASSET.equals(kind);
        }

        private static Set<String> ownedOrAll(String kind, Set<String> all, Set<String> owners) {
            if (!isOwned(kind)) {
                return all;
            }
            return all.stream()
                    .filter(key -> owners.stream().anyMatch(owner -> key.startsWith(owner + "/")))
                    .collect(Collectors.toCollection(LinkedHashSet::new));
        }
    }

    /** What the participants wrote, by kind, in import order. */
    private static final class Collected {
        private final Map<String, List<ExportedFile>> byKind = new LinkedHashMap<>();
        private final List<ExportReport.LeftOut> notReleased = new ArrayList<>();
        private final Set<String> unsupported = new LinkedHashSet<>();
        private final Set<String> exported = new LinkedHashSet<>();

        void add(String kind, ExportResult result) {
            byKind.put(kind, result.files());
            result.notReleased().stream().sorted().forEach(key -> notReleased.add(new ExportReport.LeftOut(kind, key)));
        }

        /** Group to paths, in the order the participant wrote them: a rule after the rule it extends. */
        Map<String, List<String>> contents() {
            Map<String, List<String>> contents = new LinkedHashMap<>();
            byKind.forEach((kind, files) -> ContentGroups.groupOf(kind).ifPresent(group -> {
                if (!files.isEmpty()) {
                    contents.put(group, files.stream().map(ExportedFile::path).toList());
                }
            }));
            return contents;
        }

        Map<String, byte[]> files() {
            Map<String, byte[]> files = new LinkedHashMap<>();
            byKind.values().forEach(list -> list.forEach(file -> files.put(file.path(), file.content())));
            return files;
        }

        List<ExportReport.FileEntry> entries() {
            List<ExportReport.FileEntry> entries = new ArrayList<>();
            byKind.forEach((kind, files) -> files.forEach(file -> entries.add(new ExportReport.FileEntry(file.path(), kind))));
            return entries;
        }

        List<ExportReport.LeftOut> notReleased() {
            return notReleased;
        }

        List<String> warnings() {
            return unsupported.stream()
                    .map(kind -> "The " + kind + " definitions cannot be exported by this deployment, so they are not in the file.")
                    .toList();
        }
    }

    /** Files copied from the installed bundle, with the groups they belong to. */
    private static final class Carried {
        private final Map<String, List<String>> groups = new LinkedHashMap<>();
        private final Map<String, byte[]> files = new HashMap<>();
        private final List<String> paths = new ArrayList<>();

        void addGroup(String group, List<String> groupPaths, StarterBundle original) {
            groups.put(group, groupPaths);
            addFiles(groupPaths, original);
        }

        void addFiles(List<String> filePaths, StarterBundle original) {
            for (String path : filePaths) {
                byte[] content = original.file(path);
                if (content != null && files.putIfAbsent(path, content) == null) {
                    paths.add(path);
                }
            }
        }

        Map<String, List<String>> contents() {
            return groups;
        }

        Map<String, byte[]> files() {
            return files;
        }

        List<String> paths() {
            return paths;
        }
    }
}
