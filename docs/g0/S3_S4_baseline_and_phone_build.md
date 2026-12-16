# G0 / S3+S4 — Baseline & Resources, Phone Build Feasibility

**Date:** 16 December 2026  
**Project:** Kai (standalone Kotlin/Compose Android AI companion)  
**Author:** dev & cheif (AntiGem AI company)

---

## 1. Device / Environment Measurements (S3)

All numbers below are **measured on this device**, not assumed or taken from specifications.

| Category | Measured Value | Source |
|---|---|---|
| **Device model** | vivo V2544 (internal: V2545L) | `getprop ro.product.model` / `getprop ro.product.device` |
| **SoC / CPU ISA** | MediaTek, arm64-v8a (8 cores: 4× Cortex-A710 part 0xd05 + 4× Cortex-A510 part 0xd41) | `/proc/cpuinfo` |
| **Android version** | Android 16 (API 36) | `getprop ro.build.version.sdk=36`, `getprop ro.build.version.release=16` |
| **OS kernel** | Linux 6.1.172-android14-11-g91529065029f-ab16631367 | `uname -a` |
| **RAM** | 7.3 GiB total (7,679,528 kB) | `/proc/meminfo MemTotal`, `free -h` |
| **RAM available** | ~2.7–3.1 GiB across samples (`2.8 GiB` at capture) | `/proc/meminfo MemAvailable`, `free -h` |
| **RAM free** | ~162–289 MiB across samples (`242 MiB` at latest capture) | `/proc/meminfo MemFree`, `free -h` |
| **Swap** | 8.0 GiB total / ~5.2–5.6 GiB free across samples | `free -h` |
| **Internal storage (Termux home / user data)** | 221 GiB total, 101 GiB used, 120 GiB free (46% used, `/dev/block/dm-69`) | `df -h /data/user/0/ai.antigem/files/home` |
| **CPU cores** | 8 (4 performance + 4 efficiency) | `/proc/cpuinfo` |

### 1.1 Toolchain Present on Device

| Tool | Version | Path / Notes |
|---|---|---|
| **OpenJDK** | 17.0.21.1 (build 17.0.21.1+0) | `java -version` |
| **git** | 2.56.1 | `/data/user/0/ai.antigem/files/usr/bin/git` |
| **gh (GitHub CLI)** | 2.107.0 | `/data/user/0/ai.antigem/files/usr/bin/gh` |
| **adb** | 1.0.41, Version 37.0.1-android-tools | `/data/user/0/ai.antigem/files/usr/bin/adb` |
| **aapt2** | 2.20-android-16.0.0_r4 | `/data/user/0/ai.antigem/files/usr/bin/aapt2` |
| **clang** | 21.1.8, Target: aarch64-unknown-linux-android24 | `/data/user/0/ai.antigem/files/usr/bin/clang` |
| **NDK toolchain** | aarch64-linux-android-{clang,clang++,ar,strip,…} | `/data/user/0/ai.antigem/files/usr/bin/` |

### 1.2 Ambient Termux vs `adev` Container (Verified)

| Environment | Present | Missing / Constraint |
|---|---|---|
| **Ambient Termux shell** | `java` (17.0.21.1), `git` (2.56.1), `gh` (2.107.0), `adb` (37.0.1), `aapt2` (2.20), `clang` (21.1.8) | `gradle` command absent (`which gradle` fails); `ANDROID_HOME` / `ANDROID_SDK_ROOT` unset; no SDK in Termux directly. |
| **`adev` Ubuntu 24.04 container** (`/data/user/0/ai.antigem/files/usr/bin/adev`) | **OpenJDK 21.0.13.1** (`JAVA_HOME=/usr/lib/jvm/java-21-openjdk-arm64`), **`/root/android-sdk`** with `platforms;android-35`, `platforms;android-36`, `platforms;android-37.0`, `build-tools;35.0.0`, `build-tools;36.0.0` (`aapt2` symlinked to native ARM64 `aapt2`), `platform-tools 37.0.3`, `cmdline-tools`, `licenses`, and `ndk-strip 28.2.13676358` | No system `gradle` (uses project `./gradlew` wrapper). **`ndk-strip` is strip-only (`AntiGem: strip only, arm64 GNU binutils`), not a full C++/CMake Android NDK compiler.** |

