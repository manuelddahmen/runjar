# runjar

A GraalVM native CLI that browses Maven artifacts directly from Maven Central (`repo1.maven.org/maven2`, including sub-groups and local `~/.m2`, default group: `one.empty3`), scans their JARs for `main` methods, resolves their runtime classpath (with automatic platform-aware JavaFX handling), and launches the chosen class via `java -cp`.

## Usage

```text
runjar [options]                                             # Browse Maven group 'one.empty3' interactively
runjar [options] -g <groupId>                                # Browse any Maven group interactively
runjar [options] <group:artifact:version>                    # Scan & pick a main class interactively
runjar [options] <group:artifact:version> <mainClass> [--] [app-args...]
```

### Examples

Interactive browser for `one.empty3` artifacts and their `main` methods (no arguments needed):

```powershell
.\build\native\nativeCompile\runjar.exe
```

List all discovered `main` methods in a specific `one.empty3` artifact without launching:

```powershell
.\build\native\nativeCompile\runjar.exe --list-mains one.empty3:empty3-library-mp:2026.11.14
```

Run a specific main class directly:

```powershell
.\build\native\nativeCompile\runjar.exe org.junit.platform:junit-platform-console-standalone:1.11.4 org.junit.platform.console.ConsoleLauncher --version
```

Run a main class from a local Gradle project referenced by its Maven coordinates (via Gradle `includeBuild`):

```powershell
.\build\native\nativeCompile\runjar.exe --project D:\path\to\my-gradle-project com.example:my-app:1.0.0 com.example.MyMain --arg1 value1
```

### Additional repositories (`~/.runjar.repos`)

You can configure extra repositories globally (in addition to `mavenLocal()` and `mavenCentral()`) by creating `~/.runjar.repos` (on Windows: `%USERPROFILE%\.runjar.repos`), one entry per line (`#` comments supported):

```text
# Extra repositories for runjar
google()
jitpack
https://maven.pkg.jetbrains.space/public/p/compose/dev
```

Supported shorthands: `google()`, `gradlePluginPortal()`, `jitpack`, or any Maven repository URL (`https://...`, `file://...`). You can also override the file path via the `RUNJAR_REPOS_FILE` environment variable.

### Cross-platform shell scripts

Convenience launchers are provided in `scripts/` that run the native executable if built, or fall back to Gradle:
- CLI: `scripts\runjar.bat` (Windows) / `scripts/runjar.sh` (Linux & macOS)
- Swing GUI: `scripts\runjar-gui.bat` (Windows) / `scripts/runjar-gui.sh` (Linux & macOS)

### Swing GUI (`runjar-gui`)

`runjar-gui` is a separate native Swing desktop application that shares all `runjar` features (group search, version selection, JAR `main`-method scanning, `~/.runjar.repos`, JavaFX auto-detection, live console output, Run/Stop controls):

```powershell
# Launch native GUI (defaults to group 'one.empty3')
.\build\native\nativeGuiCompile\runjar-gui.exe

# Launch GUI pre-populated with another Maven group
.\build\native\nativeGuiCompile\runjar-gui.exe --group org.apache.commons

# Or run the GUI on the JVM without compiling native
.\gradlew.bat runGui
```

### Options

| Option | Description |
| --- | --- |
| `-b, --browse` | Browse Maven artifacts interactively (default group: `one.empty3`) |
| `-g, --group <groupId>` | Maven groupId to browse (default: `one.empty3`) |
| `--list-mains` | List all discovered `main` classes in `<group:artifact:version>` and exit |
| `-p, --project <dir>` | Include a local Gradle project via composite build (`includeBuild`) |
| `-r, --repo <url\|name>` | Add a Maven repository URL or shorthand (`google()`, `jitpack`, `gradlePluginPortal()`); repeatable, merged with `~/.runjar.repos` |
| `-J, --jvm-arg <arg>` | Pass an argument to the JVM (repeatable, e.g. `-J -Xmx512m` or `-J-Xmx512m`) |
| `--java <path>` | Path to the `java` executable (defaults to `$JAVA_HOME/bin/java` or `PATH`) |
| `--gradle <path>` | Path to the `gradle` executable (defaults to project `gradlew` or `PATH`) |
| `--no-cache` | Bypass cached classpath and group-discovery results |
| `--print-classpath` | Print the resolved classpath and exit |
| `-v, --verbose` | Print diagnostic logging |
| `-V, --version` | Print version and exit |
| `-h, --help` | Show help and exit |

## Building

### Run tests

```powershell
.\gradlew.bat test
```

### Build native executables (`runjar.exe` & `runjar-gui.exe`)

On Windows, run from a Visual Studio x64 Native Tools Command Prompt (or initialize `vcvars64.bat`) with `GRAALVM_HOME` / `JAVA_HOME` pointing to GraalVM:

```cmd
call "C:\Program Files (x86)\Microsoft Visual Studio\2022\BuildTools\VC\Auxiliary\Build\vcvars64.bat"
set "GRAALVM_HOME=C:\Users\manue\.jdks\graalvm-jdk-24.0.2"
set "JAVA_HOME=C:\Users\manue\.jdks\graalvm-jdk-24.0.2"
.\gradlew.bat nativeCompile nativeGuiCompile
```

Outputs:
- CLI: `build/native/nativeCompile/runjar.exe` (or `runjar` on Linux/macOS)
- Swing GUI: `build/native/nativeGuiCompile/runjar-gui.exe` (or `runjar-gui` on Linux/macOS)

On Linux / macOS with GraalVM installed:

```bash
./gradlew nativeCompile nativeGuiCompile
```
