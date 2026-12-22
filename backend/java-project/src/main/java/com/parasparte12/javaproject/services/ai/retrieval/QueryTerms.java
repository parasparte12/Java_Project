package com.parasparte12.javaproject.services.ai.retrieval;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What a question is looking for, extracted with simple rules. Plain Java, no Spring.
 *
 * @param identifiers exact code names: camelCase / PascalCase, snake_case and dotted config keys
 * @param fileNames   file names such as {@code pom.xml} or {@code src/App.java}, lower case
 * @param words       remaining meaningful words in lower case (no stop words)
 * @param overview    true for questions about the project as a whole ("What is the purpose of this project?")
 */
public record QueryTerms(List<String> identifiers, List<String> fileNames, List<String> words, boolean overview) {

    private static final int MAX_TS_TERMS = 12;

    private static final Pattern SPLIT = Pattern.compile("[\\s,;:!?()\\[\\]{}\"'`<>=*+|]+");
    private static final Pattern FILE_NAME = Pattern.compile(
            "[\\w./-]*\\.(java|kt|kts|js|jsx|mjs|ts|tsx|py|go|rs|rb|php|cs|md|mdx|txt|xml|yml|yaml|json|toml"
                    + "|properties|gradle|sql|sh|css|scss|html|vue|svelte)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DOTTED_KEY = Pattern.compile("[a-zA-Z][\\w-]*(\\.[\\w-]+)+");
    private static final Pattern CAMEL_CASE = Pattern.compile("[a-z][a-z0-9]*[A-Z][A-Za-z0-9]*");
    private static final Pattern PASCAL_CASE = Pattern.compile("[A-Z][a-z0-9]+[A-Z][A-Za-z0-9]*");
    private static final Pattern SNAKE_CASE = Pattern.compile("[A-Za-z][A-Za-z0-9]*(_[A-Za-z0-9]+)+");
    private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]+");

    private static final Pattern OVERVIEW = Pattern.compile(
            "\\b(purpose|overview|summar\\w*|introduc\\w*|architecture|tech stack|readme|getting started"
                    + "|what (is|does) (this|the) (project|repo|repository|app|application|codebase)"
                    + "|about (this|the) (project|repo|repository|app|codebase)"
                    + "|how (do|can) i (run|start|install|set up|setup|build) (it|this|the))\\b");

    /** Product names written in CamelCase that are words, not code identifiers. */
    private static final Set<String> NOT_IDENTIFIERS = Set.of(
            "github", "gitlab", "javascript", "typescript", "postgresql", "mysql", "mongodb", "oauth",
            "graphql", "youtube", "linkedin", "devpilot", "intellij", "vscode", "macos", "iphone");

    private static final Set<String> STOP_WORDS = Set.of(
            "what", "which", "where", "when", "why", "how", "who", "whom", "does", "did", "the", "this", "that",
            "these", "those", "and", "for", "with", "from", "into", "are", "was", "were", "been", "can", "could",
            "should", "would", "will", "about", "there", "here", "its", "use", "used", "uses", "using", "work",
            "works", "working", "get", "gets", "set", "make", "makes", "code", "file", "files", "project",
            "repo", "repository", "please", "explain", "show", "tell", "give", "find", "look", "like", "you",
            "your", "our", "all", "any", "some", "has", "have", "not", "but", "out", "via", "than", "then",
            "them", "they", "his", "her", "doing", "done", "happen", "happens", "implemented", "defined");

    public static QueryTerms parse(String question) {
        String text = question == null ? "" : question;
        Set<String> identifiers = new LinkedHashSet<>();
        Set<String> fileNames = new LinkedHashSet<>();

        for (String raw : SPLIT.split(text)) {
            String token = stripEdgePunctuation(raw);
            if (token.isEmpty()) {
                continue;
            }
            if (FILE_NAME.matcher(token).matches()) {
                fileNames.add(token.toLowerCase(Locale.ROOT));
            } else if (isIdentifier(token)) {
                identifiers.add(token);
            }
        }

        Set<String> words = new LinkedHashSet<>();
        for (String word : NON_ALNUM.split(text.toLowerCase(Locale.ROOT))) {
            if (word.length() >= 3 && !STOP_WORDS.contains(word)) {
                words.add(word);
            }
        }

        boolean overview = OVERVIEW.matcher(text.toLowerCase(Locale.ROOT)).find();
        return new QueryTerms(List.copyOf(identifiers), List.copyOf(fileNames), List.copyOf(words), overview);
    }

    /** True when the question names something exact (an identifier or a file name). */
    public boolean hasExactTerms() {
        return !identifiers.isEmpty() || !fileNames.isEmpty();
    }

    /**
     * A Postgres {@code to_tsquery} string for the exact names in the question, each matched as a prefix, for
     * example {@code githubapiclient:* | pom:* | xml:*}. Plain words are left out on purpose: they match many
     * unrelated chunks, and vector search already covers meaning. Empty when the question names nothing exact.
     * Only [a-z0-9] characters are used, so the string is always valid.
     */
    public String toTsQuery() {
        Set<String> terms = new LinkedHashSet<>();
        List<String> sources = new ArrayList<>(identifiers.stream().map(id -> id.toLowerCase(Locale.ROOT)).toList());
        fileNames.forEach(name -> sources.add(name.substring(name.lastIndexOf('/') + 1)));
        for (String source : sources) {
            for (String part : NON_ALNUM.split(source.toLowerCase(Locale.ROOT))) {
                if (part.length() >= 3 && !STOP_WORDS.contains(part)) {
                    terms.add(part);
                }
            }
        }
        return String.join(" | ", terms.stream().limit(MAX_TS_TERMS).map(term -> term + ":*").toList());
    }

    private static boolean isIdentifier(String token) {
        if (NOT_IDENTIFIERS.contains(token.toLowerCase(Locale.ROOT))) {
            return false;
        }
        return CAMEL_CASE.matcher(token).matches()
                || PASCAL_CASE.matcher(token).matches()
                || SNAKE_CASE.matcher(token).matches()
                // at least 5 characters, so "e.g" or "i.e" in a sentence is not a config key
                || (token.length() >= 5 && DOTTED_KEY.matcher(token).matches());
    }

    /** Removes sentence punctuation such as a final "." from "README.md." or "@" from "@Async". */
    private static String stripEdgePunctuation(String token) {
        int start = 0;
        int end = token.length();
        while (start < end && !Character.isLetterOrDigit(token.charAt(start)) && token.charAt(start) != '_'
                && token.charAt(start) != '.') {
            start++;
        }
        while (end > start && !Character.isLetterOrDigit(token.charAt(end - 1)) && token.charAt(end - 1) != '_') {
            end--;
        }
        return token.substring(start, end);
    }
}
