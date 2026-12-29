// ============================================================================
// Build/plugin-classpath security constraints for this module.
//
// Each project resolves its own build script `classpath` configuration, so the
// constraint block in the root build.gradle.kts only covers the root build
// script. This module applies the same plugins through its own `plugins {}`
// block, and without this block its classpath resolves the plugins' own
// transitive versions (bcpkix-jdk18on 1.80.2, bcprov-jdk18on 1.80.2,
// guava 33.4.0-jre, commons-lang3 3.16.0, httpclient 4.5.6 via httpmime),
// which is what the Dependabot alerts are reported against.
//
// Versions are identical to the root block on purpose: they are the versions
// the root build already runs on. bcprov/bcpkix are 1.85 and not 1.80.2/1.84
// because CVE-2026-8763, CVE-2026-13506 and CVE-2026-12860 are only fixed in
// 1.85 (OSV ranges), so 1.80.2 still leaves them open.
// Keep this list in step with the root build.gradle.kts block.
// ============================================================================
buildscript {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    dependencies {
        constraints {
            classpath("org.bouncycastle:bcprov-jdk18on:1.85") {
                because("CVE-2025-14813, CVE-2026-8763, CVE-2026-13506, CVE-2026-5598, CVE-2026-12860")
            }
            classpath("org.bouncycastle:bcpkix-jdk18on:1.85") {
                because("CVE-2026-5588")
            }
            classpath("org.bouncycastle:bcpg-jdk18on:1.85") {
                because("GHSA-cj8j-37rh-8475")
            }
            classpath("org.bitbucket.b_c:jose4j:0.9.6") {
                because("GHSA-3677-xxcr-wjqv")
            }
            classpath("org.jdom:jdom2:2.0.6.1") {
                because("GHSA-2363-cqg2-863c")
            }
            classpath("org.apache.httpcomponents:httpclient:4.5.14") {
                because("CVE-2020-13956")
            }
            classpath("org.apache.commons:commons-lang3:3.18.0") {
                because("CVE-2025-48924")
            }
            classpath("com.google.guava:guava:33.8.0-jre") {
                because("GHSA-xxph-c9ww-hj94")
            }
            classpath("io.opentelemetry:opentelemetry-api:1.67.0") {
                because("GHSA-ccrj-gw8r-854m, GHSA-rcgg-9c38-7xpx")
            }
        }
    }
}

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("kotlin-parcelize")
}

android {
    namespace = "com.civileg.core.calculations"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
    }

    sourceSets {
        getByName("main") {
            java.setSrcDirs(listOf("src/main/kotlin", "src/main/java"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
}

dependencies {
    implementation("org.jetbrains.kotlin:kotlin-stdlib:2.1.0")
    testImplementation(libs.junit)
}
