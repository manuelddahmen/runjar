package one.empty3.dev.runjar;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CliArgsTest {

    @Test
    void parsesMinimalArtifactAndMainClass() {
        CliArgs parsed = CliArgs.parse(new String[]{"org.example:demo:1.0.0", "org.example.DemoMain"});
        assertEquals("org.example:demo:1.0.0", parsed.artifact());
        assertEquals("org.example.DemoMain", parsed.mainClass());
        assertTrue(parsed.appArgs().isEmpty());
        assertFalse(parsed.help());
        assertFalse(parsed.version());
    }

    @Test
    void parsesOptionsAndAppArgs() {
        CliArgs parsed = CliArgs.parse(new String[]{
                "-p", "D:/projects/foo",
                "-r", "https://jitpack.io",
                "--repo=https://repo.example.com/maven",
                "-J", "-Xmx512m",
                "-J-Dfoo=bar",
                "--no-cache",
                "-v",
                "com.acme:tool:2.1.0",
                "com.acme.ToolMain",
                "--input", "file.txt", "-v"
        });

        assertEquals(Path.of("D:/projects/foo"), parsed.projectDir());
        assertEquals(List.of("https://jitpack.io", "https://repo.example.com/maven"), parsed.repositories());
        assertEquals(List.of("-Xmx512m", "-Dfoo=bar"), parsed.jvmArgs());
        assertTrue(parsed.noCache());
        assertTrue(parsed.verbose());
        assertEquals("com.acme:tool:2.1.0", parsed.artifact());
        assertEquals("com.acme.ToolMain", parsed.mainClass());
        assertEquals(List.of("--input", "file.txt", "-v"), parsed.appArgs());
    }

    @Test
    void parsesHelpWithoutRequiredArgs() {
        CliArgs parsed = CliArgs.parse(new String[]{"--help"});
        assertTrue(parsed.help());
    }

    @Test
    void rejectsInvalidCoordinate() {
        assertThrows(IllegalArgumentException.class,
                () -> CliArgs.parse(new String[]{"invalid-coord", "com.example.Main"}));
    }

    @Test
    void allowsArtifactWithoutMainClassForInteractiveSelection() {
        CliArgs parsed = CliArgs.parse(new String[]{"org.example:demo:1.0.0"});
        assertEquals("org.example:demo:1.0.0", parsed.artifact());
        assertNull(parsed.mainClass());
    }

    @Test
    void defaultsToBrowseOneEmpty3WhenNoArgs() {
        CliArgs parsed = CliArgs.parse(new String[]{});
        assertTrue(parsed.browse());
        assertEquals("one.empty3", parsed.browseGroup());
        assertNull(parsed.artifact());
    }

    @Test
    void parsesCustomBrowseGroupAndListMains() {
        CliArgs g = CliArgs.parse(new String[]{"-g", "org.apache.commons"});
        assertTrue(g.browse());
        assertEquals("org.apache.commons", g.browseGroup());

        CliArgs list = CliArgs.parse(new String[]{"--list-mains", "one.empty3:csv_viewer:2022.2.1"});
        assertTrue(list.listMains());
        assertEquals("one.empty3:csv_viewer:2022.2.1", list.artifact());
    }
}
