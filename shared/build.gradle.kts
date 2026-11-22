// Shared Kotlin Multiplatform module: the ballistics engine, reticle/DOPE drawing and
// the Compose UI, compiled for Android and iOS.
//   Linux/any host:  ./gradlew :shared:testAndroidHostTest
//   Mac only:        ./gradlew :shared:iosSimulatorArm64Test  (same suite on Kotlin/Native)
// No jvm() target: the Android host test already runs commonTest on the JVM.
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Compose Multiplatform 1.12.2 (its material3 line is versioned separately; 1.9.0 is
// the current stable and maps to androidx material3 1.4.0 on Android). CMP 1.12.2's
// iOS klibs and skiko 0.150.2 are built with Kotlin 2.3.20 — bump them together.
val cmpVersion = "1.12.2"
val cmpMaterial3Version = "1.9.0"

kotlin {
    android {
        namespace = "com.example.mpbr.shared"
        compileSdk = 37
        minSdk = 24
        // Matches :app's compileOptions. Not jvmToolchain(17): that demands a
        // separately installed JDK 17 instead of the JDK Gradle runs on.
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
        withHostTest {}
    }

    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            // api: :app's MainActivity uses Compose directly (setContent, remember).
            api("org.jetbrains.compose.runtime:runtime:$cmpVersion")
            api("org.jetbrains.compose.foundation:foundation:$cmpVersion")
            api("org.jetbrains.compose.ui:ui:$cmpVersion")
            api("org.jetbrains.compose.material3:material3:$cmpMaterial3Version")
            // Session JSON (tree API only — no serialization compiler plugin needed).
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        iosMain.dependencies {
            // Skia binding behind SkiaChartCanvas. Keep in step with the skiko version
            // Compose Multiplatform pulls in (CMP 1.12.2 → skiko 0.150.2) once the UI moves here.
            implementation("org.jetbrains.skiko:skiko:0.150.2")
        }
    }
}
