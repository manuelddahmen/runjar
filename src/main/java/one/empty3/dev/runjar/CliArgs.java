package one.empty3.dev.runjar;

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
        String browseGroup,
        boolean browse,
        boolean listMains,
        boolean noCache,
        boolean printClasspath,
        boolean verbose,
        boolean help,
        boolean version) {
    public static final String VERSION = "0.2.0";
    public static final String CACHE_SCHEMA_VERSION = "2";

    public CliArgs withArtifactAndMain(String newArtifact, String newMainClass) {
        return new CliArgs(
                newArtifact, newMainClass, appArgs, repositories, jvmArgs,
                projectDir, javaExecutable, gradleExecutable, browseGroup,
                browse, listMains, noCache, printClasspath, verbose, help, version);
    }

    public CliArgs withArtifactMainAndAppArgs(String newArtifact, String newMainClass, List<String> newAppArgs) {
        return new CliArgs(
                newArtifact, newMainClass, List.copyOf(newAppArgs), repositories, jvmArgs,
                projectDir, javaExecutable, gradleExecutable, browseGroup,
                browse, listMains, noCache, printClasspath, verbose, help, version);
    }

    public static CliArgs parse(String[] args) {
        List<String> repositories = new ArrayList<>();
        List<String> jvmArgs = new ArrayList<>();
        List<String> appArgs = new ArrayList<>();
        Path projectDir = null;
        String javaExecutable = null;
        String gradleExecutable = null;
        String browseGroup = null;
        boolean browse = false;
        boolean listMains = false;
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
                    case "-b", "--browse" -> browse = true;
                    case "--list-mains" -> listMains = true;
                    case "--no-cache" -> noCache = true;
                    case "--print-classpath" -> printClasspath = true;
                    case "-g", "--group" -> {
                        browseGroup = requireValue(args, ++i, arg);
                        browse = true;
                    }
                    case "-r", "--repo" -> repositories.add(requireValue(args, ++i, arg));
                    case "-p", "--project" -> projectDir = Path.of(requireValue(args, ++i, arg));
                    case "-J", "--jvm-arg" -> jvmArgs.add(requireValue(args, ++i, arg));
                    case "--java" -> javaExecutable = requireValue(args, ++i, arg);
                    case "--gradle" -> gradleExecutable = requireValue(args, ++i, arg);
                    default -> {
                        if (arg.startsWith("--group=")) {
                            browseGroup = arg.substring("--group=".length());
                            browse = true;
                        } else if (arg.startsWith("--repo=")) {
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
            if (artifact != null) {
                validateArtifactCoordinate(artifact);
            } else {
                // No artifact supplied -> interactive group browse mode (defaults to
                // one.empty3)
                browse = true;
                if (browseGroup == null || browseGroup.isBlank()) {
                    browseGroup = InteractiveBrowser.DEFAULT_GROUP;
                }
            }
            if (browse && (browseGroup == null || browseGroup.isBlank())) {
                browseGroup = InteractiveBrowser.DEFAULT_GROUP;
            }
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
                browseGroup,
                browse,
                listMains,
                noCache,
                printClasspath,
                verbose,
                help,
                version);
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
                runjar %s - Browse/resolve Maven artifacts and run main classes

                Usage:
                  runjar [options]                                             Browse group '%s' interactively
                  runjar [options] -g <groupId>                                Browse a Maven group interactively
                  runjar [options] <group:artifact:version>                    Scan and pick a main class interactively
                  runjar [options] <group:artifact:version> <mainClass> [--] [app-args...]

                Arguments:
                  <group:artifact:version>   Maven artifact coordinate (e.g. one.empty3:empty3-library-3d:2024.5.10)
                  <mainClass>                Fully qualified main class name (optional: omit to scan & pick interactively)
                  [app-args...]              Arguments forwarded to the application's main method

                Options:
                  -b, --browse               Browse Maven artifacts interactively (default group: %s)
                  -g, --group <groupId>      Maven groupId to browse (default: %s)
                      --list-mains           List all discovered main classes in <group:artifact:version> and exit
                  -p, --project <dir>        Include a local Gradle project via composite build (includeBuild)
                  -r, --repo <url|name>      Add a Maven repository URL or shorthand (e.g. google(), https://jitpack.io)
                                             Extra repos can also be listed in ~/.runjar.repos (one per line)
                  -J, --jvm-arg <arg>        Pass an argument to the JVM (repeatable, e.g. -J -Xmx512m or -J-Xmx512m)
                      --java <path>          Path to the java executable (default: $JAVA_HOME/bin/java or PATH)
                      --gradle <path>        Path to the gradle executable (default: project gradlew or PATH)
                      --no-cache             Bypass cached classpath resolution
                      --print-classpath      Print the resolved classpath and exit
                  -v, --verbose              Enable verbose diagnostic logging
                  -V, --version              Print version and exit
                  -h, --help                 Show this help message and exit
                """
                .formatted(VERSION, InteractiveBrowser.DEFAULT_GROUP,
                        InteractiveBrowser.DEFAULT_GROUP, InteractiveBrowser.DEFAULT_GROUP);
    }
}
