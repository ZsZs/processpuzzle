package com.processpuzzle.starter.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.processpuzzle.core.definition.DefinitionImportParticipant;
import com.processpuzzle.core.definition.DefinitionKinds;
import com.processpuzzle.core.definition.DefinitionRemoval;
import com.processpuzzle.core.definition.ImportedItem;
import com.processpuzzle.core.definition.MigrationStepQueue;
import com.processpuzzle.core.definition.ParticipantResult;
import com.processpuzzle.core.definition.PendingChange;
import com.processpuzzle.core.definition.ReleasePreview;
import com.processpuzzle.core.definition.ReleaseProblem;
import com.processpuzzle.core.tenancy.OrganizationAccessDeniedException;
import com.processpuzzle.core.tenancy.OrganizationAccessPolicy;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import com.processpuzzle.starter.StarterProperties;
import com.processpuzzle.starter.bundle.BundleReader;
import com.processpuzzle.starter.bundle.TestBundles;
import com.processpuzzle.starter.domain.DefinitionProvenance;
import com.processpuzzle.starter.domain.DefinitionProvenanceRepository;
import com.processpuzzle.starter.domain.InstalledStarter;
import com.processpuzzle.starter.domain.InstalledStarterRepository;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Import into the draft over real repositories and a participant whose store rolls back with the transaction: what each
 * definition of the file becomes, what a dry run leaves, what refuses an import and what discarding changes.
 */
@DataJpaTest(showSql = false)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@EntityScan("com.processpuzzle.starter.domain")
@EnableJpaRepositories("com.processpuzzle.starter.domain")
class ImportDefinitionsTest {

    @Configuration
    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestConfig {
    }

    private static final String ORG = "acme";
    private static final String STARTER_MANIFEST = """
            manifestVersion: 3
            id: inv
            name: Inventory
            version: 0.1.4
            description: Stock and locations.
            category: logistics
            definitionSchemaVersion: 1
            keyPrefix: inv
            contents:
              entities:
                - entities/all.yaml
            integrity:
              algorithm: sha256
              files: {}
            """;

    @Autowired
    private DefinitionProvenanceRepository provenanceRepository;
    @Autowired
    private InstalledStarterRepository installedRepository;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private final List<String> calls = new ArrayList<>();
    private OrganizationAccessPolicy policy;
    private DraftParticipant entities;
    private DraftParticipant rules;
    private ReleasePreview preview;
    private MigrationStepQueue queue;
    private ImportDefinitions importer;

    @BeforeEach
    void setUp() {
        provenanceRepository.deleteAll();
        installedRepository.deleteAll();
        policy = mock(OrganizationAccessPolicy.class);
        entities = new DraftParticipant(DefinitionKinds.ENTITY, DefinitionKinds.ENTITY_ORDER, calls);
        rules = new DraftParticipant(DefinitionKinds.RULE, DefinitionKinds.RULE_ORDER, calls);
        preview = mock(ReleasePreview.class);
        queue = mock(MigrationStepQueue.class);
        StaticListableBeanFactory factory = new StaticListableBeanFactory();
        factory.addBean("entities", entities);
        factory.addBean("rules", rules);
        ImportParticipants all = new ImportParticipants(factory.getBeanProvider(DefinitionImportParticipant.class),
                factory.getBeanProvider(com.processpuzzle.core.definition.InstanceDataProbe.class));
        importer = new ImportDefinitions(new OrganizationGuard(provider(policy)), new BundleReader(new StarterProperties()), all,
                new KeyPrefixRules(all), provenanceRepository, installedRepository, provider(preview), provider(queue),
                transactionManager);
    }

    // ---- the organization ----------------------------------------------------------------------------------------

    @Test
    void whatTheFileHoldsBecomesTheDraftAndWhatIsMissingFromItIsRemoved() {
        entities.hold("same", "1").hold("changed", "1").hold("dropped", "1");

        DraftImportReport report = importer.execute(ORG, organizationFile(Map.of("entities/e.yaml", "same=1\nchanged=2\nnew=1\n")),
                false, false);

        assertThat(report.status()).isEqualTo(DraftImportReport.Status.APPLIED);
        assertThat(report.scope()).isEqualTo("organization");
        assertThat(actions(report)).containsExactlyInAnyOrderEntriesOf(Map.of(
                "entity:same", DraftImportReport.Action.UNCHANGED, "entity:changed", DraftImportReport.Action.REPLACE,
                "entity:new", DraftImportReport.Action.ADD, "entity:dropped", DraftImportReport.Action.REMOVE));
        assertThat(entities.drafts()).containsExactlyInAnyOrderEntriesOf(Map.of("same", "1", "changed", "2", "new", "1"));
        // the probe writes everything to compare; the real pass writes only what differed
        assertThat(calls).containsExactly("entity:only:same,changed,new", "entity:only:changed,new");
    }

