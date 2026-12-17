plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.profilepicker.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.profilepicker.app"
        minSdk = 24
        // Every screen draws edge-to-edge and handles window insets itself, as Android 15+ requires.
        targetSdk = 35
        versionCode = 2
        versionName = "v0.2"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Signed with the debug key so the release APK installs without extra setup.
            // Swap for your own keystore before rolling out through MDM.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    // enableEdgeToEdge() / SystemBarStyle (drawing behind the system bars)
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    // Multi-profile WebView (separate cookies/storage per profile)
    implementation("androidx.webkit:webkit:1.12.1")
}
