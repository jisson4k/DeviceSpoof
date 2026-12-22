plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.devicespoof.module"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.mirage.zh"
        minSdk = 29
        targetSdk = 35
        versionCode = 38
        versionName = "5.4.0"
    }

    // release 签名：只有存在 KEYSTORE_FILE 环境变量且文件存在时才启用（GitHub Actions 通过 Secrets 提供）
    val ksPath = System.getenv("KEYSTORE_FILE").orEmpty()
    signingConfigs {
        if (ksPath.isNotEmpty() && file(ksPath).exists()) {
            create("release") {
                storeFile = file(ksPath)
                storePassword = System.getenv("KEYSTORE_PASS")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASS")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    // libxposed API 102 (module side, compileOnly). The app-side service lib stays 101.0.0: 102.0.0 needs compileSdk 37.
    compileOnly("io.github.libxposed:api:102.0.0")
    // 远程偏好服务：提供 io.github.libxposed.service.XposedProvider（authority = <包名>.XposedService）
    implementation("io.github.libxposed:service:101.0.0") {
        // 该库自带的 kotlin-stdlib 2.2 与工程的 Kotlin 2.0 编译器不兼容，统一用工程自带版本
        exclude(group = "org.jetbrains.kotlin")
    }
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
}
