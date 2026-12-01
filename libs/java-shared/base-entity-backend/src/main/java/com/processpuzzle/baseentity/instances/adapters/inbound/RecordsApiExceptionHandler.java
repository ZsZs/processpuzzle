package com.processpuzzle.baseentity.instances.adapters.inbound;

import com.processpuzzle.baseentity.adapter.inbound.RecordsRefusedException;
import com.processpuzzle.baseentity.model.RecordsImportReport;
import com.processpuzzle.core.exception.ApiAdviceOrder;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** A records import in which a record was refused answers 422 with the report that lists every record. */
@RestControllerAdvice(basePackages = "com.processpuzzle.baseentity")
@Order(ApiAdviceOrder.FEATURE)
public class RecordsApiExceptionHandler {

    @ExceptionHandler(RecordsRefusedException.class)
    public ResponseEntity<RecordsImportReport> handleRefused(RecordsRefusedException ex) {
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(RecordsEndpoint.toModel(ex.getMode(), ex.getReport()));
    }
}
