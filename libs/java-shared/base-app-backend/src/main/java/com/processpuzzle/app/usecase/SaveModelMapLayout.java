package com.processpuzzle.app.usecase;

import com.processpuzzle.app.domain.ModelMapLayout;
import com.processpuzzle.app.domain.ModelMapLayoutRepository;
import com.processpuzzle.app.domain.ModelMapPosition;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Creates or replaces the arrangement of a view: an upsert, because saving a layout twice is the normal case. */
@Service
@Transactional
public class SaveModelMapLayout {

    private final ModelMapLayoutRepository repository;
    private final OrganizationGuard guard;

    public SaveModelMapLayout(ModelMapLayoutRepository repository, OrganizationGuard guard) {
        this.repository = repository;
        this.guard = guard;
    }

    public Result execute(String orgKey, String view, List<ModelMapPosition> positions) {
        guard.requireDesign(orgKey);
        Optional<ModelMapLayout> existing = repository.findByOrgKeyAndViewKey(orgKey, view);
        if (existing.isEmpty()) {
            return new Result(repository.save(new ModelMapLayout(orgKey, view, positions)), true);
        }
        ModelMapLayout target = existing.get();
        target.replacePositions(positions);
        return new Result(repository.save(target), false);
    }

    public record Result(ModelMapLayout layout, boolean created) {
    }
}
