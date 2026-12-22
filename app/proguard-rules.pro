# LSPosed module entry and everything it loads by name / reflection: keep intact.
-keep class com.devicespoof.module.** { *; }
-keepclassmembers class com.devicespoof.module.** { *; }

# libxposed API + service provider (framework instantiates these).
-keep class io.github.libxposed.** { *; }
-keep class de.robv.android.xposed.** { *; }

# We reflect on framework internals by name.
-keep class android.os.SystemProperties { *; }

# Compose / AndroidX: let R8 shrink the unused material-icons-extended set but keep runtime bits.
-dontwarn org.jetbrains.annotations.**
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-dontwarn io.github.libxposed.annotation.**
