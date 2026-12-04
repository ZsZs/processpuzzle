package com.processpuzzle.app.adapter.inbound;

import com.processpuzzle.app.usecase.port.MimeTypeCatalog;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.processpuzzle.app.AppTestFixtures;
import com.processpuzzle.app.domain.AppAssetRepository;
import com.processpuzzle.app.domain.AppDefinition;
import com.processpuzzle.app.domain.AppDefinitionRepository;
import com.processpuzzle.app.domain.AppDefinitionTranslationRepository;
import com.processpuzzle.app.domain.AppGraph;
import com.processpuzzle.app.domain.ModuleAssetRepository;
import com.processpuzzle.app.domain.ModuleDefinition;
import com.processpuzzle.app.domain.ModuleDefinitionRepository;
import com.processpuzzle.app.domain.ModuleTranslationRepository;
import com.processpuzzle.app.usecase.DeleteAppDefinition;
import com.processpuzzle.app.usecase.DeleteModuleDefinition;
import com.processpuzzle.app.usecase.ImportAppDefinitions;
import com.processpuzzle.app.usecase.ImportModuleDefinitions;
import com.processpuzzle.app.usecase.PublishAppDefinition;
import com.processpuzzle.app.usecase.UploadAppAsset;
import com.processpuzzle.app.usecase.UploadAppTranslations;
import com.processpuzzle.app.usecase.UploadModuleAsset;
import com.processpuzzle.app.usecase.UploadModuleTranslations;
import com.processpuzzle.app.usecase.exception.ModuleAssetStoreUnavailableException;
import com.processpuzzle.app.usecase.port.ModuleAssetStore;
import com.processpuzzle.app.usecase.port.SupportedLanguages;
import com.processpuzzle.app.usecase.port.TenantDirectory;
import com.processpuzzle.app.usecase.service.AppAssetReleases;
import com.processpuzzle.app.usecase.service.AppDefinitionValidator;
import com.processpuzzle.app.usecase.service.AppTranslationReleases;
import com.processpuzzle.app.usecase.service.ModuleAssetSweeper;
import com.processpuzzle.app.usecase.service.ModuleTranslationLanguages;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.DefinitionImportParticipant;
import com.processpuzzle.core.definition.ExportResult;
import com.processpuzzle.core.definition.ExportedFile;
import com.processpuzzle.core.definition.ParticipantResult;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * The export of modules, apps, translations and assets over real repositories and the real import participants: what
 * one organization exports, another imports, and the two end with the same definitions (equal fingerprints). The export
 * reads the released revision, writes the bundle layout, is the same bytes every time, and names what was never released.
 */
@DataJpaTest(showSql = false)
@EntityScan("com.processpuzzle.app.domain")
@EnableJpaRepositories("com.processpuzzle.app.domain")
class StarterExportRoundTripTest {

    private static final String SOURCE = "org-a";
    private static final String TARGET = "org-b";
    private static final String APP_ID = StarterAppCreator.STARTER_APP_ID;

    private static final String MODULES = """
            moduleDefinitions:
              - key: plan-race
                name: Plan Race
                description: Plan a race
                translocoId: module.plan
                routes:
                  - path: overview
                    title: Overview
                    target:
                      kind: WIDGETS
                      widgets:
                        - id: w1
                          type: markdown-page
                        - id: w2
                          type: cards-grid
            """;

    private static final String APP = """
            appDefinitions:
              - id: app
                name: Sail Race Control
                modules:
                  - moduleKey: plan-race
                    basePath: plan-race
                contexts:
                  - name: race
                    entityName: Race
                    basePath: races
                routes:
                  - path: home
                    title: Home
                    target:
                      kind: WIDGETS
                      widgets:
                        - id: cards
                          type: cards-grid
            """;

    private static final String SVG = "<svg xmlns=\"http://www.w3.org/2000/svg\"/>";

    @Configuration
    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestConfig {
    }

    /** Keeps what it is given, keyed the way the real adapter names objects. */
    private static final class MemoryStore implements ModuleAssetStore {
        final Map<String, byte[]> objects = new HashMap<>();

