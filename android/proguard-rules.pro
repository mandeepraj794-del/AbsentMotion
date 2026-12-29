-repackageclasses 'o'
-allowaccessmodification
-keepclasseswithmembers class * {
    native <methods>;
}
-keepclassmembers class * {
    @androidx.annotation.Keep <methods>;
}
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-keepattributes Signature,InnerClasses,EnclosingMethod,AnnotationDefault,*Annotation*
-dontwarn androidx.window.extensions.**
-dontwarn androidx.window.sidecar.**
-dontwarn androidx.credentials.**
-dontwarn com.google.android.libraries.identity.googleid.**
