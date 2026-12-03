import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Release signing: keystore.properties in the project root (storeFile, storePassword, keyAlias,
// keyPassword), never committed. Watch and phone apps must share it (same applicationId for the
// Wear Data Layer). Without it the release build falls back to the debug key.
val keystoreFile = rootProject.file("keystore.properties")
val keystore = Properties().apply { if (keystoreFile.exists()) keystoreFile.inputStream().use { load(it) } }

android {
    namespace = "com.wearports.ai.companion"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        // Same applicationId as the watch app: required by the Wear Data Layer.
        applicationId = "com.wearports.ai"
        minSdk = 26
        targetSdk = 36
        versionCode = 4
        versionName = "2.1.1"
    }

    signingConfigs {
        if (keystoreFile.exists()) create("release") {
            storeFile = file(keystore.getProperty("storeFile"))
            storePassword = keystore.getProperty("storePassword")
            keyAlias = keystore.getProperty("keyAlias")
            keyPassword = keystore.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName(if (keystoreFile.exists()) "release" else "debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.coroutines.android)
    implementation(libs.coroutines.play.services)
    implementation(libs.play.services.wearable)
    implementation(libs.lucide)
    // Atualização automática e avisos (apps.gustavolara.pro), módulo vendorizado de apps-hub.
    implementation(project(":gl-updater"))
}
