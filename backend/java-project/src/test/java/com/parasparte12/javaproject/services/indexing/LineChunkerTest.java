package com.parasparte12.javaproject.services.indexing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import com.parasparte12.javaproject.services.indexing.LineChunker.Chunk;

class LineChunkerTest {

    private final LineChunker chunker = new LineChunker();

    /** "line1\nline2\n..." with the given number of lines. */
    private static String lines(int count) {
        return IntStream.rangeClosed(1, count)
                .mapToObj(i -> "line" + i)
                .collect(Collectors.joining("\n"));
    }

    @Test
    void smallFileIsOneChunkWithFullRange() {
        List<Chunk> chunks = chunker.split("a\nb\nc", 100, 0);

        assertEquals(List.of(new Chunk("a\nb\nc", 1, 3)), chunks);
    }

    @Test
    void rangesAreCorrectWithoutOverlap() {
        // each line is 5 chars, 2 lines + newline = 11 chars
        List<Chunk> chunks = chunker.split(lines(6), 11, 0);

        assertEquals(List.of(
                new Chunk("line1\nline2", 1, 2),
                new Chunk("line3\nline4", 3, 4),
                new Chunk("line5\nline6", 5, 6)), chunks);
    }

    @Test
    void overlapRepeatsTheLastLinesOfThePreviousChunk() {
        // 3 lines fit in 17 chars; one line (6 chars with newline) of overlap
        List<Chunk> chunks = chunker.split(lines(5), 17, 6);

        assertEquals(new Chunk("line1\nline2\nline3", 1, 3), chunks.get(0));
        assertEquals(new Chunk("line3\nline4\nline5", 3, 5), chunks.get(1));
        assertEquals(2, chunks.size());
    }

    @Test
    void overlapIsCappedAtHalfOfMaxChars() {
        // asking for a huge overlap must behave like overlap = maxChars / 2
        assertEquals(chunker.split(lines(20), 17, 8), chunker.split(lines(20), 17, 10_000));
    }

    @Test
    void longLineIsCutIntoPiecesWithTheSameLineNumber() {
        String content = "short\n" + "x".repeat(25) + "\nend";

        List<Chunk> chunks = chunker.split(content, 10, 0);

        assertEquals(List.of(
                new Chunk("short", 1, 1),
                new Chunk("x".repeat(10), 2, 2),
                new Chunk("x".repeat(10), 2, 2),
                new Chunk("x".repeat(5) + "\nend", 2, 3)), chunks);
        chunks.forEach(chunk -> assertTrue(chunk.text().length() <= 10));
    }

    @Test
    void crlfIsNormalisedToLf() {
        List<Chunk> chunks = chunker.split("a\r\nb\r\nc\r\n", 100, 0);

        assertEquals(List.of(new Chunk("a\nb\nc", 1, 3)), chunks);
    }

    @Test
    void emptyOrBlankContentGivesNoChunks() {
        assertTrue(chunker.split(null, 100, 10).isEmpty());
        assertTrue(chunker.split("", 100, 10).isEmpty());
        assertTrue(chunker.split("  \n\n \n", 100, 10).isEmpty());
    }

    @Test
    void trailingNewlineDoesNotAddALine() {
        assertEquals(List.of(new Chunk("a\nb", 1, 2)), chunker.split("a\nb\n", 100, 0));
    }

    @Test
    void neverEmitsBlankChunks() {
        List<Chunk> chunks = chunker.split("a\n\n\n\n\nb", 1, 0);

        assertEquals(List.of(new Chunk("a", 1, 1), new Chunk("b", 6, 6)), chunks);
    }

    @Test
    @Timeout(10) // an infinite loop would hang here instead of finishing in milliseconds
    void alwaysMovesForwardAndCoversEveryLine() {
        String content = lines(500) + "\n" + "y".repeat(3000) + "\n" + lines(50);
        int totalLines = 551;

        for (int maxChars : new int[] { 1, 2, 7, 50, 800 }) {
            for (int overlap : new int[] { 0, 1, 100, 10_000 }) {
                List<Chunk> chunks = chunker.split(content, maxChars, overlap);

                assertFalse(chunks.isEmpty());
                assertEquals(1, chunks.get(0).startLine());
                assertEquals(totalLines, chunks.get(chunks.size() - 1).endLine());
                // every chunk adds at least one new character, so there can never be more chunks than characters
                assertTrue(chunks.size() <= content.length());
                for (int i = 1; i < chunks.size(); i++) {
                    assertTrue(chunks.get(i).startLine() >= chunks.get(i - 1).startLine());
                    assertTrue(chunks.get(i).endLine() >= chunks.get(i - 1).endLine());
                }
                chunks.forEach(chunk -> assertFalse(chunk.text().isBlank()));
            }
        }
    }
}