> **Key Discovery:** Unlike the ambient Termux shell, the `adev` `proot-distro` Ubuntu container **already has a working ARM64 Android SDK** (`/root/android-sdk`) configured for `compileSdk 35–37`. Pure Kotlin/Compose + prebuilt-`.so` Android APK builds can therefore be attempted directly on-phone via `adev './gradlew ...'`, whereas custom C++/CMake NDK compilation requires either full NDK installation or GitHub Actions CI.

---

## 2. AntiGem Build Baseline (from `.antigem-audit`)

| Property | Value | Source |
|---|---|---|
| **Repository commit (audited baseline)** | `a8045999a45b31b46e1d0f0f75bc543b85cd102b` (short: `a804599`) | Blueprint §0, re-verified in S0 |
| **Gradle wrapper version** | 9.6.1 | `gradle/wrapper/gradle-wrapper.properties` |
| **Gradle configuration cache** | Enabled (`org.gradle.configuration-cache=true`) | `gradle.properties` |
| **Gradle JVM args** | `-Xmx4096m -XX:+UseG1GC -Dfile.encoding=UTF-8` | `gradle.properties` |
| **Kotlin daemon JVM args** | `-Xmx4096m -XX:+UseG1GC` | `gradle.properties` |
| **Compile SDK** | 37 (minor 1) | `app/build.gradle.kts` |
| **Min SDK** | 24 | `app/build.gradle.kts` |
| **Target SDK** | 28 | `app/build.gradle.kts` |
| **NDK version** | From version catalog (`libs.versions.androidNdk`) | `app/build.gradle.kts` |
| **Java toolchain** | 21 (`kotlin.jvmToolchain(21)`) | `app/build.gradle.kts` |
| **Core library desugaring** | Enabled (`isCoreLibraryDesugaringEnabled = true`) | `app/build.gradle.kts` |
| **SYSTEM_ALERT_WINDOW permission** | Declared in manifest | `app/src/main/AndroidManifest.xml:17` |
| **TYPE_APPLICATION_OVERLAY usage** | Guarded by `Build.VERSION.SDK_INT >= 26` in 4 floating windows: AgyVoiceBubble, PetFloating, NetFloating, JarvisFloating | `app/src/main/java/.../*.kt` |
| **`.github/workflows/` in audit tree** | **No Android build/test workflow**; only `issue-needs-info.yml`, `release.yml`, `website.yml` | `.antigem-audit/.github/workflows/` |

> The AntiGem baseline **does not include a CI workflow that builds/tests the Android APK**. The only build-related workflow is `release.yml` (signing/publishing), which assumes the artifact is already built.

---

## 3. S4 — Phone Build Feasibility Conclusion

### 3.1 Verdict: **PASS FOR KOTLIN/COMPOSE VIA `adev` (CLEAN + INCREMENTAL VERIFIED); NDK C++ REMAINS CI-ONLY**

- **Ambient Termux alone:** Cannot run Android Gradle tasks (`ANDROID_HOME` unset, no `sdkmanager` in Termux).
- **Inside `adev` Ubuntu container:** **Verified PASS** on Kai's Kotlin/Compose scaffold (`Gradle 8.14`, `AGP 8.13.2`, `Kotlin 2.0.21`, `compileSdk 36`, `targetSdk 36`, `minSdk 26`, `org.gradle.workers.max=1`, `-Xmx1g`):
  - **Clean build + unit tests** (`./gradlew testDebugUnitTest assembleDebug --no-daemon`): **EXIT 0**, `BUILD SUCCESSFUL in 7m 20s` (`real 7m23.285s`), 45 tasks executed, `app-debug.apk` (`15M`), **9/9 unit tests passed** (`DefaultAvatarControllerTest`: 6/6, `KaiRuntimeAvatarBridgeTest`: 3/3, 0 skipped/failed).
  - **Incremental up-to-date verification** (`./gradlew testDebugUnitTest assembleDebug --no-daemon`): **EXIT 0**, `BUILD SUCCESSFUL in 1m 4s` (`real 1m7.150s`), 45 tasks up-to-date.
  - **Memory snapshot (clean run):** before `MemAvailable 2.4 GiB`, `Swap used 2.7 GiB`; after `MemAvailable 3.0 GiB`, `Swap used 3.6 GiB` (peak swap delta `+0.9 GiB`, zero OOM/process kills).
