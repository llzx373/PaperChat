# Room
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-keepclassmembers class * {
    @androidx.room.* <methods>;
}

# kotlinx.serialization (JSON parsing helpers)
-keepattributes RuntimeVisibleAnnotations, AnnotationDefault
-keep class kotlinx.serialization.** { *; }
-dontwarn kotlinx.serialization.**

# OkHttp / Okio
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.slf4j.**
-dontwarn javax.annotation.**

# PdfBox-Android / BouncyCastle (PDF parsing and encryption)
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-keep class org.bouncycastle.** { *; }
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.print.**
-dontwarn org.apache.commons.logging.**
-dontwarn com.gemalto.jp2.**

# Coil
-dontwarn io.coil-kt.coil3.**

# AMap SDK (reflection-heavy native bridge)
-keep class com.amap.api.** { *; }
-keep class com.autonavi.** { *; }
-dontwarn com.amap.api.**

# Compose tooling is debug-only
-dontwarn androidx.compose.ui.tooling.**
