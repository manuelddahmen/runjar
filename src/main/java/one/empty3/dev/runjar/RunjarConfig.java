package one.empty3.dev.runjar;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Loads additional Maven repositories from {@code ~/.runjar.repos}
 * (or the path specified by {@code RUNJAR_REPOS_FILE}).
 *
 * <p>Each non-empty, non-comment line may be either a Gradle repository shorthand
 * (e.g. {@code google()}, {@code gradlePluginPortal()}, {@code jitpack}) or a repository URL
 * (e.g. {@code https://jitpack.io}).
 */
public final class RunjarConfig {

    public static final String DEFAULT_FILENAME = ".runjar.repos";

    public static Path defaultReposFile() {
        String override = System.getenv("RUNJAR_REPOS_FILE");
        if (override != null && !override.isBlank()) {
            return Path.of(override.trim());
        }
        return Path.of(System.getProperty("user.home"), DEFAULT_FILENAME);
    }

    public static List<String> loadRepositories() {
        return loadRepositories(defaultReposFile());
    }

    public static List<String> loadRepositories(Path configFile) {
        if (configFile == null || !Files.isRegularFile(configFile)) {
            return List.of();
        }
        try {
            return parseRepositories(Files.readAllLines(configFile, StandardCharsets.UTF_8));
        } catch (IOException e) {
            System.err.println("[runjar] Warning: could not read " + configFile + ": " + e.getMessage());
            return List.of();
        }
    }

    static List<String> parseRepositories(List<String> lines) {
        Set<String> repos = new LinkedHashSet<>();
        for (String raw : lines) {
            String line = stripComment(raw).trim();
            if (line.isEmpty()) {
                continue;
            }
            repos.add(line);
        }
        return new ArrayList<>(repos);
    }

    /**
     * Merges repositories from {@code ~/.runjar.repos} and CLI {@code --repo} options (deduplicated).
     */
    public static List<String> mergeRepositories(List<String> configRepos, List<String> cliRepos) {
        Set<String> merged = new LinkedHashSet<>();
        merged.addAll(configRepos);
        merged.addAll(cliRepos);
        return List.copyOf(merged);
    }

    /**
     * Converts a repository entry (shorthand like {@code google()} or URL) into a Gradle DSL snippet.
     */
    public static String toGradleRepositoryDsl(String entry) {
        String trimmed = entry.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        return switch (lower) {
            case "google", "google()" -> "google()";
            case "gradlepluginportal", "gradlepluginportal()" -> "gradlePluginPortal()";
            case "mavenlocal", "mavenlocal()" -> "mavenLocal()";
            case "mavencentral", "mavencentral()" -> "mavenCentral()";
            case "jitpack", "jitpack()" -> "maven { url = uri('https://jitpack.io') }";
            default -> "maven { url = uri('" + trimmed.replace("\\", "\\\\").replace("'", "\\'") + "') }";
        };
    }

    private static String stripComment(String line) {
        // Only treat '#' as a comment at start of line or preceded by whitespace (preserves URL fragments)
        for (int i = 0; i < line.length(); i++) {
            if (line.charAt(i) == '#' && (i == 0 || Character.isWhitespace(line.charAt(i - 1)))) {
                return line.substring(0, i);
            }
        }
        return line;
    }
}
