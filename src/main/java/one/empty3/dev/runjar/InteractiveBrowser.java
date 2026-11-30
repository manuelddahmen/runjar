package one.empty3.dev.runjar;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Interactive CLI for browsing Maven artifacts in a group (default: one.empty3),
 * scanning discovered main methods, and launching the user's selection.
 */
public final class InteractiveBrowser {

    public static final String DEFAULT_GROUP = "one.empty3";

    private final MavenCentralClient mavenClient;
    private final ClasspathResolver resolver;
    private final JavaLauncher launcher;
    private final BufferedReader reader;

    public InteractiveBrowser(MavenCentralClient mavenClient, ClasspathResolver resolver, JavaLauncher launcher) {
        this.mavenClient = mavenClient;
        this.resolver = resolver;
        this.launcher = launcher;
        this.reader = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
    }

    public int browseGroup(CliArgs baseArgs, String groupId) throws IOException, InterruptedException {
        System.out.println("Searching Maven artifacts for group '" + groupId + "'...");
        List<MavenCentralClient.ArtifactInfo> allArtifacts =
                mavenClient.listArtifacts(groupId, baseArgs.noCache(), baseArgs.verbose());
        if (allArtifacts.isEmpty()) {
            System.err.println("No artifacts found for group '" + groupId + "'.");
            return 1;
        }

        String filter = "";
        while (true) {
            List<MavenCentralClient.ArtifactInfo> visible = filterArtifacts(allArtifacts, filter);
            System.out.println();
            System.out.println("=== Artifacts in '" + groupId + "' (" + visible.size() + "/" + allArtifacts.size() + ")"
                    + (filter.isEmpty() ? "" : " [filter: " + filter + "]") + " ===");
            for (int i = 0; i < visible.size(); i++) {
                MavenCentralClient.ArtifactInfo a = visible.get(i);
                String label = a.groupId().equals(groupId)
                        ? a.artifactId()
                        : a.groupId() + ":" + a.artifactId();
                System.out.printf("  %2d. %-42s %-18s (%d version%s, %s)%n",
                        i + 1, label, a.latestVersion(),
                        a.versionCount(), a.versionCount() == 1 ? "" : "s", a.source());
            }
            System.out.println();
            System.out.print("Pick number, 'v <n>' versions, 'g <group>' switch group, text to filter, 'all' clear, 'q' quit: ");
            System.out.flush();

            String line = reader.readLine();
            if (line == null) {
                return 0;
            }
            line = line.trim();
            if (line.equalsIgnoreCase("q") || line.equalsIgnoreCase("quit") || line.equalsIgnoreCase("exit")) {
                return 0;
            }
            if (line.equalsIgnoreCase("all") || line.isEmpty()) {
                filter = "";
                continue;
            }

            if (line.toLowerCase(Locale.ROOT).startsWith("g ")) {
                String nextGroup = line.substring(2).trim();
                if (!nextGroup.isEmpty()) {
                    return browseGroup(baseArgs, nextGroup);
                }
                continue;
            }

            if (line.toLowerCase(Locale.ROOT).startsWith("v ")) {
                Integer idx = parseIndex(line.substring(2).trim(), visible.size());
                if (idx == null) {
                    System.out.println("Invalid artifact number.");
                    continue;
                }
                MavenCentralClient.ArtifactInfo chosen = visible.get(idx);
                String chosenVersion = pickVersion(chosen, baseArgs.verbose());
                if (chosenVersion != null) {
                    String coord = chosen.groupId() + ":" + chosen.artifactId() + ":" + chosenVersion;
                    browseMainClasses(baseArgs, coord);
                }
                continue;
            }

            Integer idx = parseIndex(line, visible.size());
            if (idx != null) {
                MavenCentralClient.ArtifactInfo chosen = visible.get(idx);
                browseMainClasses(baseArgs, chosen.coordinate());
            } else {
                filter = line;
            }
        }
    }

