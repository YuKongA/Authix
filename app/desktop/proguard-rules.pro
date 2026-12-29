# Workaround for ProGuard VerifyError on SkiaParagraph:
-optimizations !method/specialization/*

# cryptography-kotlin service provider discovery
-keep class * implements dev.whyoleg.cryptography.CryptographyProviderContainer {
    <init>();
}

# JNA (Java Native Access)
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
-dontwarn com.sun.jna.**
-dontnote com.sun.jna.**

# Nucleus (darkmode-detector & core-runtime)
-keepclasseswithmembernames,includedescriptorclasses class dev.nucleusframework.** {
    native <methods>;
}
-keep class dev.nucleusframework.**Bridge { *; }
-keep class dev.nucleusframework.**Jni { *; }
-keep class dev.nucleusframework.darkmodedetector.** { *; }
-keep class dev.nucleusframework.core.runtime.** { *; }
-dontwarn dev.nucleusframework.**
-dontnote dev.nucleusframework.**

# miuix-window
-keep class top.yukonga.miuix.kmp.window.** { *; }
-dontnote top.yukonga.miuix.**
