package com.processpuzzle.core.definition;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Imports the definitions of one kind from a bundle file into one organization.
 *
 * <p>Implemented by each feature library for its own definitions, in that library's own seed YAML
 * format, and collected by {@code base-starter-backend}. The importer runs every participant inside a
 * single transaction it owns, and a dry run is that same transaction rolled back. Two obligations
 * follow for an implementation:
 * <ul>
 *   <li>{@link #apply} must write through the transaction it is called in, and must not commit it;</li>
 *   <li>any side effect outside the database — an in-memory cache, an engine registration — must be
 *       deferred until after commit, or a dry run leaves it behind.</li>
 * </ul>
 */
public interface DefinitionImportParticipant {

    /** One of {@link DefinitionKinds}' kind constants. */
    String kind();

    /** Where this kind runs relative to the others; see {@link DefinitionKinds}' order constants. */
    int order();

    /**
     * Validates and writes the definitions of one file, all or nothing: either every definition in
     * the file is written, or none is and {@link ParticipantResult#errors()} says why.
     *
     * @param fileName the file's path inside the bundle, for error messages
     */
    ParticipantResult apply(String orgKey, String fileName, byte[] yaml);

    /**
     * Deletes every definition of this kind in the organization, the first step of installing a
     * starter: a starter replaces what the organization had rather than merging into it. Called in
     * reverse {@link #order()}, inside the same transaction as {@link #apply}, and only once the
     * importer has made sure no {@link InstanceDataProbe} reports data that could still refer to a
     * definition.
     *
     * @return the keys deleted
     */
    List<String> removeAll(String orgKey);

    /**
     * The canonical JSON of each key's current state in the database, for telling an untouched
     * definition from a customized one. Must be stable: the same stored definition always yields the
     * same string, so volatile fields such as ids, versions and audit timestamps are left out. A key
     * that does not exist is absent from the result.
     */
    Map<String, String> fingerprints(String orgKey, Set<String> keys);

    /**
     * Whether this kind can be upgraded definition by definition: {@link #keysIn}, {@link #applyOnly} and
     * {@link #removeDrafts} are implemented. A kind that cannot is left out of an upgrade, which says so.
     */
    default boolean supportsUpgrade() {
        return false;
    }

    /** The keys of the definitions {@code yaml} holds, as {@link #fingerprints} knows them. */
    default Set<String> keysIn(String fileName, byte[] yaml) {
        throw new UnsupportedOperationException(kind() + " cannot be upgraded definition by definition");
    }

    /**
     * As {@link #apply}, for the definitions of the file whose key is in {@code keys} only; the others are neither
     * read nor written. A file with none of them writes nothing.
     */
    default ParticipantResult applyOnly(String orgKey, String fileName, byte[] yaml, Set<String> keys) {
        throw new UnsupportedOperationException(kind() + " cannot be upgraded definition by definition");
    }

    /**
     * Removes the <em>drafts</em> of these definitions, as the designer's delete would: the released rows stay until
     * the next release, which then removes them if the data allows. A definition something still depends on is kept,
     * with the reason, not an error.
     */
    default DefinitionRemoval removeDrafts(String orgKey, Set<String> keys) {
        throw new UnsupportedOperationException(kind() + " cannot be upgraded definition by definition");
    }

    /**
     * Whether {@link #export} is implemented. A kind that cannot export is left out of an export, which says so.
     */
    default boolean supportsExport() {
        return false;
    }

    /**
     * The files of these definitions in the format {@link #apply} reads, so that importing them into another
     * organization gives the same definitions back. The contract an implementation keeps:
     * <ul>
     *   <li><b>One revision per channel.</b> Released, what was released is what was tested: a key without a released
     *       revision is not written but named in {@link ExportResult#notReleased()}. Draft, the revision the designers are
     *       working on, which the publish gate exports right after an install wrote it, so that the export can be compared
     *       with the bundle; a key without a draft is named the same way. A kind with a single revision exports that one.</li>
     *   <li><b>One file per definition</b> (a translation: per owner and locale; an asset: per file), at
     *       {@code <group>/<name>}, the group being the manifest's {@code contents} group of this kind, so the files can
     *       be unzipped over a starter's directory. {@link ExportedFile#fileName} turns a key into a file name.</li>
     *   <li><b>Canonical bytes.</b> The same stored definition always yields the same bytes ({@link CanonicalYaml}):
     *       no ids, versions, audit fields or release state, and the lists that are sets sorted.</li>
     *   <li><b>Read only.</b> No write, no side effect; safe inside a read-only transaction.</li>
     * </ul>
     *
     * @param keys the definitions to export, as {@link #fingerprints} knows them
     */
    default ExportResult export(String orgKey, Set<String> keys) {
        return export(orgKey, keys, Channel.RELEASED);
    }

    /**
     * As {@link #export(String, Set)}, of the revision in {@code channel}: {@link Channel#RELEASED} is what the organization
     * runs; {@link Channel#DRAFT} is the revision an install or an upgrade just wrote, read inside its transaction before a
     * dry run rolls it back.
     */
    default ExportResult export(String orgKey, Set<String> keys, Channel channel) {
        throw new UnsupportedOperationException(kind() + " cannot be exported");
    }

    /**
     * The keys of every definition of this kind the organization holds, in the form {@link #fingerprints} and
     * {@link #export} know them, whichever revision holds them: a definition that exists only as a draft is listed
     * too, so that an export can say it was left out because it was never released. What the organization reads from a
     * common is not its own and is not listed. Read only. Implemented by every participant that {@link #supportsExport}.
     */
    default Set<String> allKeys(String orgKey) {
        throw new UnsupportedOperationException(kind() + " cannot list its keys");
    }
}
