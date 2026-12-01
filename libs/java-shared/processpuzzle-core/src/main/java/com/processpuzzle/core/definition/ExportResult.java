package com.processpuzzle.core.definition;

import java.util.List;
import java.util.Set;

/**
 * What one participant exports for a set of keys: the files, and the keys it left out because the organization has
 * no <em>released</em> revision of them — a definition that was never released is not part of what was tested, so it is
 * named in the export's report, not written. A key the organization does not have at all is left out the same way.
 *
 * @param files       one per definition (or per owner and locale, or per asset), in a stable order
 * @param notReleased the requested keys with no released revision
 */
public record ExportResult(List<ExportedFile> files, Set<String> notReleased) {

    public ExportResult {
        files = files == null ? List.of() : List.copyOf(files);
        notReleased = notReleased == null ? Set.of() : Set.copyOf(notReleased);
    }

    public static ExportResult empty() {
        return new ExportResult(List.of(), Set.of());
    }
}
