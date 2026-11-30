package one.empty3.dev.runjar;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Resolves the runtime classpath for a Maven artifact (and optional local Gradle composite build)
 * by invoking Gradle in a temporary resolver project, with on-disk caching for remote/local-repo artifacts.
 */
public final class ClasspathResolver {

    static final String CP_START_MARKER = "RUNJAR_CP_START";
    static final String CP_END_MARKER = "RUNJAR_CP_END";

    private final Path cacheDir;

    public ClasspathResolver() {
        this(defaultCacheDir());
    }

    public ClasspathResolver(Path cacheDir) {
        this.cacheDir = cacheDir;
    }

    public String resolve(CliArgs args) throws IOException, InterruptedException {
        boolean useCache = !args.noCache() && args.projectDir() == null;
        Path cacheFile = cacheFileFor(args);

        if (useCache && Files.isRegularFile(cacheFile)) {
            String cached = Files.readString(cacheFile, StandardCharsets.UTF_8).trim();
            if (!cached.isEmpty() && allEntriesExist(cached)) {
                if (args.verbose()) {
                    System.err.println("[runjar] Cache hit: " + cacheFile);
                }
                return cached;
            }
            if (args.verbose()) {
                System.err.println("[runjar] Cache stale or missing JARs, re-resolving...");
            }
        }

        String classpath = resolveWithGradle(args);

        if (useCache) {
            Files.createDirectories(cacheDir);
            Files.writeString(cacheFile, classpath, StandardCharsets.UTF_8);
            if (args.verbose()) {
                System.err.println("[runjar] Cached classpath at: " + cacheFile);
            }
        }

        return classpath;
    }

    private String resolveWithGradle(CliArgs args) throws IOException, InterruptedException {
        Path tempDir = Files.createTempDirectory("runjar-resolve-");
        try {
            Files.writeString(tempDir.resolve("settings.gradle"), buildSettingsGradle(args), StandardCharsets.UTF_8);
            Files.writeString(tempDir.resolve("build.gradle"), buildGradleScript(args), StandardCharsets.UTF_8);

            String gradleCmd = detectGradleExecutable(args);
            List<String> command = new ArrayList<>();
            if (isWindows() && gradleCmd.toLowerCase(Locale.ROOT).endsWith(".bat")) {
                command.add("cmd.exe");
                command.add("/c");
                command.add(gradleCmd);
            } else {
                command.add(gradleCmd);
            }
            command.add("--no-configuration-cache");
            command.add("--console=plain");
            command.add("-q");
            command.add("printClasspath");

            if (args.verbose()) {
                System.err.println("[runjar] Resolving via Gradle: " + String.join(" ", command));
            }

            ProcessBuilder pb = new ProcessBuilder(command)
                    .directory(tempDir.toFile())
                    .redirectErrorStream(true);

            Process process = pb.start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int exitCode = process.waitFor();

            if (exitCode != 0) {
                throw new IOException("Gradle failed to resolve '" + args.artifact()
                        + "' (exit code " + exitCode + "):\n" + output.trim());
            }

            return extractClasspath(output);
        } finally {
            deleteQuietly(tempDir);
        }
    }

    static String buildSettingsGradle(CliArgs args) {
        StringBuilder sb = new StringBuilder();
        sb.append("rootProject.name = 'runjar-resolver'\n");
        if (args.projectDir() != null) {
            Path abs = args.projectDir().toAbsolutePath().normalize();
            sb.append("includeBuild('").append(escapeGroovy(abs.toString())).append("')\n");
        }
        return sb.toString();
    }

    static String buildGradleScript(CliArgs args) {
        String jfxPlatform = detectJavaFxPlatform();
        StringBuilder sb = new StringBuilder();
        sb.append("""
                plugins {
                    id 'java'
                }
                repositories {
                    mavenLocal()
                    mavenCentral()
                """);
        for (String repo : effectiveRepositories(args)) {
            sb.append("    ").append(RunjarConfig.toGradleRepositoryDsl(repo)).append("\n");
        }
        sb.append("}\n");
        sb.append("configurations.all {\n");
        sb.append("    resolutionStrategy.eachDependency { details ->\n");
        sb.append("        if (details.requested.group == 'org.openjfx' && details.requested.name.startsWith('javafx-')) {\n");
        sb.append("            details.artifactSelection { selectArtifact('jar', null, '")
                .append(escapeGroovy(jfxPlatform)).append("') }\n");
        sb.append("        }\n");
        sb.append("    }\n");
        sb.append("}\n");
        sb.append("dependencies {\n");
        sb.append("    implementation('").append(escapeGroovy(args.artifact())).append("')\n");
        sb.append("}\n");
        sb.append("""
                tasks.register('printClasspath') {
                    def cpFiles = configurations.runtimeClasspath
                    doLast {
                        println '%s'
                        println cpFiles.resolve().collect { it.absolutePath }.join(File.pathSeparator)
                        println '%s'
                    }
                }
                """.formatted(CP_START_MARKER, CP_END_MARKER));
        return sb.toString();
    }

