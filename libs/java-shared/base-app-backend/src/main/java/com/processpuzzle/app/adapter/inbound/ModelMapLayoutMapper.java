package com.processpuzzle.app.adapter.inbound;

import com.processpuzzle.app.domain.ModelMapLayout;
import com.processpuzzle.app.domain.ModelMapPosition;
import com.processpuzzle.app.model.ModelMapLayoutInput;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.stereotype.Component;

/** Converts between the generated model-map DTOs and the domain's positions. */
@Component
public class ModelMapLayoutMapper {

    public List<ModelMapPosition> toDomain(ModelMapLayoutInput input) {
        if (input == null || input.getPositions() == null) {
            return List.of();
        }
        return input.getPositions().stream()
                .map(row -> new ModelMapPosition(row.getElementId(), row.getX(), row.getY()))
                .toList();
    }

    public com.processpuzzle.app.model.ModelMapLayout toModel(ModelMapLayout layout) {
        com.processpuzzle.app.model.ModelMapLayout model = new com.processpuzzle.app.model.ModelMapLayout();
        model.setOrgKey(layout.getOrgKey());
        model.setView(layout.getViewKey());
        model.setPositions(layout.getPositions().stream().map(ModelMapLayoutMapper::toRow).toList());
        model.setVersion(layout.getVersion());
        model.setCreatedAt(layout.getCreatedAt() == null ? null : layout.getCreatedAt().atOffset(ZoneOffset.UTC));
        model.setUpdatedAt(layout.getUpdatedAt() == null ? null : layout.getUpdatedAt().atOffset(ZoneOffset.UTC));
        return model;
    }

    private static com.processpuzzle.app.model.ModelMapPosition toRow(ModelMapPosition position) {
        com.processpuzzle.app.model.ModelMapPosition row = new com.processpuzzle.app.model.ModelMapPosition();
        row.setElementId(position.elementId());
        row.setX(position.x());
        row.setY(position.y());
        return row;
    }
}
