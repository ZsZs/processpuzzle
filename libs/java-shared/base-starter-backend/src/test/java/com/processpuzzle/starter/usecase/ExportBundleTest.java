package com.processpuzzle.starter.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.processpuzzle.core.definition.DefinitionImportParticipant;
import com.processpuzzle.core.definition.DefinitionKinds;
import com.processpuzzle.core.tenancy.OrganizationAccessDeniedException;
import com.processpuzzle.core.tenancy.OrganizationAccessPolicy;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import com.processpuzzle.starter.StarterProperties;
import com.processpuzzle.starter.bundle.BundleReader;
import com.processpuzzle.starter.bundle.StarterBundle;
import com.processpuzzle.starter.bundle.TestBundles;
import com.processpuzzle.starter.domain.DefinitionProvenance;
import com.processpuzzle.starter.domain.DefinitionProvenanceRepository;
import com.processpuzzle.starter.domain.InstalledStarter;
import com.processpuzzle.starter.domain.InstalledStarterRepository;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The export over real repositories, with participants faked: which keys a scope selects, what is carried from the
 * installed bundle, what the manifest says, and that the zip reads back through the importer's own {@link BundleReader}.
 */
@DataJpaTest(showSql = false)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@EntityScan("com.processpuzzle.starter.domain")
@EnableJpaRepositories("com.processpuzzle.starter.domain")
class ExportBundleTest {

    @Configuration
    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestConfig {
    }

    private static final String ORG = "acme";
    private static final String INSTALLED_MANIFEST = """
            manifestVersion: 3
            id: inv
            name: Inventory
            version: 0.1.3
            description: Stock and locations.
            category: logistics
            tags: [stock, warehouse]
            author: ProcessPuzzle
            icon: icon.svg
            definitionSchemaVersion: 1
            keyPrefix: inv
            locales: [en, de]
            migrations:
              - migrations/0.1.2-to-0.1.3.yaml
            mounts:
              - moduleKey: inv-main
                basePath: stock
                nav: { icon: inventory, labelKey: module.name }
            contents:
              entities:
                - entities/inv-item.yaml
              rules:
                - rules/inv-rule.yaml
              modules:
                - modules/inv-main.yaml
              records:
                - seed/units.yaml
            integrity:
              algorithm: sha256
              files: {}
            """;

    @Autowired
    private DefinitionProvenanceRepository provenanceRepository;
    @Autowired
    private InstalledStarterRepository installedRepository;
    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    private final List<String> calls = new ArrayList<>();
    private final ObjectMapper yaml = new ObjectMapper(new YAMLFactory());
    private OrganizationAccessPolicy policy;
    private ExportableParticipant entities;
    private ExportableParticipant rules;
    private ExportableParticipant modules;
    private ExportableParticipant apps;
    private ExportableParticipant translations;
    private InstallStarter installer;
    private ExportBundle exporter;

    @BeforeEach
    void setUp() {
        provenanceRepository.deleteAll();
        installedRepository.deleteAll();
        policy = mock(OrganizationAccessPolicy.class);
        entities = new ExportableParticipant(DefinitionKinds.ENTITY, DefinitionKinds.ENTITY_ORDER, calls);
        rules = new ExportableParticipant(DefinitionKinds.RULE, DefinitionKinds.RULE_ORDER, calls);
        modules = new ExportableParticipant(DefinitionKinds.MODULE, DefinitionKinds.MODULE_ORDER, calls);
        apps = new ExportableParticipant(DefinitionKinds.APP, DefinitionKinds.APP_ORDER, calls);
        translations = new ExportableParticipant(DefinitionKinds.TRANSLATION, DefinitionKinds.TRANSLATION_ORDER, calls);
        installer = mock(InstallStarter.class);
        exporter = exporterFor(entities, rules, modules, apps, translations);
    }

    private ExportBundle exporterFor(DefinitionImportParticipant... participants) {
        StaticListableBeanFactory factory = new StaticListableBeanFactory();
        int index = 0;
        for (DefinitionImportParticipant participant : participants) {
            factory.addBean("participant" + index++, participant);
        }
        ImportParticipants all = new ImportParticipants(factory.getBeanProvider(DefinitionImportParticipant.class),
                factory.getBeanProvider(com.processpuzzle.core.definition.InstanceDataProbe.class));
        return new ExportBundle(new OrganizationGuard(provider(policy)), installedRepository, provenanceRepository, all,
                installer, new BundleReader(new StarterProperties()), new KeyPrefixRules(all), transactionManager);
    }

