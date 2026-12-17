package dev.kai.app.avatar

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.util.Log

/**
 * Resource guard that hooks [android.content.ComponentCallbacks2.onTrimMemory] and Android thermal/battery
 * state to step [QualityProfile] down deterministically:
 *
 * `BALANCED` → `LOW_POWER` → `STATIC_FALLBACK`, calling
 * [DefaultAvatarController.triggerLowMemoryFallback] on critical pressure.
 *
 * Register once via [register] (e.g. in `Application.onCreate` or `MainActivity.onCreate`)
 * and [unregister] in the corresponding destroy callback.
 */
class AvatarResourceGuard private constructor(
    private val context: Context?,
    private val avatarController: AvatarController
) : android.content.ComponentCallbacks2 {

    private var currentProfile: QualityProfile = QualityProfile.BALANCED
    private var registered = false

    /** Current stepped quality profile. */
    val qualityProfile: QualityProfile
        get() = currentProfile

    /**
     * Steps quality down to [target] if it is more restrictive than current.
     * When reaching [QualityProfile.STATIC_FALLBACK], triggers low-memory fallback.
     */
    private fun stepDown(target: QualityProfile, reason: String) {
        if (target.ordinal > currentProfile.ordinal) {
            currentProfile = target
            avatarController.setQualityProfile(target)
            Log.i("AvatarResourceGuard", "Quality stepped down to $target ($reason)")
            if (target == QualityProfile.STATIC_FALLBACK) {
                avatarController.triggerLowMemoryFallback(reason)
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        when (level) {
            android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE,
            android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                stepDown(QualityProfile.LOW_POWER, "trim_memory_$level")
            }
            android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW,
            android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL,
            android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND,
            android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> {
                stepDown(QualityProfile.STATIC_FALLBACK, "trim_memory_$level")
                avatarController.triggerLowMemoryFallback("critical_pressure_$level")
            }
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        // No-op
    }

    override fun onLowMemory() {
        stepDown(QualityProfile.STATIC_FALLBACK, "low_memory")
        avatarController.triggerLowMemoryFallback("low_memory")
    }

    /**
     * Checks thermal status and battery level; steps quality down on severe thermal
     * status or critically low battery.
     */
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    fun checkThermalAndBattery() {
        // Thermal
        val powerManager = context?.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val thermalStatus = powerManager?.let { thermalStatus(it) }
        if (thermalStatus == THERMAL_SEVERE || thermalStatus == THERMAL_CRITICAL) {
            stepDown(QualityProfile.STATIC_FALLBACK, "thermal_${thermalStatus ?: -1}")
            return
        }
        if (thermalStatus == THERMAL_MODERATE && currentProfile.ordinal < QualityProfile.LOW_POWER.ordinal) {
            stepDown(QualityProfile.LOW_POWER, "thermal_${thermalStatus ?: -1}")
        }

        // Battery
        val batteryStatus = context?.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryStatus?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryStatus?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1) ?: -1
        if (level >= 0 && scale > 0) {
            val pct = (level * 100 / scale)
            if (pct <= 10 && currentProfile.ordinal < QualityProfile.STATIC_FALLBACK.ordinal) {
                stepDown(QualityProfile.STATIC_FALLBACK, "battery_${pct}pct")
            } else if (pct <= 20 && currentProfile.ordinal < QualityProfile.LOW_POWER.ordinal) {
                stepDown(QualityProfile.LOW_POWER, "battery_${pct}pct")
            }
        }
    }

    private fun thermalStatus(powerManager: PowerManager): Int? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            powerManager.currentThermalStatus
        } else {
            null
        }
    }

    /** Registers this guard as a [android.content.ComponentCallbacks2] with the given [activity] or [application]. */
    fun register(host: Any) {
        if (registered) return
        when (host) {
            is android.app.Activity -> host.registerComponentCallbacks(this)
            is android.app.Application -> host.registerComponentCallbacks(this)
        }
        registered = true
        checkThermalAndBattery()
    }

    fun unregister(host: Any) {
        if (!registered) return
        when (host) {
            is android.app.Activity -> host.unregisterComponentCallbacks(this)
            is android.app.Application -> host.unregisterComponentCallbacks(this)
        }
        registered = false
    }

    companion object {
        @JvmStatic
        fun create(context: Context?, avatarController: AvatarController): AvatarResourceGuard =
            AvatarResourceGuard(context, avatarController)
    }
}

private const val THERMAL_MODERATE = 1
private const val THERMAL_SEVERE = 2
private const val THERMAL_CRITICAL = 3
