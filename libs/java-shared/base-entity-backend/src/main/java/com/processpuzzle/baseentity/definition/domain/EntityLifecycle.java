package com.processpuzzle.baseentity.definition.domain;

import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Declarative behavior that is applied while an entity object is created.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EntityLifecycle {

    @Builder.Default
    private List<EntityCreateInitialization> onCreate = new ArrayList<>();
}
