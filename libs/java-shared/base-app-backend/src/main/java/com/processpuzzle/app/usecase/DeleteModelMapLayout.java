package com.processpuzzle.app.usecase;

import com.processpuzzle.app.domain.ModelMapLayout;
import com.processpuzzle.app.domain.ModelMapLayoutRepository;
import com.processpuzzle.app.usecase.exception.ModelMapLayoutNotFoundException;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class DeleteModelMapLayout {

    private final ModelMapLayoutRepository repository;
    private final OrganizationGuard guard;

    public DeleteModelMapLayout(ModelMapLayoutRepository repository, OrganizationGuard guard) {
        this.repository = repository;
        this.guard = guard;
    }

    public void execute(String orgKey, String view) {
        guard.requireDesign(orgKey);
        ModelMapLayout existing = repository.findByOrgKeyAndViewKey(orgKey, view)
                .orElseThrow(() -> new ModelMapLayoutNotFoundException(orgKey, view));
        repository.delete(existing);
    }
}
