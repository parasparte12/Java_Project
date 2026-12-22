package com.parasparte12.javaproject.services.indexing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

class FileTextTest {

    @Test
    void plainUtf8TextIsKept() {
        FileText.Result result = FileText.decode("class App { String s = \"héllo\"; }".getBytes(StandardCharsets.UTF_8));

        assertFalse(result.skipped());
        assertEquals("class App { String s = \"héllo\"; }", result.text());
    }

    @Test
    void nullByteNearTheStartMeansBinary() {
        byte[] bytes = { 'P', 'K', 3, 4, 0, 0, 'x' };

        FileText.Result result = FileText.decode(bytes);

        assertTrue(result.skipped());
        assertNull(result.text());
        assertTrue(result.skipReason().contains("null bytes"));
    }

    @Test
    void utf16WithByteOrderMarkIsDecodedInsteadOfSkipped() {
        // What PowerShell's "Get-Process > out.txt" writes: UTF-16LE with a BOM, a null byte after every letter.
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xFF);
        out.write(0xFE);
        out.writeBytes("SELECT 1;\n".getBytes(StandardCharsets.UTF_16LE));

        FileText.Result result = FileText.decode(out.toByteArray());

        assertFalse(result.skipped());
        assertEquals("SELECT 1;\n", result.text());
    }

    @Test
    void utf8ByteOrderMarkIsRemoved() {
        byte[] bytes = { (byte) 0xEF, (byte) 0xBB, (byte) 0xBF, 'a', 'b' };

        assertEquals("ab", FileText.decode(bytes).text());
    }

    @Test
    void nullCharacterAfterTheSniffWindowIsStrippedSoPostgresAcceptsTheText() {
        byte[] bytes = new byte[FileText.SNIFF_BYTES + 3];
        Arrays.fill(bytes, (byte) 'a');
        bytes[FileText.SNIFF_BYTES + 1] = 0;

        FileText.Result result = FileText.decode(bytes);

        assertFalse(result.skipped());
        assertEquals(-1, result.text().indexOf('\0'));
        assertEquals(FileText.SNIFF_BYTES + 2, result.text().length());
    }

    @Test
    void mostlyInvalidUtf8MeansBinary() {
        byte[] bytes = new byte[400];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) (0x80 + (i % 64)); // continuation bytes without a start byte, no null bytes
        }

        FileText.Result result = FileText.decode(bytes);

        assertTrue(result.skipped());
        assertTrue(result.skipReason().contains("not valid UTF-8"));
    }

    @Test
    void aFewInvalidCharactersInSourceCodeAreTolerated() {
        // A Latin-1 comment in an otherwise ASCII file: one bad byte among many good ones.
        byte[] text = "// caf\u00e9 menu\nclass Menu {}\n".getBytes(StandardCharsets.ISO_8859_1);

        assertFalse(FileText.decode(text).skipped());
    }

    @Test
    void emptyOrMissingContentIsEmptyText() {
        assertEquals("", FileText.decode(new byte[0]).text());
        assertEquals("", FileText.decode(null).text());
    }

    @Test
    void cleanRemovesOnlyNullCharacters() {
        assertEquals("a\tb\nc", FileText.clean("a\0\tb\n\0c"));
        assertNull(FileText.clean(null));
    }
}
