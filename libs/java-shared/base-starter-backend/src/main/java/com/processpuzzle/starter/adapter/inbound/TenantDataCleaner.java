package com.processpuzzle.starter.adapter.inbound;

import com.processpuzzle.shared.event.OrganizationDeletedEvent;
import com.processpuzzle.starter.domain.DefinitionProvenanceRepository;
import com.processpuzzle.starter.domain.InstalledStarterRepository;
import com.processpuzzle.starter.domain.StarterRecordProvenanceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Deletes this feature's tenant-scoped rows — installed starters, definition provenance and record provenance — when
 * a tenant is deleted. {@link TransactionPhase#BEFORE_COMMIT}, as in base-app's handler of the same
 * name: the deletes join the deleting transaction and commit with it; see
 * {@link OrganizationDeletedEvent}.
 */
@Component("starterTenantDataCleaner")
public class TenantDataCleaner {

    private static final Logger LOG = LoggerFactory.getLogger(TenantDataCleaner.class);

    private final InstalledStarterRepository installedStarterRepository;
    private final DefinitionProvenanceRepository provenanceRepository;
    private final StarterRecordProvenanceRepository recordProvenanceRepository;

    public TenantDataCleaner(InstalledStarterRepository installedStarterRepository,
                             DefinitionProvenanceRepository provenanceRepository,
                             StarterRecordProvenanceRepository recordProvenanceRepository) {
        this.installedStarterRepository = installedStarterRepository;
        this.provenanceRepository = provenanceRepository;
        this.recordProvenanceRepository = recordProvenanceRepository;
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onOrganizationDeleted(OrganizationDeletedEvent event) {
        LOG.info("Organization '{}' deleted; removing its installed starters and their provenance.", event.orgKey());
        provenanceRepository.deleteByOrgKey(event.orgKey());
        recordProvenanceRepository.deleteByOrgKey(event.orgKey());
        installedStarterRepository.deleteByOrgKey(event.orgKey());
    }
}
