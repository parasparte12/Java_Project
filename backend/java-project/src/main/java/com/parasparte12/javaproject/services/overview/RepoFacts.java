package com.parasparte12.javaproject.services.overview;

import java.util.List;

/**
 * Facts about a repository, collected by plain code from its file list (no model involved).
 * They are shown as they are and are the only thing the model is allowed to describe.
 *
 * @param totalFiles    files outside dependency and build folders
 * @param languages     file count per language, largest first
 * @param modules       folders with their own build file, such as a Maven or npm project
 * @param buildFiles    build, container and config files that were recognised
 * @param topLevel      top-level folders with their file count, largest first
 * @param topLevelFiles files directly in the repository root
 * @param entryPoints   files that look like program entry points by their name
 * @param readmePath    the root README, or null
 */
public record RepoFacts(
        int totalFiles,
        List<LanguageCount> languages,
        List<Module> modules,
        List<ConfigFile> buildFiles,
        List<Folder> topLevel,
        List<String> topLevelFiles,
        List<String> entryPoints,
        String readmePath) {

    public record LanguageCount(String language, int files) {
    }

    /** @param path folder of the module, "." for the repository root */
    public record Module(String path, String kind) {
    }

    public record ConfigFile(String path, String kind) {
    }

    public record Folder(String name, int files) {
    }
}
