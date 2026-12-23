// The Telugu-only Bible app: My Bible's own code, screens and pictures (the :app module's sources), built
// with Edition.TELUGU_ONLY on, so the English, Greek, Hebrew, Notes and Studied are left out. Only what
// differs is kept here: the wording (src/main/resources/wording.txt), the red letters, the Telugu fonts,
// the name and the icon.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

val app = rootProject.file("app/src/main")

android {
    // The shared code's package: only the R class's, not the installed app's id.
    namespace = "com.example.mybible"
    compileSdk = 35

    defaultConfig {
        // Its own id, so it installs beside My Bible, with its own highlights and settings.
        applicationId = "com.mybible.telugu"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "3.0.0"
        buildConfigField("boolean", "TELUGU_ONLY", "true")
    }

    signingConfigs {
        // The checked-in debug key, as :app's: builds from any machine install over each other.
        getByName("debug") {
            storeFile = file("${rootDir}/keystore/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    sourceSets {
        getByName("main") {
            manifest.srcFile(app.resolve("AndroidManifest.xml"))
            java.srcDir(app.resolve("java"))
            res.srcDir(app.resolve("res"))
            assets.srcDirs(app.resolve("assets"), rootProject.file("data"))
        }
        // Over the shared ones: a build type's files win over main's.
        for (type in listOf("debug", "release")) {
            getByName(type) {
                manifest.srcFile("src/edition/AndroidManifest.xml")
                res.srcDir("src/edition/res")
            }
        }
    }

    // Not used here: the English dictionary, the English recordings' timings and the English, Greek and Hebrew search's word lists.
    androidResources {
        ignoreAssetsPattern = "!webster1828.json:!kjv.json:!kjv_audiobook.json:!kjv_dramatized.json:!README.md:!greek_hebrew.tsv:!modern_kjv.tsv:!original_forms.tsv:!original_words.tsv:!topics.tsv:!torrey.tsv:!word_forms.tsv"
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".debug"
            // As in :app: a debuggable app is slow to open and to scroll.
            isDebuggable = false
        }
        release { isMinifyEnabled = false }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "2g"
            it.forkEvery = 1
            it.maxParallelForks = 3
            it.dependsOn("robolectricRuntime")
            it.systemProperty("robolectric.offline", "true")
            it.systemProperty("robolectric.dependency.dir", layout.buildDirectory.dir("robolectric").get().asFile.path)
        }
    }
}

// Robolectric's Android, fetched by Gradle like everything else rather than by Robolectric itself.
val robolectricAndroid: Configuration by configurations.creating
tasks.register<Copy>("robolectricRuntime") {
    from(robolectricAndroid)
    into(layout.buildDirectory.dir("robolectric"))
}

// Keep these as app/build.gradle.kts has them: it's the same code.
dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation(platform("androidx.compose:compose-bom:2024.11.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.glance:glance-appwidget:1.1.1")
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    implementation("com.google.android.gms:play-services-auth:21.2.0")
    implementation("androidx.media3:media3-exoplayer:1.6.1")

    robolectricAndroid("org.robolectric:android-all-instrumented:15-robolectric-12650502-i7") { isTransitive = false }
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(platform("androidx.compose:compose-bom:2024.11.00"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
}
