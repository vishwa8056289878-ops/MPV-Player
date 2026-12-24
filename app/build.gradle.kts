plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.neonglass.player"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.neonglass.player"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0-NeonGlass"

        // Target Redmi Note 13 5G (64-bit ARM) to keep APK size compact
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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

    // Prevent Gradle from compressing ONNX models so they load fast from assets
    androidResources {
        noCompress += listOf("onnx", "txt", "bin")
    }
}

dependencies {
    // Full MPV + FFmpeg + libplacebo + libass engine (Maven Central)
    implementation("io.github.midasvo:libmpv:1.5.1")

    // Bundled Sherpa-ONNX AAR downloaded by GitHub Actions
    implementation(files("libs/sherpa-onnx.aar"))

    // Offline English/Source -> Tamil Translator (ML Kit)
    implementation("com.google.mlkit:translate:17.0.3")

    // Jetpack Compose (Glass Neon UI)
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
