# Keep the app's own classes as written: Room entities, enums read by name from the
# database and the cloud, and JSON models. R8 still shrinks and optimises the libraries
# (Compose, OkHttp, Coil), which is where the speed-up comes from.
-keep class com.familyhealth.app.** { *; }
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, SourceFile, LineNumberTable

# OkHttp optional platform classes.
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
