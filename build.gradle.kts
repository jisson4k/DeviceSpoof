plugins {
    // Mirage 6.0.0: libxposed 102.0.0 (api + service) is built with compileSdk 37 / build-tools 37.0.0.
    // compileSdk 37 needs AGP 9.4.1 (AGP 8.x cannot read the android-37 platform), Gradle 9.6.0 and JDK 17.
    // AGP 9 has built-in Kotlin, so org.jetbrains.kotlin.android is not applied; the Compose
    // compiler plugin below stays and pins KGP to Kotlin 2.4.21 (newest stable release).
    id("com.android.application") version "9.4.1" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
