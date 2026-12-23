plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.mybible.telugu"
    compileSdk = 35

    defaultConfig {
        // Its own id, so it installs alongside the main My Bible app.
        applicationId = "com.mybible.telugu"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "2.0.0"
    }

    signingConfigs {
        // Same checked-in debug key as :app, so builds from any machine
        // install over each other without losing highlights.
        getByName("debug") {
            storeFile = file("${rootDir}/keystore/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            // As in :app: Android runs a debuggable app without compiling it
            // ahead, which makes it slow to open and to scroll.
            isDebuggable = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
        )
    }
    buildFeatures {
        compose = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxParallelForks = 2
            it.maxHeapSize = "2g"
            it.dependsOn("robolectricRuntime")
            it.systemProperty("robolectric.offline", "true")
            it.systemProperty("robolectric.dependency.dir", layout.buildDirectory.dir("robolectric").get().asFile.path)
        }
    }
}

// The voice, the photos and the picture folder are My Bible's own code, compiled
// here from :app's sources rather than copied, so a fix there reaches both apps.
// Everything listed must stay free of :app's screens, database and R class;
// com.example.mybible files in this module stand in for the few they need.
val sharedSources = listOf(
    "audio/ChapterReading", "audio/Loudness", "audio/MediaCheck", "audio/PcmReader", "audio/ReadAloud",
    "audio/ReadAloudHub", "audio/ReadAloudSettings", "audio/Recorder", "audio/RecordingIndex",
    "audio/RecordingLoudness", "audio/RecordingPlayer", "audio/RecordingTimings", "audio/Recordings",
    "audio/Silence", "audio/SpeakingPitch", "audio/SpeechText", "audio/TtsSpeaker", "audio/VoiceDepths",
    "audio/VoiceLoudness",
    "model/PrintedTogether", "model/TeluguBooks",
    "pictures/PictureName", "pictures/PictureScenes", "pictures/PictureShelf", "pictures/PictureVeil",
    "pictures/Pictures",
    "ui/versescroll/SceneLayer",
    "versescroll/Feed", "versescroll/Scenes", "versescroll/SharePicture",
)
kotlin.sourceSets.getByName("main").kotlin {
    srcDir(rootProject.file("app/src/main/java"))
    include("com/mybible/telugu/**", "com/example/mybible/standin/**")
    include(sharedSources.map { "com/example/mybible/$it.kt" })
}

abstract class ShareAssets : Sync() {
    @get:OutputDirectory
    abstract val output: DirectoryProperty
}
val shareAssets = tasks.register<ShareAssets>("shareAssets") {
    output.set(layout.buildDirectory.dir("generated/sharedAssets"))
    into(output)
    from(rootProject.file("app/src/main/assets")) { include("verse_scroll/**") }
    from(rootProject.file("data")) { include("audio_timing/telugu.json") }
}
androidComponents.onVariants { it.sources.assets?.addGeneratedSourceDirectory(shareAssets, ShareAssets::output) }

// Robolectric normally downloads Android itself while the tests run. Letting
// Gradle fetch it instead means it is cached and uses the configured mirrors.
val robolectricAndroid: Configuration by configurations.creating
tasks.register<Copy>("robolectricRuntime") {
    from(robolectricAndroid)
    into(layout.buildDirectory.dir("robolectric"))
}

dependencies {
    robolectricAndroid("org.robolectric:android-all-instrumented:15-robolectric-12650502-i7") { isTransitive = false }

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    implementation(platform("androidx.compose:compose-bom:2024.11.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    // The same versions as :app, whose code uses them.
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("androidx.media3:media3-exoplayer:1.6.1")
    implementation("androidx.glance:glance-appwidget:1.1.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(platform("androidx.compose:compose-bom:2024.11.00"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
