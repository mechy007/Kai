package dev.kai.app.avatar

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

/**
 * Thread-safe, deterministic [AvatarController] maintaining one session across host switches.
 */
class DefaultAvatarController(
    sessionId: String = "kai-session-${UUID.randomUUID()}",
    private val manifest: ModelCapabilityManifest = ModelCapabilityManifest.staticPlaceholder()
) : AvatarController {

    private val _state = MutableStateFlow(
        AvatarState(
            sessionId = sessionId,
            mode = if (manifest.isStaticPlaceholder) {
                PresentationMode.RENDERER_FALLBACK
            } else {
                PresentationMode.FULL_SCREEN
            },
            lifecycleState = AvatarLifecycleState.IDLE,
            stateReason = "initial",
            emotion = AvatarEmotion.CALM,
            emotionIntensity = 0.4f,
            activeMotion = "idle",
            activeMotionPriority = 0,
            activeExpression = "calm",
            expressionWeight = 1.0f,
            mouthOpen = 0f,
            lookAtX = 0f,
            lookAtY = 0f,
            visible = true,
            paused = false,
            qualityProfile = if (manifest.isStaticPlaceholder) {
                QualityProfile.STATIC_FALLBACK
            } else {
                QualityProfile.BALANCED
            }
        )
    )
    override val state: StateFlow<AvatarState> = _state.asStateFlow()

    private var activeModeHost: PresentationMode = PresentationMode.FULL_SCREEN
    private var lastFallbackReason: String? =
        if (manifest.isStaticPlaceholder) "Live2D SDK/assets not yet cleared (C0 placeholder)" else null
    private val customParameters = LinkedHashMap<String, Float>()

    override fun setState(state: AvatarLifecycleState, reason: String) {
        _state.update { current ->
            // Critical error / approval / pause states clear non-idle speech mouth if interrupted.
            val shouldCloseMouth = state == AvatarLifecycleState.CANCELLED ||
                state == AvatarLifecycleState.PAUSED ||
                state == AvatarLifecycleState.ERROR
            current.copy(
                lifecycleState = state,
                stateReason = reason,
                mouthOpen = if (shouldCloseMouth) 0f else current.mouthOpen,
                activeMotionPriority = if (shouldCloseMouth) 0 else current.activeMotionPriority
            )
        }
    }

    override fun setEmotion(emotion: AvatarEmotion, intensity: Float, durationMs: Long) {
        val clamped = intensity.coerceIn(0f, 1f)
        _state.update { it.copy(emotion = emotion, emotionIntensity = clamped) }
    }

    override fun playMotion(name: String, loopPolicy: LoopPolicy, priority: Int): MotionResult {
        val capability = manifest.motions[name]
        if (capability == null || !capability.supported) {
            val reason = "Motion '$name' is unsupported by ${manifest.modelId}"
            _state.update { it.copy(lastMotionNotice = reason) }
            return MotionResult(accepted = false, motionName = name, reason = reason)
        }
        val current = _state.value
        if (priority < current.activeMotionPriority && current.activeMotion != null) {
            val reason = "Blocked by higher-priority motion '${current.activeMotion}'"
            return MotionResult(accepted = false, motionName = name, reason = reason)
        }
        _state.update {
            it.copy(
                activeMotion = name,
                activeMotionPriority = priority.coerceAtLeast(0),
                lastMotionNotice = null
            )
        }
        return MotionResult(accepted = true, motionName = name, reason = "playing (${loopPolicy.name})")
    }

    override fun setExpression(name: String, weight: Float): Boolean {
        if (name !in manifest.expressions) return false
        _state.update {
            it.copy(activeExpression = name, expressionWeight = weight.coerceIn(0f, 1f))
        }
        return true
    }

    override fun setParameter(parameterId: String, value: Float): Boolean {
        if (parameterId !in manifest.parameters) return false
        customParameters[parameterId] = value.coerceIn(-1f, 1f)
        if (parameterId == "ParamMouthOpenY") {
            setMouthOpen(value)
        }
        return true
    }

    override fun setMouthOpen(value: Float) {
        _state.update { it.copy(mouthOpen = value.coerceIn(0f, 1f)) }
    }

    override fun setViseme(viseme: String, weight: Float) {
        // Fallback maps viseme weight cleanly to mouth aperture until phoneme table is attached.
        setMouthOpen(weight)
    }

    override fun lookAt(normalizedX: Float, normalizedY: Float) {
        _state.update {
            it.copy(
                lookAtX = normalizedX.coerceIn(-1f, 1f),
                lookAtY = normalizedY.coerceIn(-1f, 1f)
            )
        }
    }

    override fun setVisibility(visible: Boolean) {
        _state.update {
            it.copy(
                visible = visible,
                mode = if (!visible) PresentationMode.HIDDEN else resolveVisibleMode()
            )
        }
    }

    override fun setQualityProfile(profile: QualityProfile) {
        _state.update { it.copy(qualityProfile = profile) }
    }

    /**
     * Transfers the single active session to [mode] without creating a second renderer instance.
     */
    override fun attachPresentationHost(mode: PresentationMode) {
        if (mode == PresentationMode.HIDDEN) {
            setVisibility(false)
            return
        }
        activeModeHost = mode
        _state.update {
            it.copy(
                mode = if (it.qualityProfile == QualityProfile.STATIC_FALLBACK &&
                    mode == PresentationMode.RENDERER_FALLBACK
                ) {
                    PresentationMode.RENDERER_FALLBACK
                } else {
                    mode
                },
                visible = true,
                paused = false
            )
        }
    }

    override fun detachPresentationHost(mode: PresentationMode) {
        if (activeModeHost == mode) {
            _state.update { it.copy(mode = PresentationMode.HIDDEN, visible = false) }
        }
    }

    /**
     * Immediate barge-in / Stop helper: silences mouth aperture and resets speech state.
     */
    fun stopSpeechImmediately(reason: String = "user_stop") {
        _state.update {
            it.copy(
                mouthOpen = 0f,
                lifecycleState = AvatarLifecycleState.CANCELLED,
                stateReason = reason,
                activeMotion = "idle",
                activeMotionPriority = 0
            )
        }
    }

    override fun triggerLowMemoryFallback(reason: String) {
        lastFallbackReason = reason
        _state.update {
            it.copy(
                mode = PresentationMode.RENDERER_FALLBACK,
                qualityProfile = QualityProfile.STATIC_FALLBACK,
                stateReason = reason
            )
        }
    }

    override fun pause() {
        _state.update { it.copy(paused = true, mouthOpen = 0f) }
    }

    override fun resume() {
        _state.update { it.copy(paused = false) }
    }

    override fun release() {
        customParameters.clear()
        _state.update {
            it.copy(
                visible = false,
                paused = true,
                mouthOpen = 0f,
                mode = PresentationMode.HIDDEN
            )
        }
    }

    override fun getSupportedCapabilities(): ModelCapabilityManifest = manifest

    override fun getRuntimeDiagnostics(): RuntimeDiagnostics = RuntimeDiagnostics(
        rendererName = if (_state.value.qualityProfile == QualityProfile.STATIC_FALLBACK) {
            "StaticFallbackRenderer"
        } else {
            "ComposeHostRenderer"
        },
        activeHosts = if (_state.value.visible) 1 else 0,
        droppedFrames = 0L,
        lastFallbackReason = lastFallbackReason
    )

    private fun resolveVisibleMode(): PresentationMode =
        if (activeModeHost == PresentationMode.HIDDEN) PresentationMode.FULL_SCREEN else activeModeHost
}
