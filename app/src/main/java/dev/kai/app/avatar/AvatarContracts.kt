package dev.kai.app.avatar

import kotlinx.coroutines.flow.StateFlow

/**
 * Presentation modes sharing one [AvatarState.sessionId] and animation authority.
 */
enum class PresentationMode {
    FULL_SCREEN,
    FLOATING_OVERLAY,
    HIDDEN,
    RENDERER_FALLBACK
}

/**
 * Canonical character presentation state mapped deterministically from runtime/voice state.
 */
enum class AvatarLifecycleState(val priority: Int) {
    IDLE(0),
    SLEEP(1),
    LISTENING(3),
    THINKING(2),
    WORKING(2),
    SPEAKING(4),
    VERIFYING(3),
    AWAITING_APPROVAL(5),
    PARTIAL(4),
    COMPLETED_WITH_EVIDENCE(4),
    PAUSED(5),
    CANCELLED(5),
    ERROR(6)
}

enum class AvatarEmotion {
    NEUTRAL,
    HAPPY,
    CURIOUS,
    FOCUSED,
    SURPRISED,
    CONFUSED,
    CONCERNED,
    CALM
}

enum class QualityProfile {
    HIGH,
    BALANCED,
    LOW_POWER,
    STATIC_FALLBACK
}

enum class LoopPolicy {
    ONCE,
    LOOP
}

data class MotionResult(
    val accepted: Boolean,
    val motionName: String,
    val reason: String
)

data class MotionCapability(
    val name: String,
    val supported: Boolean,
    val group: String
)

/**
 * Explicit capability manifest declaring only what the active rig/renderer truly supports.
 */
data class ModelCapabilityManifest(
    val modelId: String,
    val isStaticPlaceholder: Boolean,
    val supportsFullBody: Boolean,
    val motions: Map<String, MotionCapability>,
    val expressions: Set<String>,
    val parameters: Set<String>
) {
    companion object {
        fun staticPlaceholder(): ModelCapabilityManifest = ModelCapabilityManifest(
            modelId = "kai-static-placeholder-v1",
            isStaticPlaceholder = true,
            supportsFullBody = true,
            motions = mapOf(
                "idle" to MotionCapability("idle", supported = true, group = "base"),
                "listening" to MotionCapability("listening", supported = true, group = "state"),
                "thinking" to MotionCapability("thinking", supported = true, group = "state"),
                "nod" to MotionCapability("nod", supported = false, group = "gesture"),
                "wave" to MotionCapability("wave", supported = false, group = "gesture")
            ),
            expressions = setOf("neutral", "calm", "focused", "concerned"),
            parameters = setOf("ParamMouthOpenY", "ParamEyeBallX", "ParamEyeBallY", "ParamBreath")
        )
    }
}

data class RuntimeDiagnostics(
    val rendererName: String,
    val activeHosts: Int,
    val droppedFrames: Long,
    val lastFallbackReason: String?
)

/**
 * Immutable snapshot of the active avatar session and animation parameters.
 */
data class AvatarState(
    val sessionId: String,
    val mode: PresentationMode,
    val lifecycleState: AvatarLifecycleState,
    val stateReason: String,
    val emotion: AvatarEmotion,
    val emotionIntensity: Float,
    val activeMotion: String?,
    val activeMotionPriority: Int,
    val activeExpression: String,
    val expressionWeight: Float,
    val mouthOpen: Float,
    val lookAtX: Float,
    val lookAtY: Float,
    val visible: Boolean,
    val paused: Boolean,
    val qualityProfile: QualityProfile,
    val lastMotionNotice: String? = null
)

/**
 * Renderer-neutral character API (Blueprint §13.4).
 * Implementations clamp values, arbitrate priorities, and never hold task or model authority.
 */
interface AvatarController {

    /** Current avatar state observable by UI hosts. */
    val state: StateFlow<AvatarState>

    fun setState(state: AvatarLifecycleState, reason: String)
    fun setEmotion(emotion: AvatarEmotion, intensity: Float, durationMs: Long = 0L)
    fun playMotion(name: String, loopPolicy: LoopPolicy, priority: Int): MotionResult
    fun setExpression(name: String, weight: Float): Boolean
    fun setParameter(parameterId: String, value: Float): Boolean
    fun setMouthOpen(value: Float)
    fun setViseme(viseme: String, weight: Float)
    fun lookAt(normalizedX: Float, normalizedY: Float)
    fun setVisibility(visible: Boolean)
    fun setQualityProfile(profile: QualityProfile)
    fun attachPresentationHost(mode: PresentationMode)
    fun detachPresentationHost(mode: PresentationMode)
    fun pause()
    fun resume()
    fun release()
    fun getSupportedCapabilities(): ModelCapabilityManifest
    fun getRuntimeDiagnostics(): RuntimeDiagnostics

    /** Deterministic fallback trigger for critical resource pressure. */
    fun triggerLowMemoryFallback(reason: String)
}
