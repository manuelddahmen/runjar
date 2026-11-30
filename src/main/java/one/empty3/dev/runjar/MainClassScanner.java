package one.empty3.dev.runjar;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.reflect.AccessFlag;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.regex.Pattern;

/**
 * Scans JAR files using the standard Java Class-File API (no class loading or reflection)
 * to discover classes declaring a runnable main method.
 */
public final class MainClassScanner {

    /**
     * Finds the primary JAR in a resolved classpath corresponding to the given Maven coordinate.
     */
    public static Path findPrimaryJar(String classpath, String coordinate) {
        String[] coordParts = coordinate.split(":");
        String artifactId = coordParts.length >= 2 ? coordParts[1] : "";
        String version = coordParts.length >= 3 ? coordParts[2] : "";
        String exactName = artifactId + "-" + version + ".jar";
        String prefix = artifactId + "-";

        String[] entries = classpath.split(Pattern.quote(File.pathSeparator));
        Path prefixMatch = null;
        Path firstJar = null;

        for (String entry : entries) {
            if (entry.isBlank()) {
                continue;
            }
            Path p = Path.of(entry);
            if (!Files.isRegularFile(p) || !entry.endsWith(".jar")) {
                continue;
            }
            String fileName = p.getFileName().toString();
            if (firstJar == null) {
                firstJar = p;
            }
            if (fileName.equals(exactName)) {
                return p;
            }
            if (prefixMatch == null && fileName.startsWith(prefix)) {
                prefixMatch = p;
            }
        }
        return prefixMatch != null ? prefixMatch : firstJar;
    }

    /**
     * Scans a JAR file and returns all public classes with a {@code public static void main(String[])} method,
     * placing any {@code Main-Class} from {@code META-INF/MANIFEST.MF} first.
     */
    public static List<String> findMainClasses(Path jarPath) throws IOException {
        List<String> discovered = new ArrayList<>();
        String manifestMain = null;

        ClassFile classFile = ClassFile.of();

        try (JarFile jar = new JarFile(jarPath.toFile())) {
            Manifest manifest = jar.getManifest();
            if (manifest != null) {
                String attr = manifest.getMainAttributes().getValue("Main-Class");
                if (attr != null && !attr.isBlank()) {
                    manifestMain = attr.trim();
                }
            }

            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (entry.isDirectory() || !name.endsWith(".class") || name.equals("module-info.class")) {
                    continue;
                }
                // Skip multi-release duplicate entries outside root
                if (name.startsWith("META-INF/")) {
                    continue;
                }

                try (InputStream in = jar.getInputStream(entry)) {
                    byte[] bytes = in.readAllBytes();
                    if (hasMainMethod(classFile, bytes)) {
                        String className = name.substring(0, name.length() - ".class".length()).replace('/', '.');
                        discovered.add(className);
                    }
                } catch (Exception ignored) {
                    // Skip malformed or unsupported bytecode entries
                }
            }
        }

        Collections.sort(discovered);
        Set<String> ordered = new LinkedHashSet<>();
        if (manifestMain != null && discovered.contains(manifestMain)) {
            ordered.add(manifestMain);
        }
        ordered.addAll(discovered);
        return List.copyOf(ordered);
    }

    static boolean hasMainMethod(ClassFile classFile, byte[] classBytes) {
        ClassModel model = classFile.parse(classBytes);
        if (!model.flags().has(AccessFlag.PUBLIC)) {
            return false;
        }
        if (model.flags().has(AccessFlag.INTERFACE) || model.flags().has(AccessFlag.ABSTRACT)) {
            return false;
        }
        for (MethodModel method : model.methods()) {
            if (method.methodName().equalsString("main")
                    && method.methodType().equalsString("([Ljava/lang/String;)V")
                    && method.flags().has(AccessFlag.PUBLIC)
                    && method.flags().has(AccessFlag.STATIC)) {
                return true;
            }
        }
        return false;
    }
}
