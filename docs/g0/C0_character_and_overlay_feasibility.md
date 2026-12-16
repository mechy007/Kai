# G0 / C0 — Full-Body Character & Two-Mode Overlay Feasibility

**Date:** 16 December 2026  
**Project:** Kai (standalone Kotlin/Compose Android AI companion)  
**Blueprint Authority:** `KAI_Unified_Blueprint_v6_2.md` (§0.2, §13, §15.1–15.3, §17 C0/C1/External gates, §18.3, Appendix C/D/E)  
**Target Device Profile:** vivo V2544 (`V2545L`), MediaTek `arm64-v8a` (8 cores), Android 16 (API 36), 7.3 GiB RAM (~2.8–3.1 GiB available)

---

## 1. Gate Status Summary

| Sub-Gate | Status | Verdict & Blocker |
|---|---|---|
| **Renderer-neutral API & static fallback** | **READY FOR PROTOTYPING** | Clean-room Kotlin `AvatarSession` + `CharacterHost` contract can be implemented immediately with a static fallback renderer (`renderer_fallback`). |
| **Two-mode Android surface (`full_screen` ↔ `floating_overlay`)** | **READY FOR DEVICE SPIKE** | `TYPE_APPLICATION_OVERLAY` + Compose/GL surface transfer pattern is feasible on Android 16 (API 36), subject to runtime permission checks, single-surface transfer testing, and Vivo/OriginOS background/battery testing. |
| **Official Live2D Cubism Java rendering (`C0`)** | **UNRESOLVED / GATED** | Requires external SDK download (`Live2D/CubismJavaSamples` + proprietary `Cubism Core`), written licence/GPL review, and a lawful sample model before on-device GL testing can run. |
| **Final character model & authoring (`C1`)** | **BLOCKED ON ASSETS & LICENCE** | Cubism Editor is desktop-only (not phone/tablet); final full-body rig, motion catalogue, voice assets, and Live2D AI/companion distribution terms require separate clearance. |

---

## 2. Two-Mode Presentation Architecture (`full_screen` ↔ `floating_overlay`)

Per Blueprint §13.1–13.2, both presentation modes share **one assistant identity, one `AvatarSessionId`, one canonical `AvatarState`, and one active renderer surface** transferred between hosts (never two concurrent GPU copies of a full-body model):

1. **Modes (`PresentationMode`):**
   - `full_screen`: Native Jetpack Compose home (`MainActivity`) hosting the `AvatarRenderSurface`, adjustable full-body framing/scale, conversation transcript/subtitles, mic/Stop controls, task status, and approval cards without obscuring the model's face/body.
   - `floating_overlay`: Movable, resizable, collapsible `TYPE_APPLICATION_OVERLAY` window (`WindowManager`) owned by an explicit overlay host controller, displaying only the character + minimal state/hide/expand controls (no private task details by default).
   - `hidden`: Surface detached and GPU animation suspended/unloaded per memory/thermal policy.
   - `renderer_fallback`: Static character art fallback when Live2D SDK/assets are absent, failed to load, or shed under low-RAM/thermal pressure.

2. **Verified Android Overlay Pattern (from `.antigem-audit` S0/S3 reference):**
   - Observed in `.antigem-audit` (`AndroidManifest.xml:17`, `PetFloating.kt:411-440`, `JarvisFloating.kt:256-276`):
     - `SYSTEM_ALERT_WINDOW` permission + `WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY` (`API >= 26`), `PixelFormat.TRANSLUCENT`, `FLAG_NOT_FOCUSABLE | FLAG_LAYOUT_IN_SCREEN | FLAG_LAYOUT_NO_LIMITS`, `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS` (`API >= 30`), and explicit `ViewTreeLifecycleOwner` / `SavedStateRegistryOwner` / `OnBackPressedDispatcherOwner` attached to the overlay `FrameLayout` for Compose hosting.
   - **Kai architectural improvement over `PetFloating`:**
     - `PetFloating` in AntiGem renders a Compose-only pet inside `WindowManager` and attaches during `AutomationAccessibilityService.onServiceConnected`.
     - **Kai's floating overlay MUST NOT depend on `AccessibilityService`** (Blueprint §13.2, §15.3). It must be an explicit user-triggered `SYSTEM_ALERT_WINDOW` host with `Settings.canDrawOverlays(context)` re-checked on every attach/resume.
     - Single `GLSurfaceView` / `TextureView` (or `SurfaceControl` reparenting spike) owned by an `AvatarSurfaceHost` so switching `full_screen ↔ floating_overlay` detaches/reattaches the renderer cleanly without leaking a second OpenGL context or doubling texture memory.
     - Safe touch region: `FLAG_NOT_TOUCH_MODAL` / `FLAG_NOT_FOCUSABLE` on compact character bounds + explicit drag/resize/collapse/hide affordance so normal underlying taps are never swallowed.