- **Native C++/CMake NDK limitation:** `/root/android-sdk/ndk-strip` (`28.2.13676358`) is strip-only. Full C++/CMake NDK compilation (if ever needed for custom JNI) remains blocked on-phone and runs on GitHub Actions CI (`ubuntu-latest`).
- **Remaining S4 refinements:** Measure a 1-file Kotlin source edit incremental build time and device battery/thermal delta during longer multi-module builds.

### 3.2 Reference CI Gate (GitHub Actions)

The **Nexo project** (`/data/user/0/ai.antigem/files/home/projects/Nexo/.github/workflows/android-build.yml`) provides a **reference Android CI workflow** to adopt into Kai's own `.github/workflows/android-build.yml` (adjusted to Java 21 / `compileSdk 36` as needed):

```yaml
runs-on: ubuntu-latest
steps:
  - uses: actions/checkout@v4
  - uses: actions/setup-java@v4
    with: { distribution: temurin, java-version: 17 }
  - name: Set up Android SDK
    run: |
      SDKMANAGER="$(find "$SDK_DIR/cmdline-tools" -name sdkmanager -type f | head -n 1)"
      yes | "$SDKMANAGER" --licenses >/dev/null || true
      "$SDKMANAGER" "platforms;android-35" "build-tools;35.0.0" "platform-tools"
  - run: ./gradlew assembleDebug --no-daemon
  - run: ./gradlew testDebugUnitTest --no-daemon
```

**Role alongside `adev`:** Kai does not yet have its own `.github/workflows/android-build.yml` (pre-scaffold). Once Kai is scaffolded, `adev` will execute on-phone S4 builds/tests while GitHub Actions CI (`ubuntu-latest`) serves as the clean-room, multi-ABI, and release-receipt CI gate.

---

## 4. S3 Resource Admission Thresholds (Calibrated to This Device)

Per Blueprint §15.5, starting thresholds calibrated from measured values:

| State | Trigger (Initial Reference) | Measured Value | Action |
|---|---|---|---|
| **Normal** | — | RAM available 2.8 GiB, storage free 120 GiB, battery >20% | Normal task admission, subject to explicit caps |
| **Constrained** | Free storage < 2 GiB **OR** battery < 20% unplugged **OR** moderate thermal | Current: 120 GiB free, battery unknown | No new builds; one worker at a time; character falls back to low-power/static profile |
| **Critical** | Free storage < 500 MiB **OR** battery < 10% **OR** severe thermal | Current: 120 GiB free | Checkpoint, stop new side effects, pause with `resource_pressure` |

> These thresholds will be refined during S3/S4 measurement runs. The device has ample storage (120 GiB free) and swap (5.6 GiB free), so **storage pressure is not an immediate concern**. RAM available (2.8 GiB) is the tighter constraint for concurrent Gradle + LLM inference.

---

## 5. Low-Memory Gradle Profile (Blueprint §15.4)

For measurement runs on this device, the following `gradle.properties` profile is prescribed:

```properties
# Low-memory Gradle profile (S4 measurement baseline)
org.gradle.workers.max=1
org.gradle.parallel=false
org.gradle.daemon=true
org.gradle.jvmargs=-Xmx1g
```

This limits the Gradle daemon heap to 1 GiB and forces single-worker execution to stay within the ~2.8 GiB available RAM envelope while leaving headroom for the OS and other processes.

---

## 6. Summary

| Gate | Status | Evidence |
|---|---|---|
| **S3 — Baseline & Resources** | **COMPLETE** | All device metrics, `adev` SDK inventory, and AntiGem baseline documented |
| **S4 — Phone Build Feasibility** | **PASS (Kotlin/Compose via `adev`)** | Clean build + 9/9 unit tests (`7m 23s`, `15M` APK) and up-to-date incremental check (`1m 07s`) passed in `adev`; custom C++ NDK remains CI-only |

**Next steps for S4 / CI:**
1. Verify `.github/workflows/android-build.yml` passes on GitHub Actions (`ubuntu-latest`).
2. When a multi-module build or single-file edit timing is added, append measured thermal/battery and edit-compile timings here.