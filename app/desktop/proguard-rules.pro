# Workaround for ProGuard VerifyError on SkiaParagraph:
-optimizations !method/specialization/*

# cryptography-kotlin service provider discovery
-keep class * implements dev.whyoleg.cryptography.CryptographyProviderContainer {
    <init>();
}

# JNA & D-Bus (FileKit native file dialogs on Windows, macOS, and Linux)
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { *; }
-keep interface * extends com.sun.jna.** { *; }
-keep class * implements com.sun.jna.Callback { *; }
-keep class * implements com.sun.jna.Library { *; }
-keep class * implements com.sun.jna.Structure { *; }
-keep class * extends com.sun.jna.Structure { *; }
-keepclassmembers class * extends com.sun.jna.Structure {
    <fields>;
}
-keep class * extends com.sun.jna.NativeLong { *; }
-keep class io.github.vinceglb.filekit.** { *; }
-keep class org.freedesktop.dbus.** { *; }
-keep class com.github.hypfvieh.** { *; }
-dontwarn com.sun.jna.**
-dontnote com.sun.jna.**
-dontwarn org.freedesktop.dbus.**
-dontwarn com.github.hypfvieh.**

# Nucleus runtime & JNI bridges
-keepclasseswithmembernames,includedescriptorclasses class dev.nucleusframework.** {
    native <methods>;
}
-keep class dev.nucleusframework.**Bridge { *; }
-keep class dev.nucleusframework.**Jni { *; }
-keep class dev.nucleusframework.darkmodedetector.** { *; }
-keep class dev.nucleusframework.core.runtime.** { *; }
-dontwarn dev.nucleusframework.**
-dontnote dev.nucleusframework.**
-dontnote top.yukonga.miuix.**
