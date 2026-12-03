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
