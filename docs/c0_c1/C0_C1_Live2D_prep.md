# Track 3 — C0/C1 Live2D Cubism Licensing, Asset Pipeline & Renderer Integration Prep

**Date:** 17 December 2026  
**Author:** Res (Researcher)  
**Target Repository:** `mechy007/Kai` (standalone Apache-2.0 Kotlin/Compose Android app, branch `feat/g1-bridge-and-t1-wiring` at commit `0f91c92`)  
**Target Device Profile:** `vivo V2544` (`V2545L`), MediaTek `arm64-v8a` (8 cores), Android 16 (API 36), 7.3 GiB RAM (~2.7–3.1 GiB available)  
**Purpose:** Complete C0/C1 licensing matrix, Cubism 5.3 Java/Android integration blueprint, `ModelCapabilityManifest` asset pipeline, permissive contingency comparison, and clean-room C1 scaffolding plan so `dev` can prepare architecture safely while external C0 legal/SDK gates are cleared by `mechy007`.

---

## 0. Verified Source Map

Every `Kai` file path below is a full repo-relative path verified on disk; upstream `Live2D`, `rive-android`, and `spine-runtimes` paths were verified via GitHub API and official documentation on `2026-12-17`.

| Repository / Source | Full Repo-Relative Path or Verified URL | Verified Role / Content |
|---|---|---|
| `Kai` | `LICENSE` | Standalone Apache License 2.0 governing `mechy007/Kai` |
| `Kai` | `BUILDING_kai.md` | Pinned toolchain (`Gradle 8.14`, `AGP 8.13.2`, `Kotlin 2.0.21`, `compileSdk 36`, `targetSdk 36`, `minSdk 26`), `adev` (`ndk-strip 28.2.13676358`) vs CI (`ubuntu-latest`) rules |
| `Kai` | `app/build.gradle.kts` | Current Android app Gradle config (`compileSdk 36`, `minSdk 26`, `targetSdk 36`, Compose BOM, Coroutines, JUnit/Truth; no proprietary SDKs or NDK C++ blocks) |
| `Kai` | `app/src/main/AndroidManifest.xml` | Declares `SYSTEM_ALERT_WINDOW`, `RECORD_AUDIO`, `MainActivity` (`singleTask`) |
| `Kai` | `app/src/main/java/dev/kai/app/MainActivity.kt` | Owns single `DefaultAvatarController`, `KaiRuntimeAvatarBridge`, `VoiceSessionController`, `FloatingOverlayHost`, `onResume` / `toggleFloatingOverlay` host switching |
| `Kai` | `app/src/main/java/dev/kai/app/avatar/AvatarContracts.kt` | Defines `PresentationMode`, `AvatarLifecycleState` (13 states), `AvatarEmotion` (8 states), `QualityProfile`, `LoopPolicy`, `MotionResult`, `MotionCapability`, `ModelCapabilityManifest`, `RuntimeDiagnostics`, `AvatarState`, `AvatarController` |
| `Kai` | `app/src/main/java/dev/kai/app/avatar/DefaultAvatarController.kt` | Thread-safe `StateFlow<AvatarState>` controller, priority arbitration, `stopSpeechImmediately`, `triggerLowMemoryFallback`, `attachPresentationHost`/`detachPresentationHost` |
| `Kai` | `app/src/main/java/dev/kai/app/ui/character/StaticFallbackCharacter.kt` | Compose Canvas full-body placeholder (`RENDERER_FALLBACK`) reflecting breathing, `lookAtX`/`lookAtY`, `mouthOpen`, and `AvatarLifecycleState` aura |
| `Kai` | `app/src/main/java/dev/kai/app/ui/overlay/FloatingOverlayHost.kt` | `TYPE_APPLICATION_OVERLAY` window host (`Settings.canDrawOverlays` checked), Compose `ViewTree*` owners, drag gestures, expand/hide actions |
| `Kai` | `app/src/main/java/dev/kai/app/ui/home/KaiHomeScreen.kt` | Full-screen Compose home shell embedding `StaticFallbackCharacter` and runtime/renderer diagnostics card |
| `Kai` | `app/src/main/java/dev/kai/app/runtime/KaiRuntimeState.kt` | Deterministic `TaskPhase` → `AvatarLifecycleState` / `AvatarEmotion` mapping (`KaiRuntimeAvatarBridge`) |
| `Kai` | `app/src/main/java/dev/kai/app/voice/VoiceSessionController.kt` | Canonical 13-state `VoiceState` controller driving `AvatarController` and immediate mouth close on Stop |
| `Kai` | `app/src/main/java/dev/kai/app/voice/AndroidVoiceBridge.kt` | `PcmEnvelopeCalculator.rmsMouthAperture(pcm16LeBytes)` and Android `SpeechRecognizer`/`TextToSpeech` lifecycle |
| `Kai` | `docs/g0/C0_character_and_overlay_feasibility.md` | G0/C0 two-mode overlay & Live2D feasibility baseline |
| `Kai` | `docs/g0/S3_S4_baseline_and_phone_build.md` | Device measurements (`vivo V2544`), `adev` `ndk-strip` constraint, S4 build verification |
| `Kai` | `docs/g1_g2/G1_bridge_and_G2_T1_spec.md` | G1/G2 spec and Part III initial C0 Live2D Cubism licensing check |
| `Kai` | `.github/workflows/android-build.yml` | Authoritative `ubuntu-latest` CI workflow (`testDebugUnitTest`, `assembleDebug`) |
| Blueprint | `/data/user/0/ai.antigem/files/home/.antigem/uploads/237e97f0f6c445f8/KAI_Unified_Blueprint_v6_2.md` | §13 (Character system), §15 (Android compatibility & resources), §17 (C0/C1/External gates) |
| `Live2D/CubismJavaSamples` | `LICENSE.md` | Multi-layer license pointers across Samples, Framework, Core, and Sample Models |
| `Live2D/CubismJavaSamples` | `README.md` | Cubism 5.3 compatibility, API 21+, Pixel 9 (API 36, 16 KB page sizes ✔︎) & Pixel 7a test table |
| `Live2D/CubismJavaSamples` | `CHANGELOG.md` | `5-r.5` (`2026-06-04`) lifecycle, `CubismUpdateScheduler`, `CubismLook`, and `IParameterProvider` updates |
| `Live2D/CubismJavaSamples` | `build.gradle` | Root Gradle config (`com.android.tools.build:gradle:8.9.1`) |
| `Live2D/CubismJavaSamples` | `gradle.properties` | `PROP_COMPILE_SDK_VERSION=36`, `PROP_MIN_SDK_VERSION=21`, `PROP_TARGET_SDK_VERSION=36`, `PROP_APP_ABI=arm64-v8a:x86:x86_64` |
| `Live2D/CubismJavaSamples` | `settings.gradle` | Multi-project includes (`:Framework:framework`, `:Sample`) |
| `Live2D/CubismJavaSamples` | `Core/README.md` | `android/Live2DCubismCore.aar` ABI matrix (`ARM64`, `x86`, `x86_64`) |
| `Live2D/CubismJavaSamples` | `Core/RedistributableFiles.txt` | Lists `android/Live2DCubismCore.aar` as sole redistributable Core file |
| `Live2D/CubismJavaSamples` | `Core/CHANGELOG.md` | Core `06.00.0001` (`2026-01-08`) version history |
| `Live2D/CubismJavaSamples` | `Sample/build.gradle` | Links `:Framework:framework` and `../Core/android/Live2DCubismCore.aar` with `abiFilters` |
| `Live2D/CubismJavaSamples` | `Sample/src/full/java/com/live2d/demo/full/MainActivity.java` | Reference GLES 2.0 `GLSurfaceView` host (`setPreserveEGLContextOnPause(true)`) |
| `Live2D/CubismJavaSamples` | `Sample/src/full/java/com/live2d/demo/full/GLRenderer.java` | `GLSurfaceView.Renderer` delegating to `LAppDelegate` |
| `Live2D/CubismJavaSamples` | `Sample/src/full/java/com/live2d/demo/full/LAppDelegate.java` | GL context recreation, `CubismFramework.initialize()`, shader/texture invalidation |
| `Live2D/CubismJavaSamples` | `Sample/src/full/java/com/live2d/demo/full/LAppView.java` | View matrix, render target buffer, and `close()` resource cleanup |
| `Live2D/CubismJavaSamples` | `Sample/src/full/java/com/live2d/demo/full/LAppModel.java` | `CubismUserModel` setup, `CubismMoc.hasMocConsistency`, `reloadRenderer()`, `updateScheduler` |
| `Live2D/CubismJavaSamples` | `Sample/src/full/java/com/live2d/demo/full/LAppTextureManager.java` | PNG texture loading (`inPremultiplied`) and `releaseInvalidTextures()` |
| `Live2D/CubismJavaSamples` | `Sample/src/main/java/com/live2d/demo/LAppDefine.java` | Scale, logical view coordinates, and debug/validation flags |
| `Live2D/CubismJavaSamples` | `Sample/src/main/assets/Hiyori/Hiyori.model3.json` | Reference Cubism `Version: 3` full-body model bundle (no `sounds/`) |
| `Live2D/CubismJavaSamples` | `Sample/src/main/assets/Haru/Haru.model3.json` | Reference Cubism `Version: 3` model bundle with `.exp3.json`, `LipSync`, `EyeBlink`, `HitAreas` |
| `Live2D/CubismJavaFramework` | `framework/build.gradle` | Android library module `com.live2d.sdk.cubism.framework` (`compileOnly` against Core AAR) |
| `Live2D/CubismJavaFramework` | `framework/src/main/java/com/live2d/sdk/cubism/framework/CubismDefaultParameterId.java` | Standard Cubism parameter IDs (`ParamMouthOpenY`, `ParamEyeBallX/Y`, `ParamBreath`, etc.) |
| `Live2D/CubismJavaFramework` | `framework/src/main/java/com/live2d/sdk/cubism/framework/motion/CubismLipSyncUpdater.java` | Lip-sync updater calling `IParameterProvider` (`addParameterValue(..., 0.8f)`) |
| `Live2D/CubismJavaFramework` | `framework/src/main/java/com/live2d/sdk/cubism/framework/motion/IParameterProvider.java` | Minimal interface bridging runtime mouth aperture to Cubism lip-sync |
| `Live2D/CubismJavaFramework` | `framework/src/main/java/com/live2d/sdk/cubism/framework/rendering/android/CubismRendererAndroid.java` | Android GLES 2.0 renderer (`create(width, height)`, `reloadShader()`) |
| `rive-app/rive-android` | `LICENSE` | Verified MIT license for `rive-android` runtime |
| `EsotericSoftware/spine-runtimes` | `LICENSE` | Verified Spine Runtimes License Agreement (requires paid Spine Editor license) |

