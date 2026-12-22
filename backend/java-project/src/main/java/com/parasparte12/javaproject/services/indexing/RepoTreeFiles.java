package com.parasparte12.javaproject.services.indexing;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The files of a GitHub tree response that are worth indexing, with their blob SHAs.
 * One recursive tree call lists every file with its SHA, so no call per file is needed to find changes.
 *
 * @param blobShas  blob SHA by path, in tree order
 * @param truncated true when GitHub cut the tree short because the repository is very large
 */
public record RepoTreeFiles(Map<String, String> blobShas, boolean truncated) {

    public static RepoTreeFiles from(Map<String, Object> tree, CodeFileFilter fileFilter, long maxFileBytes) {
        if (tree == null || !(tree.get("tree") instanceof List<?> entries)) {
            return new RepoTreeFiles(Map.of(), false);
        }

        Map<String, String> files = new LinkedHashMap<>();
        for (Object item : entries) {
            if (!(item instanceof Map<?, ?> entry) || !"blob".equals(String.valueOf(entry.get("type")))) {
                continue;
            }
            Object path = entry.get("path");
            Object sha = entry.get("sha");
            long size = entry.get("size") instanceof Number n ? n.longValue() : 0L;
            if (path != null && sha != null && fileFilter.isEligible(path.toString(), size, maxFileBytes)) {
                files.put(path.toString(), sha.toString());
            }
        }
        return new RepoTreeFiles(Collections.unmodifiableMap(files), Boolean.TRUE.equals(tree.get("truncated")));
    }
}
