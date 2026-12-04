import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.example.mpbr"
    compileSdk = 37

    defaultConfig {
        applicationId = "us.pgnet.mpbr"
        minSdk = 24
        targetSdk = 37
        versionCode = 121
        versionName = "2.21"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            storeFile = file(System.getProperty("user.home") + "/MINE.jks")
            storePassword = keystoreProps.getProperty("storePassword")
            keyAlias = keystoreProps.getProperty("keyAlias")
            keyPassword = keystoreProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            // R8 shrink + optimize + obfuscate. The app has no reflection-based
            // serialization (SessionData JSON is hand-written field by field),
            // so no custom -keep rules are needed. Crash deobfuscation: the
            // mapping file is embedded in the AAB and Play Console applies it
            // automatically. Debug builds never minify — verify release-only
            // behavior on an installed assembleRelease APK, not assembleDebug.
            isMinifyEnabled   = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    // Ballistics engine, drawing and the Compose UI. Compose itself (runtime/ui/
    // foundation/material3) arrives from here as api deps — Compose Multiplatform
    // 1.12.2 resolves to the matching androidx.compose artifacts.
    implementation(project(":shared"))

    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.print:print:1.1.0")

    // RenderDumpTest: renders reticles/DOPE charts to PNGs on a device for pixel diffs.
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
}
