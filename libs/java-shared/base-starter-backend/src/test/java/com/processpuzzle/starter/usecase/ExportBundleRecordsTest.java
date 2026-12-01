package com.processpuzzle.starter.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.processpuzzle.core.definition.DefinitionKinds;
import com.processpuzzle.core.definition.ReleasedMigrationSteps;
import com.processpuzzle.core.definition.RecordExportPort;
import com.processpuzzle.core.definition.RecordExportPort.RecordExport;
import com.processpuzzle.core.definition.RecordProvenancePort;
import com.processpuzzle.core.tenancy.OrganizationAccessPolicy;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import com.processpuzzle.starter.StarterProperties;
import com.processpuzzle.starter.bundle.BundleReader;
import com.processpuzzle.starter.bundle.StarterBundle;
import com.processpuzzle.starter.bundle.TestBundles;
import com.processpuzzle.starter.domain.InstalledStarter;
import com.processpuzzle.starter.domain.InstalledStarterRepository;
import com.processpuzzle.starter.domain.DefinitionProvenanceRepository;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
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

/**
 * A starter's export writes its records from what the starter tracks (design §12.7.2, §12.7.1 of phase 6c): the records file
 * replaces the installed one, a record the organization deleted is named, and an install from before tracking keeps its records.
 */
@DataJpaTest(showSql = false)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@EntityScan("com.processpuzzle.starter.domain")
@EnableJpaRepositories("com.processpuzzle.starter.domain")
class ExportBundleRecordsTest {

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
            icon: icon.svg
            definitionSchemaVersion: 1
            keyPrefix: inv
            contents:
              entities:
                - entities/inv-item.yaml
              records:
                - seed/units.yaml
            integrity:
              algorithm: sha256
              files: {}
            """;
    private static final byte[] RECORDS = "entities:\n  - entityDefinitionCode: boat-class\n    payload:\n      name: '470'\n"
            .getBytes(StandardCharsets.UTF_8);

    @Autowired
    private InstalledStarterRepository installedRepository;
    @Autowired
    private DefinitionProvenanceRepository provenanceRepository;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private final ExportableParticipant entities = new ExportableParticipant(DefinitionKinds.ENTITY, DefinitionKinds.ENTITY_ORDER, List.of());
    private final RecordProvenancePort tracked = mock(RecordProvenancePort.class);
    private final RecordExportPort exporter = mock(RecordExportPort.class);
    private final com.processpuzzle.starter.usecase.InstallStarter installer = mock(com.processpuzzle.starter.usecase.InstallStarter.class);

    @BeforeEach
    void setUp() {
        installedRepository.deleteAll();
        InstalledStarter installed = new InstalledStarter(ORG, "inv");
        installed.recordInstall("0.1.3", Instant.parse("2026-11-01T10:00:00Z"), "alice");
        installed.markDomainStarter();
        installedRepository.save(installed);
        Map<String, String> files = new LinkedHashMap<>();
        files.put("manifest.yaml", INSTALLED_MANIFEST);
        files.put("entities/inv-item.yaml", "inv-item\n");
        files.put("seed/units.yaml", "units: [piece]\n");
        files.put("icon.svg", "<svg/>");
        when(installer.download("inv", "0.1.3", false)).thenReturn(TestBundles.zip(files));
        entities.released("inv-item");
    }

    @Test
    void theRecordsOfATrackedStarterAreWrittenFromTheOrganizationAndReplaceTheInstalledOnes() {
        when(tracked.baselineOf(ORG, "inv")).thenReturn(Map.of("boat-class\u0001name\u0001470", "fp"));
        when(exporter.exportRecords(anyString(), any())).thenReturn(new RecordExport(RECORDS, List.of()));

        ExportBundle.Result result = exporter(tracked, exporter).execute(ORG, "starter:inv", null);

        verify(exporter).exportRecords(ORG, Set.of("boat-class\u0001name\u0001470"));
        StarterBundle bundle = read(result.zip());
        assertThat(bundle.manifest().contents().get("records")).containsExactly("seed/records.yaml");
        assertThat(bundle.file("seed/records.yaml")).isEqualTo(RECORDS);
        assertThat(bundle.files()).doesNotContainKey("seed/units.yaml");
        assertThat(bundle.file("icon.svg")).isNotNull();
        assertThat(result.report().carried()).doesNotContain("seed/units.yaml");
        assertThat(result.report().files()).contains(new com.processpuzzle.starter.usecase.ExportReport.FileEntry("seed/records.yaml", "records"));
    }

    @Test
    void aRecordTheOrganizationDeletedIsNamedAndLeftOut() {
        when(tracked.baselineOf(ORG, "inv")).thenReturn(Map.of("boat-class\u0001name\u0001470", "fp"));
        when(exporter.exportRecords(anyString(), any())).thenReturn(new RecordExport(RECORDS, List.of("boat-class\u0001name\u0001470")));

        ExportBundle.Result result = exporter(tracked, exporter).execute(ORG, "starter:inv", null);

        assertThat(result.report().warnings()).anyMatch(warning -> warning.contains("boat-class name 470")
                && warning.contains("no longer in the organization"));
    }

    @Test
    void aStarterInstalledBeforeRecordsWereTrackedKeepsItsInstalledRecords() {
        when(tracked.baselineOf(ORG, "inv")).thenReturn(Map.of());

        ExportBundle.Result result = exporter(tracked, exporter).execute(ORG, "starter:inv", null);

        StarterBundle bundle = read(result.zip());
        assertThat(bundle.manifest().contents().get("records")).containsExactly("seed/units.yaml");
        assertThat(bundle.file("seed/units.yaml")).isNotNull();
        verify(exporter, org.mockito.Mockito.never()).exportRecords(anyString(), any());
    }

    private ExportBundle exporter(RecordProvenancePort provenance, RecordExportPort records) {
        StaticListableBeanFactory factory = new StaticListableBeanFactory();
        factory.addBean("entities", entities);
        ImportParticipants all = new ImportParticipants(factory.getBeanProvider(com.processpuzzle.core.definition.DefinitionImportParticipant.class),
                factory.getBeanProvider(com.processpuzzle.core.definition.InstanceDataProbe.class));
        OrganizationGuard guard = new OrganizationGuard(provider(mock(OrganizationAccessPolicy.class)));
        return new ExportBundle(guard, installedRepository, provenanceRepository, all, installer,
                new BundleReader(new StarterProperties()), new KeyPrefixRules(all), transactionManager,
                new StaticListableBeanFactory().getBeanProvider(ReleasedMigrationSteps.class), provider(provenance), provider(records));
    }

    private StarterBundle read(byte[] zip) {
        return new BundleReader(new StarterProperties()).read(new ByteArrayInputStream(zip));
    }

    private static <T> ObjectProvider<T> provider(T bean) {
        StaticListableBeanFactory factory = new StaticListableBeanFactory();
        factory.addBean("bean", bean);
        @SuppressWarnings("unchecked")
        Class<T> type = (Class<T>) bean.getClass();
        return factory.getBeanProvider(type);
    }
}
