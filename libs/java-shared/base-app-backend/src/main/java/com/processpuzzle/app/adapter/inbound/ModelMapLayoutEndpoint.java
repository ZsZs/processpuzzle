package com.processpuzzle.app.adapter.inbound;

import com.processpuzzle.app.api.BaseAppModelMapApi;
import com.processpuzzle.app.model.ModelMapLayoutInput;
import com.processpuzzle.app.usecase.DeleteModelMapLayout;
import com.processpuzzle.app.usecase.FindModelMapLayout;
import com.processpuzzle.app.usecase.SaveModelMapLayout;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ModelMapLayoutEndpoint implements BaseAppModelMapApi {

    private final FindModelMapLayout findLayout;
    private final SaveModelMapLayout saveLayout;
    private final DeleteModelMapLayout deleteLayout;
    private final ModelMapLayoutMapper mapper;

    public ModelMapLayoutEndpoint(FindModelMapLayout findLayout, SaveModelMapLayout saveLayout,
                                  DeleteModelMapLayout deleteLayout, ModelMapLayoutMapper mapper) {
        this.findLayout = findLayout;
        this.saveLayout = saveLayout;
        this.deleteLayout = deleteLayout;
        this.mapper = mapper;
    }

    @Override
    public ResponseEntity<com.processpuzzle.app.model.ModelMapLayout> getModelMapLayout(String orgKey, String view) {
        return ResponseEntity.ok(mapper.toModel(findLayout.execute(orgKey, view)));
    }

    @Override
    public ResponseEntity<com.processpuzzle.app.model.ModelMapLayout> saveModelMapLayout(
            String orgKey, String view, ModelMapLayoutInput input) {
        SaveModelMapLayout.Result result = saveLayout.execute(orgKey, view, mapper.toDomain(input));
        return ResponseEntity.status(result.created() ? 201 : 200).body(mapper.toModel(result.layout()));
    }

    @Override
    public ResponseEntity<Void> deleteModelMapLayout(String orgKey, String view) {
        deleteLayout.execute(orgKey, view);
        return ResponseEntity.noContent().build();
    }
}
