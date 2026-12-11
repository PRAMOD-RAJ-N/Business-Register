import java.util.Properties

// Licence Maker: the seller's own app that creates activation codes. Never give this APK to customers.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val keystoreProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

// Private key, encrypted with the passphrase (keystore/license-key.properties, never committed).
val privateKeyEncrypted: String = Properties().run {
    val file = rootProject.file("keystore/license-key.properties")
    if (file.exists()) file.inputStream().use { load(it) }
    getProperty("privateKeyEncrypted").orEmpty()
}

android {
    namespace = "com.personal.licencemaker"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.personal.licencemaker"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.1"
        resValue("string", "app_name", "Licence Maker")
        resValue("string", "licence_private_key_enc", privateKeyEncrypted)
    }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

tasks.named("preBuild") {
    doFirst {
        if (privateKeyEncrypted.isBlank()) {
            throw GradleException("keystore/license-key.properties is missing. Restore it from your backup (or, first time only, run: gradlew :licensecore:createLicenseKeys).")
        }
    }
}

dependencies {
    implementation(project(":licensecore"))

    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.biometric:biometric:1.1.0")
}
