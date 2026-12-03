// Compile shim for the HarmonyOS targets only. The Android build keeps using
// the real android.os.Parcelable; this file is never on an Android classpath.
package android.os

/** No-op stand-in so shared entities can declare `: Parcelable` on ohos targets. */
interface Parcelable
