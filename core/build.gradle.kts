plugins {
    `java-library`
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.android.lint)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    api(libs.json)
    implementation(libs.jackson.core)
    implementation(libs.slf4j)
    testImplementation(libs.junit)
}
