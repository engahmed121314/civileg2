plugins {
    id("org.jetbrains.kotlin.multiplatform") version "2.2.21-1.3.0"
}

kotlin {
    jvmToolchain(17)
    ohosArm64 {
        binaries {
            sharedLib { baseName = "kn" }
            staticLib { baseName = "kn" }
        }
    }
    ohosX64 {
        binaries {
            sharedLib { baseName = "kn" }
        }
    }
    sourceSets {
        val commonMain by getting {
            // Shared :core engine sources (pure Kotlin; see core/calculations).
            kotlin.srcDir("../core/calculations/src/main/kotlin")
            dependencies {
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2-1.0.0")
            }
        }
        val ohosMain by creating { dependsOn(commonMain) }
        val ohosArm64Main by getting { dependsOn(ohosMain) }
        val ohosX64Main by getting { dependsOn(ohosMain) }
    }
}