    // ---- a starter ---------------------------------------------------------------------------------------------

    @Test
    void aStarterExportHoldsWhatItsInstallWroteAndWhatWasAddedUnderItsPrefix() throws IOException {
        installStarter("0.1.3", true);
        provenance("entity", "inv-item");
        provenance("rule", "inv-rule");
        provenance("module", "inv-main");
        entities.released("inv-item", "inv-box", "elsewhere-thing");
        rules.released("inv-rule");
        modules.released("inv-main");

        ExportBundle.Result result = exporter.execute(ORG, "starter:inv", null);

        StarterBundle bundle = read(result.zip());
        assertThat(bundle.manifest().contents().get("entities")).containsExactly("entities/inv-box.yaml", "entities/inv-item.yaml");
        assertThat(bundle.manifest().contents().get("rules")).containsExactly("rules/inv-rule.yaml");
        assertThat(bundle.files()).doesNotContainKey("entities/elsewhere-thing.yaml");
        assertThat(result.fileName()).isEqualTo("inv-0.1.4.zip");
    }

    @Test
    void theManifestStartsFromTheInstalledOneAndOnlyRecomputesWhatTheExportKnows() throws IOException {
        installStarter("0.1.3", true);
        entities.released("inv-item");
        rules.released("inv-rule");
        modules.released("inv-main");

        ExportBundle.Result result = exporter.execute(ORG, "starter:inv", null);

        JsonNode manifest = yaml.readTree(manifestText(result.zip()));
        assertThat(manifest.get("version").asText()).isEqualTo("0.1.4");
        assertThat(manifest.get("category").asText()).isEqualTo("logistics");
        assertThat(manifest.get("tags")).extracting(JsonNode::asText).containsExactly("stock", "warehouse");
        assertThat(manifest.get("locales")).extracting(JsonNode::asText).containsExactly("en", "de");
        assertThat(manifest.get("keyPrefix").asText()).isEqualTo("inv");
        assertThat(manifest.get("mounts").get(0).get("moduleKey").asText()).isEqualTo("inv-main");
        assertThat(manifest.get("migrations")).extracting(JsonNode::asText).containsExactly("migrations/0.1.2-to-0.1.3.yaml");
        assertThat(manifest.has("integrity")).isFalse();
    }

    @Test
    void whatNothingCanRewriteIsCarriedFromTheInstalledBundleAndNamed() throws IOException {
        installStarter("0.1.3", true);
        entities.released("inv-item");
        rules.released("inv-rule");
        modules.released("inv-main");

        ExportBundle.Result result = exporter.execute(ORG, "starter:inv", null);

        StarterBundle bundle = read(result.zip());
        assertThat(new String(bundle.file("seed/units.yaml"), StandardCharsets.UTF_8)).isEqualTo("units: [piece]\n");
        assertThat(new String(bundle.file("icon.svg"), StandardCharsets.UTF_8)).isEqualTo("<svg/>");
        assertThat(bundle.file("migrations/0.1.2-to-0.1.3.yaml")).isNotNull();
        assertThat(result.report().carried()).containsExactlyInAnyOrder("seed/units.yaml", "icon.svg", "migrations/0.1.2-to-0.1.3.yaml");
        assertThat(result.report().files()).filteredOn(file -> "carried".equals(file.kind())).hasSize(3);
    }

    @Test
    void aGroupTheDesignersEmptiedIsNotBroughtBackFromTheInstalledBundle() throws IOException {
        installStarter("0.1.3", true);
        entities.released("inv-item");
        modules.released("inv-main");
        // the rule was deleted in the organization: the participant exports nothing for the starter

        ExportBundle.Result result = exporter.execute(ORG, "starter:inv", null);

        StarterBundle bundle = read(result.zip());
        assertThat(bundle.manifest().contents()).doesNotContainKey("rules");
        assertThat(bundle.files()).doesNotContainKey("rules/inv-rule.yaml");
        assertThat(result.report().carried()).doesNotContain("rules/inv-rule.yaml");
    }

