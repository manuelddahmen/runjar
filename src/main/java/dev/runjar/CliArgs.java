package dev.runjar;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Parsed command-line arguments for runjar.
 */
public record CliArgs(
        String artifact,
        String mainClass,
        List<String> appArgs,
        List<String> repositories,
        List<String> jvmArgs,
        Path projectDir,
        String javaExecutable,
        String gradleExecutable,
        boolean noCache,
        boolean printClasspath,
        boolean verbose,
        boolean help,
        boolean version
) {
    public static final String VERSION = "0.1.0";
    static final int CACHE_SCHEMA_VERSION = 2;

    public static CliArgs parse(String[] args) {
        List<String> repositories = new ArrayList<>();
        List<String> jvmArgs = new ArrayList<>();
        List<String> appArgs = new ArrayList<>();
        Path projectDir = null;
        String javaExecutable = null;
        String gradleExecutable = null;
        boolean noCache = false;
        boolean printClasspath = false;
        boolean verbose = false;
        boolean help = false;
        boolean version = false;

        String artifact = null;
        String mainClass = null;
        boolean afterDoubleDash = false;

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];

            if (afterDoubleDash) {
                appArgs.add(arg);
                continue;
            }

            if (artifact != null && mainClass != null) {
                if ("--".equals(arg)) {
                    afterDoubleDash = true;
                } else {
                    appArgs.add(arg);
                }
                continue;
            }

            if ("--".equals(arg)) {
                afterDoubleDash = true;
                continue;
            }

            if (arg.startsWith("-")) {
                switch (arg) {
                    case "-h", "--help" -> help = true;
                    case "-V", "--version" -> version = true;
                    case "-v", "--verbose" -> verbose = true;
                    case "--no-cache" -> noCache = true;
                    case "--print-classpath" -> printClasspath = true;
                    case "-r", "--repo" -> repositories.add(requireValue(args, ++i, arg));
                    case "-p", "--project" -> projectDir = Path.of(requireValue(args, ++i, arg));
                    case "-J", "--jvm-arg" -> jvmArgs.add(requireValue(args, ++i, arg));
                    case "--java" -> javaExecutable = requireValue(args, ++i, arg);
                    case "--gradle" -> gradleExecutable = requireValue(args, ++i, arg);
                    default -> {
                        if (arg.startsWith("--repo=")) {
                            repositories.add(arg.substring("--repo=".length()));
                        } else if (arg.startsWith("--project=")) {
                            projectDir = Path.of(arg.substring("--project=".length()));
                        } else if (arg.startsWith("--jvm-arg=")) {
                            jvmArgs.add(arg.substring("--jvm-arg=".length()));
                        } else if (arg.startsWith("-J") && arg.length() > 2) {
                            jvmArgs.add(arg.substring(2));
                        } else if (arg.startsWith("--java=")) {
                            javaExecutable = arg.substring("--java=".length());
                        } else if (arg.startsWith("--gradle=")) {
                            gradleExecutable = arg.substring("--gradle=".length());
                        } else {
                            throw new IllegalArgumentException("Unknown option: " + arg);
                        }
                    }
                }
            } else if (artifact == null) {
                artifact = arg;
            } else {
                mainClass = arg;
            }
        }

        if (!help && !version) {
            if (artifact == null || mainClass == null) {
                throw new IllegalArgumentException(
                        "Missing required arguments: <group:artifact:version> <mainClass>");
            }
            validateArtifactCoordinate(artifact);
        }

        return new CliArgs(
                artifact,
                mainClass,
                List.copyOf(appArgs),
                List.copyOf(repositories),
                List.copyOf(jvmArgs),
                projectDir,
                javaExecutable,
                gradleExecutable,
                noCache,
                printClasspath,
                verbose,
                help,
                version
        );
    }

    private static String requireValue(String[] args, int index, String option) {
        if (index >= args.length) {
            throw new IllegalArgumentException("Option " + option + " requires a value");
        }
        return args[index];
    }

    static void validateArtifactCoordinate(String coordinate) {
        String[] parts = coordinate.split(":");
        if (parts.length < 3 || parts[0].isBlank() || parts[1].isBlank() || parts[2].isBlank()) {
            throw new IllegalArgumentException(
                    "Invalid Maven artifact coordinate '" + coordinate
                            + "'. Expected format: groupId:artifactId:version");
        }
    }

    public static String usage() {
        return """
                runjar %s - Resolve a Maven artifact (or local Gradle project) and run a main class

                Usage:
                  runjar [options] <group:artifact:version> <mainClass> [--] [app-args...]

                Arguments:
                  <group:artifact:version>   Maven artifact coordinate (e.g. org.example:my-app:1.0.0)
                  <mainClass>                Fully qualified main class name (e.g. org.example.App)
                  [app-args...]              Arguments forwarded to the application's main method

                Options:
                  -p, --project <dir>        Include a local Gradle project via composite build (includeBuild)
                  -r, --repo <url>           Add a Maven repository URL (repeatable; mavenLocal + mavenCentral are always included)
                  -J, --jvm-arg <arg>        Pass an argument to the JVM (repeatable, e.g. -J -Xmx512m or -J-Xmx512m)
                      --java <path>          Path to the java executable (default: $JAVA_HOME/bin/java or PATH)
                      --gradle <path>        Path to the gradle executable (default: project gradlew or PATH)
                      --no-cache             Bypass cached classpath resolution
                      --print-classpath      Print the resolved classpath and exit
                  -v, --verbose              Enable verbose diagnostic logging
                  -V, --version              Print version and exit
                  -h, --help                 Show this help message and exit
                """.formatted(VERSION);
    }
}
