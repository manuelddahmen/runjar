package one.empty3.dev.runjar;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Discovers Maven artifacts and versions for a groupId (and its sub-groups)
 * directly from Maven Central (repo1.maven.org/maven2) and local ~/.m2.
 */
public final class MavenCentralClient {

    private static final String MAVEN_CENTRAL_BASE = "https://repo1.maven.org/maven2/";
    private static final Pattern HREF_DIR_PATTERN = Pattern.compile("href=\"([a-zA-Z0-9._-]+)/\"");
    private static final Pattern RELEASE_TAG = Pattern.compile("<release>([^<]+)</release>");
    private static final Pattern LATEST_TAG = Pattern.compile("<latest>([^<]+)</latest>");
    private static final Pattern LAST_UPDATED_TAG = Pattern.compile("<lastUpdated>(\\d+)</lastUpdated>");
    private static final Pattern VERSION_TAG = Pattern.compile("<version>([^<]+)</version>");
    private static final int MAX_SUBGROUP_DEPTH = 2;

    private final HttpClient httpClient;

    public record ArtifactInfo(
            String groupId,
            String artifactId,
            String latestVersion,
            int versionCount,
            long lastUpdated,
            String source
    ) {
        public String coordinate() {
            return groupId + ":" + artifactId + ":" + latestVersion;
        }

        public String groupAndArtifact() {
            return groupId + ":" + artifactId;
        }
    }

    public MavenCentralClient() {
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(20))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public List<ArtifactInfo> listArtifacts(String groupId, boolean verbose) throws IOException, InterruptedException {
        return listArtifacts(groupId, false, verbose);
    }

    public List<ArtifactInfo> listArtifacts(String groupId, boolean noCache, boolean verbose)
            throws IOException, InterruptedException {
        Map<String, ArtifactInfo> merged = new LinkedHashMap<>();

        Path cacheFile = groupCacheFile(groupId);
        List<ArtifactInfo> remote = null;
        if (!noCache) {
            remote = readCache(cacheFile, verbose);
        }

        if (remote == null) {
            try {
                remote = discoverFromRepo1(groupId, 0, verbose);
                writeCache(cacheFile, remote);
            } catch (IOException e) {
                if (verbose) {
                    System.err.println("[runjar] Maven Central lookup failed: " + e.getMessage());
                }
                List<ArtifactInfo> localOnly = scanLocalMavenRepo(groupId);
                if (localOnly.isEmpty()) {
                    throw new IOException("Failed to query Maven Central for group '" + groupId + "': " + e.getMessage(), e);
                }
                return localOnly;
            }
        }

        for (ArtifactInfo info : remote) {
            merged.put(info.groupAndArtifact(), info);
        }

        // Merge local ~/.m2 artifacts
        for (ArtifactInfo local : scanLocalMavenRepo(groupId)) {
            merged.putIfAbsent(local.groupAndArtifact(), local);
        }

        List<ArtifactInfo> result = new ArrayList<>(merged.values());
        result.sort(Comparator.comparingLong(ArtifactInfo::lastUpdated).reversed()
                .thenComparing(ArtifactInfo::groupId)
                .thenComparing(ArtifactInfo::artifactId));
        return result;
    }

    public List<String> listVersions(String groupId, String artifactId, boolean verbose)
            throws IOException, InterruptedException {
        String url = MAVEN_CENTRAL_BASE + groupId.replace('.', '/') + "/" + artifactId + "/maven-metadata.xml";
        if (verbose) {
            System.err.println("[runjar] Fetching metadata: " + url);
        }
        String xml = httpGet(url);
        if (xml == null) {
            return List.of();
        }
        List<String> versions = parseVersionsFromMetadata(xml);
        Collections.reverse(versions); // newest first
        return versions;
    }

    private List<ArtifactInfo> discoverFromRepo1(String groupId, int depth, boolean verbose)
            throws IOException, InterruptedException {
        String groupUrl = MAVEN_CENTRAL_BASE + groupId.replace('.', '/') + "/";
        if (verbose) {
            System.err.println("[runjar] Listing Maven Central directory: " + groupUrl);
        }
        String html = httpGet(groupUrl);
        if (html == null) {
            return List.of();
        }

        List<String> subdirs = parseDirectoryLinks(html);
        if (subdirs.isEmpty()) {
            return List.of();
        }

        List<ArtifactInfo> found = new ArrayList<>();
        List<String> subGroups = new ArrayList<>();

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Callable<SubdirResult>> tasks = new ArrayList<>();
            for (String dir : subdirs) {
                tasks.add(() -> {
                    String metaUrl = groupUrl + dir + "/maven-metadata.xml";
                    String xml = httpGet(metaUrl);
                    if (xml != null) {
                        ArtifactInfo info = parseMetadataXml(groupId, dir, xml);
                        if (info != null) {
                            return new SubdirResult(info, null);
                        }
                    }
                    return new SubdirResult(null, dir);
                });
            }

            List<Future<SubdirResult>> futures = executor.invokeAll(tasks);
            for (Future<SubdirResult> future : futures) {
                try {
                    SubdirResult res = future.get();
                    if (res.artifact() != null) {
                        found.add(res.artifact());
                    } else if (res.subGroupDir() != null) {
                        subGroups.add(res.subGroupDir());
                    }
                } catch (Exception ignored) {
                }
            }
        }

        // Recurse into sub-groups (e.g. one.empty3.apps, one.empty3.libs)
        if (depth < MAX_SUBGROUP_DEPTH && !subGroups.isEmpty()) {
            for (String sub : subGroups) {
                found.addAll(discoverFromRepo1(groupId + "." + sub, depth + 1, verbose));
            }
        }

