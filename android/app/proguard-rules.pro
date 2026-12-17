# Keep Kotlinx Serialization models & generated serializers across data + vault packages
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class com.agydots.dot.**$$serializer { *; }
-keepclassmembers class com.agydots.dot.** {
    *** Companion;
}
-keepclasseswithmembers class com.agydots.dot.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep WebView JavaScript bridge methods (DomainAutofillWebView & MobileWebLoginDialog)
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Keep OkHttp / Kotlin reflection hints clean
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