---

## 1. Live2D Licensing Matrix & Apache-2.0 / Distribution Gate

### 1.1 Four-Instrument License Matrix

Using Live2D Cubism SDK for Java on Android invokes **four separate legal agreements** (plus individual model terms). Kai's standalone **Apache-2.0** license eliminates AntiGem's GPL-3.0 copyleft conflict (`C0_character_and_overlay_feasibility.md` §4.2), **but Apache-2.0 does not override Live2D's proprietary redistribution and open-source repository rules**.

| Instrument & Verified URL | Covered Artifacts | Key Verbatim Obligations & Thresholds | Apache-2.0 & Public Repo Compatibility |
|---|---|---|---|
| **(a) Live2D Open Software License Agreement** (v1.4, rev. `2025-02-03`)<br>`https://www.live2d.com/eula/live2d-open-software-license-agreement_en.html` | `CubismJavaFramework` (`Framework/`) and `CubismJavaSamples` (`Sample/`) | - **§2.2.1 & §2.3:** Distribution to End Users is allowed *only* when incorporated into a Derivative Work integrated with Live2D's specified `"Runtime Software"` (`Core`) and subject to executing a `"Live2D Publication License Agreement"` where applicable.<br>- **§5.5:** Enclosed `Sample Material` is restricted to **Internal evaluation and Training** unless governed by separate Sample Material exceptions.<br>- **§5.6 ("No Combination with Incompatible License"):** Prohibits altering or distributing Source Code so an `"excluded license"` applies (*"(i) its code is released or distributed in the source code form; or (ii) a third party may alter its code"*).<br>- **§5.7:** Customer *"may not release any software code or content of the Software included in the Software or Output File under a license that is not from Live2D"*; prohibits works that *"harm the creativity of 2D Creators as the assumed primary use"* or compete with Live2D middleware.<br>- **§13:** Feedback/Contributions assign **half of copyright/IP ownership** to Live2D. **§14:** Japanese law (Japanese text prevails), Tokyo District Court. | **Mixed — Clean Boundary Required:**<br>1. Apache-2.0 is permissive (no viral copyleft onto separate files), avoiding GPL-3.0's §5.6 collision.<br>2. **HOWEVER**, §5.7 & §2.2.2–2.2.3 forbid re-licensing `Framework/`/`Sample/` under Apache-2.0 or redistributing Framework source to non-Licensees.<br>3. **Rule for Kai:** Never copy `Framework/` or `Sample/` files into Kai's Apache-2.0 `app/src/` tree. Keep `CubismJavaFramework` as a separate upstream checkout/submodule retaining Live2D's `LICENSE.md` and copyright headers, or build against it via an isolated optional module excluded when C0 is unconfigured. |
| **(b) Live2D Proprietary Software License Agreement**<br>`https://www.live2d.com/eula/live2d-proprietary-software-license-agreement_en.html` | `Live2D Cubism Core` (`Core/android/Live2DCubismCore.aar`, containing `libLive2DCubismCore.so`) and `MotionSync Core` | - **§1.21–1.25:** Business scale based on `"Latest Sales"` (most recent fiscal year): `General Users` / `Small-Scale Enterprises` **< 10,000,000 JPY**; `Middle-Scale` 10M–100M JPY; `Large-Scale` ≥ 100M JPY (parent/controlling enterprise sales aggregate under §1.25).<br>- **§2.1 & §2.2:** General Users, Qualified Educational Institutions, and Small-Scale Enterprises (< 10M JPY) are exempt from executing a Publication License Agreement and paying fees, **EXCEPT** §2.2 explicitly states: *"Also, this exemption is not applicable for Publishing the Expandable Application set forth herein the Section 6.3 in this Agreement."* Must notify Live2D if annual sales cross 10M JPY.<br>- **§5 & `Core/RedistributableFiles.txt`:** Only `android/Live2DCubismCore.aar` is designated `Redistributable Code`. §5.2 requires redistributing **as-is** inside the Derivative Work, binding Distributors/End Users to equivalent protection terms (§5.2.2 — no reverse engineering §6.4, no extraction/redistribution), and indemnifying Live2D (§5.2.3).<br>- **§5.3.2:** Repeats the `"excluded license"` ban.<br>- **§6.2:** Prohibits distributing, disclosing, or bundling raw Core outside permitted Derivative Works. | **HARD REPO GATE:**<br>1. `Live2DCubismCore.aar` / `libLive2DCubismCore.so` **MUST NEVER be committed to the public `mechy007/Kai` GitHub repository** (§6.2).<br>2. Distributed APKs containing `libLive2DCubismCore.so` must include a clear EULA/Notice binding End Users to Proprietary §5.2.2 protections (non-Apache-2.0 binary notice; no reverse engineering or extraction of `libLive2DCubismCore.so`).<br>3. If `mechy007/Kai` publishes source on GitHub, contributors must obtain `Core/` directly from `https://www.live2d.com/en/sdk/download/java/` or compile the default `StaticFallbackCharacter` build without `Core/`. |
| **(c) Live2D Cubism SDK Release License (Publication License Agreement)**<br>`https://www.live2d.com/en/sdk/license/`<br>`https://www.live2d.com/en/download/cubism-sdk/release-license/`<br>`https://www.live2d.com/en/sdk/license/expandable/`<br>`https://www.live2d.com/en/sdk/license/non-profit_plan01/`<br>`https://www.live2d.com/en/sdk/guidelines/` | Commercial or non-commercial public release of an app built with Cubism SDK (explicitly lists **`AI / Chatbot`** usage category) | - **10,000,000 JPY Threshold:** Individuals/Small-Scale (< 10M JPY) are exempt on standard (non-Expandable) apps; entities ≥ 10M JPY must sign a Publication License ≥ 1 month before release.<br>- **`AI / Chatbot` Flowchart (`https://www.live2d.com/en/sdk/license/`):**<br>  1. **Step 1 — Expandable Application Check (§1.5):** *"Derivative Work which uses and generates any indefinite numbers of models by adding or combining files or data (e.g. avatar)"*, or a portal to multiple works. **Every Expandable Application requires pre-release review, Live2D approval, and a special Publication License Agreement even for General Users (< 10M JPY)** (`expandable/`): as a general rule, *"fully free of charge is not eligible for approval"*, requires revenue model + quarterly sales reporting + **20% of sales or ¥300/sale** (General User/Small-Scale) + Expandable Application logo & EULA wording.<br>  2. **Step 2 — Non-Expandable Native App:** If Kai ships a **fixed, single bundled character** (no arbitrary user model import/loader), Kai maps to **Plan D (`Non-profit Content Plan — For distributed applications`)** if distributed free without direct revenue (**Free** for General User / Small-Scale < 10M JPY; ¥100,000 one-time or ¥25,000/mo Middle-Scale; ¥600,000 one-time or ¥200,000/mo Large-Scale), or Plan E/G if paid/monetized. Discounted plans require Live2D splash logo (≥ 1s), mentioning `"Live2D"` in store listings, and Live2D Database/Showcase submission (`guidelines/`).<br>- **AI / Creator Protection Check:** Live2D screening and EULAs prohibit AI/chatbot apps that infringe third-party IP or *"substitute for or negate the creativity of 2D creators"* / *"harm the creativity of 2D Creators as the assumed primary use"*. | **CRITICAL PRODUCT DECISION:**<br>- **Single fixed first-party character APK** by an individual `< 10M JPY` = **Exempt** from Publication License fee (Plan D scope; still bound by Proprietary/Open EULAs).<br>- **User-importable `.model3.json` loader ("bring your own avatar")** = triggers **Expandable Application** classification → **blocks free open-source release** unless Live2D grants explicit written approval / special exception.<br>- **Recommendation:** Keep C0/C1 strictly **single first-party character** (no arbitrary user model import in v1) unless `mechy007` applies for and receives written Expandable Application approval from Live2D Inc. |
| **(d) Free Material License Agreement & Sample Model Terms** (v1.7, updated `2026-01-29`)<br>`https://www.live2d.com/eula/live2d-free-material-license-agreement_en.html`<br>`https://www.live2d.com/eula/live2d-sample-model-terms_en.html` | `Sample/src/main/assets/{Haru,Hiyori,Mao,Mark,Natori,Ren,Rice,Wanko}` | - **Live2D Original Characters** (`Haru`, `Hiyori Momose`, `Mao`, `Mark`, `Ren`, `Rice`, `Wanko`): General Users / Small-Scale (< 10M JPY) may use/distribute (commercial or non-commercial) **subject to per-character restrictions** (`Hiyori Momose`: *"No changes of any kind to the design of this character are permitted"*; `Mark`: keep cartoon nature), **prohibition on significantly altering body proportions** (§4.1.2), **prohibition on redistributing/reusing bundled `sounds/` audio** (§2.1.3 — affects `Haru`), and **mandatory copyright notice** (*"This content uses sample data owned and copyrighted by Live2D Inc..."*).<br>- **Collaboration Characters** (`Jin Natori`): **Non-commercial only** for General Users (§2.1.4.1); Sample Terms state: *"You may neither use Collaboration Character and the related data for commercial purposes nor alter nor distribute them."*<br>- **Externally Licensed Characters** (e.g., Hatsune Miku, Unity-chan): third-party IP guidelines apply. | **C0 Test Only; Do Not Ship in C1:**<br>1. `Natori` **must never** be bundled or distributed.<br>2. `Haru`'s `sounds/*.wav` **must never** be redistributed.<br>3. `Hiyori` (`Sample/src/main/assets/Hiyori`) is full-body, has no `sounds/` folder, and is usable by `mechy007` **locally on `vivo V2544` for C0 feasibility testing** after accepting Free Material License + Sample Model Terms.<br>4. Do **not** commit sample models to `mechy007/Kai` or ship them as Kai's final character (`KAI_Unified_Blueprint_v6_2.md` §13.6 & §17 C1). |

