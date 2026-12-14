import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

/**
 * The single source of truth for the app's version. The release workflow refuses to publish
 * unless the git tag is exactly "v$appVersionName", so bump this in the commit you tag.
 *
 * Format: MAJOR.MINOR.PATCH, with an optional pre-release suffix such as "1.2.0-rc1".
 */
val appVersionName = "0.5.1"

/**
 * Derived so there is only ever one number to maintain by hand: 1.2.3 becomes 10203. Ordering
 * holds as long as minor and patch stay below 100. A pre-release suffix is ignored, so
 * 1.2.0-rc1 and 1.2.0 share a versionCode — fine for sideloading, where the APK is installed
 * by file rather than resolved by version.
 */
fun versionCodeOf(name: String): Int {
    val parts = name.substringBefore('-').split('.')
    require(parts.size == 3) {
        "appVersionName must be MAJOR.MINOR.PATCH[-suffix], got \"$name\""
    }
    val (major, minor, patch) = parts.map { part ->
        part.toIntOrNull() ?: throw GradleException("non-numeric version part in \"$name\"")
    }
    require(minor < 100 && patch < 100) {
        "minor and patch must each be below 100, got \"$name\""
    }
    return major * 10_000 + minor * 100 + patch
}

/**
 * Release signing comes from the environment, so no keystore or password is ever committed.
 * When the variables are absent — any ordinary local build — the release variant simply has no
 * signing config and comes out unsigned. CI checks for a signature before publishing.
 */
val keystorePath: String? = System.getenv("PANELPRESENT_KEYSTORE")

android {
    namespace = "org.brooklynsteam.panelpresent"
    compileSdk = 36

    defaultConfig {
        applicationId = "org.brooklynsteam.panelpresent"
        minSdk = 34
        targetSdk = 36
        versionCode = versionCodeOf(appVersionName)
        versionName = appVersionName
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("PANELPRESENT_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("PANELPRESENT_KEY_ALIAS")
                keyPassword = System.getenv("PANELPRESENT_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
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

/** Lets CI read the version without parsing the build file: ./gradlew -q printVersion */
tasks.register("printVersion") {
    val name = appVersionName
    val code = versionCodeOf(appVersionName)
    doLast { println("$name $code") }
}
