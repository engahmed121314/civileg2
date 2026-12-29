import java.util.Properties
import java.io.FileInputStream
import org.gradle.api.tasks.testing.Test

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
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.compose.compiler)
    id("kotlin-parcelize")
    id("com.google.gms.google-services")
    id("com.google.firebase.crashlytics")
    jacoco
}

android {
    namespace = "com.civileg.app"
    compileSdk = 36

    // Load local properties for external IDs (local.properties is NOT committed —
    // see local.properties.template for every supported key)
    val localProperties = Properties()
    val localPropertiesFile = rootProject.file("local.properties")
    if (localPropertiesFile.exists()) {
        localProperties.load(localPropertiesFile.inputStream())
    }

    sourceSets {
        // The exported schemas are the input of the migration tests, so both the instrumented and
        // the JVM tests need them on their asset path.
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
        getByName("test").assets.srcDir("$projectDir/schemas")
    }

    defaultConfig {
        applicationId = "com.civileg.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 9
        versionName = "1.8.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        vectorDrawables {
            useSupportLibrary = true
        }

        // Hilt KSP settings
        ksp {
            arg("hilt.projectLevelApp", "true")
            arg("dagger.hilt.internal.useAggregatingRootProcessor", "true")
            arg("dagger.fastInit", "enabled")
            arg("dagger.hilt.android.internal.disableAndroidSuperclassValidation", "true")
            arg("ksp.incremental", "false")

            // The Room schema export is NOT configured here. One KSP argument applies to every
            // variant, so free and play would both write app/schemas/.../<version>.json and one
            // variant can read the other's half-written file. That is the JsonDecodingException at
            // $.database.identityHash / $.database.entities[n] that looks like a serialization bug
            // and is a race. The Room Gradle plugin owns the export below.
        }

        // Room's own plugin writes the schema for each database version and makes every variant's
        // KSP task depend on that write, so the file cannot be read half-written. The migration
        // tests read the same directory back.
        room {
            schemaDirectory("$projectDir/schemas")
        }

        // Developer info for Play Store
        resValue("string", "developer_name", "Eng. Ahmed Magdy")
        resValue("string", "developer_email", "engahmed121314@gmail.com")
        resValue("string", "developer_copyright", "Copyright \u00a9 2024-2025 Eng. Ahmed Magdy. All rights reserved.")
        resValue("string", "support_email", "engahmed121314@gmail.com")

        // Release signer fingerprint (SHA-256 of the release keystore certificate).
        // Obtain via:  keytool -list -v -keystore your-release-key.jks -alias your-alias
        // Set in local.properties:  signing.fingerprint.sha256=AB:CD:EF:...:12:34
        // Empty (default) => signature verification is skipped until configured.
        buildConfigField(
            "String",
            "EXPECTED_SIGNER_FINGERPRINT",
            "\"${localProperties.getProperty("signing.fingerprint.sha256")?.trim() ?: ""}\""
        )
    }

    // ── Distribution flavors ─────────────────────────────────────────────
    // `play`  — the Play Store build: AdMob (banner/interstitial/native), UMP consent,
    //           Play Billing. Everything ad-related lives in src/play.
    // `free`  — the same app with no ads and no billing: no play-services-ads, no UMP,
    //           no billing client, and therefore no AD_ID / BILLING permissions and no
    //           AdMob meta-data in the merged manifest. src/free holds no-op stand-ins.
    //
    // Variant names change: `./gradlew :app:assembleFreeDebug` / `:app:assemblePlayDebug`
    // (the old `assembleDebug` no longer exists). tools/emulator scripts default to
    // `free` so screenshots never show ads or a consent dialog.
    flavorDimensions += "distribution"

    productFlavors {
        create("free") {
            dimension = "distribution"
            proguardFiles("proguard-free.pro")
        }

        create("play") {
            dimension = "distribution"

            val admobAppId = localProperties.getProperty("admob.app.id")
                ?: "ca-app-pub-3940256099942544~3347511713"
            manifestPlaceholders["admobAppId"] = admobAppId

            // AdMob ad-unit IDs: defaults are Google's well-known TEST IDs (serve test
            // ads only, earn no revenue). For production set in local.properties:
            //   admob.banner.id=ca-app-pub-XXXXX/YYYYY   (same for interstitial/native/rewarded)
            fun admobId(key: String, testId: String): String =
                localProperties.getProperty(key)?.takeIf { it.isNotBlank() } ?: testId
            buildConfigField("String", "BANNER_AD_UNIT_ID", "\"${admobId("admob.banner.id", "ca-app-pub-3940256099942544/6300978111")}\"")
            buildConfigField("String", "INTERSTITIAL_AD_UNIT_ID", "\"${admobId("admob.interstitial.id", "ca-app-pub-3940256099942544/1033173712")}\"")
            buildConfigField("String", "NATIVE_AD_UNIT_ID", "\"${admobId("admob.native.id", "ca-app-pub-3940256099942544/2247696110")}\"")
            buildConfigField("String", "REWARDED_AD_UNIT_ID", "\"${admobId("admob.rewarded.id", "ca-app-pub-3940256099942544/5224354917")}\"")
        }
    }

    buildFeatures {
        // No XML layouts use generated binding classes any more: the splash screen
        // uses setContentView + findViewById. Keep this off to shorten builds.
        viewBinding = false
        dataBinding = false
        compose = true
        buildConfig = true
        resValues = true
    }

    // Signing configuration — uses env vars for CI, or keystore.properties file locally
    val keystorePropertiesFile = rootProject.file("keystore.properties")
    val hasKeystore = keystorePropertiesFile.exists()

    signingConfigs {
        if (hasKeystore) {
            val keystoreProperties = Properties()
            keystoreProperties.load(FileInputStream(keystorePropertiesFile))

            create("release") {
                keyAlias = keystoreProperties["keyAlias"] as String?
                keyPassword = keystoreProperties["keyPassword"] as String?
                storeFile = file(keystoreProperties["storeFile"] as String? ?: "")
                storePassword = keystoreProperties["storePassword"] as String?
            }
        } else {
            // Fallback: use environment variables (for CI/CD)
            val envAlias = System.getenv("KEY_ALIAS") ?: ""
            val envKeyPass = System.getenv("KEY_PASSWORD") ?: ""
            val envStoreFile = System.getenv("KEYSTORE_FILE") ?: ""
            val envStorePass = System.getenv("KEYSTORE_PASSWORD") ?: ""

            if (envAlias.isNotEmpty() && envStoreFile.isNotEmpty()) {
                create("release") {
                    keyAlias = envAlias
                    keyPassword = envKeyPass
                    storeFile = file(envStoreFile)
                    storePassword = envStorePass
                }
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Use release signing config if available
            signingConfigs.findByName("release")?.let {
                signingConfig = it
            }
            // Optimize APK size
            isDebuggable = false
            isJniDebuggable = false
            isProfileable = false
        }
        debug {
            isDebuggable = true
            isMinifyEnabled = false
            isShrinkResources = false
            if (!project.hasProperty("noDebugSuffix")) {
                applicationIdSuffix = ".debug"
                versionNameSuffix = "-debug-${System.getenv("GITHUB_SHA")?.take(7) ?: "local"}"
            }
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

    // Prevent packaging of unnecessary files
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/LICENSE*"
            excludes += "/META-INF/NOTICE*"
        }
    }

    // Unit test configuration (Robolectric needs Android resources)
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }

    // Lint configuration for Play Store compliance
    lint {
        abortOnError = true
        warningsAsErrors = false
        checkReleaseBuilds = true
        checkDependencies = true
        // Play Store required checks
        disable += "TypographyFractions"
        disable += "TypographyQuotes"
        // Missing Arabic is a build failure, not a warning. This app is Arabic-first and full Arabic
        // coverage is a standing requirement: a key with no values-ar entry used to ship as an English
        // sentence inside an Arabic UI and nobody found out until it was seen on a phone. The two files
        // carry the same 3342 keys today, so this costs nothing right now and stops the next one. A key
        // that is genuinely not user-visible goes in lint-baseline.xml with the reason and the date it
        // was added, so each exemption is visible and dated.
        error += "MissingTranslation"
        // Suppress pre-existing resource issues
        disable += "MissingDefaultResource"
        disable += "UnusedResources"
        disable += "IconDuplicatesConfig"
        disable += "VectorPath"
        disable += "HardcodedText"
        disable += "RtlHardcoded"
        // Backup rules exclude path lint is overly strict
        disable += "FullBackupContent"
    }
}

