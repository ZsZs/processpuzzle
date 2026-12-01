package com.processpuzzle.starter.usecase;

import java.util.List;

/**
 * What an export holds and what it leaves out, for the screen that shows it before the file is downloaded.
 *
 * @param scope       {@code organization} or {@code starter:<id>}
 * @param id          the manifest's id
 * @param version     the manifest's version
 * @param files       every file of the bundle except the manifest, in manifest order
 * @param notReleased definitions left out because the organization has no released revision of them: they were never
 *                    released, so they were not tested
 * @param carried     files of the installed bundle copied unchanged, because nothing in the organization can
 *                    rewrite them yet (seed records, an icon, earlier migrations, a kind this deployment cannot export)
 * @param warnings    anything else the author should know before committing the files
 */
public record ExportReport(String scope, String id, String version, List<FileEntry> files, List<LeftOut> notReleased,
                           List<String> carried, List<String> warnings) {

    public ExportReport {
        files = List.copyOf(files);
        notReleased = List.copyOf(notReleased);
        carried = List.copyOf(carried);
        warnings = List.copyOf(warnings);
    }

    /** @param kind the definition kind, or {@code carried} for a file copied from the installed bundle */
    public record FileEntry(String path, String kind) {
    }

    public record LeftOut(String kind, String key) {
    }
}
