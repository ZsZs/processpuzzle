package com.processpuzzle.orgadmin.usecases.inbound;

import com.processpuzzle.core.tenancy.OrganizationGuard;
import com.processpuzzle.orgadmin.domain.OrganizationDefaults;
import com.processpuzzle.orgadmin.domain.OrganizationDefaultsRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Any member of the organization may read its defaults; every client needs them to render dates and quantities. */
@Service
public class FindOrganizationSettings {

    private final OrganizationDefaultsRepository repository;
    private final OrganizationGuard guard;

    FindOrganizationSettings(OrganizationDefaultsRepository repository, OrganizationGuard guard) {
        this.repository = repository;
        this.guard = guard;
    }

    /** A tenant with nothing saved gets a row's worth of "no preference", not a 404. */
    @Transactional(readOnly = true)
    public OrganizationDefaults execute(String orgKey) {
        guard.requireAccess(orgKey);
        return repository.findById(orgKey).orElseGet(() -> new OrganizationDefaults(orgKey));
    }
}
