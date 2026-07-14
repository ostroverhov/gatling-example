import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

plugins {
    kotlin("jvm") version "2.3.10"
    id("io.gatling.gradle") version "3.15.0.1"
}

group = "org.example"
version = "1.0-SNAPSHOT"

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(kotlin("test"))
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

tasks.withType<JavaCompile> {
    options.release.set(21)
}

tasks.test {
    useJUnitPlatform()
}

gatling {
    // Gatling 3.12+ removed the built-in Graphite writer; pin engine to 3.11.5 for Graphite live metrics.
    gatlingVersion = "3.11.5"

    // Grafana "Gatling Report" / trend dashboards need Influx tag "run" (GROUP BY "run"). That tag is only
    // produced when Graphite paths match influxdb.conf "v2.gatling.*" templates (see George Scaria article).
    // If you pass -Dgatling.data.graphite.rootPathPrefix=... to Gradle, that value is used instead.
    val userPrefix = System.getProperty("gatling.data.graphite.rootPathPrefix")
    if (userPrefix == null) {
        val stamp = ZonedDateTime.now(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HH-mm-ss"))
        val region = System.getProperty("loadRegion", "local")
        val users = System.getProperty("loadUsers", "1")
        val commit = System.getenv("CI_COMMIT_SHORT_SHA")
            ?: System.getProperty("loadCommit")
            ?: runCatching {
                ProcessBuilder("git", "rev-parse", "--short", "HEAD")
                    .redirectErrorStream(true)
                    .start()
                    .inputStream
                    .bufferedReader()
                    .readText()
                    .trim()
                    .takeIf { it.isNotEmpty() && !it.contains(' ') }
            }.getOrNull()
        val runId = if (commit != null) "$stamp-$commit" else stamp
        systemProperties = mapOf(
            "gatling.data.graphite.rootPathPrefix" to "v2.gatling.$runId.$region.$users",
        )
    }
}