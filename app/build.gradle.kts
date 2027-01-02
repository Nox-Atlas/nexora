import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

/** Clé de signature, gardée hors du projet. Sans elle, l'APK sort non signé. */
val keyDir = rootProject.file("../Seance-cle")
val key = Properties().apply { keyDir.resolve("signature.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }

android {
    namespace = "io.github.zbenali.nexora"
    compileSdk = 35
    defaultConfig {
        applicationId = "io.github.zbenali.nexora"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "0.3.0"
    }
    signingConfigs {
        if (!key.isEmpty) create("release") {
            storeFile = keyDir.resolve(key.getProperty("storeFile"))
            storeType = "PKCS12"
            storePassword = key.getProperty("password")
            keyAlias = key.getProperty("keyAlias")
            keyPassword = key.getProperty("password")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    dependenciesInfo { includeInApk = false; includeInBundle = false }
    lint { checkReleaseBuilds = false }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies { testImplementation("junit:junit:4.13.2") }
