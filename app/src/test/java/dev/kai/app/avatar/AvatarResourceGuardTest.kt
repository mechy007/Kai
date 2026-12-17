package dev.kai.app.avatar

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AvatarResourceGuardTest {

    @Test
    fun trimMemoryRunningModerateStepsToLowPower() {
        val controller = DefaultAvatarController()
        val guard = AvatarResourceGuard.create(null, controller)

        guard.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE)

        assertThat(guard.qualityProfile).isEqualTo(QualityProfile.LOW_POWER)
        assertThat(controller.state.value.qualityProfile).isEqualTo(QualityProfile.LOW_POWER)
    }

    @Test
    fun trimMemoryUiHiddenStepsToLowPower() {
        val controller = DefaultAvatarController()
        val guard = AvatarResourceGuard.create(null, controller)

        guard.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)

        assertThat(guard.qualityProfile).isEqualTo(QualityProfile.LOW_POWER)
        assertThat(controller.state.value.qualityProfile).isEqualTo(QualityProfile.LOW_POWER)
    }

    @Test
    fun trimMemoryRunningCriticalStepsToStaticFallbackAndTriggersFallback() {
        val controller = DefaultAvatarController()
        val guard = AvatarResourceGuard.create(null, controller)

        guard.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)

        assertThat(guard.qualityProfile).isEqualTo(QualityProfile.STATIC_FALLBACK)
        assertThat(controller.state.value.qualityProfile).isEqualTo(QualityProfile.STATIC_FALLBACK)
        assertThat(controller.state.value.mode).isEqualTo(PresentationMode.RENDERER_FALLBACK)
        assertThat(controller.getRuntimeDiagnostics().lastFallbackReason).contains("critical_pressure")
    }

    @Test
    fun trimMemoryRunningLowStepsToStaticFallbackAndTriggersFallback() {
        val controller = DefaultAvatarController()
        val guard = AvatarResourceGuard.create(null, controller)

        guard.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)

        assertThat(guard.qualityProfile).isEqualTo(QualityProfile.STATIC_FALLBACK)
        assertThat(controller.state.value.mode).isEqualTo(PresentationMode.RENDERER_FALLBACK)
        assertThat(controller.getRuntimeDiagnostics().lastFallbackReason).contains("critical_pressure")
    }

    @Test
    fun onLowMemoryStepsToStaticFallbackAndTriggersFallback() {
        val controller = DefaultAvatarController()
        val guard = AvatarResourceGuard.create(null, controller)

        guard.onLowMemory()

        assertThat(guard.qualityProfile).isEqualTo(QualityProfile.STATIC_FALLBACK)
        assertThat(controller.state.value.mode).isEqualTo(PresentationMode.RENDERER_FALLBACK)
        assertThat(controller.getRuntimeDiagnostics().lastFallbackReason).contains("low_memory")
    }

    @Test
    fun trimMemoryRunningModerateThenCriticalEscalates() {
        val controller = DefaultAvatarController()
        val guard = AvatarResourceGuard.create(null, controller)

        guard.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE)
        assertThat(guard.qualityProfile).isEqualTo(QualityProfile.LOW_POWER)

        guard.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        assertThat(guard.qualityProfile).isEqualTo(QualityProfile.STATIC_FALLBACK)
        assertThat(controller.state.value.mode).isEqualTo(PresentationMode.RENDERER_FALLBACK)
    }

    @Test
    fun checkThermalAndBatteryDoesNotCrashOnNullContext() {
        val controller = DefaultAvatarController()
        val guard = AvatarResourceGuard.create(null, controller)

        guard.checkThermalAndBattery()
        assertThat(guard.qualityProfile).isEqualTo(QualityProfile.BALANCED)
    }

    @Test
    fun stepDownIsIdempotentForSameLevel() {
        val controller = DefaultAvatarController()
        val guard = AvatarResourceGuard.create(null, controller)

        guard.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE)
        assertThat(guard.qualityProfile).isEqualTo(QualityProfile.LOW_POWER)

        // Calling again with same level should not change anything
        guard.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE)
        assertThat(guard.qualityProfile).isEqualTo(QualityProfile.LOW_POWER)
        // Moderate trim does not trigger low-memory fallback.
        assertThat(controller.getRuntimeDiagnostics().lastFallbackReason).doesNotContain("trim_memory")
    }
}
