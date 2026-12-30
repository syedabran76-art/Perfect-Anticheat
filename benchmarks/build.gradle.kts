plugins {
    java
}

dependencies {
    implementation(project(":api"))
    implementation(project(":core"))
    implementation(libs.jmh.core)
    annotationProcessor(libs.jmh.annprocess)
}