> **Confidence Assessment:** High (`verified directly`). All four agreement texts, `Core/RedistributableFiles.txt`, `Sample Model Terms v1.7`, and the `AI / Chatbot` flowchart on `live2d.com` were read verbatim on `2026-12-17`. Exact legal applicability to `mechy007`'s entity status and final distribution model remains a human legal check (note §15.2 / §14.2: the **Japanese text** of Live2D EULAs prevails over English translations).

---

### 1.2 Mandatory Checklist for `mechy007` Before `Core/` or Sample Models Enter CI or Distributable APKs

1. **Entity & Revenue Classification Check:** Confirm `mechy007` (and any controlling entity per Proprietary §1.25) qualifies as a `General User` / `Small-Scale Enterprise` (`Latest Sales < 10,000,000 JPY`). Record date and basis.
2. **Product Scope Lock (Avoid Expandable Application Gate):** Confirm in writing whether Kai v1 ships **one fixed first-party character model** (non-Expandable) or supports user-imported Live2D models (Expandable → requires pre-release application, approval, and special revenue-share agreement via `https://www.live2d.com/en/sdk/license/expandable/`).
3. **Written EULA Review (Japanese-Prevailing Terms):** Review and archive PDF/text snapshots of:
   - Live2D Open Software License Agreement (`v1.4`),
   - Live2D Proprietary Software License Agreement,
   - Free Material License Agreement & Sample Model Terms (`v1.7`),
   - AI / Chatbot SDK Release License applicability (including confirmation that Kai does not harm/substitute for 2D creators' creativity and obeys Android Play/sideload rules).
4. **Manual SDK & Sample Model Download (Local C0 Spike Only):**
   - Download `Cubism SDK for Java` from `https://www.live2d.com/en/sdk/download/java/` after accepting the EULAs.
   - Verify `Core/android/Live2DCubismCore.aar` checksum (SHA-256) and extract `jni/arm64-v8a/libLive2DCubismCore.so` to check 16 KB ELF alignment (Section 2.2).
   - If testing `Hiyori` locally for C0, keep `Hiyori/` **gitignored** on-device (do not push to `mechy007/Kai`).
5. **CI & Public Repo Separation Decision:**
   - **Recommended:** Keep `mechy007/Kai` `main` buildable **without** `Core/` (default `fallback` productFlavor / build option using `StaticFallbackCharacter`), and supply `Live2DCubismCore.aar` only via local gitignored `sdk/live2d/Core/android/` or encrypted/private CI secret artifact for private C0/release builds — never commit `Live2DCubismCore.aar` or `Framework/` under Apache-2.0.
6. **C1 Release Notice & Asset Gate (Before Public APK Distribution):**
   - Commission or license Kai's original full-body Live2D model (`.psd` + `.cmo3` source + `.moc3`/runtime bundle) with explicit written rights for Android app embedding, AI companion persona use, and derivative animations; log all assets in Kai's Asset Register (Section 3.3).
   - Add an in-app **Third-Party Licenses & Notices** screen displaying End-User protective terms equivalent to Proprietary §5.2.2 (no reverse engineering, no extraction/redistribution of `Live2DCubismCore.so` or character assets) plus any required Live2D trademark/logo notices if applicable under the Release License.

---

## 2. Cubism 5.3 Java/Android Integration Blueprint (for `dev` When C0 Clears)

### 2.1 Exact `Core/` + `Framework/` Gradle & NDK Layout (`adev` vs CI `ubuntu-latest`)

Verified directly from `Live2D/CubismJavaSamples` (`build.gradle`, `gradle.properties`, `settings.gradle`, `Sample/build.gradle`, `Core/README.md`) and `Live2D/CubismJavaFramework` (`framework/build.gradle`):

```text
Kai/ (when C0 clears; Core/ and Framework/ MUST remain gitignored or external to Apache-2.0)
├── app/build.gradle.kts                   # Existing Kai app (Gradle 8.14, AGP 8.13.2, Kotlin 2.0.21, compileSdk 36, targetSdk 36, minSdk 26)
├── third_party/live2d/                    # Gitignored local/CI-injected directory (NOT Apache-2.0)
│   ├── Core/
│   │   └── android/Live2DCubismCore.aar   # Proprietary Live2D binary AAR (contains Java bindings + arm64-v8a/x86/x86_64 .so)
│   └── Framework/                         # Upstream Live2D/CubismJavaFramework checkout (Live2D Open Software License)
│       └── framework/build.gradle         # Android library module `com.live2d.sdk.cubism.framework` (compileOnly against Core AAR)
```

**Verified Upstream vs Kai Toolchain Alignment:**

| Parameter | Upstream `CubismJavaSamples` (`5-r.5`) | Kai (`BUILDING_kai.md` / `app/build.gradle.kts`) | Integration Action for `dev` |
|---|---|---|---|
| **Gradle / AGP** | Gradle `8.11.1`, AGP `8.9.1` | Gradle `8.14`, AGP `8.13.2` | Compatible (Kai is newer; keep `./gradlew`). |
| **JDK** | `JavaVersion.VERSION_1_7` source/target, Toolchain `17` | `VERSION_17` (`adev` JDK `21`, CI `temurin 17`) | Compatible; `Framework/framework/build.gradle` uses `PROP_COMPILE_SDK_VERSION`, `PROP_MIN_SDK_VERSION`, `PROP_TARGET_SDK_VERSION` from `gradle.properties`. |
| **SDK Levels** | `compileSdk 36`, `targetSdk 36`, `minSdk 21` | `compileSdk 36`, `targetSdk 36`, `minSdk 26` | Align `PROP_COMPILE_SDK_VERSION=36`, `PROP_TARGET_SDK_VERSION=36`, `PROP_MIN_SDK_VERSION=26`. |
| **ABIs (`Core/README.md`)** | `PROP_APP_ABI=arm64-v8a:x86:x86_64` | `vivo V2544`: `arm64-v8a`; CI `ubuntu-latest`: multi-ABI | **Zero C++/CMake NDK build needed.** `Live2DCubismCore.aar` ships prebuilt `.so` files. Use `ndk { abiFilters += ... }` guarded by `-Pkai.abis=arm64-v8a` in `adev` (or default `arm64-v8a`, `x86_64` on CI). |
| **Conditional Build Flavor** | `Full` / `Minimum` productFlavors | Single `app` today | Add `flavorDimensions += "avatar"` with `fallbackOnly` (default, zero Live2D deps, builds cleanly on public GitHub CI) and `cubism` (links `:live2dFramework` + `Live2DCubismCore.aar` only when present). |

**`adev` vs CI `ubuntu-latest` NDK Reality:**
- Inside `adev` on `vivo V2544`, `/root/android-sdk/ndk-strip` (`28.2.13676358`) is **strip-only** (`S3_S4_baseline_and_phone_build.md` §1.2). Because `CubismJavaFramework` is **pure Java** and `Live2DCubismCore.aar` contains **prebuilt `.so` binaries**, **no `cmake` or `ndk-build` step is required**. Packaging `Live2DCubismCore.aar` works in both `adev` and CI `ubuntu-latest` *provided* `Core/android/Live2DCubismCore.aar` already ships properly stripped/aligned `.so` binaries. (Do **not** add any custom JNI C++ code; if custom C++ were ever introduced, compilation would move to CI `ubuntu-latest`.)

### 2.2 16 KB ELF Page-Size Alignment Check (`compileSdk 36` / `targetSdk 36`)

- **Upstream Evidence:** `Live2D/CubismJavaSamples/README.md` (`5-r.5`) explicitly reports testing on **Pixel 9 (API 36, 16KB page sizes ✔︎)** and **Pixel 7a (API 36)**, and `Core/CHANGELOG.md` shows Core upgraded to `06.00.0001` (`2026-01-08`).
- **Mandatory Local Verification Gate (Do Not Assume Without Checking Downloaded AAR):** Before accepting C0, `dev` must verify the exact downloaded `Live2DCubismCore.aar` and built APK:
  1. Extract `jni/arm64-v8a/libLive2DCubismCore.so` from `Live2DCubismCore.aar` and verify every `PT_LOAD` segment has `Align` ≥ `0x4000` (16,384 bytes):
     ```bash
     unzip -p Core/android/Live2DCubismCore.aar jni/arm64-v8a/libLive2DCubismCore.so > /tmp/libLive2DCubismCore.so
     llvm-readelf -l /tmp/libLive2DCubismCore.so | grep -A1 LOAD
     ```
  2. Verify APK zip alignment and uncompressed native library alignment (`extractNativeLibs="false"` / AGP 8.13 default):
     ```bash
     zipalign -c -P 16 -v 4 app/build/outputs/apk/cubismDebug/app-cubism-debug.apk
     ```
  3. Install and exercise on `vivo V2544` (API 36) and a 16 KB emulator image on CI/desktop if available; any `UnsatisfiedLinkError` / `dlopen` alignment failure automatically trips `RENDERER_FALLBACK`.

### 2.3 Mapping `Live2DCubismRenderer` onto `AvatarController` & `StaticFallbackCharacter`

Kai already defines the renderer-neutral contract in `app/src/main/java/dev/kai/app/avatar/AvatarContracts.kt` and its deterministic state owner in `DefaultAvatarController.kt`. `Live2DCubismRenderer` **must observe `DefaultAvatarController.state: StateFlow<AvatarState>`** and never own task, voice, or tool authority (`KAI_Unified_Blueprint_v6_2.md` §13.4):

| `AvatarState` / `AvatarController` Input | Live2D Cubism 5.3 Java Framework Target | Exact Behaviour & Guardrails |
|---|---|---|
| `sessionId`, `mode` | Single active `CubismRendererSession` | Same `CubismUserModel` + GL textures retained across `FULL_SCREEN` ↔ `FLOATING_OVERLAY`; `HIDDEN` suspends render loop; `RENDERER_FALLBACK` tears down GL and displays `StaticFallbackCharacter`. |
| `lifecycleState` (13 `AvatarLifecycleState` values) | `CubismMotionManager` group selection + priority | Maps deterministically (Blueprint §13.7): e.g. `IDLE`→`"Idle"` (priority 1), `LISTENING`→`"Listening"` (priority 2), `THINKING`/`WORKING`/`VERIFYING`→`"Thinking"`/`"Working"` (priority 2), `AWAITING_APPROVAL`→`"Attentive"` (priority 3), `COMPLETED_WITH_EVIDENCE`→`"Success"` (priority 3, only after runtime commits evidence), `ERROR`/`PAUSED`/`CANCELLED`→interrupt & return to safe neutral/idle. |
| `emotion` (`AvatarEmotion`) & `emotionIntensity` | `CubismExpressionMotionManager` (`.exp3.json`) | Looks up manifest-mapped expression name (only if `in manifest.expressions`); blends weight `emotionIntensity.coerceIn(0f, 1f)`. |
| `activeMotion`, `activeMotionPriority` | `LAppModel.startMotion(group, index, priority)` | Uses `manifest.motions[name]` mapping from Kai semantic name → `(group, index)` in `.model3.json`. Unsupported motions already return `MotionResult(accepted = false)` in `DefaultAvatarController.playMotion`. |
| `mouthOpen` (`0f..1f` from `PcmEnvelopeCalculator.rmsMouthAperture`) | `CubismLipSyncUpdater(lipSyncIds, parameterProvider)` | Clean-room Kotlin `AvatarStateParameterProvider : IParameterProvider` reads latest `state.value.mouthOpen` atomically; `CubismLipSyncUpdater` applies `model.addParameterValue(id, value, 0.8f)`. On Stop/barge-in, `DefaultAvatarController.stopSpeechImmediately` zeroes `mouthOpen = 0f`, closing the mouth on the very next frame. |
| `lookAtX`, `lookAtY` (`-1f..1f`) | `CubismLook` (`CubismLookUpdater`) + `ParamEyeBallX/Y` | Updates target `(lookAtX, lookAtY)` on the GL thread without `TouchManager` hijacking overlay drags; `CubismLookUpdater` smoothly drives `ParamAngleX/Y/Z`, `ParamBodyAngleX`, `ParamEyeBallX/Y`. |
| `paused`, `visible`, `qualityProfile` | `GLSurfaceView` / render loop cadence + updaters | `HIGH`: 60 FPS (if thermal passes); `BALANCED`: 30 FPS; `LOW_POWER`: 15–20 FPS or reduced physics/blink; `STATIC_FALLBACK` or `paused == true` or `!visible`: pause/halt GL render ticks (`RENDERMODE_WHEN_DIRTY` / `onPause()`) and release GPU memory on `HIDDEN`/trim. |
| Load / consistency / memory failure | `DefaultAvatarController.triggerLowMemoryFallback(reason)` | Sets `mode = PresentationMode.RENDERER_FALLBACK`, `qualityProfile = QualityProfile.STATIC_FALLBACK`, `lastFallbackReason = reason`. `KaiHomeScreen` and `FloatingOverlayHost` immediately compose `StaticFallbackCharacter(avatarState)`. |

### 2.4 Single-Surface `full_screen` ↔ `floating_overlay` Transfer Design

Blueprint §13.1–13.2 requires **one active renderer surface** transferred between `KaiHomeScreen` (`full_screen`) and `FloatingOverlayHost` (`floating_overlay`) — never two concurrent GPU copies of a full-body model.

#### `GLSurfaceView` vs `TextureView` Technical Comparison for Two-Mode Android Transfer

| Criterion | `GLSurfaceView` (`SurfaceView` subclass) | `TextureView` (`SurfaceTexture` + custom EGL thread) |
|---|---|---|
| **Upstream `CubismJavaSamples` Support** | **Native upstream path** (`MainActivity.java` uses `GLSurfaceView`, `setEGLContextClientVersion(2)`, `setPreserveEGLContextOnPause(true)`). | Requires ~150–250 LOC custom `GLThread` + `EGL10`/`EGL14` manager in Kotlin (`eglCreateWindowSurface` over `SurfaceTexture`), since upstream Framework `CubismRendererAndroid` only emits `GLES20` draw calls and has no `GLSurfaceView` dependency. |
| **Window Reparenting (`MainActivity` ↔ `WindowManager` Overlay)** | Reparenting a `GLSurfaceView` between two different `Window` instances detaches and re-attaches its underlying `SurfaceHolder`, destroying the `EGLSurface` and triggering `onSurfaceCreated` + `onSurfaceChanged`. With `setPreserveEGLContextOnPause(true)` (best-effort; not guaranteed on all drivers), the `EGLContext` *may* survive, otherwise `LAppDelegate.onSurfaceCreated()` reloads textures/shaders (~50–150 ms flash). | **Superior reparenting:** A custom `EGLSurface` bound to `SurfaceTexture` can retain **one persistent `EGLContext` + GL textures + `CubismUserModel`** in a singleton `AvatarGlEngine`, swapping only the lightweight `EGLSurface` when `onSurfaceTextureAvailable` fires in the destination window — **zero duplicate GPU model/texture copies and no driver-dependent `setPreserveEGLContextOnPause` gamble**. |
| **Overlay Alpha, Rounded Clipping & Z-Order (`FloatingOverlayHost`)** | `SurfaceView` punches a hole through the window and uses an independent Hardware Composer layer (`setZOrderOnTop(true)` / `PixelFormat.TRANSLUCENT` + `setEGLConfigChooser(8,8,8,8,16,0)`). Compose `clip(RoundedCornerShape(20.dp))` and overlay header buttons **do not clip a `SurfaceView` cleanly** and can suffer Z-order fighting inside `FloatingOverlayHost`. | **Native View-tree compositing:** `TextureView` draws as a standard hardware-accelerated Compose/View layer, respecting `RoundedCornerShape`, alpha animations, and overlay header controls cleanly without Z-order punch-hole glitches. |
| **Performance / Memory Overhead** | Lowest latency (direct HWC overlay plane, 1–2 fewer composition copies). | Slight GPU texture-copy cost (~1 extra blit per frame; negligible at 30 FPS for 1 model on MediaTek Cortex-A710/Mali, but must be measured on `vivo V2544`). |

**Recommended Strategy for C0 Spike on `vivo V2544`:**
1. **Start C0 Phase 1 (Sanity Check)** with upstream `GLSurfaceView` (`setEGLConfigChooser(8, 8, 8, 8, 16, 0)`, `holder.setFormat(PixelFormat.TRANSLUCENT)`, `glClearColor(0f, 0f, 0f, 0f)`) inside `AvatarRenderSurfaceHost` to validate `Live2DCubismCore.aar` + Cubism 5.3 rendering quickly against `LAppDelegate`.
2. **Adopt `TextureView` + Single `AvatarGlEngine` (`EGL14`) for Two-Mode Transfer** if `GLSurfaceView` exhibits Z-order clipping over Compose controls in `FloatingOverlayHost` or destroys the `EGLContext` during `MainActivity` ↔ `FloatingOverlayHost` transfer on `vivo V2544`. Either way, **only one `AvatarRenderSurfaceHost` View exists at a time** — when `FloatingOverlayHost.show()` runs, `KaiHomeScreen`'s slot releases the host view first, and `FloatingOverlayHost` attaches it; on `hide()` / `onExpandToHome()`, it returns to `KaiHomeScreen`.

#### GL Context Loss, Backgrounding & Low-RAM / Thermal Shedding

- **GL Context Loss Recovery (verified from `LAppDelegate.onSurfaceCreated()` & `LAppModel.reloadRenderer()`):**
  1. `LAppTextureManager.releaseInvalidTextures()` clears stale GL texture IDs.
  2. `CubismShaderAndroid.getInstance().releaseInvalidShaderProgram()` + `CubismShaderAndroid.deleteInstance()` resets compiled GLSL programs.
  3. `model.reloadRenderer()` calls `deleteRenderer()`, `CubismRendererAndroid.create(width, height)`, `setupRenderer(renderer)`, and re-uploads PNG textures. (Because `.moc3` CPU model buffers stay in `CubismModel` unless unloaded, recovery avoids full model re-parsing.)
- **Low-RAM & Thermal Shedding Policy (Blueprint §13.9, §15.5, `S3_S4_baseline_and_phone_build.md` §4):**
  - Register `ComponentCallbacks2` in `Application`/`MainActivity`:
    - `TRIM_MEMORY_RUNNING_MODERATE` / `TRIM_MEMORY_UI_HIDDEN`: switch `QualityProfile` to `LOW_POWER` (cap 15–20 FPS; pause physics/renderer when `HIDDEN`).
    - `TRIM_MEMORY_RUNNING_LOW` / `TRIM_MEMORY_RUNNING_CRITICAL` or `PowerManager.THERMAL_STATUS_SEVERE`+: call `releaseGlAndModelResources()` + `avatarController.triggerLowMemoryFallback("trim_memory_$level")`, immediately dropping native/GL textures and rendering `StaticFallbackCharacter`.
  - **Overlay Revocation / Lock Screen:** `FloatingOverlayHost.show()` already checks `Settings.canDrawOverlays(appContext)` and `MainActivity.refreshOverlayState()` hides on revocation. Add `KeyguardManager.isKeyguardLocked` / `ACTION_SCREEN_OFF` receiver so overlay hides on lock screen (`Blueprint §13.2`), pausing GL rendering immediately.

---

## 3. Asset Pipeline & `ModelCapabilityManifest` Schema (C1)

### 3.1 Required Live2D Runtime Bundle Files

Verified from `Sample/src/main/assets/Hiyori/Hiyori.model3.json` and `Haru/Haru.model3.json` plus `LAppModel.setupModel()`:

| File / Folder | Required in Kai C1? | Purpose & Loader Behaviour (`CubismModelSettingJson` / `LAppModel`) |
|---|---|---|
| `<Name>.model3.json` | **Mandatory** | Root `Version: 3` manifest pointing to all relative `FileReferences` (`Moc`, `Textures`, `Physics`, `Pose`, `DisplayInfo`, `Expressions`, `Motions`, `UserData`), `Groups` (`LipSync`, `EyeBlink`), and `HitAreas`. |
| `<Name>.moc3` | **Mandatory** | Binary Cubism 5.x model mesh/deformers/parameters. Must pass `CubismMoc.hasMocConsistency(buffer) == true` (`LAppModel.hasMocConsistencyFromFile`) before render. |
| `<Name>.2048/texture_XX.png` | **Mandatory** | Power-of-2 RGBA PNG texture atlases (e.g., `2048x2048`, max 2–4 atlases for 7.3 GiB RAM mobile budget). Loaded with `BitmapFactory.Options.inPremultiplied = true` matching `renderer.isPremultipliedAlpha(true)`. |
| `<Name>.physics3.json` | Recommended | Secondary motion physics (hair, ribbons, coat, skirt) driven by `CubismPhysicsUpdater`. |
| `expressions/*.exp3.json` | Recommended | Additive/override facial expression deltas driven by `CubismExpressionUpdater`. |
| `motions/*.motion3.json` | **Mandatory** | Authored animations (`Idle`, `Listening`, `Thinking`, `Working`, `Success`, gestures) with `FadeInTime`/`FadeOutTime`. **Rule:** Strip any `"Sound"` `.wav` entries — Kai audio comes exclusively from Kai's voice/TTS pipeline. |
| `<Name>.pose3.json` | Optional (Full-Body) | Mutually exclusive part visibility groups (e.g., left/right arm pose variants) driven by `CubismPoseUpdater`. |
| `<Name>.cdi3.json` | Recommended (Validation) | Display metadata mapping parameter/part IDs to human names for C1 manifest inspection. |
| `<Name>.userdata3.json` | Optional | Custom per-drawable event tags if needed. |
| `kai_model_manifest.json` | **Mandatory (Kai Wrapper)** | Clean-room Kai sidecar declaring SHA-256 hashes, Asset Register metadata, and exact semantic mappings into `ModelCapabilityManifest`. |

### 3.2 Parameter ID & Semantic Capability Mapping

Standard Cubism parameter IDs verified from `CubismDefaultParameterId.java` mapped to `AvatarContracts.kt`:

| Kai `AvatarController` Signal | `ModelCapabilityManifest` / `.model3.json` IDs | Range / Clamping | Notes & Fallback When Absent |
|---|---|---|---|
| `setMouthOpen(value)` / `setViseme` | `ParamMouthOpenY` (`Groups[Name="LipSync"]`), optional `ParamMouthForm` | `0.0f .. 1.0f` | Mandatory for C1. `DefaultAvatarController` clamps `0f..1f` and zeroes on `CANCELLED`/`PAUSED`/`ERROR`. |
| Automatic Blink | `ParamEyeLOpen`, `ParamEyeROpen` (`Groups[Name="EyeBlink"]`) | `0.0f .. 1.0f` | Driven by `CubismEyeBlinkUpdater` (`motionUpdated` suppressed during explicit blink motions). |
| `lookAt(normalizedX, normalizedY)` | `ParamEyeBallX`, `ParamEyeBallY`, `ParamAngleX/Y/Z`, `ParamBodyAngleX` | `-1.0f .. 1.0f` (eye), `±30°` / `±10°` (head/body) | Driven by `CubismLookUpdater`. If full-body rig omits `ParamBodyAngleX`, omit from `CubismLook` list rather than failing. |
| Breathing | `ParamBreath` (+ subtle `ParamAngleX/Y/Z`, `ParamBodyAngleX`) | `0.0f .. 1.0f` | Driven by `CubismBreathUpdater`. |
| Full-Body Posture & Limbs (C1 Rig Inventory) | `ParamBodyAngleX/Y/Z`, `ParamShoulderY`, `ParamArmLA/LB/RA/RB`, `ParamHandL/R`, `ParamBaseX/Y`, leg/hip custom IDs if authored | Rig-defined (`cdi3.json`) | Blueprint §13.3: Full-body rig must expose torso, shoulders, arms/hands, and legs/feet coverage in inventory; unauthored parameters stay `supported = false`. |
| Secondary Hair / Clothing Physics | `ParamHairFront`, `ParamHairSide`, `ParamHairBack`, `ParamHairFluffy`, outfit params | Physics-driven | Executed via `CubismPhysicsUpdater` (disable or reduce in `QualityProfile.LOW_POWER`). |
| `setExpression(name, weight)` | `expressions` (`neutral`, `happy`, `curious`, `focused`, `surprised`, `concerned`, `calm`, `sad`) | `0.0f .. 1.0f` | Mapped to `.exp3.json` entries. Missing expressions remain absent from `manifest.expressions` so `setExpression` returns `false` honestly. |
| `playMotion(name, loopPolicy, priority)` | `motions` (`idle`, `listening`, `thinking`, `working`, `verifying`, `awaiting_approval`, `success`, `partial`, `error`, `nod`, `wave`, etc.) | Priority `0..N` | `ModelCapabilityManifest.motions` maps each Kai motion key to `MotionCapability(name, supported, group)`. Unsupported gestures return `MotionResult(accepted = false)` — never fake playback. |

### 3.3 Desktop-Only Authoring Workflow, Asset Register & Import Validation Gate

- **Desktop-Only Authoring Constraint (`KAI_Unified_Blueprint_v6_2.md` §13.6):** Live2D Cubism Editor is officially distributed only for **Windows and macOS** (not Android/Termux). Kai separates **Android runtime rendering** from **desktop model authoring**. Note that Cubism Editor FREE has export/mesh/parameter limits compared to Cubism Editor PRO; production full-body rigs normally require Cubism Editor PRO or commissioning a Cubism-licensed rigger.
- **Required `AssetRegisterEntry` Metadata (per Blueprint §13.6 & §17 External Asset Gate):**
  - `assetId`, `version`, `creatorName`, `licenseType` (e.g., proprietary commissioned work-for-hire or specific commercial license — never unlabeled third-party rips), `allowedUses` (`android_app`, `ai_companion`), `redistributionRights`, `derivativeRights`, `requiredAttribution`, `sourceEditorVersion` (e.g., Cubism 5.3), and `sha256` digests for `.model3.json`, `.moc3`, every texture PNG, `.physics3.json`, `.pose3.json`, `.exp3.json`, and `.motion3.json`.
- **C1 Fail-Closed Validator (`ModelPackageValidator`):**
  Rejects the Live2D bundle and automatically degrades to `PresentationMode.RENDERER_FALLBACK` (`StaticFallbackCharacter`) if **any** check fails:
  1. Missing `.model3.json`, `.moc3`, or any referenced texture/motion/expression file (plus canonical path check rejecting `..` traversal).
  2. SHA-256 mismatch against `kai_model_manifest.json`.
  3. `CubismMoc.hasMocConsistency(mocBytes) == false`.
  4. Texture count > `4` or single texture dimension > `2048px` (or total decoded RGBA estimate exceeding `64 MiB` GPU budget on the 7.3 GiB RAM device profile).
  5. Missing `LipSync` (`ParamMouthOpenY`) or `Idle` motion group.

---

## 4. Permissive / Non-Live2D Contingency Options

If Live2D Proprietary Core redistribution rules, AI/chatbot screening, or Expandable Application terms block Kai's open-source Apache-2.0 APK distribution, Kai's `AvatarController` + `CharacterRenderer` abstraction allows swapping the renderer cleanly without touching runtime, voice, or UI:

| Option | Runtime License | Native Binaries / 16 KB ELF Impact | Full-Body Rig & Mesh Capability | Pros for Kai | Cons / Blockers |
|---|---|---|---|---|---|
| **1. Enhanced Compose Canvas / Vector Layered Rig (`StaticFallbackCharacter` Evolution)** | **Apache-2.0** (100% Kai-owned) | **Zero `.so` files**; pure Kotlin/Compose | Layered 2D skeletal parts (head, hair, torso, arms, legs, eyes, mouth) + Bezier/path morphing & Compose spring physics | - 100% open-source compatible (GitHub Actions + `adev` ready today)<br>- Zero third-party EULAs, fees, or splash screens<br>- Zero GL context-loss or `SurfaceView` overlay punch-hole bugs | - No Live2D `.moc3` raster warp/mesh deformation<br>- Requires custom Kotlin/Compose rig & vector/sprite art |
| **2. Rive (`rive-app/rive-android`)** | **MIT License** (verified in `rive-app/rive-android/LICENSE`); zero runtime royalties | Bundles C++ native `.so` inside `rive-android` AAR (requires verifying 16 KB alignment on pinned AAR version) | Vector + raster bone/mesh deformation, state machines, listeners, blend states | - OSI **MIT** runtime, safe for open-source Apache-2.0 APK repo<br>- No AI/chatbot or Expandable Application restrictions<br>- Supports Jetpack Compose `AndroidView` cleanly | - Cannot load `.moc3` (requires Rive Editor authoring)<br>- Rive Free tier exports include a **Rive splash screen** in production; splash-free export requires a paid Rive plan (Cadet/Voyager/Enterprise) |
| **3. Spine (`EsotericSoftware/spine-runtimes` / `spine-android`)** | **Proprietary Spine Runtimes License** (rev. `2026-11-14`, verified in `LICENSE`) | Pure Java/libGDX or Android runtime depending on backend | High-quality 2D skeletal mesh/IK animation | - Zero per-download royalties once licensed<br>- Mature `spine-android` APIs | - **Not OSI open source:** requires holding a valid Spine Editor license (Essential/Pro, or Enterprise if revenue/funding ≥ \$500k USD); public open-source contributors/forks face license constraints similar to Live2D Core |

**Contingency Verdict:** If Live2D C0/C1 legal review blocks open-source Apache-2.0 distribution, **Option 1 (Enhanced Compose Layered Rig)** is the zero-dependency immediate path, and **Option 2 (Rive `rive-android` MIT)** is the strongest open-source-compatible external 2D skeletal/mesh runtime (paired with a paid Rive Editor seat for splash-free asset export). Spine does **not** eliminate proprietary runtime license gating.

---

## 5. Recommended Next Steps for C1 Scaffolding (Clean-Room Before C0 Clears)

The following clean-room Kotlin interfaces and classes can be implemented by `dev` in `mechy007/Kai` **immediately** with **zero Live2D binaries, zero `Framework/` code, and zero Gradle dependency changes**:

1. **`CharacterRenderer` Interface (`app/src/main/java/dev/kai/app/avatar/CharacterRenderer.kt`):**
   - Decouples `AvatarController` (session/state authority) from visual rendering:
     - `val rendererId: String`
     - `val supportsTransparency: Boolean`
     - `fun attachSurfaceHost(hostContainer: ViewGroup)` / `fun detachSurfaceHost(hostContainer: ViewGroup)` (or `@Composable fun Render(state: AvatarState, compact: Boolean, modifier: Modifier)` for pure-Compose renderers, bridged via one `AvatarRenderSurfaceHost`)
     - `fun onTrimMemory(level: Int)`
     - `fun release()`
     - `fun diagnostics(): RuntimeDiagnostics`
   - Immediate implementation: `StaticFallbackCharacterRenderer` wrapping `StaticFallbackCharacter`.
   - Future C0/C1 implementation (isolated behind `cubism` flavor when cleared): `Live2DCubismRenderer` bridging `DefaultAvatarController.state` + `CubismLipSyncUpdater`.

2. **Single-Owner `AvatarRenderSurfaceHost` (`app/src/main/java/dev/kai/app/ui/character/AvatarRenderSurfaceHost.kt`):**
   - Replaces direct `StaticFallbackCharacter(...)` calls in `KaiHomeScreen.kt` (line 242) and `FloatingOverlayHost.kt` (line 186) with one shared host coordinator.
   - Enforces the **active-hosts ≤ 1 invariant**: attaching `FLOATING_OVERLAY` automatically detaches `FULL_SCREEN`'s visual slot first, and `detachPresentationHost` / `hide()` returns the single host to `FULL_SCREEN` (or `HIDDEN`), recording active host count in `RuntimeDiagnostics.activeHosts`.

3. **`ModelManifestLoader` & `ModelPackageValidator` (`app/src/main/java/dev/kai/app/avatar/ModelPackageValidator.kt`):**
   - Pure-Kotlin `org.json` parser + validator (compatible with existing `app/src/test/java/org/json/JSON.kt` test harness or unit-testable with `InputStream` + SHA-256 `MessageDigest`):
     - Parses Kai's `kai_model_manifest.json` + Live2D `.model3.json` `FileReferences`, `Groups` (`LipSync`, `EyeBlink`), and `HitAreas`.
     - Validates canonical relative paths (rejecting `..`), file presence, SHA-256 digests, texture count/dimension caps (`≤ 4` textures, `≤ 2048px`), and required `ParamMouthOpenY` / `Idle` motion support.
     - Emits either `ValidatedModelPackage(manifest: ModelCapabilityManifest, ...)` or `ValidationFailure(reason)` → automatically invoking `DefaultAvatarController.triggerLowMemoryFallback(reason)` so Kai never crashes or fakes unsupported motions.

4. **`AvatarResourceGuard` (`app/src/main/java/dev/kai/app/avatar/AvatarResourceGuard.kt`):**
   - Hooks `ComponentCallbacks2.onTrimMemory` and Android thermal/battery state (`S3_S4_baseline_and_phone_build.md` §4) to step `DefaultAvatarController.setQualityProfile(...)` (`BALANCED` → `LOW_POWER` → `STATIC_FALLBACK`) and trigger `triggerLowMemoryFallback` deterministically on critical memory pressure.

5. **Unit Tests (`app/src/test/java/dev/kai/app/avatar/`):**
   - Test `ModelPackageValidator` (valid Cubism-shaped JSON, missing `.moc3`, SHA-256 mismatch, `..` path traversal rejection, unsupported gesture stays `supported = false`).
   - Test `AvatarRenderSurfaceHost` single-host invariant across `FULL_SCREEN` ↔ `FLOATING_OVERLAY` ↔ `HIDDEN` ↔ `RENDERER_FALLBACK` transitions.
   - Test `AvatarResourceGuard` memory-trim escalation into `RENDERER_FALLBACK`.

---

## 6. Explicit Summary of What Was Verified vs Unverified

- **Directly Verified:**
  - All `Kai` repo file paths, Kotlin contracts (`AvatarContracts.kt`, `DefaultAvatarController.kt`, `StaticFallbackCharacter.kt`, `FloatingOverlayHost.kt`, `KaiHomeScreen.kt`, `MainActivity.kt`, `KaiRuntimeState.kt`, `VoiceSessionController.kt`, `AndroidVoiceBridge.kt`), Gradle setup (`app/build.gradle.kts`, `BUILDING_kai.md`), and Blueprint §13/§15/§17 requirements.
  - All four Live2D agreements (`live2d-open-software-license-agreement_en.html`, `live2d-proprietary-software-license-agreement_en.html`, `live2d-free-material-license-agreement_en.html`, `live2d-sample-model-terms_en.html`), the `AI / Chatbot` flowchart (`https://www.live2d.com/en/sdk/license/`), Expandable Application pricing/review rules (`https://www.live2d.com/en/sdk/license/expandable/`), and Non-profit Plan D (`https://www.live2d.com/en/sdk/license/non-profit_plan01/`).
  - `Live2D/CubismJavaSamples` (`5-r.5`) and `Live2D/CubismJavaFramework` repository layout, `Core/RedistributableFiles.txt`, `Core/README.md`, `CubismDefaultParameterId.java`, `CubismLipSyncUpdater.java`, `IParameterProvider.java`, `CubismRendererAndroid.java`, `Hiyori.model3.json`, `Haru.model3.json`, and `README.md` Pixel 9 API 36 16 KB page-size test note.
  - `rive-app/rive-android` `LICENSE` (MIT) and `EsotericSoftware/spine-runtimes` `LICENSE` (Spine Runtimes License Agreement).
- **Unverified / Blocked Externally (Requires Human `mechy007` Action):**
  - Actual contents of `Core/android/Live2DCubismCore.aar` (e.g., `llvm-readelf -l` 16 KB `PT_LOAD` alignment check on `libLive2DCubismCore.so`) — gated behind manual acceptance & download from `https://www.live2d.com/en/sdk/download/java/`.
  - On-device `vivo V2544` GL rendering FPS, heap, thermal delta, and `GLSurfaceView` vs `TextureView` reparenting behavior — requires C0 SDK download and device spike.
  - Formal legal opinion on Japanese-prevailing Live2D EULA clauses as applied to `mechy007`'s exact legal/distribution status.
