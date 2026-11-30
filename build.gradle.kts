plugins {
    java
    application
    id("org.graalvm.buildtools.native") version "1.1.19"
}

group = "one.empty3.dev"
version = "0.2.0"
//name = "runjar"

// Use the GraalVM JDK for building native images
setProperty("java.home", "C:\\Program Files\\graalvm-25.5.5.0.3+1.1")


repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(24))
    }
}

application {
    mainClass.set("one.empty3.dev.runjar.Main")
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

tasks.register<JavaExec>("runGui") {
    group = "application"
    description = "Run the Swing GUI (runjar-gui) on the JVM"
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("one.empty3.dev.runjar.RunjarGui")
}

// Configures native image generation parameters and binary metadata
graalvmNative {
    metadataRepository {
        enabled.set(false)
    }
    binaries {
        named("main") {
            imageName.set("runjar")
            mainClass.set("one.empty3.dev.runjar.Main")
            buildArgs.add("--no-fallback")
            buildArgs.add("--enable-url-protocols=https")
        }
        register("gui") {
            imageName.set("runjar-gui")
            mainClass.set("one.empty3.dev.runjar.RunjarGui")
            buildArgs.add("--no-fallback")
            buildArgs.add("--enable-url-protocols=https")
            buildArgs.add("-Djava.awt.headless=false")
            // Java2D (Direct3D/OpenGL render queues) allocates its RenderBuffer through the
            // Foreign Function & Memory API, which is disabled in native images by default.
            buildArgs.add("-H:+UnlockExperimentalVMOptions")
            buildArgs.add("-H:+ForeignAPISupport")
            buildArgs.add("--enable-native-access=ALL-UNNAMED")
            val guiConfigDir = layout.projectDirectory.dir("src/gui-native-config")
            if (guiConfigDir.asFile.isDirectory) {
                // Registered as a task input so edits to the metadata trigger a rebuild
                configurationFileDirectories.from(guiConfigDir)
            }
        }
    }
}

// AWT reads its font configuration from <java.home>/lib/fontconfig.bfc, which a native image
// does not have. The file is shipped next to runjar-gui(.exe); RunjarGui points java.home at
// its own install directory so Swing can find it.
val graalvmHome: Provider<String> = providers.environmentVariable("GRAALVM_HOME")
    .orElse(providers.environmentVariable("JAVA_HOME"))
    .orElse(providers.provider { System.getProperty("java.home") })

val guiFontConfigSource: Provider<File> = graalvmHome.map { File(it, "lib${File.separator}fontconfig.bfc") }
val guiFontConfigTarget = layout.buildDirectory.file("native/nativeGuiCompile/lib/fontconfig.bfc")

val copyGuiFontConfig = tasks.register("copyGuiFontConfig") {
    group = "build"
    description = "Copies the JDK font configuration next to the runjar-gui native binary"
    inputs.property("source", guiFontConfigSource.map { it.absolutePath })
    outputs.file(guiFontConfigTarget)
    onlyIf { guiFontConfigSource.get().isFile }
    doLast {
        val source = guiFontConfigSource.get()
        val target = guiFontConfigTarget.get().asFile
        target.parentFile.mkdirs()
        source.copyTo(target, overwrite = true)
        logger.lifecycle("Copied ${source} to ${target}")
    }
}

// The native image tasks are registered by the plugin after this script is evaluated
tasks.matching { it.name == "nativeGuiCompile" }.configureEach {
    finalizedBy(copyGuiFontConfig)
}
