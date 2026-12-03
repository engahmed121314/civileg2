// Compile shims for the HarmonyOS targets only. On Android these are the real
// kotlinx.parcelize annotations processed by the kotlin-parcelize plugin.
package kotlinx.parcelize

@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class Parcelize

@Target(AnnotationTarget.PROPERTY, AnnotationTarget.VALUE_PARAMETER, AnnotationTarget.TYPE)
@Retention(AnnotationRetention.BINARY)
annotation class RawValue
