# Kai — Standalone Android AI Companion

Clean-room Kotlin / Jetpack Compose Android application implementing the **Kai** companion architecture (`KAI_Unified_Blueprint_v6_2.md`).

> **Status:** Early G0/C0 Foundation. Character presentation currently uses a **temporary static/vector fallback renderer** (`StaticFallbackRenderer`) behind the renderer-neutral `AvatarController` API until Live2D Cubism SDK/Core licensing and a lawful full-body rig pass Gate **C0/C1**. No external tool execution, voice ASR/TTS backend, or Live2D Cubism binary is claimed as verified in this milestone.

## Documentation & G0 Gate Reports

- [BUILDING_kai.md](BUILDING_kai.md) — Phone build (`adev`) & GitHub Actions CI instructions
- [G0 / S0 — AntiGem Source Audit](docs/g0/S0_antigem_source_audit.md)
- [G0 / S3+S4 — Baseline & Phone Build Feasibility](docs/g0/S3_S4_baseline_and_phone_build.md)
- [G0 / C0 — Full-Body Character & Two-Mode Overlay Feasibility](docs/g0/C0_character_and_overlay_feasibility.md)

## Architecture Highlights (Current Scaffold)

- **Clean-room Apache-2.0 codebase:** Zero GPL-3.0 code copied from AntiGem, avoiding copyleft conflicts with future vendor SDKs while keeping IPC/bridge integration boundaries explicit.
- **Single-session two-mode character host (`full_screen` ↔ `floating_overlay`):** One `AvatarSessionId` and one canonical `AvatarState` shared across the Compose home screen and the movable `TYPE_APPLICATION_OVERLAY` floating window (which never relies on `AccessibilityService`).
- **Deterministic runtime-to-character mapping:** `KaiRuntimeState` drives `AvatarState`, prohibiting `COMPLETED_WITH_EVIDENCE` without recorded criterion evidence and immediately closing mouth/interrupting active speech on `Stop`.

## Build & Test

Inside `adev` on the target phone:
```bash
adev './gradlew testDebugUnitTest --no-daemon'
adev './gradlew assembleDebug --no-daemon'
```
