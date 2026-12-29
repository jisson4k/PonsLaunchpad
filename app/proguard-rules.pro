# Pons Flash — R8 keep rules (release shrinks and removes unused resources).
# Reflection-based libraries: web3j, BouncyCastle, OkHttp/Okio, kotlinx coroutines, org.json, ZXing.

-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions

# web3j (reflection, ABI codecs, Jackson-based RPC classes)
-keep class org.web3j.** { *; }
-dontwarn org.web3j.**
-dontwarn com.fasterxml.jackson.**

# BouncyCastle (JCE provider lookup by name)
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn javax.naming.**
-dontwarn java.awt.**
-dontwarn javax.security.auth.x500.**
-dontwarn org.slf4j.**

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.jsse.**
-dontwarn org.openjsse.**

# kotlinx.coroutines
-keepclassmembers class kotlinx.coroutines.** { volatile <fields>; }
-dontwarn kotlinx.coroutines.**

# JSON and QR libraries
-keep class org.json.** { *; }
-keep class com.google.zxing.** { *; }

# Kotlin metadata and enums used by name (AppThemeMode, FlashStrategy, ...)
-keepclassmembers enum * { *; }

# Compose runtime keeps what it needs; keep our ViewModel constructors/signatures.
-keep class com.nabil.ponslauncher.** { *; }
