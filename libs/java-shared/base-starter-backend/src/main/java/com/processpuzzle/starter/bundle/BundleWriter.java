package com.processpuzzle.starter.bundle;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Writes a bundle zip: {@code manifest.yaml} first, then the files in path order, every entry with the same fixed time.
 * The same files always give the same bytes, so an export can be compared, hashed and committed without a timestamp
 * making every one of them different. The zip the packager builds is deterministic for the same reason.
 */
public final class BundleWriter {

    /** The earliest time a zip entry can carry (1980-01-01), which says "no time". */
    private static final long FIXED_TIME = java.time.LocalDateTime.of(1980, 1, 1, 0, 0)
            .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();

    private BundleWriter() {
    }

    /**
     * @param manifest the bytes of {@code manifest.yaml}
     * @param files    every other file, by path relative to the bundle root
     */
    public static byte[] write(byte[] manifest, Map<String, byte[]> files) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            put(zip, BundleReader.MANIFEST, manifest);
            for (Map.Entry<String, byte[]> file : new TreeMap<>(files).entrySet()) {
                put(zip, file.getKey(), file.getValue());
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Unable to write the bundle", e);
        }
        return bytes.toByteArray();
    }

    private static void put(ZipOutputStream zip, String path, byte[] content) throws IOException {
        ZipEntry entry = new ZipEntry(path);
        entry.setTime(FIXED_TIME);
        zip.putNextEntry(entry);
        zip.write(content);
        zip.closeEntry();
    }
}