    @Test
    void aDefinitionThatWasNeverReleasedIsNamedNotWritten() throws IOException {
        installStarter("0.1.3", true);
        provenance("entity", "inv-item");
        entities.released("inv-item");
        entities.draftOnly.add("inv-new");
        modules.released("inv-main");

        ExportBundle.Result result = exporter.execute(ORG, "starter:inv", null);

        assertThat(result.report().notReleased()).containsExactly(new ExportReport.LeftOut("entity", "inv-new"));
        assertThat(read(result.zip()).files()).doesNotContainKey("entities/inv-new.yaml");
    }

    @Test
    void aDefinitionTheOrganizationNoLongerHoldsIsNotReportedAsUnreleased() throws IOException {
        installStarter("0.1.3", true);
        provenance("entity", "inv-gone");
        entities.released("inv-item");
        modules.released("inv-main");

        ExportBundle.Result result = exporter.execute(ORG, "starter:inv", null);

        assertThat(result.report().notReleased()).isEmpty();
    }

    @Test
    void aKindThatCannotBeExportedIsCarriedAsItWasAndWarnedAbout() throws IOException {
        installStarter("0.1.3", true);
        rules.exportable = false;
        entities.released("inv-item");
        modules.released("inv-main");

        ExportBundle.Result result = exporter.execute(ORG, "starter:inv", null);

        assertThat(read(result.zip()).manifest().contents().get("rules")).containsExactly("rules/inv-rule.yaml");
        assertThat(result.report().carried()).contains("rules/inv-rule.yaml");
        assertThat(result.report().warnings()).anyMatch(warning -> warning.contains("rule"));
    }

    @Test
    void translationsOfAModuleThatWasNotExportedStayOut() throws IOException {
        installStarter("0.1.3", true);
        modules.released("inv-main");
        modules.draftOnly.add("inv-draft");
        translations.released("modules/inv-main/en", "modules/inv-draft/en");

        ExportBundle.Result result = exporter.execute(ORG, "starter:inv", null);

        assertThat(read(result.zip()).manifest().contents().get("translations")).containsExactly("translations/modules/inv-main/en.json");
    }

    @Test
    void theVersionIsTheOneAskedForOrTheNextPatch() throws IOException {
        installStarter("0.1.3", true);
        modules.released("inv-main");

        assertThat(exporter.execute(ORG, "starter:inv", "2.0.0").report().version()).isEqualTo("2.0.0");
        assertThat(exporter.execute(ORG, "starter:inv", " ").report().version()).isEqualTo("0.1.4");
        assertThat(exporter.execute(ORG, "starter:inv", "0.1.3").report().warnings()).anyMatch(warning -> warning.contains("not newer"));
    }

    @Test
    void aVersionWithNoObviousSuccessorMustBeNamed() {
        installStarter("0.1.3-beta", true);

        assertThatThrownBy(() -> exporter.execute(ORG, "starter:inv", null))
                .isInstanceOfSatisfying(ExportRefusedException.class, e -> assertThat(e.getCode()).isEqualTo("export.no-next-version"));
    }

    @Test
    void aStarterThatIsNotInstalledIsNotFound() {
        assertThatThrownBy(() -> exporter.execute(ORG, "starter:inv", null)).isInstanceOf(StarterNotFoundException.class);
    }

