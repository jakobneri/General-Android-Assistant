plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The release key lives outside the repo. Without it, release builds use the debug key.
val keystorePath: String? = System.getenv("ASSISTANT_KEYSTORE")
val keystorePassword: String? = System.getenv("ASSISTANT_KEYSTORE_PASSWORD")

android {
    namespace = "com.n3ri.assistant"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.n3ri.assistant"
        minSdk = 33
        targetSdk = 37
        versionCode = 71
        versionName = "0.7.1"
        // The keyword model is native code. Current phones need only this ABI.
        ndk { abiFilters += "arm64-v8a" }
    }

    signingConfigs {
        if (keystorePath != null && keystorePassword != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = keystorePassword
                keyAlias = "assistant"
                keyPassword = keystorePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        // Own app ID, so that the test app runs next to the release app.
        debug {
            applicationIdSuffix = ".debug"
            // The app holds keys, so a computer with USB debugging must not read its data.
            isDebuggable = false
            // Small enough to download on the phone.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Compressed native code: 26 MB less to download, unpacked by the installer.
    packaging {
        jniLibs { useLegacyPackaging = true }
        dex { useLegacyPackaging = true }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(variantOf(libs.sherpa.onnx) { artifactType("aar") })
    implementation(libs.okhttp)
    testImplementation(libs.junit)
    // Android has this in the system, but unit tests get only stubs.
    testImplementation(libs.json)
}
