plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.neonglass.player"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.neonglass.player"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0-NeonGlass"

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
    buildFeatures {
        compose = true
    }

    androidResources {
        noCompress += listOf("onnx", "txt", "bin")
    }
}

dependencies {
    implementation("io.github.midasvo:libmpv:1.5.1")
    implementation(files("libs/sherpa-onnx.aar"))
    implementation("com.google.mlkit:translate:17.0.3")

    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
