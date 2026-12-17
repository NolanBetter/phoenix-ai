import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    // Renders the screens to pictures in tests, without a phone or emulator.
    id("app.cash.paparazzi")
}

// The Windows and Android apps share one version number: the VERSION file
// at the top of the repo. 0.5.0 becomes version code 500.
val appVersion = rootProject.file("../VERSION").readText().trim()
val appVersionCode = appVersion.substringBefore('-').split('.').map { it.toInt() }
    .let { (major, minor, patch) -> major * 10000 + minor * 100 + patch }

// Release builds are signed with the key in PHOENIX_KEYSTORE (a .jks file)
// and PHOENIX_KEYSTORE_PASSWORD. GitHub Actions gets both from the repo's
// secrets. Every release must use the same key, or phones can't update.
val keystorePath: String? = System.getenv("PHOENIX_KEYSTORE")?.takeIf { it.isNotBlank() }

android {
    namespace = "io.github.nolanbetter.phoenix"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "io.github.nolanbetter.phoenix"
        minSdk = 31
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersion
        // Phones only: the AI engine ships for 64-bit ARM.
        ndk { abiFilters += "arm64-v8a" }
        buildConfigField("String", "UPDATE_REPO", "\"NolanBetter/phoenix-ai\"")
    }

    signingConfigs {
        create("release") {
            if (keystorePath != null) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("PHOENIX_KEYSTORE_PASSWORD")
                keyAlias = "phoenix"
                keyPassword = System.getenv("PHOENIX_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // R8 is off: the AI engine uses reflection and JNI, and shrinking
            // them is a common source of crashes that only show on the phone.
            isMinifyEnabled = false
            signingConfig = if (keystorePath != null) signingConfigs.getByName("release") else null
        }
        debug {
            // A test build installs next to the real app instead of over it.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging { jniLibs { pickFirsts.add("**/liblitertlm_jni.so") } }
    testOptions { unitTests { isIncludeAndroidResources = true } }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        // LiteRT-LM is built with a newer Kotlin; Google's own sample app does the same.
        freeCompilerArgs.addAll("-Xskip-metadata-version-check")
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-process:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // Google's on-device AI engine (the one behind the AI Edge Gallery app).
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.20.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}
