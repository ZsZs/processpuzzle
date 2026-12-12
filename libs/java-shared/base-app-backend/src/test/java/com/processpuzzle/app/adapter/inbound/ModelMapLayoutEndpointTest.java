package com.processpuzzle.app.adapter.inbound;

import com.processpuzzle.app.domain.ModelMapLayout;
import com.processpuzzle.app.domain.ModelMapPosition;
import com.processpuzzle.app.model.ModelMapLayoutInput;
import com.processpuzzle.app.usecase.DeleteModelMapLayout;
import com.processpuzzle.app.usecase.FindModelMapLayout;
import com.processpuzzle.app.usecase.SaveModelMapLayout;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ModelMapLayoutEndpointTest {

    private static final String ORG = "org-1";
    private static final String VIEW = "all";

    private FindModelMapLayout find;
    private SaveModelMapLayout save;
    private DeleteModelMapLayout delete;
    private ModelMapLayoutEndpoint endpoint;

    @BeforeEach
    void setUp() {
        find = mock(FindModelMapLayout.class);
        save = mock(SaveModelMapLayout.class);
        delete = mock(DeleteModelMapLayout.class);
        endpoint = new ModelMapLayoutEndpoint(find, save, delete, new ModelMapLayoutMapper());
    }

    private static ModelMapLayout layout() {
        return new ModelMapLayout(ORG, VIEW, List.of(new ModelMapPosition("entity:order", 1, 2)));
    }

    @Test
    void get_shouldReturnTheLayout() {
        when(find.execute(ORG, VIEW)).thenReturn(layout());

        ResponseEntity<com.processpuzzle.app.model.ModelMapLayout> response = endpoint.getModelMapLayout(ORG, VIEW);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getView()).isEqualTo(VIEW);
    }

    @Test
    void save_shouldAnswer201WhenTheViewWasNeverArranged() {
        when(save.execute(eq(ORG), eq(VIEW), any())).thenReturn(new SaveModelMapLayout.Result(layout(), true));

        ResponseEntity<com.processpuzzle.app.model.ModelMapLayout> response = endpoint.saveModelMapLayout(ORG, VIEW, new ModelMapLayoutInput());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    @Test
    void save_shouldAnswer200WhenReplacing() {
        when(save.execute(eq(ORG), eq(VIEW), any())).thenReturn(new SaveModelMapLayout.Result(layout(), false));

        ResponseEntity<com.processpuzzle.app.model.ModelMapLayout> response = endpoint.saveModelMapLayout(ORG, VIEW, new ModelMapLayoutInput());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void delete_shouldAnswer204() {
        ResponseEntity<Void> response = endpoint.deleteModelMapLayout(ORG, VIEW);

        verify(delete).execute(ORG, VIEW);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    }
}
