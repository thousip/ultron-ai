// ULTRON app module.
// Signing: the keystore and passwords come ONLY from environment variables
// (set by GitHub Actions from repository secrets). Nothing secret is stored here.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val ciRunNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
val ciCommit = System.getenv("GITHUB_SHA")?.take(7) ?: "local"
val keystoreFile = System.getenv("ULTRON_KEYSTORE_FILE")?.let { file(it) }?.takeIf { it.exists() }

android {
    namespace = "com.ultron.app"
    // Newest Compose libraries require building against SDK 37.1.
    // This only affects compiling; the app still targets Android 16 (targetSdk 36).
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.ultron.app"
        minSdk = 26
        targetSdk = 36
        versionCode = ciRunNumber          // grows with every build, so updates install
        versionName = "0.16.$ciRunNumber"  // 0.16 = SONU Core bridge (Kotlin client for the Python agent runtime on this phone) on top of v0.15 (phone tests pending)
        buildConfigField("String", "COMMIT", "\"$ciCommit\"")
        // Vosk ships native code; keep only 64-bit ARM (the target OPPO phone; almost all phones since 2019) to keep the APK small.
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    signingConfigs {
        if (keystoreFile != null) {
            create("ultron") {
                storeFile = keystoreFile
                storePassword = System.getenv("ULTRON_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ULTRON_KEY_ALIAS")
                keyPassword = System.getenv("ULTRON_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // Use the fixed ULTRON key when available; otherwise the temporary debug key.
            if (keystoreFile != null) signingConfig = signingConfigs.getByName("ultron")
        }
        release {
            // Same package and the SAME ULTRON key as the debug build, so it installs as an update (data kept).
            // No code shrinking: R8 could strip classes the offline wake word (Vosk/JNA) loads by reflection.
            isMinifyEnabled = false
            if (keystoreFile != null) signingConfig = signingConfigs.getByName("ultron")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    // M5 wake word, fully offline. "@aar" as recommended by Vosk; JNA added explicitly for that reason.
    implementation("com.alphacephei:vosk-android:${libs.versions.vosk.get()}@aar")
    implementation("net.java.dev.jna:jna:${libs.versions.jna.get()}@aar")
    debugImplementation(libs.compose.ui.tooling)
    testImplementation(libs.junit)
}
