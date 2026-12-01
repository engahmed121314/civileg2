// Pure Kotlin (JVM) module: design engines (ECP 203, SBC 304, ACI 318, AISC 360),
// BOQ/takeoff, drawing model, DXF and the PDF-report model. It must stay free of
// android.*, androidx.*, kotlin-parcelize and any JVM-only third-party library
// (iText lives in :app behind the PdfReportEngine interface) so that it can later
// move to Kotlin Multiplatform for the iOS and HarmonyOS ports.
plugins {
    id("org.jetbrains.kotlin.jvm")
}

sourceSets {
    named("main") {
        java.setSrcDirs(listOf("src/main/kotlin", "src/main/java"))
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // Flow in domain/repository/ProjectRepository (pure Kotlin, multiplatform).
    api(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
}
