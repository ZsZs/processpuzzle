package com.processpuzzle.orgadmin.usecases.inbound;

import com.processpuzzle.orgadmin.domain.OrganizationDefaults;
import com.processpuzzle.orgadmin.domain.OrganizationDefaultsRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * The zone an organization saved, for a host to hand to a feature that works in the tenant's local time. No access
 * check: the caller is already inside a tenant's request, and this answers an application, not a user.
 */
@Service
public class FindOrganizationTimeZone {

    private final OrganizationDefaultsRepository repository;

    FindOrganizationTimeZone(OrganizationDefaultsRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public Optional<String> execute(String orgKey) {
        return repository.findById(orgKey).map(OrganizationDefaults::getTimeZone);
    }
}