    @Test
    void aKindThatIsMissingFromTheFileHasItsDraftsRemoved() {
        entities.hold("e", "1");
        rules.hold("r", "1");

        DraftImportReport report = importer.execute(ORG, organizationFile(Map.of("entities/e.yaml", "e=1\n")), false, false);

        assertThat(actions(report)).containsEntry("rule:r", DraftImportReport.Action.REMOVE);
        assertThat(rules.drafts()).isEmpty();
    }

    @Test
    void aDryRunReportsTheSameAndLeavesTheDraftsAsTheyWere() {
        entities.hold("changed", "1").hold("dropped", "1");
        when(preview.problemsAfter(ORG)).thenReturn(List.of(ReleaseProblem.error("entity", "changed", "x.y", "attribute lost")));

        DraftImportReport report = importer.execute(ORG, organizationFile(Map.of("entities/e.yaml", "changed=2\nnew=1\n")), true, false);

        assertThat(report.status()).isEqualTo(DraftImportReport.Status.WOULD_APPLY);
        assertThat(actions(report)).containsOnlyKeys("entity:changed", "entity:new", "entity:dropped");
        assertThat(report.releaseProblems()).extracting(DraftImportReport.Problem::message).containsExactly("attribute lost");
        assertThat(entities.drafts()).containsExactlyInAnyOrderEntriesOf(Map.of("changed", "1", "dropped", "1"));
    }

    @Test
    void aDefinitionSomethingStillDependsOnStaysAndSaysWhy() {
        entities.hold("kept", "1");
        entities.refusals.put("kept", "a rule refers to it");

        DraftImportReport report = importer.execute(ORG, organizationFile(Map.of()), false, false);

        assertThat(report.items()).singleElement().satisfies(item -> {
            assertThat(item.action()).isEqualTo(DraftImportReport.Action.KEEP_IN_USE);
            assertThat(item.note()).contains("a rule refers to it");
        });
        assertThat(entities.drafts()).containsKey("kept");
    }

    // ---- unreleased work -----------------------------------------------------------------------------------------

    @Test
    void unreleasedDraftsInTheScopeRefuseTheImportAndAreListed() {
        entities.hold("changed", "1");
        when(preview.pendingChanges(ORG)).thenReturn(List.of(
                new PendingChange("entity", "changed", PendingChange.Change.CHANGED, "{}")));

        assertThatThrownBy(() -> importer.execute(ORG, organizationFile(Map.of("entities/e.yaml", "changed=2\n")), false, false))
                .isInstanceOfSatisfying(DraftImportRefusedException.class, e -> {
                    assertThat(e.getReason()).isEqualTo(DraftImportRefusedException.Reason.PENDING_DRAFTS);
                    assertThat(e.getReport().pendingDrafts()).extracting(DraftImportReport.Pending::key).containsExactly("changed");
                });
        assertThat(entities.drafts()).containsEntry("changed", "1");
    }

    @Test
    void queuedMigrationStepsRefuseTheImportToo() {
        when(preview.pendingSteps(ORG)).thenReturn(2);

        assertThatThrownBy(() -> importer.execute(ORG, organizationFile(Map.of()), false, false))
                .isInstanceOfSatisfying(DraftImportRefusedException.class, e ->
                        assertThat(e.getReport().pendingDrafts()).extracting(DraftImportReport.Pending::kind).containsExactly("migration-steps"));
    }

    @Test
    void discardingLetsTheFileReplaceTheDraftAndReportsWhatWasDiscarded() {
        entities.hold("changed", "draft");
        when(preview.pendingChanges(ORG)).thenReturn(List.of(
                new PendingChange("entity", "changed", PendingChange.Change.CHANGED, "{}")));

        DraftImportReport report = importer.execute(ORG, organizationFile(Map.of("entities/e.yaml", "changed=released\n")), false, true);

        assertThat(entities.drafts()).containsEntry("changed", "released");
        assertThat(report.pendingDrafts()).extracting(DraftImportReport.Pending::key).containsExactly("changed");
    }

    // ---- a starter -----------------------------------------------------------------------------------------------

