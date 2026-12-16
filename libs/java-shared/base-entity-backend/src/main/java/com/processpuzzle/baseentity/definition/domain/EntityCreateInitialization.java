package com.processpuzzle.baseentity.definition.domain;

import java.util.LinkedHashMap;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Copies a value resolved through reference attributes into a target attribute during creation. A {@code map}
 * fills each item of a multi-valued embedded target from the records of the source: it names, per item attribute,
 * the attribute of the record it takes its value from ({@code $id} for the record's own id).
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class EntityCreateInitialization {

    private String source;
    private String target;
    /** Null when unset, after a no-args construction; read it through {@link #mapping()}. */
    @Builder.Default
    private Map<String, String> map = new LinkedHashMap<>();

    public EntityCreateInitialization(String source, String target) {
        this(source, target, new LinkedHashMap<>());
    }

    /** The attribute mapping, never null. */
    public Map<String, String> mapping() {
        return map == null ? Map.of() : map;
    }
}
