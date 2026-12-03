# CI-only (release-verify.yml, -PciReleaseVerify). The instrumented test APK is built separately and
# calls into the app APK, so libraries the tests touch cannot be stripped and the app classes the
# tests reference keep their names. Everything else (shrinking, optimisation, the field-name keep
# rules of proguard-rules.pro) stays exactly as in the real release build.
-keep class kotlin.** { *; }
-keep class kotlinx.** { *; }
-keep class androidx.test.** { *; }
-keep class androidx.compose.** { *; }
-keepnames class com.civileg.app.**
-dontwarn **

# Test APK links against these at runtime (androidx.test / Espresso / Compose test)
-keep class com.google.common.util.concurrent.** { *; }
-keep class com.google.common.base.** { *; }
-dontwarn com.google.common.**

# Tests call app members by name (AppDatabase.close, ArabicUiTypography, locale API), so keep member names
# (shrinking and class/package obfuscation of the app still apply otherwise).
-keepnames class com.civileg.app.** { *; }
-keep class androidx.appcompat.app.AppCompatDelegate { *; }
-keep class androidx.core.os.LocaleListCompat { *; }

# These members were shrunk (unused by the app) but the tests call them.
-keep class androidx.room.RoomDatabase { *; }
-keep class com.civileg.app.db.AppDatabase { *; }
-keep class com.civileg.app.ui.theme.ArabicUiTypographyKt { *; }
-keep class com.civileg.app.domain.calculations.utils.CalculatorEngine { *; }
-keep class com.civileg.app.domain.calculations.utils.CalculatorEngine$* { *; }
-keep class com.civileg.app.domain.entities.** { *; }
-keep class com.civileg.app.domain.calculations.utils.** { *; }
