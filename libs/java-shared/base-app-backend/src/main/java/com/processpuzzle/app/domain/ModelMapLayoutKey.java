package com.processpuzzle.app.domain;

import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Composite primary key of {@link ModelMapLayout}: one arrangement per organization and view. */
@Getter
@Setter
@EqualsAndHashCode
@NoArgsConstructor
@AllArgsConstructor
public class ModelMapLayoutKey implements Serializable {

    private static final long serialVersionUID = 1L;

    private String orgKey;
    private String viewKey;
}
