# Keep Media3 & OkHttp essentials
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class com.eric.zradio.model.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
