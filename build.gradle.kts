plugins {
    java
    application
    id("org.graalvm.buildtools.native") version "1.1.19"
}

group = "dev.runjar"
version = "0.2.0"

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
    mainClass.set("dev.runjar.Main")
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

// Configures native image generation parameters and binary metadata
graalvmNative {
    metadataRepository {
        enabled.set(false)
    }
    binaries {
        named("main") {
            imageName.set("runjar")
            mainClass.set("dev.runjar.Main")
            buildArgs.add("--no-fallback")
            buildArgs.add("--enable-url-protocols=https")
        }
    }
}
