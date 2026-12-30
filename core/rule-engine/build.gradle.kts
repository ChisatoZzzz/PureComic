import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core:domain"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.jsoup)
    implementation(libs.json.path)
    implementation(libs.rhino)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // BouncyCastle is strictly test-only for desktop JVM AES/CBC/PKCS7Padding parity;
    // Android runtime uses the platform native crypto provider.
    testImplementation(libs.bouncycastle.prov)
    testImplementation(libs.slf4j.nop)
}
