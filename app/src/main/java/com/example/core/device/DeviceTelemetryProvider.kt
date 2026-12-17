package com.example.core.device

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.example.core.model.SystemTelemetry

interface DeviceTelemetryProvider {
    fun readBatteryTelemetry(): SystemTelemetry
}

class AndroidDeviceTelemetryProvider(
    private val context: Context,
) : DeviceTelemetryProvider {

    override fun readBatteryTelemetry(): SystemTelemetry {
        val batteryStatus: Intent? = context.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
        )
        val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val percentFromIntent = if (level >= 0 && scale > 0) {
            ((level * 100f) / scale).toInt().coerceIn(0, 100)
        } else {
            -1
        }

        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val percentFromManager = batteryManager
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ?.takeIf { it in 0..100 }
            ?: -1

        val finalPercent = when {
            percentFromIntent in 0..100 -> percentFromIntent
            percentFromManager in 0..100 -> percentFromManager
            else -> -1
        }

        val status = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val healthLabel = when {
            finalPercent < 0 -> "Unavailable"
            isCharging -> "Charging • $finalPercent%"
            finalPercent <= 20 -> "Low Power • $finalPercent%"
            else -> "Nominal • $finalPercent%"
        }

        return SystemTelemetry(
            batteryPercent = finalPercent,
            isCharging = isCharging,
            batteryHealthLabel = healthLabel,
        )
    }
}