---

## 3. Android 14–16 & Vivo/OriginOS Lifecycle Constraints

1. **Android 15/16 Foreground Service & Overlay Rules (Blueprint §13.2, §15.2–15.3):**
   - `SYSTEM_ALERT_WINDOW` does **not** grant permanent background execution. Android 15+ narrows the overlay background-start exemption for Foreground Services: the overlay must actually be **visible** to qualify for that specific exemption, and Android 16 (API 36 — verified active on the test device `vivo V2544`) enforces stricter job/FGS limits.
   - Microphone capture (`FOREGROUND_SERVICE_TYPE_MICROPHONE`) must only start from an explicit visible user tap (tap-to-talk), never silently after process death.
   - Overlay must never render over lock screen, `FLAG_SECURE` windows, password/payment UI, or when `canDrawOverlays` is revoked. Revocation transitions cleanly to `full_screen` / `hidden` without losing durable task state.
2. **Vivo / OriginOS Device Profile Risk (`vivo V2544`, `vivo-framework.jar` observed in `BOOTCLASSPATH`):**
   - Aggressive OEM background task-killers and floating-window toggles exist on Vivo/OriginOS ROMs.
   - C0/C1 device tests must explicitly verify: overlay permission grant/revoke mid-session, screen lock/unlock, app swipe-away, low-battery/power-saver mode, and recovery of `AvatarSession` without duplicating GL surfaces.

---

## 4. Live2D Cubism Route, Licensing & Authoring Constraints

### 4.1 Implementation Route (`Live2D/CubismJavaSamples`)
- **Primary path (Blueprint §13.5):** Kotlin/Compose owns UI and lifecycle; a dedicated OpenGL ES surface (`GLSurfaceView` / `TextureView`) hosts rendering; **Live2D Cubism SDK for Java / Native Core** loads `.model3.json`, `.moc3`, textures, `.exp3.json`, `.motion3.json`, and `.physics3.json`; a clean-room Kotlin `AvatarController` implements the renderer-neutral API (`setState`, `setEmotion`, `playMotion`, `setExpression`, `setParameter`, `setMouthOpen`, `setViseme`, `lookAt`, `attachPresentationHost`, `detachPresentationHost`, `pause`, `resume`, `release`).
- **NDK/Toolchain note from S4:** Inside `adev` on this phone, `/root/android-sdk/ndk-strip` is **strip-only** (`Pkg.Revision = 28.2.13676358`), not a full NDK C++ compiler. If the selected Cubism Java distribution ships prebuilt `arm64-v8a` `libLive2DCubismCore.so` + Java bindings (without requiring local `cmake`/`ndk-build` C++ compilation), pure-Kotlin + prebuilt `.so` packaging works in `adev`; any custom C++ JNI wrapper would require full NDK on CI (`ubuntu-latest`) or full NDK installation.

