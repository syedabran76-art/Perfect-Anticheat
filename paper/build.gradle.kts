plugins {
    `java-library`
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
}

dependencies {
    implementation(project(":api"))
    implementation(project(":core"))
    compileOnly(libs.paper.api)
    compileOnly(libs.packetevents.spigot)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.paper.api)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.named<Jar>("jar") {
    archiveBaseName.set("PerfectAnticheat")
    from(project(":api").sourceSets.main.get().output)
    from(project(":core").sourceSets.main.get().output)
}
