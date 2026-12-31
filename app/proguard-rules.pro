-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class com.soundtrace.app.core.asr.TinyAsrNative { *; }
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**
