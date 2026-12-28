plugins {
    alias(libs.plugins.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.serialization)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose)
}

kotlin {
    jvmToolchain(21)
    android {
        namespace = "es.soutullo.blitter.shared"
        compileSdk { version = release(37) { minorApiLevel = 1 } }
        minSdk = 24
        androidResources { enable = true }
        withHostTest { }
    }
    // Compiled to keep the common code portable. There is no iOS app yet.
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            api(libs.compose.runtime)
            api(libs.compose.foundation)
            api(libs.compose.ui)
            implementation(libs.compose.resources)
            implementation(libs.coroutines.core)
            implementation(libs.serialization.json)
            implementation(libs.sqlite)
        }
        androidMain.dependencies {
            implementation(libs.activity.compose)
            implementation(libs.ads)
            implementation(libs.billing)
            implementation(libs.camera.camera2)
            implementation(libs.camera.lifecycle)
            implementation(libs.camera.view)
            implementation(libs.coroutines.android)
            implementation(libs.exifinterface)
            implementation(libs.mlkit.text)
            implementation(libs.play.review)
            implementation(libs.sqlite.framework)
        }
        commonTest.dependencies { implementation(kotlin("test")) }
        getByName("androidHostTest").dependencies {
            implementation(libs.coroutines.test)
            implementation(libs.sqlite.bundled)
        }
    }
}

compose.resources { packageOfResClass = "es.soutullo.blitter.res" }