    @Test
    void aStarterInstalledTheReplacingWayIsRefusedWithAPointerToTheOrganizationExport() {
        installStarter("0.1.3", false);

        assertThatThrownBy(() -> exporter.execute(ORG, "starter:inv", null))
                .isInstanceOfSatisfying(ExportRefusedException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("export.not-a-domain-starter");
                    assertThat(e.getMessage()).contains("organization");
                });
    }

    @Test
    void aDefinitionOutsideTheKeyPrefixIsRefusedBeforeItIsHandedOut() {
        installStarter("0.1.3", true);
        provenance("entity", "foreign-item");
        entities.released("foreign-item");
        modules.released("inv-main");

        assertThatThrownBy(() -> exporter.execute(ORG, "starter:inv", null))
                .isInstanceOfSatisfying(ExportRefusedException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("export.invalid");
                    assertThat(e.getMessage()).contains("foreign-item");
                });
    }

    @Test
    void theOrganizationIsReadInAReadOnlyTransactionAndTheRegistryOutsideOne() {
        installStarter("0.1.3", true);
        byte[] installedZip = installer.download("inv", "0.1.3", false);
        boolean[] downloadedInTransaction = new boolean[1];
        when(installer.download("inv", "0.1.3", false)).thenAnswer(call -> {
            downloadedInTransaction[0] = org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive();
            return installedZip;
        });
        entities.released("inv-item");
        modules.released("inv-main");

        exporter.execute(ORG, "starter:inv", null);

        assertThat(downloadedInTransaction[0]).as("the download holds no database transaction").isFalse();
        assertThat(entities.exportedInReadOnlyTransaction).as("the definitions are read in a read-only transaction").isTrue();
    }

    @Test
    void theSameDefinitionsGiveTheSameBytes() {
        installStarter("0.1.3", true);
        entities.released("inv-item", "inv-box");
        rules.released("inv-rule");
        modules.released("inv-main");

        assertThat(exporter.execute(ORG, "starter:inv", null).zip()).isEqualTo(exporter.execute(ORG, "starter:inv", null).zip());
    }

    // ---- an organization ---------------------------------------------------------------------------------------

    @Test
    void anOrganizationExportHoldsEverythingAsAnExportKindManifestThatReadsBack() throws IOException {
        entities.released("a-thing", "b-thing");
        modules.released("m-one");
        apps.released("app");
        translations.released("modules/m-one/en", "apps/app/en");

        ExportBundle.Result result = exporter.execute(ORG, "organization", null);

        StarterBundle bundle = read(result.zip());
        assertThat(bundle.manifest().isExport()).isTrue();
        assertThat(bundle.manifest().scope()).isEqualTo("organization");
        assertThat(bundle.manifest().id()).isEqualTo("export-acme");
        assertThat(bundle.manifest().effectiveVersion()).isEqualTo(2);
        // The groups are sorted by name; the importer orders them by kind, so only the order inside a group matters.
        assertThat(bundle.manifest().contents().keySet()).containsExactlyInAnyOrder("entities", "modules", "apps", "translations");
        assertThat(bundle.manifest().contents().get("translations"))
                .containsExactly("translations/apps/app/en.json", "translations/modules/m-one/en.json");
        assertThat(result.fileName()).isEqualTo("export-acme-0.0.0.zip");
    }

    @Test
    void anOrganizationExportIsTheSameBytesEachTime() {
        entities.released("a-thing");
        modules.released("m-one");

        assertThat(exporter.execute(ORG, "organization", null).zip()).isEqualTo(exporter.execute(ORG, "organization", null).zip());
    }

    @Test
    void anEmptyOrganizationExportSaysSo() {
        ExportBundle.Result result = exporter.execute(ORG, "organization", null);

        assertThat(result.report().files()).isEmpty();
        assertThat(result.report().warnings()).contains("The export holds no definitions.");
    }

    // ---- who may, and what is a scope --------------------------------------------------------------------------

    @Test
    void onlyAnAdministratorMayExport() {
        doThrow(new OrganizationAccessDeniedException(ORG)).when(policy).requireAdministration(ORG);

        assertThatThrownBy(() -> exporter.execute(ORG, "organization", null)).isInstanceOf(OrganizationAccessDeniedException.class);
    }

    @Test
    void aScopeThatIsNeitherIsRefused() {
        for (String scope : new String[] {null, "", "everything", "starter:", "Organization"}) {
            assertThatThrownBy(() -> exporter.execute(ORG, scope, null))
                    .isInstanceOfSatisfying(ExportRefusedException.class, e -> assertThat(e.getCode()).isEqualTo("export.bad-scope"));
        }
    }

    // ---- helpers -----------------------------------------------------------------------------------------------

    private void installStarter(String version, boolean domainStarter) {
        InstalledStarter installed = new InstalledStarter(ORG, "inv");
        installed.recordInstall(version, Instant.parse("2026-11-01T10:00:00Z"), "alice");
        if (domainStarter) {
            installed.markDomainStarter();
        }
        installedRepository.save(installed);
        Map<String, String> files = new LinkedHashMap<>();
        files.put("manifest.yaml", INSTALLED_MANIFEST.replace("version: 0.1.3", "version: " + version));
        files.put("entities/inv-item.yaml", "inv-item\n");
        files.put("rules/inv-rule.yaml", "inv-rule\n");
        files.put("modules/inv-main.yaml", "inv-main\n");
        files.put("seed/units.yaml", "units: [piece]\n");
        files.put("icon.svg", "<svg/>");
        files.put("migrations/0.1.2-to-0.1.3.yaml", "migration:\n  from: 0.1.2\n  to: 0.1.3\n  steps: []\n");
        when(installer.download("inv", version, false)).thenReturn(TestBundles.zip(files));
    }

    private void provenance(String kind, String key) {
        DefinitionProvenance row = new DefinitionProvenance(ORG, kind, key);
        row.recordImport("inv", "0.1.3", "0".repeat(64), Instant.parse("2026-11-01T10:00:00Z"), "alice");
        provenanceRepository.save(row);
    }

    private StarterBundle read(byte[] zip) {
        return new BundleReader(new StarterProperties()).read(new ByteArrayInputStream(zip));
    }

    private static String manifestText(byte[] zip) throws IOException {
        try (java.util.zip.ZipInputStream input = new java.util.zip.ZipInputStream(new ByteArrayInputStream(zip))) {
            java.util.zip.ZipEntry entry = input.getNextEntry();
            assertThat(entry.getName()).isEqualTo("manifest.yaml");
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> org.springframework.beans.factory.ObjectProvider<T> provider(T bean) {
        StaticListableBeanFactory factory = new StaticListableBeanFactory();
        factory.addBean("bean", bean);
        return factory.getBeanProvider((Class<T>) bean.getClass());
    }

    // ---- the migration from the release history (§12.6) -----------------------------------------------------------

    private static com.processpuzzle.core.definition.MigrationStep step(String key, String subject, String to) {
        return new com.processpuzzle.core.definition.MigrationStep("id-" + subject, "entity", key, "renameAttribute", subject, Map.of("to", to));
    }

    private ExportBundle exporterWithHistory(com.processpuzzle.core.definition.ReleasedMigrationSteps released) {
        StaticListableBeanFactory factory = new StaticListableBeanFactory();
        for (DefinitionImportParticipant participant : List.of(entities, rules, modules, apps, translations)) {
            factory.addBean(participant.kind(), participant);
        }
        ImportParticipants all = new ImportParticipants(factory.getBeanProvider(DefinitionImportParticipant.class),
                factory.getBeanProvider(com.processpuzzle.core.definition.InstanceDataProbe.class));
        return new ExportBundle(new OrganizationGuard(provider(policy)), installedRepository, provenanceRepository, all,
                installer, new BundleReader(new StarterProperties()), new KeyPrefixRules(all), transactionManager, provider(released));
    }

    @Test
    void theStepsOfTheReleasesSinceTheInstallBecomeTheMigrationToTheNextVersion() throws IOException {
        installStarter("0.1.3", true);
        provenance("entity", "inv-item");
        modules.released("inv-main");
        entities.released("inv-item");
        com.processpuzzle.core.definition.ReleasedMigrationSteps released = mock(com.processpuzzle.core.definition.ReleasedMigrationSteps.class);
        when(released.appliedSince(ORG, Instant.parse("2026-11-01T10:00:00Z"))).thenReturn(List.of(
                step("inv-item", "name", "title"), step("elsewhere-thing", "x", "y"), step("inv-box", "size", "width")));

        ExportBundle.Result result = exporterWithHistory(released).execute(ORG, "starter:inv", null);

        StarterBundle bundle = read(result.zip());
        com.processpuzzle.starter.bundle.MigrationFile file = com.processpuzzle.starter.bundle.MigrationFile.read(
                "migrations/0.1.3-to-0.1.4.yaml", bundle.file("migrations/0.1.3-to-0.1.4.yaml"));
        assertThat(file.steps()).extracting(com.processpuzzle.core.definition.MigrationStep::key).containsExactly("inv-item", "inv-box");
        assertThat(file.steps().getFirst().parameters()).containsEntry("to", "title");
        assertThat(bundle.manifest().migrations()).containsExactly("migrations/0.1.2-to-0.1.3.yaml", "migrations/0.1.3-to-0.1.4.yaml");
        assertThat(result.report().files()).contains(new ExportReport.FileEntry("migrations/0.1.3-to-0.1.4.yaml", "migration"));
        assertThat(result.report().warnings()).anyMatch(text -> text.contains("2 migration step(s)"));
    }

    @Test
    void aStepTheMigrationIntoTheInstalledVersionBroughtIsNotWrittenAgain() throws IOException {
        installStarter("0.1.3", true);
        entities.released("inv-item");
        modules.released("inv-main");
        String earlier = "migration:\n  from: 0.1.2\n  to: 0.1.3\n  steps:\n    - kind: entity\n      key: inv-item\n"
                + "      operation: renameAttribute\n      subject: name\n      parameters: { to: title }\n";
        Map<String, String> files = new LinkedHashMap<>();
        files.put("manifest.yaml", INSTALLED_MANIFEST);
        files.put("entities/inv-item.yaml", "inv-item\n");
        files.put("rules/inv-rule.yaml", "inv-rule\n");
        files.put("modules/inv-main.yaml", "inv-main\n");
        files.put("seed/units.yaml", "units: [piece]\n");
        files.put("icon.svg", "<svg/>");
        files.put("migrations/0.1.2-to-0.1.3.yaml", earlier);
        when(installer.download("inv", "0.1.3", false)).thenReturn(TestBundles.zip(files));
        com.processpuzzle.core.definition.ReleasedMigrationSteps released = mock(com.processpuzzle.core.definition.ReleasedMigrationSteps.class);
        when(released.appliedSince(org.mockito.ArgumentMatchers.eq(ORG), org.mockito.ArgumentMatchers.any())).thenReturn(List.of(
                step("inv-item", "name", "title"), step("inv-item", "size", "width")));

        ExportBundle.Result result = exporterWithHistory(released).execute(ORG, "starter:inv", null);

        com.processpuzzle.starter.bundle.MigrationFile file = com.processpuzzle.starter.bundle.MigrationFile.read(
                "migrations/0.1.3-to-0.1.4.yaml", read(result.zip()).file("migrations/0.1.3-to-0.1.4.yaml"));
        assertThat(file.steps()).extracting(com.processpuzzle.core.definition.MigrationStep::subject).containsExactly("size");
    }

    @Test
    void withNoStepsLeftThereIsNoMigrationFile() throws IOException {
        installStarter("0.1.3", true);
        entities.released("inv-item");
        modules.released("inv-main");
        com.processpuzzle.core.definition.ReleasedMigrationSteps released = mock(com.processpuzzle.core.definition.ReleasedMigrationSteps.class);
        when(released.appliedSince(org.mockito.ArgumentMatchers.eq(ORG), org.mockito.ArgumentMatchers.any())).thenReturn(List.of(
                step("elsewhere-thing", "x", "y")));

        ExportBundle.Result result = exporterWithHistory(released).execute(ORG, "starter:inv", null);

        StarterBundle bundle = read(result.zip());
        assertThat(bundle.files()).doesNotContainKey("migrations/0.1.3-to-0.1.4.yaml");
        assertThat(bundle.manifest().migrations()).containsExactly("migrations/0.1.2-to-0.1.3.yaml");
    }

    @Test
    void aVersionThatIsNotNewerGetsNoMigrationBecauseItCouldNotBeNamed() throws IOException {
        installStarter("0.1.3", true);
        entities.released("inv-item");
        modules.released("inv-main");
        com.processpuzzle.core.definition.ReleasedMigrationSteps released = mock(com.processpuzzle.core.definition.ReleasedMigrationSteps.class);

        ExportBundle.Result result = exporterWithHistory(released).execute(ORG, "starter:inv", "0.1.3");

        assertThat(read(result.zip()).files()).doesNotContainKey("migrations/0.1.3-to-0.1.3.yaml");
        org.mockito.Mockito.verifyNoInteractions(released);
    }
}
