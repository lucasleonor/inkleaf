plugins {
    alias(libs.plugins.inkleaf.jvm.library)
    alias(libs.plugins.kotlin.serialization)
}
dependencies {
    api(project(":domain"))
    api(project(":sources:api"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.retrofit)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.retrofit.serialization.converter)

    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
}
