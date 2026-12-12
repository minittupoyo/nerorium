-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keep,includedescriptorclasses class com.nerorium.app.**$$serializer { *; }
-keepclassmembers class com.nerorium.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.nerorium.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
