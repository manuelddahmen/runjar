package one.empty3.dev.runjar;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.classfile.ClassFile;

import static org.junit.jupiter.api.Assertions.*;

class MainClassScannerTest {

    @Test
    void detectsMainMethodInMainClass() throws IOException {
        try (var in = Main.class.getResourceAsStream("Main.class")) {
            assertNotNull(in);
            assertTrue(MainClassScanner.hasMainMethod(ClassFile.of(), in.readAllBytes()));
        }
    }

    @Test
    void rejectsClassWithoutMainMethod() throws IOException {
        try (var in = JavaLauncher.class.getResourceAsStream("JavaLauncher.class")) {
            assertNotNull(in);
            assertFalse(MainClassScanner.hasMainMethod(ClassFile.of(), in.readAllBytes()));
        }
    }

    @Test
    void splitsQuotedAppArgs() {
        assertEquals(
                java.util.List.of("--title", "hello world", "-v", "single quoted"),
                InteractiveBrowser.splitCommandArgs("--title \"hello world\" -v 'single quoted'")
        );
    }
}