    @Test
    void aStarterFileOnlyTouchesTheDefinitionsOfThatStarter() {
        installStarter();
        provenance("entity", "inv-a");
        provenance("entity", "inv-gone");
        entities.hold("inv-a", "1").hold("inv-gone", "1").hold("mine", "1");
        when(preview.pendingChanges(ORG)).thenReturn(List.of(
                new PendingChange("entity", "mine", PendingChange.Change.CHANGED, "{}")));

        DraftImportReport report = importer.execute(ORG, starterFile("inv-a=2\ninv-b=1\n"), false, false);

        assertThat(report.scope()).isEqualTo("starter:inv");
        assertThat(actions(report)).containsExactlyInAnyOrderEntriesOf(Map.of(
                "entity:inv-a", DraftImportReport.Action.REPLACE, "entity:inv-b", DraftImportReport.Action.ADD,
                "entity:inv-gone", DraftImportReport.Action.REMOVE));
        assertThat(entities.drafts()).containsEntry("mine", "1").containsEntry("inv-a", "2").doesNotContainKey("inv-gone");
    }

    @Test
    void aStarterThatIsNotInstalledHasNoScopeToImportInto() {
        assertThatThrownBy(() -> importer.execute(ORG, starterFile("inv-a=1\n"), false, false))
                .isInstanceOfSatisfying(DraftImportRefusedException.class, e -> {
                    assertThat(e.getReason()).isEqualTo(DraftImportRefusedException.Reason.INVALID);
                    assertThat(e.getReport().errors().getFirst().message()).contains("not installed");
                });
    }

    @Test
    void aFileWhoseKeysBreakThePrefixRuleIsRefused() {
        installStarter();

        assertThatThrownBy(() -> importer.execute(ORG, starterFile("elsewhere=1\n"), false, false))
                .isInstanceOfSatisfying(DraftImportRefusedException.class, e ->
                        assertThat(e.getReport().errors().getFirst().message()).contains("key prefix"));
    }

    // ---- refusals ------------------------------------------------------------------------------------------------

    @Test
    void aFileTheParticipantRefusesWritesNothing() {
        entities.hold("a", "1");

        assertThatThrownBy(() -> importer.execute(ORG, organizationFile(Map.of("entities/e.yaml", "a=2\n!no good\n")), false, false))
                .isInstanceOfSatisfying(DraftImportRefusedException.class, e -> {
                    assertThat(e.getReason()).isEqualTo(DraftImportRefusedException.Reason.INVALID);
                    assertThat(e.getReport().errors()).extracting(ImportReport.Error::message).contains("no good");
                });
        assertThat(entities.drafts()).containsEntry("a", "1");
    }

    @Test
    void aStarterBundleThatIsNotADomainStarterIsNotImportedIntoTheDraft() {
        byte[] zip = TestBundles.zip(TestBundles.inventory());

        assertThatThrownBy(() -> importer.execute(ORG, new ByteArrayInputStream(zip), false, false))
                .isInstanceOf(DraftImportRefusedException.class);
    }

    @Test
    void onlyAnAdministratorMayImport() {
        doThrow(new OrganizationAccessDeniedException(ORG)).when(policy).requireAdministration(ORG);

        assertThatThrownBy(() -> importer.execute(ORG, organizationFile(Map.of()), false, false))
                .isInstanceOf(OrganizationAccessDeniedException.class);
    }

    // ---- helpers -------------------------------------------------------------------------------------------------

    private static Map<String, DraftImportReport.Action> actions(DraftImportReport report) {
        Map<String, DraftImportReport.Action> actions = new LinkedHashMap<>();
        report.items().forEach(item -> actions.put(item.kind() + ":" + item.key(), item.action()));
        return actions;
    }

    private static ByteArrayInputStream organizationFile(Map<String, String> files) {
        Map<String, List<String>> contents = new LinkedHashMap<>();
        files.keySet().forEach(path -> contents.computeIfAbsent(path.substring(0, path.indexOf('/')), group -> new ArrayList<>()).add(path));
        Map<String, String> zip = new LinkedHashMap<>();
        zip.put("manifest.yaml", new String(ExportManifests.forOrganization(ORG, contents), StandardCharsets.UTF_8));
        zip.putAll(files);
        return new ByteArrayInputStream(TestBundles.zip(zip));
    }

    private static ByteArrayInputStream starterFile(String entities) {
        return new ByteArrayInputStream(TestBundles.zip(Map.of("manifest.yaml", STARTER_MANIFEST, "entities/all.yaml", entities)));
    }

    private void installStarter() {
        InstalledStarter installed = new InstalledStarter(ORG, "inv");
        installed.recordInstall("0.1.3", Instant.parse("2026-11-01T10:00:00Z"), "alice");
        installed.markDomainStarter();
        installedRepository.save(installed);
    }

