package com.parasparte12.javaproject.services.indexing;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits text into chunks along line boundaries and remembers which lines each chunk covers.
 *
 * <p>Plain Java with no Spring, so it is easy to unit-test. Line numbers are 1-based.
 * A line longer than {@code maxChars} is cut into pieces that keep the same line number.
 */
public final class LineChunker {

    /** One chunk of text and the (inclusive) line range it came from. */
    public record Chunk(String text, int startLine, int endLine) {
    }

    /** A line, or a piece of a long line, together with its line number. */
    private record Piece(String text, int line) {
    }

    public List<Chunk> split(String content, int maxChars, int overlapChars) {
        if (maxChars < 1) {
            throw new IllegalArgumentException("maxChars must be at least 1");
        }
        if (content == null || content.isBlank()) {
            return List.of();
        }

        List<Piece> pieces = toPieces(normalise(content), maxChars);
        int overlapCap = Math.max(0, Math.min(overlapChars, maxChars / 2));

        List<Chunk> chunks = new ArrayList<>();
        int start = 0;
        while (start < pieces.size()) {
            int end = fillChunk(pieces, start, maxChars);
            addChunk(chunks, pieces, start, end);
            if (end >= pieces.size()) {
                break;
            }
            start = overlapStart(pieces, start, end, overlapCap, maxChars);
        }
        return chunks;
    }

    /** CRLF and lone CR become LF; one trailing newline is ignored. */
    private static String normalise(String content) {
        String text = content.replace("\r\n", "\n").replace('\r', '\n');
        return text.endsWith("\n") ? text.substring(0, text.length() - 1) : text;
    }

    private static List<Piece> toPieces(String text, int maxChars) {
        List<Piece> pieces = new ArrayList<>();
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            int lineNumber = i + 1;
            if (line.length() <= maxChars) {
                pieces.add(new Piece(line, lineNumber));
                continue;
            }
            for (int from = 0; from < line.length(); from += maxChars) {
                pieces.add(new Piece(line.substring(from, Math.min(line.length(), from + maxChars)), lineNumber));
            }
        }
        return pieces;
    }

    /** Returns the exclusive end index: as many pieces as fit, but always at least one. */
    private static int fillChunk(List<Piece> pieces, int start, int maxChars) {
        int size = pieces.get(start).text().length();
        int end = start + 1;
        while (end < pieces.size() && size + 1 + pieces.get(end).text().length() <= maxChars) {
            size += 1 + pieces.get(end).text().length();
            end++;
        }
        return end;
    }

    private static void addChunk(List<Chunk> chunks, List<Piece> pieces, int start, int end) {
        StringBuilder text = new StringBuilder();
        for (int i = start; i < end; i++) {
            if (i > start) {
                text.append('\n');
            }
            text.append(pieces.get(i).text());
        }
        if (text.toString().isBlank()) {
            return; // never emit chunks that contain only empty lines
        }
        chunks.add(new Chunk(text.toString(), pieces.get(start).line(), pieces.get(end - 1).line()));
    }

    /**
     * Where the next chunk starts: a few pieces before {@code end} so that chunks overlap.
     * The overlap is limited so the next chunk still has room for the piece at {@code end},
     * and the result is always greater than {@code start}, so the loop always moves forward.
     */
    private static int overlapStart(List<Piece> pieces, int start, int end, int overlapCap, int maxChars) {
        int budget = Math.min(overlapCap, maxChars - pieces.get(end).text().length() - 1);
        int next = end;
        int used = 0;
        while (next - 1 > start) {
            int cost = pieces.get(next - 1).text().length() + 1;
            if (used + cost > budget) {
                break;
            }
            used += cost;
            next--;
        }
        return next;
    }
}
