package one.empty3.dev.runjar;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RunjarConfigTest {

    @Test
    void parsesReposIgnoringCommentsAndBlankLines() {
        List<String> lines = List.of(
                "# Extra repositories for runjar",
                "",
                "  google()  ",
                "jitpack # shorthand",
                "https://maven.pkg.jetbrains.space/public/p/compose/dev",
                "google()" // duplicate
        );
        assertEquals(
                List.of("google()", "jitpack", "https://maven.pkg.jetbrains.space/public/p/compose/dev"),
                RunjarConfig.parseRepositories(lines)
        );
    }

    @Test
    void convertsShorthandsAndUrlsToGradleDsl() {
        assertEquals("google()", RunjarConfig.toGradleRepositoryDsl("google()"));
        assertEquals("google()", RunjarConfig.toGradleRepositoryDsl("google"));
        assertEquals("gradlePluginPortal()", RunjarConfig.toGradleRepositoryDsl("gradlePluginPortal()"));
        assertEquals("maven { url = uri('https://jitpack.io') }", RunjarConfig.toGradleRepositoryDsl("jitpack"));
        assertEquals(
                "maven { url = uri('https://repo.example.com/maven') }",
                RunjarConfig.toGradleRepositoryDsl("https://repo.example.com/maven")
        );
    }
}
