plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.callreminder.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.callreminder.app"
        minSdk = 31
        targetSdk = 36
        // GitHub Actions sets these for every release (see .github/workflows/release.yml)
        versionCode = System.getenv("VERSION_CODE")?.toInt() ?: 3
        versionName = System.getenv("VERSION_NAME") ?: "1.1"
        // the on-device voice engine ships for 64-bit ARM phones only (keeps the app smaller)
        ndk { abiFilters += "arm64-v8a" }
    }
    // model files are read straight from the APK, so keep them uncompressed
    androidResources { noCompress += listOf("onnx", "bin") }

    buildTypes {
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.06.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    // sherpa-onnx 1.13.8 (Apache-2.0): offline neural TTS. 1.13.8 is the last release that falls back to espeak for unknown words.
    implementation(files("libs/sherpa-onnx-static-link-onnxruntime-1.13.8.aar"))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    testImplementation("junit:junit:4.13.2")
}
