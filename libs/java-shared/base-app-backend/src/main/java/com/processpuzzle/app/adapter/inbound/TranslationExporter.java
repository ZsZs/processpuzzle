package com.processpuzzle.app.adapter.inbound;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.util.DefaultIndenter;
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import com.fasterxml.jackson.core.util.Separators;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.processpuzzle.app.domain.AppDefinitionTranslation;
import com.processpuzzle.app.domain.AppDefinitionTranslationRepository;
import com.processpuzzle.app.domain.ModuleTranslation;
import com.processpuzzle.app.domain.ModuleTranslationRepository;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.ExportResult;
import com.processpuzzle.core.definition.ExportedFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes the <em>released</em> translated texts of modules and apps as bundle files,
 * {@code translations/modules/<key>/<locale>.json} and {@code translations/apps/<id>/<locale>.json}. A key is the one
 * {@link TranslationImportParticipant} records, {@code modules/<key>/<locale>}.
 *
 * <p>The texts are written exactly as stored, a flat JSON object with its keys sorted, two-space indent, LF line endings
 * and one trailing newline, so the same texts are the same bytes.
 */
@Component
public class TranslationExporter {

    private static final String GROUP = "translations/";

    private static final ObjectWriter JSON = writer();

    private final ModuleTranslationRepository moduleTranslations;
    private final AppDefinitionTranslationRepository appTranslations;

    public TranslationExporter(ModuleTranslationRepository moduleTranslations, AppDefinitionTranslationRepository appTranslations) {
        this.moduleTranslations = moduleTranslations;
        this.appTranslations = appTranslations;
    }

    @Transactional(readOnly = true)
    public ExportResult export(String orgKey, Set<String> keys) {
        return export(orgKey, keys, Channel.RELEASED);
    }

    public ExportResult export(String orgKey, Set<String> keys, Channel channel) {
        Map<String, Map<String, String>> released = new TreeMap<>();
        for (ModuleTranslation translation : moduleTranslations.findByOrgKeyAndChannel(orgKey, channel)) {
            released.put(key(BundleOwnedPath.MODULES, translation.getModuleKey(), translation.getLocale()), translation.getMessages());
        }
        for (AppDefinitionTranslation translation : appTranslations.findByOrgKeyAndChannel(orgKey, channel)) {
            released.put(key(BundleOwnedPath.APPS, translation.getAppId(), translation.getLocale()), translation.getMessages());
        }
        Set<String> notReleased = new LinkedHashSet<>(keys);
        List<ExportedFile> files = new ArrayList<>();
        released.forEach((key, messages) -> {
            if (notReleased.remove(key)) {
                files.add(new ExportedFile(GROUP + key + ".json", json(messages)));
            }
        });
        return new ExportResult(files, notReleased);
    }

    /**
     * The key of every translation the organization holds, in the form the participant fingerprints them by
     * ({@code modules/<key>/<locale>}, {@code apps/<id>/<locale>}), whichever revision, so a never-released one is named too.
     */
    @Transactional(readOnly = true)
    public Set<String> allKeys(String orgKey) {
        Set<String> keys = new TreeSet<>();
        for (Channel channel : Channel.values()) {
            moduleTranslations.findByOrgKeyAndChannel(orgKey, channel)
                    .forEach(translation -> keys.add(key(BundleOwnedPath.MODULES, translation.getModuleKey(), translation.getLocale())));
            appTranslations.findByOrgKeyAndChannel(orgKey, channel)
                    .forEach(translation -> keys.add(key(BundleOwnedPath.APPS, translation.getAppId(), translation.getLocale())));
        }
        return keys;
    }

    private static byte[] json(Map<String, String> messages) {
        try {
            return (JSON.writeValueAsString(new LinkedHashMap<>(messages)) + "\n").getBytes(StandardCharsets.UTF_8);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unable to write the translations", e);
        }
    }

    private static ObjectWriter writer() {
        DefaultPrettyPrinter printer = new DefaultPrettyPrinter(
                Separators.createDefaultInstance().withObjectFieldValueSpacing(Separators.Spacing.AFTER));
        // The default indenter uses the platform's line separator; a bundle is the same bytes everywhere.
        printer.indentObjectsWith(new DefaultIndenter("  ", "\n"));
        return new ObjectMapper().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).writer(printer);
    }

    private static String key(String ownerKind, String ownerKey, String locale) {
        return ownerKind + "/" + ownerKey + "/" + locale;
    }
}
