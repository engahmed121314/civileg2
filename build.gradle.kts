// ============================================================================
// Build/plugin-classpath security constraints.
// The Gradle plugins on the build classpath (AGP, google-services, etc.) pull
// transitive libraries with open Dependabot alerts. Constraints here force the
// first patched version of each (see the GHSAs) without changing plugin
// behavior otherwise. Remove a constraint only when every plugin on the
// classpath already brings the patched version or newer.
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
                because("GHSA-9pwp-9qqc-pr26, GHSA-qp49-qgx5-5m26, GHSA-574f-3g2m-x479, GHSA-p93r-85wp-75v3, GHSA-c3fc-8qff-9hwx")
            }
            classpath("org.bouncycastle:bcpkix-jdk18on:1.85") {
                because("GHSA-wg6q-6289-32hp")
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
                because("GHSA-7r82-7xv7-xcpj")
            }
            classpath("org.apache.commons:commons-lang3:3.18.0") {
                because("GHSA-j288-q9x7-2f5v")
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

// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.hilt.android) apply false
    alias(libs.plugins.navigation.safeargs) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.google.services) apply false
    alias(libs.plugins.google.firebase.crashlytics) apply false
}

// Project-level security floors (lint tool, unit-test and app classpaths).
// The buildscript constraints above only cover the plugin classpath; these
// raise the same libraries on every project configuration to the patched
// versions named in the Dependabot alerts. Versions already newer are kept.
subprojects {
    configurations.configureEach {
        resolutionStrategy.eachDependency {
            val g = requested.group
            val n = requested.name
            val v = requested.version ?: return@eachDependency
            fun older(min: String): Boolean {
                val a = v.split('.', '-').map { it.toIntOrNull() ?: 0 }
                val b = min.split('.', '-').map { it.toIntOrNull() ?: 0 }
                for (i in 0 until maxOf(a.size, b.size)) {
                    val x = a.getOrElse(i) { 0 }
                    val y = b.getOrElse(i) { 0 }
                    if (x != y) return x < y
                }
                return false
            }
            when {
                g == "org.bouncycastle" && n in setOf("bcprov-jdk18on", "bcpkix-jdk18on", "bcpg-jdk18on", "bcutil-jdk18on") && older("1.85") ->
                    useVersion("1.85")
                g == "org.apache.commons" && n == "commons-lang3" && older("3.18.0") ->
                    useVersion("3.18.0")
                g == "org.apache.httpcomponents" && n == "httpclient" && older("4.5.14") ->
                    useVersion("4.5.14")
                g == "com.google.guava" && n == "guava" && older("33.8.0") ->
                    useVersion(if (v.endsWith("-android")) "33.8.0-android" else "33.8.0-jre")
            }
        }
    }
}
