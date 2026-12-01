package com.processpuzzle.starter.adapter.inbound;

import static org.assertj.core.api.Assertions.assertThat;

import com.processpuzzle.shared.model.ErrorResponse;
import com.processpuzzle.starter.registry.RegistryUnavailableException;
import com.processpuzzle.starter.usecase.ImportRejectedException;
import com.processpuzzle.starter.usecase.ImportReport;
import com.processpuzzle.starter.usecase.StarterNotFoundException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;

class StarterApiExceptionHandlerTest {

    private final StarterApiExceptionHandler handler = new StarterApiExceptionHandler(new StarterMapper());

    @ParameterizedTest
    @CsvSource({"TOO_LARGE, 413", "HOLDS_INSTANCE_DATA, 409", "CONFLICT, 409", "INVALID, 422"})
    void mapsEachRejectionToItsHttpStatusAndPreservesTheReport(ImportRejectedException.Reason reason, int status) {
        ImportReport report = ImportReport.rejected(true, "inventory", "1.0.0",
                List.of(new ImportReport.Error("manifest.yaml", "Import refused")));

        var response = handler.handleRejected(new ImportRejectedException(report, reason));

        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getBody()).isEqualTo(new StarterMapper().toModel(report));
    }

    @Test
    void returnsNotFoundWithTheStableErrorCodeAndMessage() {
        var response = handler.handleNotFound(new StarterNotFoundException("Unknown starter"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isEqualTo(new ErrorResponse("starter.not-found", "Unknown starter"));
    }

    @Test
    void returnsServiceUnavailableWithTheStableErrorCodeAndMessage() {
        var response = handler.handleRegistryUnavailable(new RegistryUnavailableException("Registry offline"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody()).isEqualTo(new ErrorResponse("starter.registry-unavailable", "Registry offline"));
    }

    @Test
    void returnsUnprocessableForARefusedExportWithItsStableCode() {
        var response = handler.handleExportRefused(
                new com.processpuzzle.starter.usecase.ExportRefusedException("export.bad-scope", "Not a scope"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(response.getBody()).isEqualTo(new ErrorResponse("export.bad-scope", "Not a scope"));
    }

    @Test
    void mapsEachReasonOfARefusedDraftImportToItsStatus() {
        var report = com.processpuzzle.starter.usecase.DraftImportReport.rejected(false, "organization",
                java.util.List.of(new com.processpuzzle.starter.usecase.ImportReport.Error(null, "no")), java.util.List.of());

        assertThat(handler.handleDraftImportRefused(new com.processpuzzle.starter.usecase.DraftImportRefusedException(report,
                com.processpuzzle.starter.usecase.DraftImportRefusedException.Reason.PENDING_DRAFTS)).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
        assertThat(handler.handleDraftImportRefused(new com.processpuzzle.starter.usecase.DraftImportRefusedException(report,
                com.processpuzzle.starter.usecase.DraftImportRefusedException.Reason.TOO_LARGE)).getStatusCode())
                .isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
        var invalid = handler.handleDraftImportRefused(new com.processpuzzle.starter.usecase.DraftImportRefusedException(report,
                com.processpuzzle.starter.usecase.DraftImportRefusedException.Reason.INVALID));
        assertThat(invalid.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(invalid.getBody().getErrors()).singleElement().satisfies(error -> assertThat(error.getMessage()).isEqualTo("no"));
    }
}