        @Override
        public void put(String orgKey, String sha256, byte[] content, String mimeType) {
            objects.put(orgKey + "/" + sha256, content);
        }

        @Override
        public Optional<byte[]> get(String orgKey, String sha256) {
            return Optional.ofNullable(objects.get(orgKey + "/" + sha256));
        }

        @Override
        public void delete(String orgKey, String sha256) {
            objects.remove(orgKey + "/" + sha256);
        }

        @Override
        public void deleteAll(String orgKey) {
            objects.keySet().removeIf(name -> name.startsWith(orgKey + "/"));
        }
    }

    @Autowired
    private ModuleDefinitionRepository moduleRepository;
    @Autowired
    private ModuleTranslationRepository translationRepository;
    @Autowired
    private ModuleAssetRepository moduleAssetRepository;
    @Autowired
    private AppDefinitionRepository appRepository;
    @Autowired
    private AppAssetRepository appAssetRepository;
    @Autowired
    private AppDefinitionTranslationRepository appTranslationRepository;
    @Autowired
    private EntityManager entityManager;

    private final MemoryStore store = new MemoryStore();
    private ModuleImportParticipant modules;
    private AppImportParticipant apps;
    private AssetImportParticipant assets;
    private TranslationImportParticipant translations;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        OrganizationGuard guard = AppTestFixtures.permissiveGuard();
        AppDefinitionValidator validator = AppTestFixtures.structuralValidator();
        AppMapper mapper = new AppMapper();
        ModuleAssetSweeper sweeper = mock(ModuleAssetSweeper.class);
        ObjectProvider<TenantDirectory> tenants = mock(ObjectProvider.class);
        when(tenants.getIfAvailable()).thenReturn(null);
        ObjectProvider<SupportedLanguages> languages = mock(ObjectProvider.class);
        when(languages.getIfAvailable()).thenReturn(null);
        ObjectProvider<ModuleAssetStore> objects = mock(ObjectProvider.class);
        when(objects.getIfAvailable()).thenReturn(store);
        AppAssetReleases appRelease = new AppAssetReleases(appAssetRepository);
        AppTranslationReleases appTextRelease = new AppTranslationReleases(appTranslationRepository);

        ModuleReleaseParticipant moduleRelease = new ModuleReleaseParticipant(moduleRepository, translationRepository, moduleAssetRepository, sweeper);
        modules = new ModuleImportParticipant(new ImportModuleDefinitions(moduleRepository, tenants, validator, guard, mapper),
                new DeleteModuleDefinition(moduleRepository, translationRepository, moduleAssetRepository, sweeper, guard),
                moduleRepository, moduleRelease, new ModuleDefinitionExporter(moduleRepository, mapper));
        apps = new AppImportParticipant(new ImportAppDefinitions(appRepository, tenants, validator, guard, mapper),
                new PublishAppDefinition(appRepository, validator, appRelease, appTextRelease, sweeper, guard, mapper),
                new DeleteAppDefinition(appRepository, appRelease, appTextRelease, sweeper, guard), appRepository,
                new AppDefinitionExporter(appRepository, mapper));
        assets = new AssetImportParticipant(new UploadModuleAsset(moduleRepository, moduleAssetRepository, objects, sweeper, guard),
                new UploadAppAsset(appRepository, appAssetRepository, objects, sweeper, guard, MimeTypeCatalog.NONE),
                moduleAssetRepository, appAssetRepository, moduleRepository, appRepository, moduleRelease, appRelease, sweeper,
                new AssetExporter(moduleAssetRepository, appAssetRepository, objects));
        ModuleTranslationLanguages translationLanguages = new ModuleTranslationLanguages(languages, tenants);
        translations = new TranslationImportParticipant(
                new UploadModuleTranslations(moduleRepository, translationRepository, translationLanguages, guard),
                new UploadAppTranslations(appRepository, appTranslationRepository, translationLanguages, guard),
                translationRepository, appTranslationRepository, moduleRepository, appRepository, moduleRelease, appTextRelease,
                new TranslationExporter(translationRepository, appTranslationRepository));

