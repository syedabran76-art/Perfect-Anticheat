plugins {
    java
}

dependencies {
    implementation(project(":api"))
    implementation(project(":core"))
    implementation(libs.jmh.core)
    annotationProcessor(libs.jmh.annprocess)
}

tasks.register<JavaExec>("runJmh") {
    group = "verification"
    description = "Runs OpenJDK JMH benchmarks for Perfect Anticheat"
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("org.openjdk.jmh.Main")
    args = listOf("-wi", "2", "-i", "3", "-f", "1", "-tu", "ns", "-bm", "avgt")
}
