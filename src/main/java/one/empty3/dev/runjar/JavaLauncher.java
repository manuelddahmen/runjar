package one.empty3.dev.runjar;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Launches the target main class in a JVM with the resolved classpath.
 */
public final class JavaLauncher {

    private static final int ARGFILE_THRESHOLD = 8000;
    private static final Pattern JAVAFX_JAR_PATTERN = Pattern.compile(
            "^javafx-(base|controls|fxml|graphics|media|swing|web)-.+\\.jar$",
            Pattern.CASE_INSENSITIVE
    );

    public record RunningProcess(Process process, Path tempArgFile) {
        public void cleanup() {
            if (tempArgFile != null) {
                try {
                    Files.deleteIfExists(tempArgFile);
                } catch (IOException ignored) {
                }
            }
        }
    }

    public int launch(CliArgs args, String classpath) throws IOException, InterruptedException {
        RunningProcess running = start(args, classpath, true);
        try {
            return running.process().waitFor();
        } finally {
            running.cleanup();
        }
    }

    public RunningProcess start(CliArgs args, String classpath, boolean inheritIO) throws IOException {
        String javaExe = detectJavaExecutable(args);
        List<String> command = new ArrayList<>();
        command.add(javaExe);
        command.addAll(args.jvmArgs());

        if (!hasExplicitModulePath(args.jvmArgs())) {
            JavaFxConfig jfx = detectJavaFxModules(classpath);
            if (!jfx.moduleNames().isEmpty()) {
                command.add("--module-path");
                command.add(String.join(File.pathSeparator, jfx.moduleJars()));
                command.add("--add-modules");
                command.add(String.join(",", jfx.moduleNames()));
            }
        }

        Path tempArgFile = null;
        try {
            if (classpath.length() > ARGFILE_THRESHOLD) {
                tempArgFile = Files.createTempFile("runjar-cp-", ".argfile");
                String escaped = classpath.replace("\\", "\\\\").replace("\"", "\\\"");
                Files.writeString(tempArgFile, "-cp \"" + escaped + "\"\n", StandardCharsets.UTF_8);
                command.add("@" + tempArgFile.toAbsolutePath());
            } else {
                command.add("-cp");
                command.add(classpath);
            }

            command.add(args.mainClass());
            command.addAll(args.appArgs());

            if (args.verbose()) {
                System.err.println("[runjar] Executing: " + String.join(" ", command));
            }

            ProcessBuilder pb = new ProcessBuilder(command);
            if (inheritIO) {
                pb.inheritIO();
            } else {
                pb.redirectErrorStream(true);
            }
            return new RunningProcess(pb.start(), tempArgFile);
        } catch (IOException e) {
            if (tempArgFile != null) {
                try {
                    Files.deleteIfExists(tempArgFile);
                } catch (IOException ignored) {
                }
            }
            throw e;
        }
    }

    record JavaFxConfig(List<String> moduleJars, List<String> moduleNames) {
    }

    static JavaFxConfig detectJavaFxModules(String classpath) {
        List<String> jars = new ArrayList<>();
        Set<String> modules = new LinkedHashSet<>();

        String[] entries = classpath.split(Pattern.quote(File.pathSeparator));
        for (String entry : entries) {
            if (entry.isBlank()) {
                continue;
            }
            Path fileNamePath = Path.of(entry.trim()).getFileName();
            if (fileNamePath == null) {
                continue;
            }
            String fileName = fileNamePath.toString();
            Matcher matcher = JAVAFX_JAR_PATTERN.matcher(fileName);
            if (matcher.matches()) {
                jars.add(entry.trim());
                modules.add("javafx." + matcher.group(1).toLowerCase(Locale.ROOT));
            }
        }
        return new JavaFxConfig(List.copyOf(jars), List.copyOf(modules));
    }

    private static boolean hasExplicitModulePath(List<String> jvmArgs) {
        for (String arg : jvmArgs) {
            if ("-p".equals(arg) || "--module-path".equals(arg) || arg.startsWith("--module-path=")) {
                return true;
            }
        }
        return false;
    }

    static String detectJavaExecutable(CliArgs args) {
        if (args.javaExecutable() != null && !args.javaExecutable().isBlank()) {
            return args.javaExecutable();
        }
        String javaHome = System.getenv("JAVA_HOME");
        if (javaHome != null && !javaHome.isBlank()) {
            String binName = isWindows() ? "java.exe" : "java";
            Path candidate = Path.of(javaHome, "bin", binName);
            if (Files.isRegularFile(candidate)) {
                return candidate.toString();
            }
        }
        return isWindows() ? "java.exe" : "java";
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }
}