    static String detectJavaFxPlatform() {
        return detectJavaFxPlatform(
                System.getProperty("os.name", ""),
                System.getProperty("os.arch", "")
        );
    }

    static String detectJavaFxPlatform(String osName, String osArch) {
        String os = osName.toLowerCase(Locale.ROOT);
        String arch = osArch.toLowerCase(Locale.ROOT);
        boolean isArm64 = arch.equals("aarch64") || arch.equals("arm64");
        boolean isX86_32 = arch.equals("x86") || arch.equals("i386") || arch.equals("i686");

        if (os.contains("win")) {
            if (isX86_32) {
                return "win-x86";
            }
            return "win";
        }
        if (os.contains("mac") || os.contains("darwin")) {
            return isArm64 ? "mac-aarch64" : "mac";
        }
        return isArm64 ? "linux-aarch64" : "linux";
    }

    static String extractClasspath(String gradleOutput) throws IOException {
        String[] lines = gradleOutput.split("\\R");
        boolean capturing = false;
        StringBuilder captured = new StringBuilder();
        for (String line : lines) {
            if (CP_START_MARKER.equals(line.trim())) {
                capturing = true;
                continue;
            }
            if (CP_END_MARKER.equals(line.trim())) {
                capturing = false;
                break;
            }
            if (capturing) {
                if (!captured.isEmpty()) {
                    captured.append(File.pathSeparator);
                }
                captured.append(line.trim());
            }
        }
        String result = captured.toString().trim();
        if (result.isEmpty()) {
            throw new IOException("Could not extract resolved classpath from Gradle output:\n" + gradleOutput);
        }
        return result;
    }

    private String detectGradleExecutable(CliArgs args) {
        if (args.gradleExecutable() != null && !args.gradleExecutable().isBlank()) {
            return args.gradleExecutable();
        }
        if (args.projectDir() != null) {
            String wrapperName = isWindows() ? "gradlew.bat" : "gradlew";
            Path wrapper = args.projectDir().toAbsolutePath().normalize().resolve(wrapperName);
            if (Files.isRegularFile(wrapper)) {
                return wrapper.toString();
            }
        }
        return isWindows() ? "gradle.bat" : "gradle";
    }

    private Path cacheFileFor(CliArgs args) {
        StringBuilder key = new StringBuilder();
        key.append("schema=").append(CliArgs.CACHE_SCHEMA_VERSION).append('\n');
        key.append("platform=").append(detectJavaFxPlatform()).append('\n');
        key.append("artifact=").append(args.artifact()).append('\n');
        for (String repo : effectiveRepositories(args)) {
            key.append("repo=").append(repo).append('\n');
        }
        if (args.projectDir() != null) {
            key.append("project=").append(args.projectDir().toAbsolutePath().normalize()).append('\n');
        }
        return cacheDir.resolve(sha256(key.toString()) + ".cp");
    }

    private static List<String> effectiveRepositories(CliArgs args) {
        return RunjarConfig.mergeRepositories(RunjarConfig.loadRepositories(), args.repositories());
    }

    private static boolean allEntriesExist(String classpath) {
        String[] entries = classpath.split(java.util.regex.Pattern.quote(File.pathSeparator));
        for (String entry : entries) {
            if (!entry.isBlank() && !Files.exists(Path.of(entry))) {
                return false;
            }
        }
        return true;
    }

    private static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static String escapeGroovy(String value) {
        return value.replace("\\", "\\\\").replace("'", "\\'");
    }

    private static Path defaultCacheDir() {
        String localAppData = System.getenv("LOCALAPPDATA");
        if (isWindows() && localAppData != null && !localAppData.isBlank()) {
            return Path.of(localAppData, "runjar", "cache");
        }
        return Path.of(System.getProperty("user.home"), ".cache", "runjar");
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    private static void deleteQuietly(Path dir) {
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }
}