        return found;
    }

    private record SubdirResult(ArtifactInfo artifact, String subGroupDir) {}

    private String httpGet(String url) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(30))
                .header("User-Agent", "runjar/" + CliArgs.VERSION)
                .GET()
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() == 404) {
            return null;
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("HTTP " + response.statusCode() + " from " + url);
        }
        return response.body();
    }

    static List<String> parseDirectoryLinks(String html) {
        List<String> dirs = new ArrayList<>();
        Matcher m = HREF_DIR_PATTERN.matcher(html);
        while (m.find()) {
            String name = m.group(1);
            if (!name.equals("..") && !name.equals(".") && !dirs.contains(name)) {
                dirs.add(name);
            }
        }
        return dirs;
    }

    static ArtifactInfo parseMetadataXml(String groupId, String artifactId, String xml) {
        List<String> versions = parseVersionsFromMetadata(xml);
        String latest = firstGroup(RELEASE_TAG, xml);
        if (latest == null) {
            latest = firstGroup(LATEST_TAG, xml);
        }
        if (latest == null && !versions.isEmpty()) {
            latest = versions.getLast();
        }
        if (latest == null) {
            return null;
        }
        long lastUpdated = 0L;
        String updatedStr = firstGroup(LAST_UPDATED_TAG, xml);
        if (updatedStr != null) {
            try {
                lastUpdated = Long.parseLong(updatedStr);
            } catch (NumberFormatException ignored) {
            }
        }
        int count = versions.isEmpty() ? 1 : versions.size();
        return new ArtifactInfo(groupId, artifactId, latest, count, lastUpdated, "central");
    }

    static List<String> parseVersionsFromMetadata(String xml) {
        List<String> versions = new ArrayList<>();
        Matcher m = VERSION_TAG.matcher(xml);
        while (m.find()) {
            String v = m.group(1).trim();
            if (!v.isEmpty() && !versions.contains(v)) {
                versions.add(v);
            }
        }
        return versions;
    }

    private static String firstGroup(Pattern pattern, String text) {
        Matcher m = pattern.matcher(text);
        return m.find() ? m.group(1).trim() : null;
    }

    static List<ArtifactInfo> scanLocalMavenRepo(String groupId) {
        Path groupDir = Path.of(System.getProperty("user.home"), ".m2", "repository")
                .resolve(groupId.replace('.', '/'));
        if (!Files.isDirectory(groupDir)) {
            return List.of();
        }
        List<ArtifactInfo> results = new ArrayList<>();
        try (Stream<Path> artifactDirs = Files.list(groupDir)) {
            artifactDirs.filter(Files::isDirectory).forEach(artifactDir -> {
                String artifactId = artifactDir.getFileName().toString();
                List<String> versions = new ArrayList<>();
                try (Stream<Path> versionDirs = Files.list(artifactDir)) {
                    versionDirs.filter(Files::isDirectory).forEach(vDir -> {
                        String version = vDir.getFileName().toString();
                        Path jar = vDir.resolve(artifactId + "-" + version + ".jar");
                        if (Files.isRegularFile(jar)) {
                            versions.add(version);
                        }
                    });
                } catch (IOException ignored) {
                }
                if (!versions.isEmpty()) {
                    versions.sort(Comparator.reverseOrder());
                    results.add(new ArtifactInfo(groupId, artifactId, versions.getFirst(), versions.size(), 0L, "local"));
                }
            });
        } catch (IOException ignored) {
        }
        return results;
    }

    private static List<ArtifactInfo> readCache(Path cacheFile, boolean verbose) {
        if (!Files.isRegularFile(cacheFile)) {
            return null;
        }
        try {
            long ageMs = System.currentTimeMillis() - Files.getLastModifiedTime(cacheFile).toMillis();
            if (ageMs >= Duration.ofHours(1).toMillis()) {
                return null;
            }
            List<ArtifactInfo> list = new ArrayList<>();
            for (String line : Files.readAllLines(cacheFile, StandardCharsets.UTF_8)) {
                if (line.isBlank()) continue;
                String[] p = line.split("\t");
                if (p.length >= 6) {
                    list.add(new ArtifactInfo(p[0], p[1], p[2], Integer.parseInt(p[3]), Long.parseLong(p[4]), p[5]));
                }
            }
            if (verbose) {
                System.err.println("[runjar] Group cache hit: " + cacheFile);
            }
            return list;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void writeCache(Path cacheFile, List<ArtifactInfo> artifacts) {
        try {
            Files.createDirectories(cacheFile.getParent());
            StringBuilder sb = new StringBuilder();
            for (ArtifactInfo a : artifacts) {
                sb.append(a.groupId()).append('\t')
                        .append(a.artifactId()).append('\t')
                        .append(a.latestVersion()).append('\t')
                        .append(a.versionCount()).append('\t')
                        .append(a.lastUpdated()).append('\t')
                        .append(a.source()).append('\n');
            }
            Files.writeString(cacheFile, sb.toString(), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }

    private static Path groupCacheFile(String groupId) {
        String safe = groupId.replaceAll("[^a-zA-Z0-9._-]", "_");
        String localAppData = System.getenv("LOCALAPPDATA");
        Path base = (System.getProperty("os.name", "").toLowerCase().contains("win")
                && localAppData != null && !localAppData.isBlank())
                ? Path.of(localAppData, "runjar", "cache", "groups")
                : Path.of(System.getProperty("user.home"), ".cache", "runjar", "groups");
        return base.resolve("repo1-" + safe + ".tsv");
    }
}
