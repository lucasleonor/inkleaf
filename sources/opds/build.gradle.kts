plugins {
    alias(libs.plugins.inkleaf.jvm.library)
}
dependencies {
    api(project(":domain"))
    api(project(":sources:api"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.okhttp)

    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
}
