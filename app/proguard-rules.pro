# --- app ---
-keepclassmembers class * { @android.webkit.JavascriptInterface <methods>; }
-keep class com.postalachievers.app.PlayerBridge { *; }
-assumenosideeffects class android.util.Log { public static *** d(...); public static *** v(...); public static *** i(...); }
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod
-renamesourcefileattribute SourceFile
# --- OkHttp ---
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
# --- security-crypto / tink ---
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**

# PdfBox-Android (notes download with logo watermark)
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-dontwarn com.gemalto.jp2.**
-dontwarn org.bouncycastle.**
