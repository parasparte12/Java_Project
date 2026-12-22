package com.parasparte12.javaproject.services.overview;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Checks the Mermaid text the model wrote before it is stored or shown.
 *
 * <p>Model output is never trusted: only a small flowchart made of nodes, edges and subgraphs is accepted.
 * Directives, click handlers, styles, links, HTML and unusual characters are rejected, and so is anything
 * too large. The browser renders it with Mermaid's "strict" security level as a second line of defence.
 */
public final class MermaidValidator {

    static final int MAX_CHARS = 2000;
    static final int MAX_LINES = 40;

    private static final Pattern HEADER = Pattern.compile("(flowchart|graph)\\s+(TD|TB|LR|RL|BT);?",
            Pattern.CASE_INSENSITIVE);
    /** Letters, digits, spaces and the punctuation flowcharts need. No {@code < & # % ` $ \ @ *}. */
    private static final Pattern SAFE_LINE = Pattern.compile("[\\p{L}\\p{N} _\\-.,:;()\\[\\]{}|/'\">+=!?]*");
    private static final List<String> FORBIDDEN_STARTS = List.of(
            "click", "style", "classdef", "class ", "linkstyle", "%%", "call", "href", "init");
    private static final Pattern EDGE = Pattern.compile("--|==|-\\.");

    /**
     * @param diagram the cleaned diagram, or null when it was rejected
     * @param problem why it was rejected, or null
     */
    public record Result(String diagram, String problem) {

        public boolean valid() {
            return diagram != null;
        }

        static Result reject(String problem) {
            return new Result(null, problem);
        }
    }

    private MermaidValidator() {
    }

    public static Result validate(String text) {
        if (text == null || text.isBlank()) {
            return Result.reject("no diagram was written");
        }
        List<String> lines = new ArrayList<>();
        for (String raw : text.replace("\r\n", "\n").split("\n")) {
            String line = raw.strip();
            if (!line.isEmpty() && !line.startsWith("```")) {
                lines.add(line);
            }
        }
        if (lines.isEmpty()) {
            return Result.reject("no diagram was written");
        }
        String diagram = String.join("\n", lines);
        if (diagram.length() > MAX_CHARS || lines.size() > MAX_LINES) {
            return Result.reject("the diagram is too large");
        }
        if (!HEADER.matcher(lines.get(0)).matches()) {
            return Result.reject("only flowcharts are allowed");
        }

        boolean hasEdge = false;
        for (String line : lines.subList(1, lines.size())) {
            String lower = line.toLowerCase(Locale.ROOT);
            if (!SAFE_LINE.matcher(line).matches()) {
                return Result.reject("the diagram contains characters that are not allowed");
            }
            if (FORBIDDEN_STARTS.stream().anyMatch(lower::startsWith) || lower.contains("://")
                    || lower.contains("javascript:")) {
                return Result.reject("the diagram uses features that are not allowed");
            }
            hasEdge |= EDGE.matcher(line).find();
        }
        if (!hasEdge) {
            return Result.reject("the diagram has no connections");
        }
        return new Result(diagram, null);
    }
}
