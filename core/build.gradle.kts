plugins {
    `java-library`
}

dependencies {
    api(project(":api"))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.jqwik)
    testRuntimeOnly(libs.junit.platform.launcher)
}