    private void provenance(String kind, String key) {
        DefinitionProvenance row = new DefinitionProvenance(ORG, kind, key);
        row.recordImport("inv", "0.1.3", "0".repeat(64), Instant.parse("2026-11-01T10:00:00Z"), "alice");
        provenanceRepository.save(row);
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> provider(T bean) {
        StaticListableBeanFactory factory = new StaticListableBeanFactory();
        factory.addBean("bean", bean);
        return factory.getBeanProvider((Class<T>) bean.getClass());
    }

    /**
     * A participant over an in-memory draft store that rolls back with the transaction, as the database does. A file line
     * is {@code key=content}; the content is the stored form.
     */
    private static final class DraftParticipant implements DefinitionImportParticipant {

        final Map<String, String> store = new LinkedHashMap<>();
        final Map<String, String> refusals = new LinkedHashMap<>();
        private final String kind;
        private final int order;
        private final List<String> calls;
        private Map<String, String> snapshot;

        DraftParticipant(String kind, int order, List<String> calls) {
            this.kind = kind;
            this.order = order;
            this.calls = calls;
        }

        DraftParticipant hold(String key, String content) {
            store.put(key, content);
            return this;
        }

        Map<String, String> drafts() {
            return store;
        }

        @Override
        public String kind() {
            return kind;
        }

        @Override
        public int order() {
            return order;
        }

        @Override
        public boolean supportsUpgrade() {
            return true;
        }

        @Override
        public boolean supportsExport() {
            return true;
        }

        @Override
        public Set<String> allKeys(String orgKey) {
            return new LinkedHashSet<>(store.keySet());
        }

        @Override
        public Set<String> keysIn(String fileName, byte[] yaml) {
            Set<String> keys = new LinkedHashSet<>();
            lines(yaml).forEach(line -> {
                if (!line.startsWith("!")) {
                    keys.add(line.substring(0, line.indexOf('=')));
                }
            });
            return keys;
        }

        @Override
        public ParticipantResult applyOnly(String orgKey, String fileName, byte[] yaml, Set<String> keys) {
            calls.add(kind + ":only:" + String.join(",", keys));
            List<ImportedItem> items = new ArrayList<>();
            for (String line : lines(yaml)) {
                if (line.startsWith("!")) {
                    return ParticipantResult.rejected(List.of(line.substring(1)));
                }
            }
            for (String line : lines(yaml)) {
                String key = line.substring(0, line.indexOf('='));
                if (keys.contains(key)) {
                    remember();
                    items.add(new ImportedItem(key, store.containsKey(key) ? ImportedItem.Action.UPDATE : ImportedItem.Action.CREATE));
                    store.put(key, line.substring(line.indexOf('=') + 1));
                }
            }
            return new ParticipantResult(items, List.of());
        }

        @Override
        public DefinitionRemoval removeDrafts(String orgKey, Set<String> keys) {
            List<String> removed = new ArrayList<>();
            Map<String, String> refused = new LinkedHashMap<>();
            for (String key : keys) {
                if (refusals.containsKey(key)) {
                    refused.put(key, refusals.get(key));
                } else {
                    remember();
                    store.remove(key);
                    removed.add(key);
                }
            }
            return new DefinitionRemoval(removed, refused);
        }

        @Override
        public Map<String, String> fingerprints(String orgKey, Set<String> keys) {
            Map<String, String> result = new LinkedHashMap<>();
            store.forEach((key, content) -> {
                if (keys.contains(key)) {
                    result.put(key, content);
                }
            });
            return result;
        }

        @Override
        public ParticipantResult apply(String orgKey, String fileName, byte[] yaml) {
            throw new UnsupportedOperationException("an import into the draft never replaces a whole file");
        }

        @Override
        public List<String> removeAll(String orgKey) {
            throw new UnsupportedOperationException("an import into the draft never removes everything");
        }

        /** The store as it was before the transaction's first write, put back when the transaction rolls back. */
        private void remember() {
            if (snapshot != null || !TransactionSynchronizationManager.isSynchronizationActive()) {
                return;
            }
            snapshot = new LinkedHashMap<>(store);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        store.clear();
                        store.putAll(snapshot);
                    }
                    snapshot = null;
                }
            });
        }

        private static List<String> lines(byte[] yaml) {
            return new String(yaml, StandardCharsets.UTF_8).lines().filter(line -> !line.isBlank()).map(String::trim).toList();
        }
    }
}
