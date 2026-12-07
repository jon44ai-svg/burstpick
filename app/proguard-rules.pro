# Keep kotlinx.serialization generated serializers (plan.md §M7 risk: R8 stripping)
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**

-keepclassmembers class **$$serializer { *; }
-keepclasseswithmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}

# ML Kit reflection surface
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**

# CameraX extensions are loaded via reflection on some OEMs
-keep class androidx.camera.extensions.** { *; }
