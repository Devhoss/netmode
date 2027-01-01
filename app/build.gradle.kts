plugins {
    id("com.android.application")
}

import java.util.Properties

// Signing identity. The keystore and its passwords live outside this repository (see docs/RELEASE.md).
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore/keystore.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

android {
    namespace = "com.hossam.netmode"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.hossam.netmode"
        minSdk = 33
        targetSdk = 36
        versionCode = 16
        versionName = "0.4.9"
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    buildFeatures {
        buildConfig = true
        aidl = true
    }

    signingConfigs {
        if (keystoreProperties.isNotEmpty()) {
            create("release") {
                val store = keystoreProperties.getProperty("storeFile")
                storeFile = File(store).takeIf { it.isAbsolute } ?: rootProject.file("keystore/" + store)
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keystoreProperties.isNotEmpty()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += setOf("META-INF/*.kotlin_module", "DebugProbesKt.bin")
    }
}

dependencies {
    // Shizuku backend (optional fallback): Apache-2.0.
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")

    // Native bridge transport. Dual-licensed GPL-3.0-or-later OR Apache-2.0; we elect Apache-2.0.
    // spake2-android (LGPL-3.0) is excluded — app/src/main/java/io/github/muntashirakon/crypto/spake2/
    // provides the same API backed by our own BoringSSL build (app/src/main/cpp/spake2_jni.cpp).
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1") {
        exclude(group = "com.github.MuntashirAkon.spake2-java", module = "spake2-android")
    }
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    // Certificate generation for the ADB client identity (Bouncy Castle Licence, MIT-style).
    implementation("org.bouncycastle:bcprov-jdk15to18:1.87")
    implementation("org.bouncycastle:bcpkix-jdk15to18:1.87")
}
