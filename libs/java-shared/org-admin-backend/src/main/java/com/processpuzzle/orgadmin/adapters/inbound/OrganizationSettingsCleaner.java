package com.processpuzzle.orgadmin.adapters.inbound;

import com.processpuzzle.orgadmin.domain.OrganizationDefaultsRepository;
import com.processpuzzle.shared.event.OrganizationDeletedEvent;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Deletes an erased tenant's settings. {@code BEFORE_COMMIT} so the delete joins the erasing transaction: a tenant is
 * erased in every feature or in none. Named, because other features declare a cleaner too.
 */
@Component("orgAdminSettingsCleaner")
public class OrganizationSettingsCleaner {

    private final OrganizationDefaultsRepository repository;

    public OrganizationSettingsCleaner(OrganizationDefaultsRepository repository) {
        this.repository = repository;
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onOrganizationDeleted(OrganizationDeletedEvent event) {
        repository.eraseByOrgKey(event.orgKey());
    }
}
