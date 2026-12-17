package com.example.core.device

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration

enum class AndroidFormFactor(val label: String) {
    PHONE("Android Phone"),
    FOLDABLE_OR_LARGE("Foldable / Large Display"),
    TABLET("Android Tablet"),
    ANDROID_TV("Android TV"),
    DESKTOP_OR_CHROMEOS("Android Desktop / ChromeOS"),
}

data class DeviceVoiceCapabilities(
    val formFactor: AndroidFormFactor = AndroidFormFactor.PHONE,
    val smallestWidthDp: Int = 360,
    val isLandscape: Boolean = false,
    val hasTouchscreen: Boolean = true,
    val hasFlash: Boolean = false,
    val isTv: Boolean = false,
    val isDesktop: Boolean = false,
) {
    val badgeLabel: String
        get() = buildString {
            append(formFactor.label)
            if (isLandscape && formFactor != AndroidFormFactor.ANDROID_TV) {
                append(" • Landscape")
            }
        }
}

object AndroidDeviceCapabilityDetector {

    fun detect(context: Context): DeviceVoiceCapabilities {
        val config = context.resources.configuration
        val pm = context.packageManager
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager

        val isTv = (uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) ||
            pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        val isDesktop = pm.hasSystemFeature("android.hardware.type.pc") ||
            (uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_DESK)
        val hasTouch = pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
        val hasFlash = pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)
        val swDp = config.smallestScreenWidthDp.takeIf { it > 0 } ?: 360
        val isLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE

        val formFactor = when {
            isTv -> AndroidFormFactor.ANDROID_TV
            isDesktop -> AndroidFormFactor.DESKTOP_OR_CHROMEOS
            swDp >= 600 -> AndroidFormFactor.TABLET
            swDp >= 480 -> AndroidFormFactor.FOLDABLE_OR_LARGE
            else -> AndroidFormFactor.PHONE
        }

        return DeviceVoiceCapabilities(
            formFactor = formFactor,
            smallestWidthDp = swDp,
            isLandscape = isLandscape,
            hasTouchscreen = hasTouch,
            hasFlash = hasFlash,
            isTv = isTv,
            isDesktop = isDesktop,
        )
    }
}
