plugins {
    id("org.jetbrains.kotlin.multiplatform") version "2.2.21-1.3.0"
    id("org.jetbrains.compose") version "1.9.2-1.3.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.21-1.3.0"
}
kotlin {
    jvmToolchain(17)
    ohosArm64 { binaries { sharedLib { baseName = "kn" } } }
    sourceSets {
        val commonMain by getting {
            dependencies {
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(compose.ui)
            }
        }
        val ohosMain by creating {
            dependsOn(commonMain)
            dependencies { api("org.jetbrains.compose.export:export:1.9.2-1.3.0") }
        }
        val ohosArm64Main by getting { dependsOn(ohosMain) }
    }
}