### 4.2 Licensing & Standalone Clean-Room Advantage (Cross-ref S0 §3.2)
- **GPL-3.0 Conflict Avoided:** AntiGem (`mechy007/antigem`) is licensed **GPL-3.0** with no linking exception. Combining GPL-3.0 Kotlin code with proprietary `libLive2DCubismCore.so` in one APK creates a hard GPL-3.0 compliance conflict. Because `mechy007/Kai` is a **brand-new standalone clean-room repository** (recommended **Apache-2.0** or **MIT**, zero copied AntiGem GPL-3.0 code), Kai avoids the GPL-3.0 vs proprietary Core conflict at the repository level.
- **Remaining Mandatory Vendor & Asset Gates (External, unchecked here):**
  1. **Cubism SDK & Core License:** Review Live2D Open Software License (Samples/Framework) + proprietary Cubism Core redistribution terms + Live2D SDK Release License (specifically AI/chatbot/companion classification and Expandable Application rules) before bundling or publishing Cubism binaries.
  2. **Sample vs Final Model Rights:** Sample models in `CubismJavaSamples` carry separate Free Material License restrictions; they may be checked only for local C0 feasibility testing, never assumed cleared for redistribution.
  3. **Desktop-Only Authoring Constraint:** Live2D Cubism Editor is desktop-only (Windows/macOS), not Android/tablet. Phone-only model authoring is **not** claimed; final model `.moc3`/rig/motion assets must come from a lawful desktop authoring workflow or commissioned/licensed asset package with an explicit `ModelCapabilityManifest` and Asset Register.
  4. **Development Placeholder Rule:** Until Cubism SDK terms and a lawful full-body rig are cleared, development builds use the **static fallback renderer** behind the same `AvatarController` / `PresentationHost` interface so T0/UI/overlay work proceeds without blocking.

---

## 5. Recommended Standalone `mechy007/Kai` Project Architecture

Clean-room Kotlin/Compose multi-package (or multi-module) structure designed for `minSdk 26` (or `24`) / `compileSdk 36` / `targetSdk 36` (Play-compatible target by default, since standalone Kai does not embed Termux app-home `execve()` binaries):

```text
Kai/
├── app/                                  # Compose UI, MainActivity, Overlay host, DI/entry
│   └── src/main/java/dev/kai/app/
│       ├── ui/home/                      # Full-screen character home + chat/status overlay controls
│       ├── ui/overlay/                   # FloatingOverlayHost (TYPE_APPLICATION_OVERLAY)
│       ├── ui/workbench/                 # Optional task/log/evidence/settings inspector
│       └── service/                      # ForegroundService (tap-to-talk mic / visible overlay lifecycle)
├── core/avatar/                          # Renderer-neutral AvatarSession, AvatarController,
│                                         # PresentationHost, ModelCapabilityManifest, StaticFallbackRenderer
├── core/runtime/                         # KaiRuntime (SQLite durable tasks, plans, budgets, action journal)
├── core/gateway/                         # Path N permission gateway, RiskTier, Approval binding
├── core/voice/                           # KaiVoiceAdapter (tap-to-talk, Stop/barge-in, PCM envelope lip-sync)
├── core/bridge/                          # Optional HTTP/WS client adapters (agy_ide_bridge / MCP / providers)
├── docs/g0/                              # S0, S3/S4, C0 gate reports
├── BUILDING_kai.md                       # Pinned build commands & CI vs phone-build documentation
└── .github/workflows/android-build.yml   # Authoritative CI build + unit test gate
```

---

## 6. C0 Spike Execution Plan & Acceptance Checklist

Before declaring C0 passed on `vivo V2544`:
1. Implement `AvatarSession`, `AvatarController`, `PresentationHost` (`full_screen` ↔ `floating_overlay` ↔ `hidden` ↔ `renderer_fallback`), and `StaticFallbackRenderer` in clean-room Kotlin/Compose.
2. Verify `full_screen ↔ floating_overlay` mode switch on `vivo V2544` preserves `AvatarSession` without creating two renderers, handles `SYSTEM_ALERT_WINDOW` deny/revoke gracefully, and passes touch-passthrough outside the character bounds.
3. Obtain written review of Live2D Cubism SDK/Core + Free Material License terms; if cleared for local test, integrate `CubismJavaSamples` GL renderer with a single `GLSurfaceView`/`TextureView` host and verify:
   - full-body idle, blink, gaze `lookAt`, physics, expression blending, and gesture priority;
   - audio-output PCM amplitude `setMouthOpen` + Stop/barge-in immediate mouth close;
   - GL context loss, low-memory fallback to static art, and clean native resource unload;
   - sustained 30 FPS target, p50/p95 frame times, Java/native heap, battery delta, and thermal state on `vivo V2544`.
