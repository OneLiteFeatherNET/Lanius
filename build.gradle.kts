import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

plugins {
    java
    application
    alias(libs.plugins.shadow)
}

group = "net.onelitefeather.lanius"
version = "0.0.0-SNAPSHOT"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(25)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // Minestom checks its own test mode (synchronous player creation, no registry lock-down) through this flag.
    systemProperty("minestom.inside-test", "true")
    // The byte counting delegates to the JDK's internal default selector provider (see CountingSelectorProvider).
    jvmArgs("--add-exports=java.base/sun.nio.ch=ALL-UNNAMED")
}

dependencies {
    implementation(platform(libs.opentelemetry.bom))
    implementation(libs.minestom)
    implementation(libs.geoip2)
    implementation(libs.slf4j.api)
    implementation(libs.opentelemetry.api)
    implementation(libs.opentelemetry.autoconfigure)
    runtimeOnly(libs.opentelemetry.exporter.otlp)
    runtimeOnly(libs.logback.classic)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(libs.minestom.testing)
    testImplementation(libs.opentelemetry.sdk.testing)
}

val mainClassName = "net.onelitefeather.lanius.Main"

application {
    mainClass.set(mainClassName)
    applicationDefaultJvmArgs = listOf("--add-exports=java.base/sun.nio.ch=ALL-UNNAMED")
}

// The plain jar must not share the fat jar's file name, or shadow reads its own output as input.
tasks.named<Jar>("jar") {
    archiveClassifier.set("plain")
}

tasks.named<ShadowJar>("shadowJar") {
    archiveClassifier.set("")
    mergeServiceFiles()
    manifest {
        attributes["Main-Class"] = mainClassName
    }
}

// Docker build context: the fat jar as app.jar next to the Dockerfile.
//   docker build -t lanius build/docker-context
val dockerContext by tasks.registering(Sync::class) {
    group = "distribution"
    description = "Assembles the Docker build context for the Lanius image."
    dependsOn(tasks.named("shadowJar"))
    from(tasks.named<ShadowJar>("shadowJar")) {
        rename { "app.jar" }
    }
    from(layout.projectDirectory) {
        include("Dockerfile")
    }
    into(layout.buildDirectory.dir("docker-context"))
}
