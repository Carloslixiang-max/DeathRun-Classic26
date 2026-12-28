plugins {
    id("java")
    id("com.gradleup.shadow") version "9.6.1"
}

val manualVersion = project.parent!!.version.toString()

project.group = project.parent?.group!!
project.version = project.parent?.version!!

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://maven.enginehub.org/repo/")
    maven("https://repo.panda-lang.org/releases/")
    maven("https://repo.opencollab.dev/maven-releases/")
    maven("https://storehouse.okaeri.eu/repository/maven-public/")
    maven("https://repo.extendedclip.com/content/repositories/placeholderapi/")
    maven("https://jitpack.io")
}

dependencies {
    implementation(project(":api"))
    val localPaper = providers.environmentVariable("PAPER_LIBRARIES").orNull
    val localDeps = providers.environmentVariable("DR_DEPENDENCIES").orNull
    if (localPaper != null && localDeps != null) {
        val paper = fileTree(localPaper) { include("**/*.jar") }
        val provided = fileTree("$localDeps/provided") { include("*.jar") }
        compileOnly(paper)
        compileOnly(provided)
        testImplementation(fileTree("$localDeps/testing") { include("*.jar") })
        testImplementation(paper)
        testImplementation(provided)
        implementation(fileTree("$localDeps/runtime") { include("*.jar") })
    } else {
    compileOnly("io.papermc.paper:paper-api:${project.parent?.property("minecraft.version")}")
    implementation("dev.rollczi:litecommands-core:${project.parent?.property("litecommands.version")}")
    implementation("dev.rollczi:litecommands-bukkit:${project.parent?.property("litecommands.version")}")
    implementation("eu.okaeri:okaeri-configs-yaml-bukkit:${project.parent?.property("okaeri.configs.version")}")
    implementation("eu.okaeri:okaeri-configs-serdes-bukkit:${project.parent?.property("okaeri.configs.version")}")
    compileOnly("net.kyori:adventure-api:${project.parent?.property("kyori.adventure.version")}")
    compileOnly("net.kyori:adventure-text-minimessage:${project.parent?.property("kyori.adventure.version")}")
    implementation("commons-io:commons-io:${project.parent?.property("apache.commons.io.version")}")
    implementation("net.lingala.zip4j:zip4j:${project.parent?.property("zip4j.version")}")
    compileOnly("com.sk89q.worldedit:worldedit-bukkit:${project.parent?.property("worldedit.version")}")
    compileOnly("me.clip:placeholderapi:2.12.2")
    compileOnly("org.jetbrains:annotations:${project.parent?.property("jetbrains.annotations.version")}")
    annotationProcessor("org.jetbrains:annotations:${project.parent?.property("jetbrains.annotations.version")}")
    testImplementation("org.junit.jupiter:junit-jupiter:5.12.2")
    testImplementation("io.papermc.paper:paper-api:${project.parent?.property("minecraft.version")}")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.12.2")
    }
}

tasks {
    processResources {
        inputs.property("version", manualVersion)
        expand(inputs.properties)
    }

    withType<JavaCompile> {
        options.encoding = "UTF-8"
        options.release.set(25)
    }

    test {
        useJUnitPlatform()
        testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }

    shadowJar {
        isPreserveFileTimestamps = false
        isReproducibleFileOrder = true
        archiveFileName.set("DeathRun-Classic26-$manualVersion.jar")
        archiveClassifier.set("")
        exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA")
    }

    build {
        dependsOn(shadowJar)
    }
}

// CI-only player-flow simulator; never packaged in the production plugin.
val flowSmoke by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath
}
tasks.register<Jar>("flowSmokeJar") {
    dependsOn(tasks.named(flowSmoke.classesTaskName))
    archiveFileName.set("DeathRun-FlowSmoke.jar")
    from(flowSmoke.output)
}
