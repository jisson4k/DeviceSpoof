plugins {
    id("com.android.application")
    // AGP 9 has built-in Kotlin: org.jetbrains.kotlin.android must not be applied.
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.devicespoof.module"
    // libxposed 102.0.0 is published against compileSdk 37, so Mirage builds against it too.
    // API 37 is minor-versioned: Compose BOM 2026.12.00 needs 37.1 or later, so use 37.2.
    // The platform package is platforms;android-37.2 (see tools/ci_sdk.sh).
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "app.mirage.zh"
        // Mirage KM edition installs next to stock Mirage: app.mirage.zh.km
        applicationIdSuffix = ".km"
        minSdk = 29
        // Kept at 35 on purpose: targetSdk 37 changes memory limits and Keystore key limits for the app.
        targetSdk = 35
        versionCode = 43
        versionName = "6.1.1-km"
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

    buildFeatures {
        compose = true
        // BuildConfig.APPLICATION_ID names this edition's own config provider, so both can coexist.
        buildConfig = true
    }
}

// AGP 9 has no android.kotlinOptions block; the Compose compiler is the Kotlin plugin's own.
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    // libxposed API 102 (module side, compileOnly): setId, replaceHook, onHotReloading/onHotReloaded.
    compileOnly("io.github.libxposed:api:102.0.0")
    // 远程偏好服务：提供 io.github.libxposed.service.XposedProvider（authority = <包名>.XposedService）
    // 102.0.0 gives getRunningTargets() + hotReloadModule(); both need compileSdk 37, which this build uses.
    implementation("io.github.libxposed:service:102.0.0") {
        exclude(group = "org.jetbrains.kotlin")
    }
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
}
