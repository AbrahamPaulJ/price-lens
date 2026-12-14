import java.io.File
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

// Release signing: a properties file outside the repo (storeFile, storePassword, keyAlias, keyPassword), given by PRICE_LENS_SIGNING.
val signing = System.getenv("PRICE_LENS_SIGNING")?.let { path -> Properties().also { p -> File(path).inputStream().use { p.load(it) } } }

android {
    namespace = "com.price_lens"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.price_lens"
        minSdk = 26
        targetSdk = 37
        versionCode = 12
        versionName = "2.1.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "SERVER", "\"https://price-lens.longtail-apps.workers.dev\"")
        // The public site (test shop, privacy page): always the live one, also in debug builds.
        buildConfigField("String", "SITE", "\"https://price-lens.longtail-apps.workers.dev\"")
        // Seeker and other recent Android phones are arm64. This keeps the APK small.
        // An emulator on a PC needs x86_64: `-Pabis=arm64-v8a,x86_64` (debug builds only; releases stay arm64).
        ndk { abiFilters += ((project.findProperty("abis") as String?) ?: "arm64-v8a").split(",") }
    }

    signingConfigs {
        if (signing != null) create("release") {
            storeFile = file(signing.getProperty("storeFile")); storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias"); keyPassword = signing.getProperty("keyPassword")
        }
    }
    buildTypes {
        debug {
            // The server on the PC, reached through `adb reverse tcp:8793 tcp:8793` while testing.
            // `-Pserver=https://...` points a debug build at another server (the live one, for emulator screenshots).
            buildConfigField("String", "SERVER", "\"${(project.findProperty("server") as String?) ?: "http://127.0.0.1:8793"}\"")
        }
        release {
            if (signing != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false // shrinking broke the release build at start-up (Dec 5); size matters less than working
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.multimult)
    implementation(libs.seeker.connect)
    implementation(libs.seeker.connect.compose)
    // The camera, and reading text and QR codes on the phone itself (bundled, so it works offline).
    implementation("androidx.camera:camera-camera2:1.5.0")
    implementation("androidx.camera:camera-lifecycle:1.5.0")
    implementation("androidx.camera:camera-view:1.5.0")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    implementation("com.google.zxing:core:3.5.3")
    // Background checks of watched prices (about every 15 minutes, Android's shortest).
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    testImplementation(libs.junit)
    // The real org.json for unit tests (Android's own copy is only a stub off the phone): the coin check reads our server's JSON.
    testImplementation("org.json:json:20250517")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
