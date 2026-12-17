// Launcher stub APKs: 4 tiny apps (slot1..slot4), each opening Profile Picker's picker for one
// web app. Configured by ../launcher-slots.properties. Build them with:
//
//     gradle assembleLauncherSlots      ->  launcher-slots/build/slots/profilepicker-slotN.apk
//
// The main app (:app) does not depend on this module.

import java.util.Properties

plugins {
    id("com.android.application")
}

val slotCount = 4
val slotsFile = rootProject.file("launcher-slots.properties")
val defaultColors = listOf("#1F6FEB", "#2DA44E", "#BF8700", "#CF222E")

data class Slot(val n: Int, val label: String, val site: String, val color: String)

// Problems are reported when the stubs are built, never while configuring, so a bad slots
// file can't break :app builds.
val slotProblems = mutableListOf<String>()

val slots: List<Slot> = run {
    val props = Properties()
    if (slotsFile.isFile) slotsFile.reader(Charsets.UTF_8).use { props.load(it) }
    else slotProblems += "Missing ${slotsFile.name} in the project root."
    (1..slotCount).map { n ->
        fun value(key: String) = props.getProperty("slot$n.$key")?.trim().orEmpty()
        val label = value("label").ifEmpty { slotProblems += "slot$n.label is empty."; "Slot $n" }
        val site = value("site").ifEmpty { slotProblems += "slot$n.site is empty."; "" }
        val color = value("color").ifEmpty { defaultColors[n - 1] }
        if (!Regex("#[0-9A-Fa-f]{6}").matches(color)) slotProblems += "slot$n.color must look like #1F6FEB."
        Slot(n, label, site, color)
    }
}

/** Escapes text for an Android string resource (resValue already handles XML escaping). */
fun androidString(s: String) = s
    .replace("\\", "\\\\").replace("'", "\\'").replace("\"", "\\\"")
    .let { if (it.startsWith("@") || it.startsWith("?")) "\\$it" else it }

/** Java string literal for buildConfigField. */
fun javaString(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.profilepicker.slot"
    compileSdk = 35

    defaultConfig {
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildFeatures {
        buildConfig = true
    }

    flavorDimensions += "slot"
    productFlavors {
        slots.forEach { slot ->
            create("slot${slot.n}") {
                dimension = "slot"
                applicationId = "com.profilepicker.slot${slot.n}"
                resValue("string", "slot_label", androidString(slot.label))
                resValue("color", "slot_color", slot.color)
                buildConfigField("String", "SITE", javaString(slot.site))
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

val checkLauncherSlots by tasks.registering {
    group = "build"
    description = "Checks launcher-slots.properties."
    val problems = slotProblems.toList()
    doLast {
        if (problems.isNotEmpty()) {
            throw GradleException("launcher-slots.properties:\n  " + problems.joinToString("\n  "))
        }
    }
}
tasks.named("preBuild") { dependsOn(checkLauncherSlots) }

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
