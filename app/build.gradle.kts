plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.devicespoof.module"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.devicespoof.module"
        minSdk = 29
        targetSdk = 35
        versionCode = 10
        versionName = "1.4.3"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // LSPosed 现代 API（libxposed API 101），运行时由 LSPosed 框架提供
    compileOnly("io.github.libxposed:api:101.0.1")
    // 远程偏好服务：提供 io.github.libxposed.service.XposedProvider（authority = <包名>.XposedService）
    implementation("io.github.libxposed:service:101.0.0") {
        // 该库自带的 kotlin-stdlib 2.2 与工程的 Kotlin 2.0 编译器不兼容，统一用工程自带版本
        exclude(group = "org.jetbrains.kotlin")
    }
}