        for (String org : List.of(SOURCE, TARGET)) {
            appRepository.saveAndFlush(new AppDefinition(org, APP_ID, "Placeholder", null, null, AppGraph.empty()));
        }
        modules.apply(SOURCE, "modules/plan.yaml", bytes(MODULES));
        apps.apply(SOURCE, "apps/app.yaml", bytes(APP));
        flushAndClear();
    }

    // --- the contract every kind keeps ----------------------------------------------------------

    @Test
    void allFourKindsExport() {
        assertThat(List.of(modules, apps, assets, translations)).allMatch(DefinitionImportParticipant::supportsExport);
    }

    // --- modules -------------------------------------------------------------------------------

    @Test
    void aModuleIsOneFileUnderModulesWithAModuleDefinitionsRoot() {
        ExportResult result = modules.export(SOURCE, Set.of("plan-race"));

        assertThat(result.notReleased()).isEmpty();
        assertThat(result.files()).extracting(ExportedFile::path).containsExactly("modules/plan-race.yaml");
        assertThat(text(result.files().getFirst())).startsWith("moduleDefinitions:\n").endsWith("\n").doesNotContain("\r");
    }

    @Test
    void aModuleExportCarriesNoServerAssignedField() {
        String yaml = text(modules.export(SOURCE, Set.of("plan-race")).files().getFirst());

        assertThat(yaml).doesNotContain("orgKey", "channel", "createdAt", "updatedAt", "version");
        assertThat(yaml).as("a widget's own id is content, not volatile").contains("id: w1", "id: w2");
    }

    @Test
    void aModuleExportedFromOneOrganizationImportsIntoAnotherWithTheSameFingerprint() {
        ExportResult result = modules.export(SOURCE, Set.of("plan-race"));

        ParticipantResult imported = modules.apply(TARGET, result.files().getFirst().path(), result.files().getFirst().content());
        flushAndClear();

        assertThat(imported.isRejected()).as(String.valueOf(imported.errors())).isFalse();
        assertThat(modules.fingerprints(SOURCE, Set.of("plan-race"))).hasSize(1)
                .isEqualTo(modules.fingerprints(TARGET, Set.of("plan-race")));
    }

    @Test
    void aModuleExportedTwiceIsTheSameBytes() {
        assertThat(modules.export(SOURCE, Set.of("plan-race")).files())
                .isEqualTo(modules.export(SOURCE, Set.of("plan-race")).files());
    }

    @Test
    void aReExportAfterTheRoundTripIsTheSameBytes() {
        ExportedFile first = modules.export(SOURCE, Set.of("plan-race")).files().getFirst();
        modules.apply(TARGET, first.path(), first.content());
        flushAndClear();

        assertThat(modules.export(TARGET, Set.of("plan-race")).files()).containsExactly(first);
    }

    @Test
    void aModuleEditedSinceItsReleaseExportsItsReleasedRevision() {
        ModuleDefinition draft = moduleRepository.findByOrgKeyAndKeyAndChannel(SOURCE, "plan-race", Channel.DRAFT).orElseThrow();
        draft.setName("Edited after release");
        moduleRepository.saveAndFlush(draft);
        flushAndClear();

        assertThat(text(modules.export(SOURCE, Set.of("plan-race")).files().getFirst()))
                .contains("name: Plan Race").doesNotContain("Edited after release");
    }

    @Test
    void aModuleNeverReleasedOrNotThereIsReportedAndNotWritten() {
        moduleRepository.saveAndFlush(new ModuleDefinition(SOURCE, "draft-only", "Draft only"));
        flushAndClear();

        ExportResult result = modules.export(SOURCE, Set.of("draft-only", "ghost"));

        assertThat(result.files()).isEmpty();
        assertThat(result.notReleased()).containsExactlyInAnyOrder("draft-only", "ghost");
    }

    @Test
    void onlyTheAskedModulesAreExported() {
        modules.apply(SOURCE, "modules/other.yaml", bytes(MODULES.replace("plan-race", "other-module")));
        flushAndClear();

        assertThat(modules.export(SOURCE, Set.of("other-module")).files()).extracting(ExportedFile::path)
                .containsExactly("modules/other-module.yaml");
    }

    // --- apps ----------------------------------------------------------------------------------

    @Test
    void anAppIsOneFileUnderAppsWithAnAppDefinitionsRoot() {
        ExportResult result = apps.export(SOURCE, Set.of(APP_ID));

        assertThat(result.notReleased()).isEmpty();
        assertThat(result.files()).extracting(ExportedFile::path).containsExactly("apps/app.yaml");
        assertThat(text(result.files().getFirst())).startsWith("appDefinitions:\n").contains("moduleKey: plan-race", "entityName: Race");
    }

    @Test
    void anAppExportedFromOneOrganizationImportsIntoAnotherWithTheSameFingerprint() {
        modules.apply(TARGET, "modules/plan.yaml", bytes(MODULES));
        ExportedFile file = apps.export(SOURCE, Set.of(APP_ID)).files().getFirst();

        ParticipantResult imported = apps.apply(TARGET, file.path(), file.content());
        flushAndClear();

        assertThat(imported.isRejected()).as(String.valueOf(imported.errors())).isFalse();
        assertThat(apps.fingerprints(SOURCE, Set.of(APP_ID))).hasSize(1).isEqualTo(apps.fingerprints(TARGET, Set.of(APP_ID)));
        assertThat(apps.export(TARGET, Set.of(APP_ID)).files()).containsExactly(file);
    }

    @Test
    void anAppExportedTwiceIsTheSameBytes() {
        assertThat(apps.export(SOURCE, Set.of(APP_ID)).files()).isEqualTo(apps.export(SOURCE, Set.of(APP_ID)).files());
    }

    @Test
    void anAppEditedSinceItsPublishExportsThePublishedRevision() {
        AppDefinition app = appRepository.findByOrgKeyAndId(SOURCE, APP_ID).orElseThrow();
        app.replaceDraft("Renamed draft", null, null, AppGraph.empty());
        appRepository.saveAndFlush(app);
        flushAndClear();

        String yaml = text(apps.export(SOURCE, Set.of(APP_ID)).files().getFirst());

        assertThat(yaml).contains("path: home").contains("moduleKey: plan-race");
    }

    @Test
    void anAppNeverPublishedOrNotThereIsReportedAndNotWritten() {
        ExportResult result = apps.export(TARGET, Set.of(APP_ID, "ghost"));

        assertThat(result.files()).isEmpty();
        assertThat(result.notReleased()).containsExactlyInAnyOrder(APP_ID, "ghost");
    }

    // --- translations --------------------------------------------------------------------------

    @Test
    void aTranslationIsOneJsonFileAtItsOwnersPathWithSortedKeysAndATrailingNewline() {
        translations.apply(SOURCE, "translations/modules/plan-race/de.json", bytes("""
                { "route.overview": "Übersicht", "module.name": "Rennen planen", "a.b": "x" }
                """));
        flushAndClear();

        ExportResult result = translations.export(SOURCE, Set.of("modules/plan-race/de"));

        assertThat(result.files()).extracting(ExportedFile::path).containsExactly("translations/modules/plan-race/de.json");
        assertThat(text(result.files().getFirst())).isEqualTo("""
                {
                  "a.b": "x",
                  "module.name": "Rennen planen",
                  "route.overview": "Übersicht"
                }
                """);
    }

    @Test
    void moduleAndAppTranslationsRoundTripWithTheSameFingerprints() {
        translations.apply(SOURCE, "translations/modules/plan-race/de.json", bytes("{\"module.name\": \"Rennen planen\"}"));
        translations.apply(SOURCE, "translations/modules/plan-race/hu.json", bytes("{\"module.name\": \"Verseny\"}"));
        translations.apply(SOURCE, "translations/apps/app/de.json", bytes("{\"hello\": \"Hallo\", \"cards.plan\": \"Planen\"}"));
        flushAndClear();
        modules.apply(TARGET, "modules/plan.yaml", bytes(MODULES));
        Set<String> keys = Set.of("modules/plan-race/de", "modules/plan-race/hu", "apps/app/de");

        ExportResult result = translations.export(SOURCE, keys);
        for (ExportedFile file : result.files()) {
            ParticipantResult imported = translations.apply(TARGET, file.path(), file.content());
            assertThat(imported.isRejected()).as(file.path() + " " + imported.errors()).isFalse();
        }
        flushAndClear();

        assertThat(result.files()).hasSize(3);
        assertThat(translations.fingerprints(SOURCE, keys)).hasSize(3).isEqualTo(translations.fingerprints(TARGET, keys));
        assertThat(translations.export(TARGET, keys).files()).isEqualTo(result.files());
    }

    @Test
    void aTranslationEditedSinceItsReleaseExportsTheReleasedTexts() {
        translations.apply(SOURCE, "translations/modules/plan-race/de.json", bytes("{\"module.name\": \"Rennen planen\"}"));
        flushAndClear();
        translations.applyOnly(SOURCE, "translations/modules/plan-race/de.json", bytes("{\"module.name\": \"Draft text\"}"),
                Set.of("modules/plan-race/de"));
        flushAndClear();

        assertThat(text(translations.export(SOURCE, Set.of("modules/plan-race/de")).files().getFirst()))
                .contains("Rennen planen").doesNotContain("Draft text");
    }

    @Test
    void aTranslationNeverReleasedOrNotThereIsReportedAndNotWritten() {
        translations.apply(SOURCE, "translations/modules/plan-race/de.json", bytes("{\"module.name\": \"x\"}"));
        flushAndClear();

        ExportResult result = translations.export(SOURCE, Set.of("modules/plan-race/fr", "apps/ghost/de"));

        assertThat(result.files()).isEmpty();
        assertThat(result.notReleased()).containsExactlyInAnyOrder("modules/plan-race/fr", "apps/ghost/de");
    }

    @Test
    void translationsExportedTwiceAreTheSameBytes() {
        translations.apply(SOURCE, "translations/modules/plan-race/de.json", bytes("{\"b\": \"2\", \"a\": \"1\"}"));
        flushAndClear();

        assertThat(translations.export(SOURCE, Set.of("modules/plan-race/de")).files())
                .isEqualTo(translations.export(SOURCE, Set.of("modules/plan-race/de")).files());
    }

    // --- assets --------------------------------------------------------------------------------

    @Test
    void anAssetIsWrittenByteForByteAtItsOwnersPath() {
        byte[] png = pngLike();
        assets.apply(SOURCE, "assets/apps/app/cards/plan-race.svg", bytes(SVG));
        assets.apply(SOURCE, "assets/modules/plan-race/docs/guide.md", bytes("# Guide\r\nwith CRLF\r\n"));
        assets.apply(SOURCE, "assets/modules/plan-race/pic.png", png);
        flushAndClear();
        Set<String> keys = Set.of("apps/app/cards/plan-race.svg", "modules/plan-race/docs/guide.md", "modules/plan-race/pic.png");

        ExportResult result = assets.export(SOURCE, keys);

        assertThat(result.notReleased()).isEmpty();
        assertThat(result.files()).extracting(ExportedFile::path).containsExactly(
                "assets/apps/app/cards/plan-race.svg", "assets/modules/plan-race/docs/guide.md", "assets/modules/plan-race/pic.png");
        assertThat(result.files().get(0).content()).isEqualTo(bytes(SVG));
        assertThat(result.files().get(1).content()).isEqualTo(bytes("# Guide\r\nwith CRLF\r\n"));
        assertThat(result.files().get(2).content()).isEqualTo(png);
    }

    @Test
    void assetsExportedFromOneOrganizationImportIntoAnotherWithTheSameFingerprints() {
        assets.apply(SOURCE, "assets/apps/app/cards/plan-race.svg", bytes(SVG));
        assets.apply(SOURCE, "assets/modules/plan-race/pic.png", pngLike());
        flushAndClear();
        modules.apply(TARGET, "modules/plan.yaml", bytes(MODULES));
        Set<String> keys = Set.of("apps/app/cards/plan-race.svg", "modules/plan-race/pic.png");

        ExportResult result = assets.export(SOURCE, keys);
        for (ExportedFile file : result.files()) {
            ParticipantResult imported = assets.apply(TARGET, file.path(), file.content());
            assertThat(imported.isRejected()).as(file.path() + " " + imported.errors()).isFalse();
        }
        flushAndClear();

        assertThat(assets.fingerprints(SOURCE, keys)).hasSize(2).isEqualTo(assets.fingerprints(TARGET, keys));
        assertThat(assets.export(TARGET, keys).files()).isEqualTo(result.files());
    }

    @Test
    void anAssetEditedSinceItsReleaseExportsTheReleasedBytes() {
        assets.apply(SOURCE, "assets/modules/plan-race/docs/guide.md", bytes("# Released"));
        flushAndClear();
        assets.applyOnly(SOURCE, "assets/modules/plan-race/docs/guide.md", bytes("# Draft"), Set.of("modules/plan-race/docs/guide.md"));
        flushAndClear();

        assertThat(assets.export(SOURCE, Set.of("modules/plan-race/docs/guide.md")).files().getFirst().content())
                .isEqualTo(bytes("# Released"));
    }

    @Test
    void anAssetNeverReleasedOrNotThereIsReportedAndNotWritten() {
        assets.apply(SOURCE, "assets/modules/plan-race/docs/guide.md", bytes("# Guide"));
        flushAndClear();

        ExportResult result = assets.export(SOURCE, Set.of("modules/plan-race/docs/ghost.md", "apps/app/ghost.svg"));

        assertThat(result.files()).isEmpty();
        assertThat(result.notReleased()).containsExactlyInAnyOrder("modules/plan-race/docs/ghost.md", "apps/app/ghost.svg");
    }

    @Test
    void anExportWithNoAssetNeedsNoObjectStore() {
        assertThat(assets.export(SOURCE, Set.of("modules/plan-race/none.md")).files()).isEmpty();
    }

    @Test
    void anAssetWhoseContentTheStoreLostIsAnErrorNotAShorterExport() {
        assets.apply(SOURCE, "assets/modules/plan-race/docs/guide.md", bytes("# Guide"));
        flushAndClear();
        store.objects.clear();

        assertThatThrownBy(() -> assets.export(SOURCE, Set.of("modules/plan-race/docs/guide.md")))
                .isInstanceOf(RuntimeException.class).hasMessageContaining("guide.md");
    }

    @Test
    void anAssetExportWithoutAnObjectStoreIsRefused() {
        assets.apply(SOURCE, "assets/modules/plan-race/docs/guide.md", bytes("# Guide"));
        flushAndClear();
        @SuppressWarnings("unchecked")
        ObjectProvider<ModuleAssetStore> none = mock(ObjectProvider.class);
        AssetExporter withoutStore = new AssetExporter(moduleAssetRepository, appAssetRepository, none);

        assertThatThrownBy(() -> withoutStore.export(SOURCE, Set.of("modules/plan-race/docs/guide.md")))
                .isInstanceOf(ModuleAssetStoreUnavailableException.class);
    }

    // --- the keys an export can be scoped by ----------------------------------------------------

    @Test
    void allKeysListsEveryModuleOnceWhateverItsRevisions() {
        moduleRepository.saveAndFlush(new ModuleDefinition(SOURCE, "draft-only", "Draft only"));
        moduleRepository.saveAndFlush(ModuleDefinition.releasedCopyOf(new ModuleDefinition(SOURCE, "released-only", "Released only")));
        moduleRepository.saveAndFlush(new ModuleDefinition(TARGET, "other-orgs", "Another organization's"));
        flushAndClear();

        assertThat(modules.allKeys(SOURCE)).containsExactly("draft-only", "plan-race", "released-only");
        assertThat(modules.allKeys(TARGET)).containsExactly("other-orgs");
        assertThat(modules.allKeys("nobody")).isEmpty();
    }

    @Test
    void allKeysListsEveryAppPublishedOrNot() {
        appRepository.saveAndFlush(new AppDefinition(SOURCE, "second", "Second", null, null, AppGraph.empty()));
        flushAndClear();

        assertThat(apps.allKeys(SOURCE)).containsExactly(APP_ID, "second");
        assertThat(apps.allKeys(TARGET)).containsExactly(APP_ID);
        assertThat(apps.allKeys("nobody")).isEmpty();
        assertThat(apps.export(SOURCE, Set.of("second")).notReleased()).containsExactly("second");
    }

    @Test
    void allKeysListsEveryTranslationOnceInTheFormTheFingerprintsUse() {
        for (String locale : List.of("de", "fr", "hu")) {
            translations.apply(SOURCE, "translations/modules/plan-race/" + locale + ".json", bytes("{\"module.name\": \"x\"}"));
        }
        translations.apply(SOURCE, "translations/apps/app/de.json", bytes("{\"hello\": \"Hallo\"}"));
        translations.apply(TARGET, "translations/apps/app/de.json", bytes("{\"hello\": \"Hallo\"}"));
        flushAndClear();
        translationRepository.delete(translationRepository
                .findByOrgKeyAndModuleKeyAndChannelAndLocale(SOURCE, "plan-race", Channel.DRAFT, "fr").orElseThrow());
        translationRepository.delete(translationRepository
                .findByOrgKeyAndModuleKeyAndChannelAndLocale(SOURCE, "plan-race", Channel.RELEASED, "hu").orElseThrow());
        flushAndClear();

        assertThat(translations.allKeys(SOURCE))
                .containsExactly("apps/app/de", "modules/plan-race/de", "modules/plan-race/fr", "modules/plan-race/hu");
        assertThat(translations.allKeys(TARGET)).containsExactly("apps/app/de");
        assertThat(translations.allKeys("nobody")).isEmpty();
        assertThat(translations.allKeys(SOURCE)).containsAll(translations
                .fingerprints(SOURCE, Set.of("modules/plan-race/de", "modules/plan-race/hu", "apps/app/de")).keySet());
        assertThat(translations.fingerprints(SOURCE, Set.of("modules/plan-race/de", "modules/plan-race/hu", "apps/app/de"))).hasSize(3);
    }

    @Test
    void allKeysListsEveryAssetOnceInTheFormTheFingerprintsUse() {
        assets.apply(SOURCE, "assets/modules/plan-race/docs/both.md", bytes("# Both"));
        assets.apply(SOURCE, "assets/modules/plan-race/docs/released-only.md", bytes("# Released"));
        assets.apply(SOURCE, "assets/modules/plan-race/docs/draft-only.md", bytes("# Draft"));
        assets.apply(SOURCE, "assets/apps/app/cards/plan-race.svg", bytes(SVG));
        assets.apply(TARGET, "assets/apps/app/cards/other.svg", bytes(SVG));
        flushAndClear();
        moduleAssetRepository.delete(moduleAssetRepository
                .findByOrgKeyAndModuleKeyAndChannelAndPath(SOURCE, "plan-race", Channel.DRAFT, "docs/released-only.md").orElseThrow());
        moduleAssetRepository.delete(moduleAssetRepository
                .findByOrgKeyAndModuleKeyAndChannelAndPath(SOURCE, "plan-race", Channel.RELEASED, "docs/draft-only.md").orElseThrow());
        flushAndClear();
        Set<String> drafts = Set.of("modules/plan-race/docs/both.md", "modules/plan-race/docs/draft-only.md", "apps/app/cards/plan-race.svg");

        assertThat(assets.allKeys(SOURCE)).containsExactly("apps/app/cards/plan-race.svg", "modules/plan-race/docs/both.md",
                "modules/plan-race/docs/draft-only.md", "modules/plan-race/docs/released-only.md");
        assertThat(assets.allKeys(TARGET)).containsExactly("apps/app/cards/other.svg");
        assertThat(assets.allKeys("nobody")).isEmpty();
        assertThat(assets.fingerprints(SOURCE, drafts)).hasSize(3);
        assertThat(assets.allKeys(SOURCE)).containsAll(assets.fingerprints(SOURCE, drafts).keySet());
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static String text(ExportedFile file) {
        return new String(file.content(), StandardCharsets.UTF_8);
    }

    /** The PNG signature and a few bytes that are not text, so a lossy re-encoding would show. */
    private static byte[] pngLike() {
        return new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0x00, (byte) 0xFF, (byte) 0xFE, 0x0D, 0x0A, 0x7F};
    }
}
