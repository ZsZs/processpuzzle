package com.processpuzzle.baseentity.adapter.inbound;

import com.processpuzzle.baseentity.instances.domain.RecordPlanner.RecordInput;
import com.processpuzzle.baseentity.instances.usecases.inbound.LoadRecordsUseCase;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Imports a records file into an organization for an administrator (design §12.7): the same load a starter install makes,
 * as a portability and backup tool. All or nothing: a refused record keeps nothing and throws {@link RecordsRefusedException}
 * with the report that lists every record, so the caller sees all the problems at once. A dry run is the same load rolled
 * back, and returns its report even when records would be refused.
 */
@Component
public class RecordsImporter {

    private final OrganizationGuard guard;
    private final LoadRecordsUseCase loader;
    private final TransactionTemplate transactions;

    public RecordsImporter(OrganizationGuard guard, LoadRecordsUseCase loader, PlatformTransactionManager transactionManager) {
        this.guard = guard;
        this.loader = loader;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /**
     * @throws IllegalArgumentException when the file is not a list of entity records
     * @throws RecordsRefusedException  when a record is refused and this is not a dry run; nothing is kept
     */
    public LoadRecordsUseCase.Report execute(String orgKey, byte[] yaml, LoadRecordsUseCase.Mode mode, boolean dryRun) {
        guard.requireAdministration(orgKey);
        List<RecordInput> records = RecordsFile.parse(yaml);
        LoadRecordsUseCase.Report report = transactions.execute(status -> {
            LoadRecordsUseCase.Report loaded = loader.load(orgKey, records, mode, dryRun);
            if (loaded.hasRejected()) {
                status.setRollbackOnly();
            }
            return loaded;
        });
        if (report.hasRejected() && !dryRun) {
            throw new RecordsRefusedException(mode, report);
        }
        return report;
    }
}
