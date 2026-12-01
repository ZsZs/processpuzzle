package com.processpuzzle.core.definition;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;

/**
 * One file of an export, at its path inside the bundle, written the way a hand-authored starter lays its files out:
 * {@code <group>/<name>}, the group being one of the manifest's {@code contents} groups ({@code entities},
 * {@code rules}, ...). A file written by {@link DefinitionImportParticipant#export} loads again through the same
 * participant's {@code apply}.
 *
 * @param path    relative, with {@code /} separators, no {@code ..}
 * @param content the file's bytes
 */
public record ExportedFile(String path, byte[] content) {

    public ExportedFile {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(content, "content");
        if (path.startsWith("/") || path.contains("..") || path.contains("\\")) {
            throw new IllegalArgumentException("Not a relative bundle path: " + path);
        }
        content = content.clone();
    }

    @Override
    public byte[] content() {
        return content.clone();
    }

    /**
     * A file name for a definition key: letters, digits, {@code .}, {@code -} and {@code _} stay, every other character is
     * written as {@code %} and its two hex digits, so no two keys share a name and none can leave its directory.
     */
    public static String fileName(String key) {
        StringBuilder name = new StringBuilder();
        for (byte b : key.getBytes(StandardCharsets.UTF_8)) {
            char c = (char) (b & 0xFF);
            if (c < 0x80 && (Character.isLetterOrDigit(c) || c == '.' || c == '-' || c == '_')) {
                name.append(c);
            } else {
                name.append('%').append(String.format("%02X", b & 0xFF));
            }
        }
        // ".." and "." are legal key characters but not legal file names.
        return name.toString().replaceAll("^\\.", "%2E");
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ExportedFile file && path.equals(file.path) && Arrays.equals(content, file.content);
    }

    @Override
    public int hashCode() {
        return 31 * path.hashCode() + Arrays.hashCode(content);
    }

    @Override
    public String toString() {
        return "ExportedFile[" + path + ", " + content.length + " bytes]";
    }
}
