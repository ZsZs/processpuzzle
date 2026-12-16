package com.processpuzzle.baseentity.definition.domain;

import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Declarative behavior that is applied while an entity object is created.
 *
 * <p>Value equality matters: the definition stores this as JSON, and Hibernate reloads it as a new instance. Without
 * {@code equals}, every loaded definition looks changed and is updated, which bumps its version.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class EntityLifecycle {

    @Builder.Default
    private List<EntityCreateInitialization> onCreate = new ArrayList<>();
}
