plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.offline.devicemask"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.offline.devicemask"
        minSdk = 28
        targetSdk = 36
        versionCode = 7
        versionName = "0.5.3"
    }

    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    // Compile against Modern Xposed API; the framework provides it at runtime.
    compileOnly("io.github.libxposed:api:101.0.1")
}
