package com.example.core.device

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import com.example.core.model.AgentId
import com.example.core.model.SystemTelemetry
import com.example.services.SaraAccessibilityService

data class LocalExecutionResult(
    val handled: Boolean,
    val message: String,
    val agentId: AgentId = AgentId.PHONE_CONTROL,
    val isError: Boolean = false,
)

interface DeviceActionExecutor {
    fun executeLocalIntent(rawCommand: String, telemetry: SystemTelemetry, networkStatus: NetworkStatus): LocalExecutionResult
}

class AndroidDeviceActionExecutor(
    context: Context,
) : DeviceActionExecutor {

    private val appContext = context.applicationContext
    private var isTorchCurrentlyOn = false

    override fun executeLocalIntent(
        rawCommand: String,
        telemetry: SystemTelemetry,
        networkStatus: NetworkStatus,
    ): LocalExecutionResult {
        val text = rawCommand.trim()
        val lower = text.lowercase()

        // 0a. Factory Reset settings shortcut (official Android reset flow — never bypasses system confirmation)
        if (lower.contains("factory reset") || lower.contains("wipe") || lower.contains("format") ||
            (lower.contains("reset") && (lower.contains("phone") || lower.contains("mobile") || lower.contains("device")))
        ) {
            val resetResult = launchSafeIntent(
                Intent("android.settings.FACTORY_RESET"),
                successMessage = "Opened Android Reset options. Confirm on screen to proceed.",
                failureMessage = "",
                agentId = AgentId.SECURITY,
            )
            if (!resetResult.isError) return resetResult

            return launchSafeIntent(
                Intent(Settings.ACTION_PRIVACY_SETTINGS),
                successMessage = "Opened Privacy & Reset settings.",
                failureMessage = "Unable to open Reset settings on this device.",
                agentId = AgentId.SECURITY,
            )
        }

        // 0b. Power Off / Switch Off / Reboot menu via Accessibility global action
        if (lower.contains("switch off") || lower.contains("power off") || lower.contains("shutdown") ||
            lower.contains("reboot") || lower.contains("restart") || lower.contains("phone off")
        ) {
            val powerDialogOk = SaraAccessibilityService.instance
                ?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG) == true
            if (powerDialogOk) {
                return LocalExecutionResult(
                    handled = true,
                    message = "Power menu opened. Tap Power Off or Restart on screen.",
                    agentId = AgentId.PHONE_CONTROL,
                )
            }
            return launchSafeIntent(
                Intent(Settings.ACTION_SETTINGS),
                successMessage = "Accessibility Service off hai — Power menu kholne ke liye Permissions Dashboard se Accessibility enable karein. Settings opened.",
                failureMessage = "Unable to open Power menu without Accessibility Service.",
            )
        }

        // 0c. Lock Screen via Accessibility global action or Security Settings fallback
        if (lower.contains("lock") && (lower.contains("screen") || lower.contains("phone") || lower.contains("mobile") || lower.contains("device"))) {
            val locked = SaraAccessibilityService.instance
                ?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) == true
            if (locked) {
                return LocalExecutionResult(
                    handled = true,
                    message = "Screen lock kar di gayi hai.",
                    agentId = AgentId.SECURITY,
                )
            }
            return launchSafeIntent(
                Intent(Settings.ACTION_SECURITY_SETTINGS),
                successMessage = "Security & Lock Screen settings open kar di gayi hain.",
                failureMessage = "Unable to open Lock Screen settings.",
                agentId = AgentId.SECURITY,
            )
        }

        // 0d. Unlock / Passphrase helper
        if (lower.contains("unlock") && (lower.contains("mobile") || lower.contains("phone") || lower.contains("screen"))) {
            return LocalExecutionResult(
                handled = true,
                message = "Android 15 OS lock screen ko biometric/PIN se hi unlock kiya jata hai. In-app SARA Vault verify karne ke liye apna enrolled Voice Passphrase bolein.",
                agentId = AgentId.SECURITY,
            )
        }

        // 1. Flashlight / Torch
        if (lower.contains("torch") || lower.contains("flashlight") || lower.contains("flash light")) {
            val turnOff = lower.contains("off") || lower.contains("band") || lower.contains("close")
            val turnOn = lower.contains("on") || lower.contains("chalu") || lower.contains("jalao") || lower.contains("start")
            val targetState = when {
                turnOff -> false
                turnOn -> true
                else -> !isTorchCurrentlyOn
            }
            return setFlashlight(targetState)
        }

        // 2. Battery status
        if (lower.contains("battery") || lower.contains("charging") || lower.contains("charge kitna")) {
            return LocalExecutionResult(
                handled = true,
                message = "Device battery status: ${telemetry.batteryHealthLabel}.",
                agentId = AgentId.PHONE_CONTROL,
            )
        }

        // 3. Network status
        if (lower.contains("internet status") || lower.contains("network status") ||
            lower.contains("wifi connected") || lower.contains("online hai")
        ) {
            val statusText = if (networkStatus.isOnline) {
                "Internet connected via ${networkStatus.transportLabel}. Online AI mode active."
            } else {
                "Device is currently offline. Running local commands only."
            }
            return LocalExecutionResult(
                handled = true,
                message = statusText,
                agentId = AgentId.PHONE_CONTROL,
            )
        }

        // 4. Media Playback Controls (Play, Pause, Next Song, Previous Track)
        if (lower.contains("next song") || lower.contains("next track") || lower.contains("agla gaana") ||
            lower.contains("previous song") || lower.contains("previous track") || lower.contains("pichhla gaana") ||
            lower.contains("pause music") || lower.contains("music pause") || lower.contains("gaana roko") ||
            lower.contains("play music") || lower.contains("resume music") || lower.contains("gaana chalao") ||
            lower.contains("stop music") || lower.contains("music band")
        ) {
            return handleMediaControl(lower)
        }

        // 4b. Ringer / Silent / Vibrate Mode (safely honors Android Notification Policy access)
        if (lower.contains("silent mode") || lower.contains("phone silent") || lower.contains("vibrate mode") ||
            lower.contains("ring mode") || lower.contains("normal mode") || lower.contains("do not disturb") || lower.contains("dnd")
        ) {
            return handleRingerMode(lower)
        }

        // 4c. Volume control (Media, Ring, Alarm, Full, Mute)
        if (lower.contains("volume") || lower.contains("awaz") || lower.contains("mute") || lower.contains("silent")) {
            return handleVolume(lower)
        }

        // 5. APK Uninstall (Official Android uninstall confirmation dialog — never silent)
        if (lower.contains("uninstall")) {
            val appQuery = extractSearchTerm(
                text,
                listOf("sara", "please", "apk", "app", "uninstall", "karo", "do", "delete", "remove", "hatao"),
            )
            return uninstallInstalledApp(appQuery)
        }

        // 6. APK Download / Play Store install (Safe Play Store intent — never untrusted sideloading)
        if ((lower.contains("apk") || lower.contains("app")) &&
            (lower.contains("download") || lower.contains("install"))
        ) {
            val appQuery = extractSearchTerm(
                text,
                listOf("sara", "please", "apk", "app", "download", "install", "karo", "do", "play store", "playstore", "se"),
            )
            return openPlayStore(appQuery)
        }

        // 7. Installed Apps Monitor / App Usage Overview
        if (lower.contains("installed apps") || lower.contains("all app") || lower.contains("apps monitor") ||
            lower.contains("app monitor") || lower.contains("kitne app")
        ) {
            if (lower.contains("usage") || lower.contains("permission") || lower.contains("monitor setting")) {
                return openUsageAccessSettings()
            }
            return listInstalledAppsSummary()
        }

        // 8. Play Store open + optional search
        if (lower.contains("play store") || lower.contains("playstore")) {
            val searchQuery = extractSearchTerm(
                text,
                listOf("aur", "search karo", "search", "dhundo", "find", "play store", "playstore", "kholo", "open", "par"),
            )
            return openPlayStore(searchQuery)
        }

        // 9. YouTube open + optional search
        if (lower.contains("youtube") || lower.contains("you tube")) {
            val searchQuery = extractSearchTerm(
                text,
                listOf("youtube", "you tube", "par", "pe", "mein", "me", "search karo", "search", "chalao", "play", "kholo", "open"),
            )
            return openYouTube(searchQuery)
        }

        // 10. Direct Google Browser Search ("search <query>")
        if (lower.startsWith("search ") || lower.contains("google open") || lower.contains("web search")) {
            val query = extractSearchTerm(
                text,
                listOf("google open", "google par", "google", "web search", "search karo", "search", "karo"),
            )
            if (query.isNotBlank()) {
                return openWebSearch(query)
            }
        }

        // 11. Direct Bluetooth / Wi-Fi / Display / Hotspot / GPS / Android Settings shortcuts
        if (lower.contains("bluetooth") && !lower.contains("uninstall")) {
            return launchSafeIntent(
                Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
                successMessage = "Opened Bluetooth Settings.",
                failureMessage = "Unable to open Bluetooth Settings.",
            )
        }
        if ((lower.contains("wifi") || lower.contains("wi-fi")) &&
            (lower.contains("on") || lower.contains("off") || lower.contains("chalu") || lower.contains("band") || lower.contains("open") || lower.contains("kholo"))
        ) {
            val panelAction = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Settings.Panel.ACTION_WIFI
            } else {
                Settings.ACTION_WIFI_SETTINGS
            }
            return launchSafeIntent(
                Intent(panelAction),
                successMessage = "Opened Wi-Fi quick panel.",
                failureMessage = "Unable to open Wi-Fi Settings.",
            )
        }
        if (lower.contains("brightness") || lower.contains("auto rotate") || lower.contains("dark mode")) {
            return launchSafeIntent(
                Intent(Settings.ACTION_DISPLAY_SETTINGS),
                successMessage = "Opened Display & Brightness Settings.",
                failureMessage = "Unable to open Display Settings.",
            )
        }
        if (lower.contains("hotspot") || lower.contains("mobile data") || lower.contains("airplane mode")) {
            val action = if (lower.contains("airplane")) Settings.ACTION_AIRPLANE_MODE_SETTINGS else Settings.ACTION_WIRELESS_SETTINGS
            return launchSafeIntent(
                Intent(action),
                successMessage = if (lower.contains("airplane")) "Opened Airplane Mode Settings." else "Opened Network & Hotspot Settings.",
                failureMessage = "Unable to open Network Settings.",
            )
        }
        if (lower.contains("location settings") || lower.contains("gps on") || lower.contains("gps off") || lower.contains("gps kholo")) {
            return launchSafeIntent(
                Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS),
                successMessage = "Opened Location / GPS Settings.",
                failureMessage = "Unable to open Location Settings.",
            )
        }
        if (lower.contains("settings") || lower.contains("setting")) {
            return openSettingsShortcut(lower)
        }

        // 11b. Minimize foreground app to Home screen fallback
        if (lower.contains("minimize") || lower.contains("minimise") || lower.contains("minimum") ||
            lower.contains("chhota karo") || lower.contains("chhota kro") ||
            lower.contains("background me") || lower.contains("background mein")
        ) {
            return launchSafeIntent(
                Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_HOME) },
                successMessage = "Active app minimize karke Home screen par bhej diya gaya hai.",
                failureMessage = "Unable to minimize active app to Home screen.",
            )
        }

        // 12. Camera
        if (lower.contains("camera") && (lower.contains("open") || lower.contains("kholo") || lower.contains("chalu"))) {
            return launchSafeIntent(
                Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
                successMessage = "Camera opened.",
                failureMessage = "No camera app available on this device.",
            )
        }

        // 13. Dialer / Call (safe ACTION_DIAL only — never auto-calls silently)
        if (lower.contains("dialer") || lower.startsWith("call ") || lower.contains("phone lagao")) {
            val digits = text.filter { it.isDigit() || it == '+' }
            val dialIntent = if (digits.length >= 3) {
                Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits"))
            } else {
                Intent(Intent.ACTION_DIAL)
            }
            return launchSafeIntent(
                dialIntent,
                successMessage = if (digits.length >= 3) "Opened Dialer for $digits. Tap call to confirm." else "Phone Dialer opened.",
                failureMessage = "Dialer app not available.",
            )
        }

        // 14. Alarm
        if (lower.contains("alarm")) {
            return openAlarmIntent(lower)
        }

        // 15. Open website URL
        if (lower.contains("http://") || lower.contains("https://") ||
            (lower.contains(".com") || lower.contains(".in") || lower.contains(".org")) &&
            (lower.contains("open") || lower.contains("kholo"))
        ) {
            val urlToken = text.split(" ").firstOrNull {
                it.contains(".") && !it.endsWith(".")
            }
            if (!urlToken.isNullOrBlank()) {
                val fullUrl = if (urlToken.startsWith("http")) urlToken else "https://$urlToken"
                return launchSafeIntent(
                    Intent(Intent.ACTION_VIEW, Uri.parse(fullUrl)),
                    successMessage = "Opening $fullUrl",
                    failureMessage = "No browser found to open $fullUrl.",
                    agentId = AgentId.WEB_RESEARCH,
                )
            }
        }

        // 16. Launch installed app by name ("WhatsApp kholo", "Open Chrome", "Calculator start karo")
        if (lower.contains("kholo") || lower.contains("open ") || lower.contains("launch ") || lower.contains("start ")) {
            val appQuery = extractSearchTerm(
                text,
                listOf("sara", "please", "app", "kholo", "khol", "open", "launch", "start", "karo", "do"),
            )
            if (appQuery.isNotBlank()) {
                return launchInstalledApp(appQuery)
            }
        }

        return LocalExecutionResult(handled = false, message = "")
    }

    private fun uninstallInstalledApp(appQuery: String): LocalExecutionResult {
        if (appQuery.isBlank()) {
            return launchSafeIntent(
                Intent(Settings.ACTION_APPLICATION_SETTINGS),
                successMessage = "Opened Apps Settings. Choose the app you want to uninstall.",
                failureMessage = "Could not open Apps Settings.",
            )
        }
        val pm = appContext.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        val apps = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
        val normalizedQuery = appQuery.trim().lowercase()
        val match = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == normalizedQuery }
            ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().startsWith(normalizedQuery) }
            ?: apps.firstOrNull { resolveInfo ->
                val label = resolveInfo.loadLabel(pm).toString().lowercase()
                label.contains(normalizedQuery) || normalizedQuery.contains(label)
            }
        if (match == null) {
            return LocalExecutionResult(
                handled = true,
                message = "\"$appQuery\" device par installed launchable apps mein nahi mila. Apps Settings se check kar sakte hain.",
                agentId = AgentId.PHONE_CONTROL,
                isError = true,
            )
        }
        val packageName = match.activityInfo.packageName
        val label = match.loadLabel(pm).toString()
        if (packageName == appContext.packageName) {
            return LocalExecutionResult(
                handled = true,
                message = "SARA khud ko uninstall nahi karegi. Apps Settings se manage karein.",
                agentId = AgentId.SECURITY,
                isError = true,
            )
        }
        val appFlags = match.activityInfo.applicationInfo?.flags ?: 0
        val isPureSystemApp = (appFlags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
            (appFlags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
        if (isPureSystemApp) {
            return launchSafeIntent(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")),
                successMessage = "$label ($packageName) ek system app hai — normal apps ise remove nahi kar sakti. App Info screen open kar di gayi hai jahan aap Disable check kar sakte hain.",
                failureMessage = "Unable to open App Info for system app $label.",
                agentId = AgentId.SECURITY,
            )
        }
        val deleteIntent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName"))
        return launchSafeIntent(
            deleteIntent,
            successMessage = "Android Uninstall flow started for $label ($packageName).",
            failureMessage = "Unable to start Uninstall flow for $label.",
        )
    }

    private fun listInstalledAppsSummary(): LocalExecutionResult {
        val pm = appContext.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        val apps = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
            .map { it.loadLabel(pm).toString() }
            .distinct()
            .sorted()

        if (apps.isEmpty()) {
            return LocalExecutionResult(
                handled = true,
                message = "No launchable user apps returned by PackageManager.",
                agentId = AgentId.PHONE_CONTROL,
            )
        }
        val preview = apps.take(18).joinToString(", ")
        val suffix = if (apps.size > 18) " ... (+${apps.size - 18} more)" else ""
        return LocalExecutionResult(
            handled = true,
            message = "Installed Launchable Apps (${apps.size}): $preview$suffix.\n\nAndroid privacy blocks silent spying inside other apps, lekin aap kisi bhi app ko launch/uninstall kar sakte hain ya 'Usage settings kholo' bolkar Android App Usage monitor dekh sakte hain.",
            agentId = AgentId.PHONE_CONTROL,
        )
    }

    private fun openUsageAccessSettings(): LocalExecutionResult {
        val usageIntent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        return launchSafeIntent(
            usageIntent,
            successMessage = "Opened Android Usage Access Settings for OS-level app monitoring.",
            failureMessage = "Usage Access Settings unavailable on this device.",
        )
    }

    private fun setFlashlight(turnOn: Boolean): LocalExecutionResult {
        return runCatching {
            val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return LocalExecutionResult(
                handled = true,
                message = "No camera flash hardware detected on this device.",
                isError = true,
            )
            cameraManager.setTorchMode(cameraId, turnOn)
            isTorchCurrentlyOn = turnOn
            LocalExecutionResult(
                handled = true,
                message = if (turnOn) "Flashlight turned ON." else "Flashlight turned OFF.",
            )
        }.getOrElse { e ->
            LocalExecutionResult(
                handled = true,
                message = "Flashlight unavailable: ${e.localizedMessage ?: "hardware error"}",
                isError = true,
            )
        }
    }

    private fun handleMediaControl(lower: String): LocalExecutionResult {
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return LocalExecutionResult(true, "Audio service unavailable.", isError = true)
        val (keyCode, label) = when {
            lower.contains("next") || lower.contains("agla") ->
                KeyEvent.KEYCODE_MEDIA_NEXT to "Skipped to next track."
            lower.contains("previous") || lower.contains("pichhla") ->
                KeyEvent.KEYCODE_MEDIA_PREVIOUS to "Went to previous track."
            lower.contains("stop") || lower.contains("band") ->
                KeyEvent.KEYCODE_MEDIA_STOP to "Stopped media playback."
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE to "Toggled media play/pause."
        }
        return runCatching {
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            LocalExecutionResult(true, label)
        }.getOrElse {
            LocalExecutionResult(true, "Unable to dispatch media control event.", isError = true)
        }
    }

    private fun handleRingerMode(lower: String): LocalExecutionResult {
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return LocalExecutionResult(true, "Audio service unavailable.", isError = true)
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val wantsSilent = lower.contains("silent") || lower.contains("dnd") || lower.contains("do not disturb")
        val wantsVibrate = lower.contains("vibrate")

        if ((wantsSilent || lower.contains("normal") || lower.contains("ring")) &&
            nm != null && !nm.isNotificationPolicyAccessGranted
        ) {
            return launchSafeIntent(
                Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS),
                successMessage = "Silent/DND mode change karne ke liye SARA ko Do Not Disturb access allow karein.",
                failureMessage = "Unable to open Do Not Disturb settings.",
            )
        }
        return runCatching {
            when {
                wantsSilent -> {
                    audioManager.ringerMode = AudioManager.RINGER_MODE_SILENT
                    LocalExecutionResult(true, "Phone Silent mode par set ho gaya hai.")
                }
                wantsVibrate -> {
                    audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                    LocalExecutionResult(true, "Phone Vibrate mode par set ho gaya hai.")
                }
                else -> {
                    audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
                    LocalExecutionResult(true, "Phone Ring/Normal mode par set ho gaya hai.")
                }
            }
        }.getOrElse {
            launchSafeIntent(
                Intent(Settings.ACTION_SOUND_SETTINGS),
                successMessage = "Opened Sound & Ringer Settings.",
                failureMessage = "Unable to change ringer mode.",
            )
        }
    }

    private fun handleVolume(lower: String): LocalExecutionResult {
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return LocalExecutionResult(true, "Audio service unavailable.", isError = true)
        val stream = when {
            lower.contains("ring") || lower.contains("call") -> AudioManager.STREAM_RING
            lower.contains("alarm") -> AudioManager.STREAM_ALARM
            else -> AudioManager.STREAM_MUSIC
        }

        return when {
            lower.contains("mute") || lower.contains("silent") -> {
                audioManager.adjustStreamVolume(
                    stream,
                    AudioManager.ADJUST_MUTE,
                    AudioManager.FLAG_SHOW_UI,
                )
                LocalExecutionResult(true, "Volume muted.")
            }
            lower.contains("unmute") -> {
                audioManager.adjustStreamVolume(
                    stream,
                    AudioManager.ADJUST_UNMUTE,
                    AudioManager.FLAG_SHOW_UI,
                )
                LocalExecutionResult(true, "Volume unmuted.")
            }
            lower.contains("full") || lower.contains("max") -> {
                val max = audioManager.getStreamMaxVolume(stream)
                audioManager.setStreamVolume(stream, max, AudioManager.FLAG_SHOW_UI)
                LocalExecutionResult(true, "Volume set to maximum.")
            }
            lower.contains("down") || lower.contains("kam") || lower.contains("low") || lower.contains("decrease") -> {
                audioManager.adjustStreamVolume(
                    stream,
                    AudioManager.ADJUST_LOWER,
                    AudioManager.FLAG_SHOW_UI,
                )
                LocalExecutionResult(true, "Media volume lowered.")
            }
            else -> {
                audioManager.adjustStreamVolume(
                    stream,
                    AudioManager.ADJUST_RAISE,
                    AudioManager.FLAG_SHOW_UI,
                )
                LocalExecutionResult(true, "Media volume raised.")
            }
        }
    }

    private fun openPlayStore(query: String): LocalExecutionResult {
        if (query.isBlank()) {
            val intent = appContext.packageManager.getLaunchIntentForPackage("com.android.vending")
                ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store"))
            return launchSafeIntent(
                intent,
                successMessage = "Play Store opened.",
                failureMessage = "Play Store is not installed on this device.",
            )
        }
        val marketIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("market://search?q=${Uri.encode(query)}"),
        )
        val result = launchSafeIntent(
            marketIntent,
            successMessage = "Opened Play Store for \"$query\". Tap Install on Play Store to download safely.",
            failureMessage = "",
        )
        if (!result.isError) return result

        return launchSafeIntent(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/search?q=${Uri.encode(query)}&c=apps")),
            successMessage = "Opened Play Store web search for \"$query\".",
            failureMessage = "Unable to open Play Store or browser.",
        )
    }

    private fun openYouTube(query: String): LocalExecutionResult {
        if (query.isBlank()) {
            val ytIntent = appContext.packageManager.getLaunchIntentForPackage("com.google.android.youtube")
                ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com"))
            return launchSafeIntent(
                ytIntent,
                successMessage = "YouTube opened.",
                failureMessage = "Unable to open YouTube.",
                agentId = AgentId.WEB_RESEARCH,
            )
        }
        val url = "https://www.youtube.com/results?search_query=${Uri.encode(query)}"
        return launchSafeIntent(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)),
            successMessage = "Searching YouTube for \"$query\".",
            failureMessage = "No app found to open YouTube search.",
            agentId = AgentId.WEB_RESEARCH,
        )
    }

    fun openWebSearch(query: String): LocalExecutionResult {
        val searchIntent = Intent(Intent.ACTION_WEB_SEARCH).apply {
            putExtra("query", query)
        }
        val direct = launchSafeIntent(
            searchIntent,
            successMessage = "Searching Google for \"$query\".",
            failureMessage = "",
            agentId = AgentId.WEB_RESEARCH,
        )
        if (!direct.isError) return direct

        return launchSafeIntent(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=${Uri.encode(query)}")),
            successMessage = "Opened browser search for \"$query\".",
            failureMessage = "No browser available for web search.",
            agentId = AgentId.WEB_RESEARCH,
        )
    }

    private fun openSettingsShortcut(lower: String): LocalExecutionResult {
        val (action, label) = when {
            lower.contains("wifi") || lower.contains("wi-fi") -> Settings.ACTION_WIFI_SETTINGS to "Wi-Fi Settings"
            lower.contains("bluetooth") -> Settings.ACTION_BLUETOOTH_SETTINGS to "Bluetooth Settings"
            lower.contains("mobile data") || lower.contains("network") || lower.contains("hotspot") || lower.contains("sim") ->
                Settings.ACTION_WIRELESS_SETTINGS to "Network & Hotspot Settings"
            lower.contains("airplane") -> Settings.ACTION_AIRPLANE_MODE_SETTINGS to "Airplane Mode Settings"
            lower.contains("display") || lower.contains("brightness") -> Settings.ACTION_DISPLAY_SETTINGS to "Display & Brightness Settings"
            lower.contains("battery") -> Settings.ACTION_BATTERY_SAVER_SETTINGS to "Battery Settings"
            lower.contains("sound") || lower.contains("volume") || lower.contains("dnd") ->
                Settings.ACTION_SOUND_SETTINGS to "Sound & Volume Settings"
            lower.contains("storage") -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS to "Storage Settings"
            lower.contains("location") || lower.contains("gps") -> Settings.ACTION_LOCATION_SOURCE_SETTINGS to "Location Settings"
            lower.contains("security") || lower.contains("lock") || lower.contains("fingerprint") ->
                Settings.ACTION_SECURITY_SETTINGS to "Security & Lock Screen Settings"
            lower.contains("privacy") -> Settings.ACTION_PRIVACY_SETTINGS to "Privacy Settings"
            lower.contains("usage") || lower.contains("monitor") ->
                Settings.ACTION_USAGE_ACCESS_SETTINGS to "Usage Access Settings"
            lower.contains("app") -> Settings.ACTION_APPLICATION_SETTINGS to "Installed Apps Settings"
            lower.contains("accessibility") -> Settings.ACTION_ACCESSIBILITY_SETTINGS to "Accessibility Settings"
            lower.contains("developer") -> Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS to "Developer Options"
            lower.contains("date") || lower.contains("time") -> Settings.ACTION_DATE_SETTINGS to "Date & Time Settings"
            lower.contains("language") -> Settings.ACTION_LOCALE_SETTINGS to "Language Settings"
            lower.contains("about") -> Settings.ACTION_DEVICE_INFO_SETTINGS to "About Phone"
            lower.contains("notification") -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Settings.ACTION_APP_NOTIFICATION_SETTINGS to "Notification Settings"
            } else {
                Settings.ACTION_SETTINGS to "Android Settings"
            }
            else -> Settings.ACTION_SETTINGS to "Android Settings"
        }
        val intent = Intent(action).apply {
            if (action == Settings.ACTION_APP_NOTIFICATION_SETTINGS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                putExtra(Settings.EXTRA_APP_PACKAGE, appContext.packageName)
            }
        }
        return launchSafeIntent(
            intent,
            successMessage = "Opened $label.",
            failureMessage = "Unable to open $label on this Android build.",
        )
    }

    private fun openAlarmIntent(lower: String): LocalExecutionResult {
        val numbers = Regex("\\d+").findAll(lower).map { it.value.toInt() }.toList()
        val hour = numbers.getOrNull(0)?.coerceIn(0, 23)
        val minute = numbers.getOrNull(1)?.coerceIn(0, 59) ?: 0

        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            if (hour != null) {
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
            }
            putExtra(AlarmClock.EXTRA_MESSAGE, "SARA Alarm")
        }
        return launchSafeIntent(
            intent,
            successMessage = if (hour != null) {
                "Opened Clock to set alarm for %02d:%02d.".format(hour, minute)
            } else {
                "Opened Clock to set your alarm."
            },
            failureMessage = "No Clock/Alarm app found on this device.",
            agentId = AgentId.PERSONAL_ASSISTANT,
        )
    }

    private fun launchInstalledApp(appQuery: String): LocalExecutionResult {
        val pm = appContext.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val apps = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
        val normalizedQuery = appQuery.trim().lowercase()

        val match = apps.firstOrNull { resolveInfo ->
            val label = resolveInfo.loadLabel(pm).toString().lowercase()
            label == normalizedQuery || label.contains(normalizedQuery) || normalizedQuery.contains(label)
        }

        if (match == null) {
            return LocalExecutionResult(handled = false, message = "")
        }

        val packageName = match.activityInfo.packageName
        val appLabel = match.loadLabel(pm).toString()
        val launchIntent = pm.getLaunchIntentForPackage(packageName)
            ?: return LocalExecutionResult(
                handled = true,
                message = "$appLabel cannot be launched directly.",
                isError = true,
            )

        return launchSafeIntent(
            launchIntent,
            successMessage = "Opened $appLabel.",
            failureMessage = "Failed to launch $appLabel.",
        )
    }

    private fun launchSafeIntent(
        intent: Intent,
        successMessage: String,
        failureMessage: String,
        agentId: AgentId = AgentId.PHONE_CONTROL,
    ): LocalExecutionResult {
        return runCatching {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
            LocalExecutionResult(handled = true, message = successMessage, agentId = agentId)
        }.getOrElse {
            LocalExecutionResult(
                handled = true,
                message = failureMessage.ifBlank { "No compatible app found for this action." },
                agentId = agentId,
                isError = true,
            )
        }
    }

    private fun extractSearchTerm(raw: String, stopTokens: List<String>): String {
        var cleaned = raw.trim()
        stopTokens.sortedByDescending { it.length }.forEach { token ->
            cleaned = cleaned.replace(Regex("(?i)\\b${Regex.escape(token)}\\b"), " ")
        }
        return cleaned.replace(Regex("\\s+"), " ").trim(' ', ',', '.', '?', '!')
    }
}
