plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Comes from the GitHub secret MAL_CLIENT_ID during the Actions build.
val malClientId: String = System.getenv("MAL_CLIENT_ID") ?: ""

base {
    archivesName.set("SLATE")
}

android {
    namespace = "com.biswajeet.animeawards"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.biswajeet.animeawards"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        buildConfigField("String", "MAL_CLIENT_ID", "\"$malClientId\"")
    }

    // Same signing key on every build, so new APKs install as updates.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("com.github.bumptech.glide:glide:4.16.0")
}

// Media3 ExoPlayer for native WebM streaming
dependencies {
    implementation("androidx.media3:media3-exoplayer:1.2.0")
    implementation("androidx.media3:media3-ui:1.2.0")
}

// NewPipeExtractor for direct in-app YouTube OP/ED streaming into ExoPlayer
dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.4")
    implementation("com.github.teamnewpipe:NewPipeExtractor:v0.27.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
