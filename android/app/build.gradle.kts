import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("io.github.takahirom.roborazzi")
}

// Release signing: the key stays outside the repository (default ~/malmostosa-firma/keystore.properties).
// Without it the release build is unsigned, which is what a fork gets.
val releaseKey = Properties().apply {
    val f = file(providers.gradleProperty("malmostosa.keystore").getOrElse(System.getProperty("user.home") + "/malmostosa-firma/keystore.properties"))
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.malmostosa"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.malmostosa"
        minSdk = 33          // Poco F3 runs Android 13
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        ndk { abiFilters += "arm64-v8a" }   // Poco F3 (and every recent phone); keeps the APK small
    }

    signingConfigs {
        if (releaseKey.isNotEmpty()) create("release") {
            storeFile = file(releaseKey.getProperty("storeFile"))
            storePassword = releaseKey.getProperty("storePassword")
            keyAlias = releaseKey.getProperty("keyAlias")
            keyPassword = releaseKey.getProperty("keyPassword")
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // -Pmalmostosa.prova: a side-by-side copy, to try a release build without replacing the installed app
            if (providers.gradleProperty("malmostosa.prova").isPresent) applicationIdSuffix = ".prova"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    packaging { jniLibs { useLegacyPackaging = false } }
    testOptions { unitTests { isIncludeAndroidResources = true } }
}

kotlin { jvmToolchain(17) }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.12.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    // screenshot reading: Latin text recognition with the model inside the APK (works offline)
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // the QR code on the shareable recap, drawn on the phone (no network)
    implementation("com.google.zxing:core:3.5.3")

    testImplementation("junit:junit:4.13.2")
    // screenshots of the real Compose UI on the JVM (no phone needed)
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.84.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.84.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
