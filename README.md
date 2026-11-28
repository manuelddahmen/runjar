# runjar

A GraalVM native CLI that resolves a Maven artifact (or local Gradle composite build) and executes a specified main class via `java -cp`.

## Usage

```text
runjar [options] <group:artifact:version> <mainClass> [--] [app-args...]
```

### Examples

Run a main class from Maven Central (or `~/.m2`):

```powershell
.\build\native\nativeCompile\runjar.exe org.apache.commons:commons-lang3:3.17.0 org.apache.commons.lang3.SystemUtils
```

Run a main class from a local Gradle project referenced by its Maven coordinates (via Gradle `includeBuild`):

```powershell
.\build\native\nativeCompile\runjar.exe --project D:\path\to\my-gradle-project com.example:my-app:1.0.0 com.example.MyMain --arg1 value1
```

Pass JVM arguments and a custom Maven repository:

```powershell
.\build\native\nativeCompile\runjar.exe -r https://jitpack.io -J -Xmx512m com.github.user:repo:1.0.0 com.example.Main
```

Inspect the resolved classpath without running `java`:

```powershell
.\build\native\nativeCompile\runjar.exe --print-classpath org.junit.platform:junit-platform-console-standalone:1.11.4 org.junit.platform.console.ConsoleLauncher
```

### Options

| Option | Description |
| --- | --- |
| `-p, --project <dir>` | Include a local Gradle project via composite build (`includeBuild`) |
| `-r, --repo <url>` | Add a Maven repository URL (repeatable; `mavenLocal()` and `mavenCentral()` are always included) |
| `-J, --jvm-arg <arg>` | Pass an argument to the JVM (repeatable, e.g. `-J -Xmx512m` or `-J-Xmx512m`) |
| `--java <path>` | Path to the `java` executable (defaults to `$JAVA_HOME/bin/java` or `PATH`) |
| `--gradle <path>` | Path to the `gradle` executable (defaults to project `gradlew` or `PATH`) |
| `--no-cache` | Bypass cached classpath resolution |
| `--print-classpath` | Print the resolved classpath and exit |
| `-v, --verbose` | Print diagnostic logging |
| `-V, --version` | Print version and exit |
| `-h, --help` | Show help and exit |

## Building

### Run tests

```powershell
.\gradlew.bat test
```

### Build native executable (`build/native/nativeCompile/runjar.exe`)

On Windows, run from a Visual Studio x64 Native Tools Command Prompt (or initialize `vcvars64.bat`) with `GRAALVM_HOME` / `JAVA_HOME` pointing to GraalVM:

```cmd
call "C:\Program Files (x86)\Microsoft Visual Studio\2022\BuildTools\VC\Auxiliary\Build\vcvars64.bat"
set "GRAALVM_HOME=C:\Users\manue\.jdks\graalvm-jdk-24.0.2"
set "JAVA_HOME=C:\Users\manue\.jdks\graalvm-jdk-24.0.2"
.\gradlew.bat nativeCompile
```
