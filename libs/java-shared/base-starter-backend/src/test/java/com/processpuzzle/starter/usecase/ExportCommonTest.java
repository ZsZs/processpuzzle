package com.processpuzzle.starter.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.processpuzzle.core.definition.DefinitionImportParticipant;
import com.processpuzzle.core.definition.DefinitionKinds;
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
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The export of a common's own organization (design §13): the common admin's edits, as a publishable bundle that keeps the
 * common's manifest ({@code kind: common}), ready to be merged in Git with the staff's changes.
 */
@DataJpaTest(showSql = false)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@EntityScan("com.processpuzzle.starter.domain")
@EnableJpaRepositories("com.processpuzzle.starter.domain")
class ExportCommonTest {

    @Configuration
    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestConfig {
    }

    private static final String COMMON = "inv-common";
    private static final String MANIFEST = """
            manifestVersion: 3
            kind: common
            id: inv-common
            name: Inventory Common
            version: 0.1.3
            author: ProcessPuzzle
            definitionSchemaVersion: 1
            keyPrefix: inv
            contents:
              entities:
                - entities/inv-unit.yaml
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
    private ExportableParticipant entities;
    private InstallStarter installer;
    private ExportBundle exporter;

    @BeforeEach
    void setUp() {
        provenanceRepository.deleteAll();
        installedRepository.deleteAll();
        OrganizationAccessPolicy policy = mock(OrganizationAccessPolicy.class);
        entities = new ExportableParticipant(DefinitionKinds.ENTITY, DefinitionKinds.ENTITY_ORDER, calls);
        installer = mock(InstallStarter.class);
        StaticListableBeanFactory factory = new StaticListableBeanFactory();
        factory.addBean("entities", entities);
        ImportParticipants all = new ImportParticipants(factory.getBeanProvider(DefinitionImportParticipant.class),
                factory.getBeanProvider(com.processpuzzle.core.definition.InstanceDataProbe.class));
        StaticListableBeanFactory guards = new StaticListableBeanFactory();
        guards.addBean("policy", policy);
        exporter = new ExportBundle(new OrganizationGuard(guards.getBeanProvider(OrganizationAccessPolicy.class)),
                installedRepository, provenanceRepository, all, installer, new BundleReader(new StarterProperties()),
                new KeyPrefixRules(all), transactionManager);
    }

    @Test
    void theCommonsOwnExportKeepsItsManifestKindAndIsNamedLikeTheCommon() throws IOException {
        installCommon("0.1.3");
        entities.released("inv-unit", "inv-pack");

        ExportBundle.Result result = exporter.execute(COMMON, "starter:" + COMMON, null);

        StarterBundle bundle = new BundleReader(new StarterProperties()).read(new ByteArrayInputStream(result.zip()));
        assertThat(bundle.manifest().isCommon()).isTrue();
        assertThat(bundle.manifest().id()).isEqualTo(COMMON);
        assertThat(bundle.manifest().version()).isEqualTo("0.1.4");
        assertThat(bundle.manifest().contents().get("entities")).containsExactly("entities/inv-pack.yaml", "entities/inv-unit.yaml");
        assertThat(bundle.manifest().contents().get("records")).containsExactly("seed/units.yaml");
        assertThat(result.fileName()).isEqualTo("inv-common-0.1.4.zip");
    }

    @Test
    void theCommonsSeedRecordsAreCarriedWhenNothingTracksThem() {
        installCommon("0.1.3");
        entities.released("inv-unit");

        ExportBundle.Result result = exporter.execute(COMMON, "starter:" + COMMON, null);

        assertThat(result.report().carried()).contains("seed/units.yaml");
    }

    private void installCommon(String version) {
        InstalledStarter installed = new InstalledStarter(COMMON, COMMON);
        installed.recordInstall(version, Instant.parse("2026-11-01T10:00:00Z"), "alice");
        installed.markDomainStarter();
        installedRepository.save(installed);
        DefinitionProvenance row = new DefinitionProvenance(COMMON, "entity", "inv-unit");
        row.recordImport(COMMON, version, "0".repeat(64), Instant.parse("2026-11-01T10:00:00Z"), "alice");
        provenanceRepository.save(row);
        Map<String, String> files = new LinkedHashMap<>();
        files.put("manifest.yaml", MANIFEST.replace("version: 0.1.3", "version: " + version));
        files.put("entities/inv-unit.yaml", "inv-unit\n");
        files.put("seed/units.yaml", "units: [piece]\n");
        when(installer.download(COMMON, version, false)).thenReturn(TestBundles.zip(files));
    }
}
