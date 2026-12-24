plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

kotlin { jvmToolchain(21) }

android {
    namespace = "es.soutullo.blitter"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "es.soutullo.blitter"
        minSdk = 24
        targetSdk = 36
        versionCode = 13
        versionName = "3.0.0"
    }
    androidResources { localeFilters += listOf("en", "es", "gl", "pt") }
    buildFeatures { buildConfig = true }
    // The real ad only in the published app. Everywhere else, the test one that Google gives.
    val testAd = "\"ca-app-pub-3940256099942544/6300978111\""
    buildTypes {
        debug { buildConfigField("String", "AD_UNIT", testAd) }
        release {
            buildConfigField("String", "AD_UNIT", "\"ca-app-pub-7211217453116351/2440181261\"")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // Same optimised code as release, signed with the debug key to be able to install it.
        create("optimized") {
            initWith(getByName("release"))
            buildConfigField("String", "AD_UNIT", testAd)
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.activity.compose)
}
