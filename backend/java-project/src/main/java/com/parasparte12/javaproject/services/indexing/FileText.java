package com.parasparte12.javaproject.services.indexing;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Turns the raw bytes of a file into text that PostgreSQL can store, or explains why the file is skipped.
 *
 * <p>PostgreSQL text cannot contain the null character (U+0000), so a single one makes the whole insert fail.
 * Files often contain null bytes because they are binary, or because they are UTF-16 text (Windows tools
 * such as PowerShell's {@code >} write UTF-16). UTF-16 with a byte order mark is decoded properly;
 * other files with null bytes near the start are treated as binary, like Git does.
 */
public final class FileText {

    /** How many bytes are inspected to decide whether a file is binary (Git uses the same amount). */
    static final int SNIFF_BYTES = 8000;
    /** Share of invalid UTF-8 characters above which a file is treated as binary. */
    static final double MAX_INVALID_SHARE = 0.10;

    private static final char REPLACEMENT_CHAR = '\uFFFD';

    /**
     * @param text       the cleaned text, or null when the file is skipped
     * @param skipReason why the file is skipped, or null
     */
    public record Result(String text, String skipReason) {

        public boolean skipped() {
            return skipReason != null;
        }

        static Result skip(String reason) {
            return new Result(null, reason);
        }
    }

    private FileText() {
    }

    public static Result decode(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return new Result("", null);
        }
        if (startsWith(bytes, 0xEF, 0xBB, 0xBF)) {
            return fromText(decode(bytes, 3, StandardCharsets.UTF_8));
        }
        if (startsWith(bytes, 0xFF, 0xFE)) {
            return fromText(decode(bytes, 2, StandardCharsets.UTF_16LE));
        }
        if (startsWith(bytes, 0xFE, 0xFF)) {
            return fromText(decode(bytes, 2, StandardCharsets.UTF_16BE));
        }
        if (hasNullByte(bytes)) {
            return Result.skip("looks binary (contains null bytes)");
        }
        return fromText(new String(bytes, StandardCharsets.UTF_8));
    }

    /** Removes characters PostgreSQL text cannot store. Today that is only the null character. */
    public static String clean(String text) {
        return text == null || text.indexOf('\0') < 0 ? text : text.replace("\0", "");
    }

    private static Result fromText(String text) {
        if (invalidShare(text) > MAX_INVALID_SHARE) {
            return Result.skip("looks binary (not valid UTF-8 text)");
        }
        return new Result(clean(text), null);
    }

    private static double invalidShare(String text) {
        int length = Math.min(text.length(), SNIFF_BYTES);
        if (length == 0) {
            return 0;
        }
        int invalid = 0;
        for (int i = 0; i < length; i++) {
            if (text.charAt(i) == REPLACEMENT_CHAR) {
                invalid++;
            }
        }
        return (double) invalid / length;
    }

    private static boolean hasNullByte(byte[] bytes) {
        int length = Math.min(bytes.length, SNIFF_BYTES);
        for (int i = 0; i < length; i++) {
            if (bytes[i] == 0) {
                return true;
            }
        }
        return false;
    }

    private static boolean startsWith(byte[] bytes, int... prefix) {
        if (bytes.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if ((bytes[i] & 0xFF) != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static String decode(byte[] bytes, int offset, Charset charset) {
        return new String(Arrays.copyOfRange(bytes, offset, bytes.length), charset);
    }
}