// Suppress Hilt/KSP warnings
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:-processing")
}

dependencies {
    implementation(project(":core:calculations"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    // Crashlytics is play-only: the free (AppGallery/sideload) flavor ships without
    // Firebase at all, so nothing can leave the device from it. The gms/crashlytics
    // Gradle plugins stay applied for all flavors (they cannot be flavor-gated in the
    // plugins block); with no dependency and collection meta-data off they are inert.
    "playImplementation"(libs.firebase.crashlytics)
    implementation(libs.material)
    implementation(libs.androidx.constraintlayout)

    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.livedata.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)

    // Room
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.runtime.livedata)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // ── Play-only: ads + billing (see productFlavors above) ──────────────
    // Play Billing
    "playImplementation"(libs.play.billing)
    "playImplementation"(libs.play.billing.ktx)

    // Tools
    implementation(libs.gson)
    implementation(libs.mpandroidchart)
    implementation(libs.itext)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.datastore.preferences)

    // Play Integrity API: play-only, for the same reason Crashlytics is. The free build runs on
    // devices with no Play services (AppGallery, sideload), and its security report does not need
    // them: PlaySafetyChecker.getSecurityReport() never calls Play. The one function that does,
    // PlayIntegrityChecker.checkIntegrity(), now lives in src/play.
    "playImplementation"(libs.play.integrity)

    // Google AdMob — Non-intrusive ads (banner + interstitial + native). Play build only;
    // this is what drags in the AD_ID permission and the play-services-ads-lite runtime.
    "playImplementation"(libs.play.services.ads)
    // User Messaging Platform (consent for EU/EEA users — required by Google Play)
    "playImplementation"(libs.user.messaging.platform)

    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.room.testing)
    testImplementation(libs.androidx.test.core)
    // Compose UI tests on the JVM (Robolectric) for the legibility invariants (§12.7 #3, #4)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)

    // Security: force patched Guava pulled transitively by play-services-ads-lite.
    // Older resolved lines are affected by CVE-2023-2976, CVE-2020-8908 and
    // GHSA-xxph-c9ww-hj94 (CompactHashMap deserialization, patched in 33.7.2).
    constraints {
        implementation("com.google.guava:guava:33.8.0-android") {
            because("CVE-2023-2976 / CVE-2020-8908 / GHSA-xxph-c9ww-hj94")
        }
        // Robolectric 4.14.1 brings bcprov-jdk18on 1.78.1 into the unit-test
        // classpath, and 1.78.1 is inside the range of CVE-2025-14813 and the
        // three advisories only fixed in 1.85 (CVE-2026-8763, CVE-2026-13506,
        // CVE-2026-12860). Test scope only: Bouncy Castle is not on the app's
        // runtime classpath (iText declares it optional), so this adds nothing
        // to the APK. If Robolectric rejects 1.85, bump Robolectric instead of
        // dropping this - do not leave the test classpath on 1.78.1.
        testImplementation("org.bouncycastle:bcprov-jdk18on:1.85") {
            because("CVE-2025-14813, CVE-2026-8763, CVE-2026-13506, CVE-2026-5598, CVE-2026-12860")
        }
    }
}

