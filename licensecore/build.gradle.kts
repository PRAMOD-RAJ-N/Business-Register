import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Pure Kotlin licence logic shared by the app (checks codes) and the Licence Maker (creates codes).
plugins {
    id("org.jetbrains.kotlin.jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

/**
 * One-time setup: creates keystore/license-key.properties with a new key pair.
 * Run: gradlew :licensecore:createLicenseKeys
 * Refuses to overwrite an existing file: a new key would make every code already sent invalid.
 */
tasks.register<JavaExec>("createLicenseKeys") {
    group = "licence"
    description = "Creates the licence key pair in keystore/license-key.properties (once)."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.personal.license.CreateLicenseKeysKt")
    args(rootProject.file("keystore/license-key.properties").absolutePath)
}
