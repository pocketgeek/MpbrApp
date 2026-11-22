// Shared Kotlin Multiplatform module: the ballistics engine (Ballistics.kt) and
// its tests (commonTest), compiled for Android and iOS.
//   Linux/any host:  ./gradlew :shared:testAndroidHostTest
//   Mac only:        ./gradlew :shared:iosSimulatorArm64Test  (same suite on Kotlin/Native)
// No jvm() target: the Android host test already runs commonTest on the JVM, and
// KGP 2.2.10's jvm() target trips Gradle 9's "archives configuration" deprecation.
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
}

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
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