configure<JacocoPluginExtension> {
    toolVersion = "0.8.12"
}

// Shared JaCoCo scope for the report and the verification gate below.
val jacocoFileFilter = listOf(
    "**/R.class", "**/R$*.class", "**/BuildConfig.*", "**/Manifest*.*",
    "**/*Test*.*", "android/**/*", "**/*_MembersInjector.*",
    "**/Dagger*Component*.*", "**/*_Factory*.*"
)
val jacocoClassTree = fileTree("${layout.buildDirectory.get()}/tmp/kotlin-classes/freeDebug").matching {
    exclude(jacocoFileFilter)
}
val jacocoSources = "${projectDir}/src/main/java"
val jacocoExecData = fileTree(layout.buildDirectory.get()).include(
    "outputs/unit_test_code_coverage/freeDebugUnitTest/testFreeDebugUnitTest.exec",
    "jacoco/testFreeDebugUnitTest.exec"
)

tasks.register<JacocoReport>("jacocoTestReport") {
    dependsOn("testFreeDebugUnitTest")

    reports {
        xml.required.set(true)
        html.required.set(true)
    }

    sourceDirectories.setFrom(files(jacocoSources))
    classDirectories.setFrom(files(jacocoClassTree))
    executionData.setFrom(jacocoExecData)
}

// Coverage ratchet: fails when :app freeDebug unit-test coverage drops below
// the baseline measured on master (19.4% instructions / 11.4% branches - see
// the CI "coverage-report" artifact). Raise these minimums as coverage grows;
// never lower them without a comment explaining why.
tasks.register<JacocoCoverageVerification>("jacocoCoverageVerification") {
    dependsOn("testFreeDebugUnitTest")

    violationRules {
        rule {
            limit {
                counter = "INSTRUCTION"
                minimum = "0.19".toBigDecimal()
            }
            limit {
                counter = "BRANCH"
                minimum = "0.11".toBigDecimal()
            }
        }
    }

    sourceDirectories.setFrom(files(jacocoSources))
    classDirectories.setFrom(files(jacocoClassTree))
    executionData.setFrom(jacocoExecData)
}

// CI pins the Robolectric android-all runtime jar into a local directory so
// test JVMs never fetch it from Maven Central at runtime (a recurring flake).
// Inert locally: this only activates when ROBOLECTRIC_DEPS_DIR is set, which
// the CI workflow does after downloading and sha1-verifying the jar there.
val robolectricDepsDir = System.getenv("ROBOLECTRIC_DEPS_DIR")
if (!robolectricDepsDir.isNullOrBlank()) {
    tasks.withType<Test>().configureEach {
        systemProperty("robolectric.dependency.dir", robolectricDepsDir)
        systemProperty("robolectric.offline", "true")
    }
}
