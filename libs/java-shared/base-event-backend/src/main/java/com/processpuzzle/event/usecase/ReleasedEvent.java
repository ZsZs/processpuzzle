package com.processpuzzle.event.usecase;

import com.processpuzzle.shared.event.CatalogEventKind;
import java.util.List;

/**
 * A released event of the catalog as a consumer outside this module sees it: its kind, the entity type it is about (a
 * SYSTEM event only) and the parameters it declares.
 */
public record ReleasedEvent(CatalogEventKind kind, String subjectType, List<DeclaredParameter> parameters) {}
