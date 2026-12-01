package com.processpuzzle.starter.usecase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.processpuzzle.core.definition.CanonicalYaml;
import com.processpuzzle.starter.bundle.StarterManifest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Writes the {@code manifest.yaml} of an export. A starter's export starts from the manifest of the version the
 * organization installed, so what only a person writes — description, category, tags, locales, author, license, the
 * mount hints, the common it needs, the icon, its earlier migrations — carries over as it is; only what the export
 * recomputes changes: the version, the list of files, and the integrity hashes (dropped, the packager writes them).
 * Written in the canonical form, so the same export gives the same manifest.
 */
final class ExportManifests {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());
    private static final Set<String> DROPPED = Set.of("integrity");

    private ExportManifests() {
    }

    /**
     * @param installed the installed version's {@code manifest.yaml}
     * @param version   the version the export proposes
     * @param contents  the files of the export by group, in the order the importer must read them
     */
    static byte[] forStarter(byte[] installed, String version, Map<String, List<String>> contents) {
        return forStarter(installed, version, contents, null);
    }

    /** @param migrations the migration files the version carries, the earlier ones and the new one; null leaves the installed list */
    static byte[] forStarter(byte[] installed, String version, Map<String, List<String>> contents, List<String> migrations) {
        ObjectNode tree = parse(installed);
        DROPPED.forEach(tree::remove);
        tree.put("version", version);
        tree.set("contents", YAML.valueToTree(contents));
        if (migrations != null) {
            tree.set("migrations", YAML.valueToTree(migrations));
        }
        return CanonicalYaml.of(tree, Set.of());
    }

    /** An export of a whole organization: version 2, because it carries applications, and not publishable. */
    static byte[] forOrganization(String orgKey, Map<String, List<String>> contents) {
        ObjectNode tree = YAML.createObjectNode();
        tree.put("manifestVersion", 2);
        tree.put("kind", StarterManifest.KIND_EXPORT);
        tree.put("scope", StarterManifest.SCOPE_ORGANIZATION);
        tree.put("id", idOf(orgKey));
        tree.put("name", "Export of " + orgKey);
        tree.put("version", "0.0.0");
        tree.put("description", "Every definition of the organization '" + orgKey + "', as it was released.");
        tree.put("definitionSchemaVersion", 1);
        tree.set("contents", YAML.valueToTree(contents));
        return CanonicalYaml.of(tree, Set.of());
    }

    /** A slug for the manifest's id: lower-case letters, digits and dashes. */
    static String idOf(String orgKey) {
        String slug = orgKey.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        return "export-" + (slug.isEmpty() ? "organization" : slug);
    }

    private static ObjectNode parse(byte[] manifest) {
        try {
            JsonNode tree = YAML.readTree(manifest);
            if (tree instanceof ObjectNode object) {
                return object;
            }
            throw new IllegalStateException("The installed manifest is not a YAML mapping.");
        } catch (IOException e) {
            throw new UncheckedIOException("Unable to read the installed manifest", e);
        }
    }
}
