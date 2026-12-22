package com.parasparte12.javaproject.services.ai;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.parasparte12.javaproject.dto.CitationDto;

/**
 * Chooses which of the retrieved chunks are shown as citation chips under an answer.
 *
 * <p>The model still gets every retrieved chunk as context; this only decides what the user sees.
 * Similarity scores are too close together to tell relevant from merely related chunks, so the choice
 * uses what the question and the answer actually name:
 * <ol>
 *   <li>the question names a file that was retrieved: only that file's chunks;</li>
 *   <li>otherwise, if enabled: the retrieved files the answer mentions (full path, short path or file name);</li>
 *   <li>otherwise: the first chunks in ranking order.</li>
 * </ol>
 * Every rule keeps the ranking order and shows at most {@code maxCitations} chips.
 *
 * @param retrieved    the retrieved chunks as citations, best first (empty when no relevant code was found)
 * @param question     the user's question
 * @param maxCitations the most chips to show
 * @param fromAnswer   whether rule 2 is used
 */
public record CitationSelector(List<CitationDto> retrieved, String question, int maxCitations, boolean fromAnswer) {

    /** Something that looks like a path or file name with an extension, such as {@code src/App.java}. */
    private static final Pattern PATH_LIKE = Pattern.compile("[A-Za-z0-9_.\\-/\\\\]*[A-Za-z0-9_\\-]\\.[A-Za-z0-9]+");

    public CitationSelector {
        retrieved = retrieved == null ? List.of() : List.copyOf(retrieved);
        maxCitations = Math.max(1, maxCitations);
    }

    /** @param answer the (possibly partial) answer text; null is treated as empty */
    public List<CitationDto> select(String answer) {
        if (retrieved.isEmpty()) {
            return List.of();
        }
        List<CitationDto> named = mentionedIn(question);
        if (!named.isEmpty()) {
            return capped(named);
        }
        if (fromAnswer) {
            List<CitationDto> cited = mentionedIn(answer);
            if (!cited.isEmpty()) {
                return capped(cited);
            }
        }
        return capped(retrieved);
    }

    /** The retrieved chunks whose file is mentioned in the text, in ranking order. */
    private List<CitationDto> mentionedIn(String text) {
        Set<String> mentions = pathMentions(text);
        if (mentions.isEmpty()) {
            return List.of();
        }
        return retrieved.stream()
                .filter(citation -> matchesAny(citation.filePath(), mentions))
                .toList();
    }

    /**
     * Path-like words in the text, lower case, with "/" separators and without a leading "./" or "/".
     * Words that match no retrieved file are simply ignored later.
     */
    static Set<String> pathMentions(String text) {
        Set<String> mentions = new LinkedHashSet<>();
        if (text == null || text.isBlank()) {
            return mentions;
        }
        Matcher matcher = PATH_LIKE.matcher(text);
        while (matcher.find()) {
            String mention = matcher.group().replace('\\', '/').toLowerCase(Locale.ROOT);
            while (mention.startsWith("./") || mention.startsWith("/")) {
                mention = mention.substring(mention.startsWith("./") ? 2 : 1);
            }
            if (!mention.isEmpty()) {
                mentions.add(mention);
            }
        }
        return mentions;
    }

    /**
     * A mention matches a path when it is the whole path or a suffix that starts at a folder boundary:
     * "src/app.java" and "app.java" match "backend/src/App.java", but "pp.java" does not.
     */
    static boolean matchesAny(String filePath, Set<String> mentions) {
        if (filePath == null) {
            return false;
        }
        String path = filePath.replace('\\', '/').toLowerCase(Locale.ROOT);
        for (String mention : mentions) {
            if (path.equals(mention) || path.endsWith("/" + mention)) {
                return true;
            }
        }
        return false;
    }

    private List<CitationDto> capped(List<CitationDto> citations) {
        List<CitationDto> unique = new ArrayList<>(new LinkedHashSet<>(citations));
        return unique.size() > maxCitations ? List.copyOf(unique.subList(0, maxCitations)) : List.copyOf(unique);
    }
}
