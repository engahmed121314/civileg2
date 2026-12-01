// Standalone build for the shared Compose Multiplatform UI module.
// Not included in the root settings.gradle.kts on purpose: the shipping Android build is untouched.
// Build from repo root:  ./gradlew --project-dir shared/ui jvmTest
pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositories { google(); mavenCentral() }
}
rootProject.name = "civileg-shared-ui"
