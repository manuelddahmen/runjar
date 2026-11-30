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
            val guiConfigDir = layout.projectDirectory.dir("src/gui-native-config").asFile
            if (guiConfigDir.isDirectory) {
                buildArgs.add("-H:ConfigurationFileDirectories=${guiConfigDir.absolutePath}")
            }
        }
    }
}
