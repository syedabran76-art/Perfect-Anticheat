plugins {
    `java-library`
}

dependencies {
    implementation(project(":api"))
    implementation(project(":core"))
    compileOnly(libs.paper.api)
    compileOnly(libs.packetevents.spigot)
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.named<Jar>("jar") {
    archiveBaseName.set("PerfectAnticheat")
    from(project(":api").sourceSets.main.get().output)
    from(project(":core").sourceSets.main.get().output)
}
