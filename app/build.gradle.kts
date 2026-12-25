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
        manifestPlaceholders["label"] = "Blitter"
    }
    androidResources { localeFilters += listOf("en", "es", "gl", "pt") }
    buildFeatures { buildConfig = true }
    // The real ad only in the published app. Everywhere else, the test one that Google gives.
    val testAd = "\"ca-app-pub-3940256099942544/6300978111\""
    buildTypes {
        debug {
            buildConfigField("String", "AD_UNIT", testAd)
            buildConfigField("boolean", "LOG_READINGS", "true")
        }
        release {
            buildConfigField("String", "AD_UNIT", "\"ca-app-pub-7211217453116351/2440181261\"")
            buildConfigField("boolean", "LOG_READINGS", "false")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // Same optimised code as release, to try it on a phone without removing the one from Google Play.
        create("optimized") {
            initWith(getByName("release"))
            applicationIdSuffix = ".test"
            manifestPlaceholders["label"] = "Blitter test"
            buildConfigField("String", "AD_UNIT", testAd)
            buildConfigField("boolean", "LOG_READINGS", "true")
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.activity.compose)
}
