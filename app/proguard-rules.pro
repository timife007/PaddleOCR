# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# ─────────────────────────────────────────────────────────────────────
# PaddleOCR / JNI rules
#
# The C++ side of this app (libNative.so) looks up Java methods by
# their fully-qualified name (e.g. Java_com_timife_paddleocr_ocr_
# OCRPredictorNative_init). If R8 renames the class or its methods,
# JNI lookup fails at runtime with UnsatisfiedLinkError.
#
# These rules pin everything the native layer touches.
# ─────────────────────────────────────────────────────────────────────

# Keep the JNI bridge class and ALL its members, including the
# native method declarations and the inner Config class.
-keep class com.timife.paddleocr.ocr.OCRPredictorNative { *; }
-keep class com.timife.paddleocr.ocr.OCRPredictorNative$* { *; }

# Keep the result POJO — the JNI postprocess() reads/writes its
# fields by name pattern through getters/setters.
-keep class com.timife.paddleocr.ocr.OcrResultModel { *; }

# General safety net: any class that declares native methods, keep
# both the class name and the method names. Cheap insurance for any
# future native bridges added to this codebase.
-keepclasseswithmembernames class * {
    native <methods>;
}