package com.processpuzzle.app.adapter.inbound;

import com.processpuzzle.app.domain.AppAsset;
import com.processpuzzle.app.domain.AppAssetRepository;
import com.processpuzzle.app.domain.ModuleAsset;
import com.processpuzzle.app.domain.ModuleAssetRepository;
import com.processpuzzle.app.usecase.exception.AppAssetNotFoundException;
import com.processpuzzle.app.usecase.exception.ModuleAssetNotFoundException;
import com.processpuzzle.app.usecase.exception.ModuleAssetStoreUnavailableException;
import com.processpuzzle.app.usecase.port.ModuleAssetStore;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.ExportResult;
import com.processpuzzle.core.definition.ExportedFile;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes the <em>released</em> files of modules and apps, byte for byte, at {@code assets/modules/<key>/<path>} and
 * {@code assets/apps/<id>/<path>}. A key is the one {@link AssetImportParticipant} records, the path without its
 * first segment ({@code modules/<key>/<path>}), so the file's path is {@code assets/} and the key.
 *
 * <p>The bytes come from the object store, by the hash the released record names. Nothing is sanitised or re-encoded on
 * the way out: checking an untrusted file is the import's job. A record whose content the store no longer has is an
 * error, not a silently shorter export.
 */
@Component
public class AssetExporter {

    private static final String GROUP = "assets/";

    private final ModuleAssetRepository moduleAssets;
    private final AppAssetRepository appAssets;
    private final ObjectProvider<ModuleAssetStore> store;

    public AssetExporter(ModuleAssetRepository moduleAssets, AppAssetRepository appAssets, ObjectProvider<ModuleAssetStore> store) {
        this.moduleAssets = moduleAssets;
        this.appAssets = appAssets;
        this.store = store;
    }

    @Transactional(readOnly = true)
    public ExportResult export(String orgKey, Set<String> keys) {
        return export(orgKey, keys, Channel.RELEASED);
    }

    public ExportResult export(String orgKey, Set<String> keys, Channel channel) {
        Set<String> notReleased = new LinkedHashSet<>(keys);
        List<ExportedFile> files = new ArrayList<>();
        ModuleAssetStore objects = null;
        for (ModuleAsset asset : moduleAssets.findByOrgKeyAndChannel(orgKey, channel)) {
            String key = BundleOwnedPath.MODULES + "/" + asset.getModuleKey() + "/" + asset.getPath();
            if (notReleased.remove(key)) {
                objects = objects == null ? objects() : objects;
                files.add(new ExportedFile(GROUP + key, objects.get(orgKey, asset.getSha256())
                        .orElseThrow(() -> new ModuleAssetNotFoundException(orgKey, asset.getModuleKey(), asset.getPath()))));
            }
        }
        for (AppAsset asset : appAssets.findByOrgKeyAndChannel(orgKey, channel)) {
            String key = BundleOwnedPath.APPS + "/" + asset.getAppId() + "/" + asset.getPath();
            if (notReleased.remove(key)) {
                objects = objects == null ? objects() : objects;
                files.add(new ExportedFile(GROUP + key, objects.get(orgKey, asset.getSha256())
                        .orElseThrow(() -> new AppAssetNotFoundException(orgKey, asset.getAppId(), asset.getPath()))));
            }
        }
        files.sort(Comparator.comparing(ExportedFile::path));
        return new ExportResult(files, notReleased);
    }

    /**
     * The key of every asset the organization holds ({@code modules/<key>/<path>}, {@code apps/<id>/<path>}), whichever
     * revision. Only the rows are read — the hash and the path — never the files in the object store.
     */
    @Transactional(readOnly = true)
    public Set<String> allKeys(String orgKey) {
        Set<String> keys = new java.util.TreeSet<>();
        for (Channel channel : Channel.values()) {
            moduleAssets.findByOrgKeyAndChannel(orgKey, channel)
                    .forEach(asset -> keys.add(BundleOwnedPath.MODULES + "/" + asset.getModuleKey() + "/" + asset.getPath()));
            appAssets.findByOrgKeyAndChannel(orgKey, channel)
                    .forEach(asset -> keys.add(BundleOwnedPath.APPS + "/" + asset.getAppId() + "/" + asset.getPath()));
        }
        return keys;
    }

    private ModuleAssetStore objects() {
        ModuleAssetStore objects = store.getIfAvailable();
        if (objects == null) {
            throw new ModuleAssetStoreUnavailableException("No object store is configured for assets.");
        }
        return objects;
    }
}
