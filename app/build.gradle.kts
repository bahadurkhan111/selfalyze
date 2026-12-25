plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// A release key is used when there is one. Without it, the build is signed with a debug key, which is fine for trying the app.
val releaseKey = file("release-key.jks")
val releasePassword: String? = System.getenv("SELFALYZE_KEY_PASSWORD")
val hasReleaseKey = releaseKey.exists() && !releasePassword.isNullOrEmpty()

android {
    namespace = "com.celiumlabs.selfalyze"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.celiumlabs.selfalyze"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
        // Stockfish is compiled for 64-bit ARM phones only.
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    signingConfigs {
        create("release") {
            if (hasReleaseKey) { storeFile = releaseKey; storePassword = releasePassword; keyAlias = "selfalyze"; keyPassword = releasePassword }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName(if (hasReleaseKey) "release" else "debug")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildFeatures { compose = true }
    // Stockfish runs as its own process, so it has to be unpacked on the phone.
    packaging { jniLibs { useLegacyPackaging = true } }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        freeCompilerArgs.addAll("-opt-in=androidx.compose.foundation.ExperimentalFoundationApi", "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi")
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
