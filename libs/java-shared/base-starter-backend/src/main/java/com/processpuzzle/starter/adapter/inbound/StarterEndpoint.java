package com.processpuzzle.starter.adapter.inbound;

import com.processpuzzle.core.logging.LogClass;
import com.processpuzzle.starter.api.BaseStarterApi;
import com.processpuzzle.starter.model.CatalogStarter;
import com.processpuzzle.starter.model.ImportReport;
import com.processpuzzle.starter.model.InstallStarterRequest;
import com.processpuzzle.starter.model.InstalledStarter;
import com.processpuzzle.starter.model.UpgradeRequest;
import com.processpuzzle.starter.usecase.UpgradeReport;
import com.processpuzzle.starter.usecase.UpgradeStarter;
import com.processpuzzle.starter.usecase.BrowseCatalog;
import com.processpuzzle.starter.usecase.ExportBundle;
import com.processpuzzle.starter.usecase.ImportDefinitions;
import com.processpuzzle.starter.usecase.ImportBundle;
import com.processpuzzle.starter.usecase.InstallStarter;
import com.processpuzzle.starter.usecase.ListInstalledStarters;
import com.processpuzzle.starter.usecase.StarterNotFoundException;
import com.processpuzzle.starter.usecase.UninstallStarter;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.Principal;
import java.util.List;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Inbound REST adapter of base-starter-api.yaml. Thin: the work is in the use cases. */
@RestController
@LogClass
public class StarterEndpoint implements BaseStarterApi {

    private final BrowseCatalog browseCatalog;
    private final InstallStarter installStarter;
    private final ImportBundle importBundle;
    private final ListInstalledStarters listInstalledStarters;
    private final UpgradeStarter upgradeStarter;
    private final UninstallStarter uninstallStarter;
    private final ExportBundle exportBundle;
    private final ImportDefinitions importDefinitions;
    private final StarterMapper mapper;
    private final HttpServletRequest request;

    public StarterEndpoint(BrowseCatalog browseCatalog, InstallStarter installStarter, ImportBundle importBundle,
                           ListInstalledStarters listInstalledStarters, UpgradeStarter upgradeStarter,
                           UninstallStarter uninstallStarter, ExportBundle exportBundle, ImportDefinitions importDefinitions,
                           StarterMapper mapper,
                           HttpServletRequest request) {
        this.exportBundle = exportBundle;
        this.importDefinitions = importDefinitions;
        this.upgradeStarter = upgradeStarter;
        this.uninstallStarter = uninstallStarter;
        this.browseCatalog = browseCatalog;
        this.installStarter = installStarter;
        this.importBundle = importBundle;
        this.listInstalledStarters = listInstalledStarters;
        this.mapper = mapper;
        this.request = request;
    }

    @Override
    public ResponseEntity<List<CatalogStarter>> listStarters() {
        return ResponseEntity.ok(browseCatalog.list().stream().map(mapper::toModel).toList());
    }

    @Override
    public ResponseEntity<CatalogStarter> getStarter(String starterId) {
        return ResponseEntity.ok(mapper.toModel(browseCatalog.get(starterId)
                .orElseThrow(() -> new StarterNotFoundException("The catalog has no starter '" + starterId + "'."))));
    }

    @Override
    public ResponseEntity<ImportReport> installStarter(String orgKey, InstallStarterRequest installStarterRequest) {
        return ResponseEntity.ok(mapper.toModel(installStarter.execute(orgKey, installStarterRequest.getStarterId(),
                installStarterRequest.getVersion(), Boolean.TRUE.equals(installStarterRequest.getDryRun()), principalName())));
    }

    @Override
    public ResponseEntity<ImportReport> importBundle(String orgKey, MultipartFile bundle, Boolean dryRun, Boolean checkExport) {
        try (InputStream input = bundle.getInputStream()) {
            return ResponseEntity.ok(mapper.toModel(
                    importBundle.execute(orgKey, input, Boolean.TRUE.equals(dryRun), principalName(), null,
                            Boolean.TRUE.equals(checkExport))));
        } catch (IOException e) {
            throw new UncheckedIOException("Unable to read the uploaded bundle", e);
        }
    }

    @Override
    public ResponseEntity<com.processpuzzle.starter.model.UpgradeReport> upgradeStarter(String orgKey, String starterId,
                                                                                         UpgradeRequest upgradeRequest) {
        UpgradeRequest asked = upgradeRequest == null ? new UpgradeRequest() : upgradeRequest;
        UpgradeReport report = upgradeStarter.execute(orgKey, starterId, asked.getVersion(), Boolean.TRUE.equals(asked.getDryRun()), principalName());
        com.processpuzzle.starter.model.UpgradeReport model = mapper.toModel(report);
        return report.status() == UpgradeReport.Status.REJECTED
                ? ResponseEntity.unprocessableEntity().body(model) : ResponseEntity.ok(model);
    }

    @Override
    public ResponseEntity<ImportReport> uninstallStarter(String orgKey, String starterId, Boolean dryRun) {
        return ResponseEntity.ok(mapper.toModel(uninstallStarter.execute(orgKey, starterId, Boolean.TRUE.equals(dryRun))));
    }

    @Override
    public ResponseEntity<List<InstalledStarter>> listInstalledStarters(String orgKey) {
        return ResponseEntity.ok(listInstalledStarters.execute(orgKey).stream().map(mapper::toModel).toList());
    }

    @Override
    public ResponseEntity<com.processpuzzle.starter.model.ExportReport> getExportReport(String orgKey, String scope, String version) {
        return ResponseEntity.ok(mapper.toModel(exportBundle.execute(orgKey, scope, version).report()));
    }

    @Override
    public ResponseEntity<Resource> exportDefinitions(String orgKey, String scope, String version) {
        ExportBundle.Result result = exportBundle.execute(orgKey, scope, version);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(result.fileName()).build().toString())
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(new ByteArrayResource(result.zip()));
    }

    @Override
    public ResponseEntity<com.processpuzzle.starter.model.DraftImportReport> importDefinitions(String orgKey, MultipartFile bundle,
                                                                                                Boolean dryRun, Boolean discardDrafts) {
        try (InputStream input = bundle.getInputStream()) {
            return ResponseEntity.ok(mapper.toModel(importDefinitions.execute(orgKey, input, Boolean.TRUE.equals(dryRun),
                    Boolean.TRUE.equals(discardDrafts))));
        } catch (IOException e) {
            throw new UncheckedIOException("Unable to read the uploaded file", e);
        }
    }

    private String principalName() {
        Principal principal = request.getUserPrincipal();
        return principal == null ? null : principal.getName();
    }
}
