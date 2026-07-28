plugins {
    java
    // Optional: uncomment to get a `./gradlew runServer` task that downloads and
    // boots a real Paper 26.2 server with this plugin already installed.
    // Check https://github.com/jpenilla/run-task/releases for the current version.
    // id("xyz.jpenilla.run-paper") version "3.0.3"
}

group = "dev.sanukey"
version = "1.4.0"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    // Paper 26.2. The `.build.+` suffix resolves to the newest 26.2 build.
    // Pin it (e.g. "26.2.build.84-stable") if you want reproducible builds.
    compileOnly("io.papermc.paper:paper-api:26.2.build.+")
}

java {
    // Minecraft 26.1 and newer require Java 25.
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

tasks {
    compileJava {
        options.encoding = "UTF-8"
        options.release.set(25)
    }

    processResources {
        val props = mapOf("version" to project.version)
        inputs.properties(props)
        filteringCharset = "UTF-8"
        filesMatching("plugin.yml") {
            expand(props)
        }
    }

    jar {
        archiveFileName.set("WoodyCut-${project.version}.jar")
    }

    // runServer {
    //     minecraftVersion("26.2")
    // }
}
