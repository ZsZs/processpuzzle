package com.processpuzzle.app.usecase;

import com.processpuzzle.app.domain.ModelMapLayout;
import com.processpuzzle.app.domain.ModelMapLayoutRepository;
import com.processpuzzle.app.usecase.exception.ModelMapLayoutNotFoundException;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class FindModelMapLayout {

    private final ModelMapLayoutRepository repository;
    private final OrganizationGuard guard;

    public FindModelMapLayout(ModelMapLayoutRepository repository, OrganizationGuard guard) {
        this.repository = repository;
        this.guard = guard;
    }

    public ModelMapLayout execute(String orgKey, String view) {
        guard.requireDesign(orgKey);
        return repository.findByOrgKeyAndViewKey(orgKey, view)
                .orElseThrow(() -> new ModelMapLayoutNotFoundException(orgKey, view));
    }
}
