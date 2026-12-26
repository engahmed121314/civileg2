# ============================================================
# Civil Engineer Pro — Enhanced ProGuard/R8 Rules
# Developer: Eng. Ahmed Magdy
# ============================================================

# --- Anti-Tampering & Code Protection ---
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes InnerClasses,EnclosingMethod

# Obfuscate aggressively — remove debug info from release
-assumenosideeffects class android.util.Log {
    public static *** d(...);
    public static *** v(...);
    public static *** i(...);
}
-assumenosideeffects class kotlin.io.TextStreamsKt {
    public static *** println(...);
}

# --- Room Database ---
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**
-keep @androidx.room.Entity class *
-keepclassmembers @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface *
-keepclassmembers @androidx.room.Dao interface * { *; }
-keep @androidx.room.TypeConverter class *
-keepclassmembers @androidx.room.TypeConverter class * { *; }

# --- Hilt / Dagger ---
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep class * extends dagger.hilt.internal.GeneratedComponent { *; }
-dontwarn dagger.hilt.internal.**

# --- Data Classes (Gson Serialization) ---
-keepattributes Signature
-keepattributes *Annotation*
-keep class com.google.gson.reflect.TypeToken { *; }
# ... and the anonymous subclasses of it, which is what this app actually builds its tokens from.
#
# Keeping TypeToken itself keeps the class, not the generic type somebody derived from it. Both of this app's tokens are
# object expressions - `object : TypeToken<Map<Int, Double>>() {}` in BoqRepository.kt:38 and
# `object : TypeToken<List<Double>>() {}` in Plan2DRepository.kt:95 - and Gson reads the token's generic superclass at
# run time to know what to build. Without this line R8 may rename or strip those subclasses, the signature comes back
# as a raw type, and the BOQ price parameters and the 2D plan read back as an empty map or an empty list - in the
# release build only, where nobody is looking at a debugger. `-keepattributes Signature` above is what keeps the
# signature itself; this line is what keeps the class that carries it.
-keep class * extends com.google.gson.reflect.TypeToken
-keep class * implements com.google.gson.TypeAdapter
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer

# --- iText PDF ---
-keep class com.itextpdf.** { *; }
-dontwarn com.itextpdf.**

# --- MPAndroidChart ---
-keep class com.github.mikephil.charting.** { *; }
-dontwarn com.github.mikephil.charting.**

# --- Glide ---
-keep public class * implements com.bumptech.glide.module.GlideModule
-keep class * extends com.bumptech.glide.module.AppGlideModule { *; }
-keep public enum com.bumptech.glide.load.ImageHeaderParser$** { **[] $VALUES; public *; }
-keep class com.bumptech.glide.load.data.ParcelFileDescriptorRewinder$InternalRewinder { *** *; }

# --- Coroutines ---
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}

# --- Compose ---
-dontwarn androidx.compose.**

# --- Navigation ---
-dontwarn androidx.navigation.**

# --- Prevent removal of enum values ---
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# --- Kotlin Serialization & Metadata ---
-keepattributes RuntimeVisibleAnnotations, RuntimeInvisibleAnnotations
-keep class kotlin.Metadata { *; }

# --- AndroidX ---
-dontwarn androidx.**

# --- SLF4J (used by some libraries transitively) ---
-dontwarn org.slf4j.**

# --- Google Play Billing ---
-dontwarn com.android.billingclient.**

# --- Google AdMob & UMP ---
-dontwarn com.google.android.gms.ads.**
-dontwarn com.google.android.ump.**

# --- Play Integrity API ---
-dontwarn com.google.android.play.core.integrity.**

# --- Security: Calculation classes protection ---
# Preserve public API for calculations while allowing internal logic and equations to be obfuscated
# Note: Do not keep all app classes indiscriminately (-keep class com.civileg.app.**)
# as that disables R8 optimization and obfuscation for the entire application.
-keep class com.civileg.app.CivilEGApplication { *; }
-keep class com.civileg.app.MainActivity { *; }
-keep class com.civileg.app.ui.splash.SplashActivity { *; }
-keep class com.civileg.app.domain.calculations.CalculationFactory { *; }
-keep interface com.civileg.app.domain.calculations.base.* { *; }


# --- Gson / saved-design JSON (field names are stored data: keep fields, rename classes and methods) ---
# Saved designs, drafts and backups are written as JSON with the field names. Renaming a field would
# break reloading older saves, so only fields are kept; class names, methods and logic are obfuscated.
-keepclassmembers class com.civileg.app.db.** { <fields>; }
-keepclassmembers class com.civileg.app.model.** { <fields>; }
-keepclassmembers class com.civileg.app.domain.** { <fields>; }
-keepclassmembers class com.civileg.app.data.** { <fields>; }
-keepclassmembers class com.civileg.app.viewmodel.** { <fields>; }
