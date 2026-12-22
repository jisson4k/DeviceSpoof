plugins {
    // Mirage 6.0.0: libxposed 102.0.0 (api + service) is built with compileSdk 37 / build-tools 37.0.0.
    // compileSdk 37 needs AGP 9.4.1 (AGP 8.x cannot read the android-37 platform), Gradle 9.6.0 and JDK 17.
    // Kotlin 2.5.0 is the newest KGP that fully supports Gradle 9.6 and AGP 9.4.
    id("com.android.application") version "9.4.1" apply false
    id("org.jetbrains.kotlin.android") version "2.5.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
}
