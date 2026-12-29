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
-keep class app.automotion.tools.custom.** { *; }
-keep class app.automotion.tools.PyEngine { *; }
-keep class app.automotion.tools.PyBridge { *; }
-keep class app.automotion.ffamp.** { *; }
-keep class app.automotion.ai.Whisper { *; }
-keepattributes Signature,InnerClasses,EnclosingMethod,AnnotationDefault,*Annotation*
-dontwarn androidx.window.extensions.**
-dontwarn androidx.window.sidecar.**
-dontwarn androidx.credentials.**
-dontwarn com.google.android.libraries.identity.googleid.**