    public int browseMainClasses(CliArgs baseArgs, String coordinate) throws IOException, InterruptedException {
        CliArgs resolvedArgs = baseArgs.withArtifactAndMain(coordinate, "");
        System.out.println("\nResolving " + coordinate + " ...");
        String classpath = resolver.resolve(resolvedArgs);

        Path primaryJar = MainClassScanner.findPrimaryJar(classpath, coordinate);
        if (primaryJar == null) {
            System.err.println("Could not locate JAR for " + coordinate + " in resolved classpath.");
            return 1;
        }

        if (baseArgs.verbose()) {
            System.err.println("[runjar] Scanning JAR for main methods: " + primaryJar);
        }
        List<String> allMains = MainClassScanner.findMainClasses(primaryJar);
        if (allMains.isEmpty()) {
            System.out.println("No public classes with 'public static void main(String[])' found in " + primaryJar.getFileName());
            return 0;
        }

        if (baseArgs.listMains()) {
            for (String mainClass : allMains) {
                System.out.println(mainClass);
            }
            return 0;
        }

        String filter = "";
        while (true) {
            List<String> visible = filterStrings(allMains, filter);
            System.out.println();
            System.out.println("=== Main classes in " + coordinate + " (" + visible.size() + "/" + allMains.size() + ")"
                    + (filter.isEmpty() ? "" : " [filter: " + filter + "]") + " ===");
            for (int i = 0; i < visible.size(); i++) {
                System.out.printf("  %3d. %s%n", i + 1, visible.get(i));
            }
            System.out.println();
            System.out.print("Pick number to run, text to filter, 'all' to clear filter, 'b' back, or 'q' quit: ");
            System.out.flush();

            String line = reader.readLine();
            if (line == null) {
                return 0;
            }
            line = line.trim();
            if (line.equalsIgnoreCase("q") || line.equalsIgnoreCase("quit")) {
                System.exit(0);
            }
            if (line.equalsIgnoreCase("b") || line.equalsIgnoreCase("back")) {
                return 0;
            }
            if (line.equalsIgnoreCase("all") || line.isEmpty()) {
                filter = "";
                continue;
            }

            Integer idx = parseIndex(line, visible.size());
            if (idx != null) {
                String mainClass = visible.get(idx);
                List<String> appArgs = promptAppArgs();
                CliArgs launchArgs = baseArgs.withArtifactMainAndAppArgs(coordinate, mainClass, appArgs);
                System.out.println("\nRunning " + mainClass + " ...");
                int exitCode = launcher.launch(launchArgs, classpath);
                System.out.println("\n[runjar] Process exited with code " + exitCode);
            } else {
                filter = line;
            }
        }
    }

    private String pickVersion(MavenCentralClient.ArtifactInfo artifact, boolean verbose)
            throws IOException, InterruptedException {
        System.out.println("Fetching versions for " + artifact.groupId() + ":" + artifact.artifactId() + " ...");
        List<String> versions = mavenClient.listVersions(artifact.groupId(), artifact.artifactId(), verbose);
        if (versions.isEmpty()) {
            System.out.println("No versions found.");
            return null;
        }
        System.out.println("\nVersions of " + artifact.artifactId() + ":");
        for (int i = 0; i < versions.size(); i++) {
            System.out.printf("  %2d. %s%n", i + 1, versions.get(i));
        }
        System.out.print("Pick version number (or Enter to cancel): ");
        System.out.flush();
        String line = reader.readLine();
        if (line == null || line.isBlank()) {
            return null;
        }
        Integer idx = parseIndex(line.trim(), versions.size());
        return idx != null ? versions.get(idx) : null;
    }

    private List<String> promptAppArgs() throws IOException {
        System.out.print("App arguments (press Enter for none): ");
        System.out.flush();
        String line = reader.readLine();
        if (line == null || line.isBlank()) {
            return List.of();
        }
        return splitCommandArgs(line);
    }

    static List<String> splitCommandArgs(String line) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        char quoteChar = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == quoteChar) {
                    inQuotes = false;
                } else {
                    current.append(c);
                }
            } else if (c == '"' || c == '\'') {
                inQuotes = true;
                quoteChar = c;
            } else if (Character.isWhitespace(c)) {
                if (!current.isEmpty()) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }
        if (!current.isEmpty()) {
            tokens.add(current.toString());
        }
        return tokens;
    }

    private static List<MavenCentralClient.ArtifactInfo> filterArtifacts(
            List<MavenCentralClient.ArtifactInfo> list, String filter) {
        if (filter.isEmpty()) {
            return list;
        }
        String lower = filter.toLowerCase(Locale.ROOT);
        return list.stream()
                .filter(a -> a.groupAndArtifact().toLowerCase(Locale.ROOT).contains(lower)
                        || a.latestVersion().toLowerCase(Locale.ROOT).contains(lower))
                .toList();
    }

    private static List<String> filterStrings(List<String> list, String filter) {
        if (filter.isEmpty()) {
            return list;
        }
        String lower = filter.toLowerCase(Locale.ROOT);
        return list.stream()
                .filter(s -> s.toLowerCase(Locale.ROOT).contains(lower))
                .toList();
    }

    private static Integer parseIndex(String text, int max) {
        try {
            int n = Integer.parseInt(text);
            if (n >= 1 && n <= max) {
                return n - 1;
            }
        } catch (NumberFormatException ignored) {
        }
        return null;
    }
}
