package com.parasparte12.javaproject.services.indexing;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Difference between the files on GitHub now and the files in the index, compared by Git blob SHA.
 * A blob SHA is a fingerprint of the file content, so the same SHA means the same content.
 * All lists are sorted by path.
 *
 * @param added     on GitHub, not in the index
 * @param changed   in both, but with a different SHA
 * @param removed   in the index, no longer on GitHub (or no longer eligible for indexing)
 * @param unchanged in both with the same SHA
 */
public record IndexDiff(List<String> added, List<String> changed, List<String> removed, List<String> unchanged) {

    /**
     * @param current blob SHA by path for the files on GitHub
     * @param indexed blob SHA by path for the files in the index
     */
    public static IndexDiff between(Map<String, String> current, Map<String, String> indexed) {
        List<String> added = new ArrayList<>();
        List<String> changed = new ArrayList<>();
        List<String> unchanged = new ArrayList<>();
        List<String> removed = new ArrayList<>();

        current.forEach((path, sha) -> {
            String indexedSha = indexed.get(path);
            if (indexedSha == null) {
                added.add(path);
            } else if (indexedSha.equals(sha)) {
                unchanged.add(path);
            } else {
                changed.add(path);
            }
        });
        indexed.keySet().stream().filter(path -> !current.containsKey(path)).forEach(removed::add);

        return new IndexDiff(sorted(added), sorted(changed), sorted(removed), sorted(unchanged));
    }

    public boolean hasChanges() {
        return changedFileCount() > 0;
    }

    /** Number of files a sync has to touch: added, changed and removed. */
    public int changedFileCount() {
        return added.size() + changed.size() + removed.size();
    }

    /** Files whose content must be read and embedded: added and changed, sorted by path. */
    public List<String> filesToEmbed() {
        List<String> files = new ArrayList<>(added);
        files.addAll(changed);
        return sorted(files);
    }

    private static List<String> sorted(List<String> paths) {
        return paths.stream().sorted().toList();
    }
}
