package one.empty3.dev.runjar;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ClasspathResolverTest {

    @Test
    void buildsGradleScriptsWithProjectAndRepos() {
        CliArgs args = CliArgs.parse(new String[]{
                "--project", "C:\\dev\\my-app",
                "--repo", "https://jitpack.io",
                "com.example:my-app:1.0.0",
                "com.example.Main"
        });

        String settings = ClasspathResolver.buildSettingsGradle(args);
        assertTrue(settings.contains("includeBuild('"));
        assertTrue(settings.contains("my-app"));

        String build = ClasspathResolver.buildGradleScript(args);
        assertTrue(build.contains("implementation('com.example:my-app:1.0.0')"));
        assertTrue(build.contains("https://jitpack.io"));
        assertTrue(build.contains("mavenLocal()"));
        assertTrue(build.contains("mavenCentral()"));
        assertTrue(build.contains("org.openjfx"));
        assertTrue(build.contains("selectArtifact('jar', null,"));
    }

    @Test
    void detectsJavaFxPlatformClassifiers() {
        assertEquals("win", ClasspathResolver.detectJavaFxPlatform("Windows 11", "amd64"));
        assertEquals("win-x86", ClasspathResolver.detectJavaFxPlatform("Windows 10", "x86"));
        assertEquals("mac", ClasspathResolver.detectJavaFxPlatform("Mac OS X", "x86_64"));
        assertEquals("mac-aarch64", ClasspathResolver.detectJavaFxPlatform("Mac OS X", "aarch64"));
        assertEquals("linux", ClasspathResolver.detectJavaFxPlatform("Linux", "amd64"));
        assertEquals("linux-aarch64", ClasspathResolver.detectJavaFxPlatform("Linux", "aarch64"));
    }

    @Test
    void detectsJavaFxModulesFromClasspath() {
        String cp = String.join(File.pathSeparator,
                "D:\\.g2\\mylittlesynth-2026.11.21.jar",
                "D:\\.m2\\org\\openjfx\\javafx-fxml\\19.0.2.1\\javafx-fxml-19.0.2.1-win.jar",
                "D:\\.m2\\org\\openjfx\\javafx-controls\\19.0.2.1\\javafx-controls-19.0.2.1-win.jar",
                "D:\\.m2\\org\\openjfx\\javafx-base\\19.0.2.1\\javafx-base-19.0.2.1-win.jar"
        );
        JavaLauncher.JavaFxConfig jfx = JavaLauncher.detectJavaFxModules(cp);
        assertEquals(3, jfx.moduleJars().size());
        assertEquals(List.of("javafx.fxml", "javafx.controls", "javafx.base"), jfx.moduleNames());
    }

    @Test
    void extractsClasspathBetweenMarkers() throws IOException {
        String output = """
                Some Gradle warning
                RUNJAR_CP_START
                C:\\jars\\a.jar;C:\\jars\\b.jar
                RUNJAR_CP_END
                """;
        assertEquals("C:\\jars\\a.jar;C:\\jars\\b.jar", ClasspathResolver.extractClasspath(output));
    }

    @Test
    void throwsWhenMarkersMissing() {
        assertThrows(IOException.class, () -> ClasspathResolver.extractClasspath("no markers here"));
    }
}
