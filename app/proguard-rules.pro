-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.helium.translate.**$$serializer { *; }
-keepclassmembers class com.helium.translate.** {
    *** Companion;
}
-keepclasseswithmembers class com.helium.translate.** {
    kotlinx.serialization.KSerializer serializer(...);
}
