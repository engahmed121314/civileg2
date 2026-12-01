# HarmonyOS (ohos) Kotlin/Compose build experiment, Dec 1 2026

## Versions (all free)
- Gradle 8.14.3 (wrapper), Temurin JDK 17.0.21 (set JAVA_HOME to JDK 17)
- Kotlin Multiplatform plugin: org.jetbrains.kotlin.multiplatform 2.2.21-1.3.0 (CPF-KMP-CMP SIG fork)
- Compose: org.jetbrains.compose 1.9.2-1.3.0; org.jetbrains.kotlin.plugin.compose 2.2.21-1.3.0
- Export (NAPI entry): org.jetbrains.compose.export:export:1.9.2-1.3.0 (ohosMain, api)
- Skiko 0.9.22.2-1.3.0
- Mirror (plugins + deps): https://maven.eazytec-cloud.com/nexus/repository/maven-public/
  Native toolchain files (LLVM 19, sysroots) auto-download on first build from
  maven.eazytec-cloud.com/nexus/repository/file-storage/ (about 1.1 GB into ~/.konan; slow, retry if interrupted)
- Source: docs at gitcode.com/CPF-KMP-CMP/docs, sample at gitcode.com/CPF-KMP-CMP/kmp-cmp-example

## gradle.properties used (minicmp)
rendererBackend=fusion-renderer
ohosSkikoVersion=0.9.22.2-1.3.0
kotlin.mpp.applyDefaultHierarchyTemplate=false
kotlin.mpp.enableCInteropCommonization=true
kotlin.native.cacheKind.ohosArm64=none
kotlin.native.cacheKind.ohosX64=none
org.gradle.caching=true
(Memory settings in this copy are tuned for a 1.9 GB box: use -Xmx4g or more for kotlin daemon/native on a 16 GB runner, e.g. org.gradle.jvmargs=-Xmx4g and kotlin.native.jvmArgs=-Xmx6g.)

## Commands
./gradlew compileKotlinOhosArm64 --no-daemon --console=plain   # GREEN here (about 2-3 min after toolchain download)
./gradlew linkReleaseSharedOhosArm64 --no-daemon                # FAILED here with OutOfMemoryError (RAM), needs 8+ GB
./gradlew linkDebugSharedOhosArm64 --no-daemon                  # same OOM on 1.9 GB
Expected output: build/bin/ohosArm64/releaseShared/libkn.so (verify with readelf -h: ELF64, AArch64).

## minikmp (non-Compose)
Pure Kotlin, same plugin 2.2.21-1.3.0, targets ohosArm64+ohosX64. compileKotlinOhosArm64 + linkReleaseSharedOhosArm64 both succeeded (libkn.so ELF64 AArch64). Settings differ from minicmp only by having no Compose plugins and no skiko properties.

## Known gotchas
- Do not use String.format / Math / putIfAbsent in common code (JVM-only).
- Build wrapper downloads from services.gradle.org worked fine; the sample uses a Tencent mirror.
- .hap packaging and signing were NOT tested (need HarmonyOS SDK/hvigor + Huawei developer account).
