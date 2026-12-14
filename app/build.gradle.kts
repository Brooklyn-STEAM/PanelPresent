import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "org.brooklynsteam.panelpresent"
    compileSdk = 36

    defaultConfig {
        applicationId = "org.brooklynsteam.panelpresent"
        minSdk = 34
        targetSdk = 36
        versionCode = 10
        versionName = "0.5.1-phase3"
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // No dependencies at all: plain framework views only.
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}
