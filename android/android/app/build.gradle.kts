plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.artcava.android"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.artcava.android"
        minSdk = 29          // AudioPlaybackCapture needs Android 10+
        targetSdk = 34
        versionCode = 1
        versionName = "0.1"
    }
    signingConfigs {
        getByName("debug") {
            storeFile = file("artcava.p12")
            storePassword = "artcava"
            keyAlias = "artcava"
            keyPassword = "artcava"
            storeType = "pkcs12"
        }
    }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
