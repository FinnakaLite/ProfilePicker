// Launcher stub APKs: 4 fixed dummy apps. Slot N opens Profile Picker's picker with
// profilepicker://open?slot=N: the web app whose "id" in the MDM policy is N, otherwise the
// Nth web app in the policy. Nothing to configure. Build them with:
//
//     gradle assembleLauncherSlots      ->  launcher-slots/build/slots/profilepicker-slotN.apk
//
// The main app (:app) does not depend on this module.

plugins {
    id("com.android.application")
}

android {
    namespace = "com.profilepicker.slot"
    compileSdk = 35

    defaultConfig {
        minSdk = 24
        targetSdk = 35
        // Fixed. Raise both only if the stub code itself ever changes.
        // 2 / 1.1: sends slot=N (Nth-web-app fallback), never crashes on a refused start.
        versionCode = 2
        versionName = "1.1"
    }

    buildFeatures {
        buildConfig = true
    }

    flavorDimensions += "slot"
    productFlavors {
        listOf("#1F6FEB", "#2DA44E", "#BF8700", "#CF222E").forEachIndexed { i, color ->
            val n = i + 1
            create("slot$n") {
                dimension = "slot"
                applicationId = "com.profilepicker.slot$n"
                resValue("string", "slot_label", "Slot $n")
                resValue("color", "slot_color", color)
                buildConfigField("String", "SLOT", "\"$n\"")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Signed with the Android debug key on purpose: Android and Workspace ONE refuse
            // unsigned APKs, and the stubs are static separate apps, so no keystore is needed.
            signingConfig = signingConfigs.getByName("debug")
            vcsInfo.include = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Keeps the APK minimal: no dependency metadata block in the signature.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

// Only release stubs are useful; skip the debug variants entirely.
androidComponents {
    beforeVariants(selector().withBuildType("debug")) { it.enable = false }
}

val assembleLauncherSlots by tasks.registering(Sync::class) {
    group = "build"
    description = "Builds the 4 launcher stub APKs into launcher-slots/build/slots/."
    dependsOn("assembleRelease")
    from(layout.buildDirectory.dir("outputs/apk")) {
        include("slot*/release/*-release.apk")
        eachFile { path = name }
        rename("""launcher-slots-(slot\d+)-release\.apk""", "profilepicker-$1.apk")
    }
    includeEmptyDirs = false
    into(layout.buildDirectory.dir("slots"))
}

// Building this module's release (also `gradle assembleRelease` / `gradle assemble` from the
// root) collects the slots too.
tasks.named("assemble") { finalizedBy(assembleLauncherSlots) }
afterEvaluate { tasks.named("assembleRelease") { finalizedBy(assembleLauncherSlots) } }
