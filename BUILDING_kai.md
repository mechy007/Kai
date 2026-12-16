# Building Kai (`BUILDING_kai.md`)

**Status:** G0/S4 verified for Kotlin/Compose inside `adev` on `vivo V2544` (Android 16 / API 36, `aarch64`) on 16 December 2026.

---

## 1. Pinned Toolchain

| Component | Pinned / Measured Version | Notes |
|---|---|---|
| **JDK (inside `adev` / CI)** | Java 21 (`21.0.13.1` in `adev`) / Java 17 (`temurin` 17 in CI) | `adev` sets `JAVA_HOME=/usr/lib/jvm/java-21-openjdk-arm64`; ambient Termux has OpenJDK `17.0.21.1`. |
| **Android SDK (`adev` & CI)** | `compileSdk 36`, `targetSdk 36`, `minSdk 26` | `adev` has `platforms;android-35`, `36`, `37.0`, `build-tools;35.0.0`, `36.0.0`, `platform-tools 37.0.3`. |
| **Gradle / AGP / Kotlin** | Gradle `8.14` (`./gradlew`), AGP `8.13.2`, Kotlin `2.0.21`, Compose BOM `2024.10.00` | Always use `./gradlew`; system `gradle` is not installed. |
| **Native NDK (`adev`)** | `ndk-strip 28.2.13676358` (strip-only) | Sufficient for pure Kotlin/Compose + prebuilt `.so` libs; **not** a full C++/CMake NDK compiler. |

---

## 2. Environment Modes on This Phone

### 2.1 Ambient Termux Shell (Cannot Build Android APKs Directly)
- Present: `java` (17.0.21.1), `git` (2.56.1), `gh` (2.107.0), `adb` (37.0.1), `aapt2` (2.20), `clang` (21.1.8).
- Absent: `ANDROID_HOME` / `ANDROID_SDK_ROOT`, `sdkmanager`, Android `platforms/`, `gradle`.
- Use ambient Termux for: `git`, `gh`, file inspection, and lightweight scripts.

### 2.2 `adev` Ubuntu 24.04 Container (Primary On-Phone Android Build Path)
- Installed at `/data/user/0/ai.antigem/files/usr/bin/adev` (`proot-distro` `ubuntu` rootfs).
- Automatically sets `ANDROID_HOME=/root/android-sdk`, `JAVA_HOME=/usr/lib/jvm/java-21-openjdk-arm64`, `ADEV_ALL_ABIS=""` (`arm64-v8a` only on phone), and symlinks ARM64 `aapt2` in `build-tools/36.0.0/aapt2`.
- Keep the project under `/data/user/0/ai.antigem/files/home/projects/Kai` (never `/sdcard`).

**Required low-memory Gradle profile (`gradle.properties`, Blueprint §15.4):**
```properties
org.gradle.workers.max=1
org.gradle.parallel=false
org.gradle.daemon=true
org.gradle.jvmargs=-Xmx1g
```
*(Do not run local LLM inference concurrently during a Gradle build on this 7.3 GiB RAM device.)*

**On-phone verification commands (once Gradle scaffold exists):**
```bash
adev './gradlew testDebugUnitTest --no-daemon'
adev './gradlew assembleDebug --no-daemon'
```

---

## 3. Authoritative CI Gate (GitHub Actions)

Reference working workflow: `/data/user/0/ai.antigem/files/home/projects/Nexo/.github/workflows/android-build.yml`.

GitHub Actions (`ubuntu-latest`) must run on every push/PR to verify:
1. `./gradlew testDebugUnitTest --no-daemon`
2. `./gradlew assembleDebug --no-daemon`
3. `./gradlew lintDebug --no-daemon` (recommended once configured)

Any C++/JNI native code (if ever introduced beyond prebuilt `.so`) requires full NDK on CI (`ubuntu-latest`) unless full NDK is explicitly installed and measured on-phone.

---

## 4. S4 Gate Status

- **Current status:** **PASS (Kotlin/Compose via `adev`)** — Clean build + 9/9 unit tests passed (`7m 23s`, `15M` `app-debug.apk`), and up-to-date incremental check passed (`1m 07s`) inside `adev` on `vivo V2544`. Custom C++/CMake NDK builds remain CI-only (`ndk-strip` is strip-only).
