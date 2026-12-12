package com.processpuzzle.app.adapter.inbound;

import com.processpuzzle.app.domain.ModelMapLayout;
import com.processpuzzle.app.domain.ModelMapPosition;
import com.processpuzzle.app.model.ModelMapLayoutInput;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ModelMapLayoutMapperTest {

    private final ModelMapLayoutMapper mapper = new ModelMapLayoutMapper();

    private static com.processpuzzle.app.model.ModelMapPosition row(String id, double x, double y) {
        com.processpuzzle.app.model.ModelMapPosition row = new com.processpuzzle.app.model.ModelMapPosition();
        row.setElementId(id);
        row.setX(x);
        row.setY(y);
        return row;
    }

    @Test
    void toDomain_shouldCarryEveryRow() {
        ModelMapLayoutInput input = new ModelMapLayoutInput();
        input.setPositions(List.of(row("entity:order", 1.5, 2.5), row("rule:r1", 3.0, 4.0)));

        assertThat(mapper.toDomain(input)).containsExactly(new ModelMapPosition("entity:order", 1.5, 2.5), new ModelMapPosition("rule:r1", 3.0, 4.0));
    }

    @Test
    void toDomain_shouldTreatNoInputAsNoPositions() {
        assertThat(mapper.toDomain(null)).isEmpty();
        assertThat(mapper.toDomain(new ModelMapLayoutInput())).isEmpty();
    }

    @Test
    void toModel_shouldExposeTheViewAndItsPositions() {
        ModelMapLayout layout = new ModelMapLayout("org-1", "all", List.of(new ModelMapPosition("entity:order", 1, 2)));

        com.processpuzzle.app.model.ModelMapLayout model = mapper.toModel(layout);

        assertThat(model.getOrgKey()).isEqualTo("org-1");
        assertThat(model.getView()).isEqualTo("all");
        assertThat(model.getPositions()).hasSize(1);
        assertThat(model.getPositions().get(0).getElementId()).isEqualTo("entity:order");
        assertThat(model.getPositions().get(0).getX()).isEqualTo(1.0);
        assertThat(model.getCreatedAt()).isNull();
    }
}
