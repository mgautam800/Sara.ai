package com.example.core.engine

import com.example.core.model.LanguageMode
import com.example.core.model.SystemTelemetry
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToLong

data class OfflineMemoryItem(
    val title: String,
    val content: String,
    val category: String = "GENERAL",
)

data class OfflineBrainReply(
    val text: String,
    val shouldQueueForOnlineSync: Boolean = false,
)

/**
 * Pure Kotlin inbuilt offline intelligence engine so SARA responds immediately and
 * speaks helpful Hindi/Hinglish/English answers even without internet or an external :8080 server.
 */
class OfflineHybridBrain {

    /**
     * Zero-latency (<5ms) instant response path for deterministic personal queries
     * (math, percentage, conversions, time/date, battery, greetings, saved memories, help)
     * so SARA replies & speaks immediately in BOTH Online and Offline mode without waiting on servers.
     */
    fun tryFastInstantReply(
        rawPrompt: String,
        languageMode: LanguageMode,
        telemetry: SystemTelemetry? = null,
        memories: List<OfflineMemoryItem> = emptyList(),
    ): String? {
        val outcome = generateReply(
            rawPrompt = rawPrompt,
            languageMode = languageMode,
            telemetry = telemetry,
            memories = memories,
            cloudFallbackNote = false,
        )
        return if (!outcome.shouldQueueForOnlineSync) outcome.text else null
    }

    fun generateReply(
        rawPrompt: String,
        languageMode: LanguageMode,
        telemetry: SystemTelemetry? = null,
        memories: List<OfflineMemoryItem> = emptyList(),
        cloudFallbackNote: Boolean = false,
    ): OfflineBrainReply {
        val prompt = rawPrompt.trim()
        val lower = prompt.lowercase(Locale.ROOT)
        val prefix = if (cloudFallbackNote) {
            when (languageMode) {
                LanguageMode.HINDI -> "[ऑफ़लाइन हाइब्रिड मोड] "
                LanguageMode.ENGLISH -> "[Offline Hybrid Mode] "
                else -> "[Offline Hybrid] "
            }
        } else {
            ""
        }

        // 1. Safe Math & Percentage Evaluator
        evaluatePercentage(lower)?.let { pctAns ->
            return OfflineBrainReply(text = "$prefix$pctAns", shouldQueueForOnlineSync = false)
        }
        extractMathExpression(prompt)?.let { expr ->
            evaluateMathSafely(expr)?.let { result ->
                val formatted = formatNumber(result)
                val msg = when (languageMode) {
                    LanguageMode.HINDI -> "$expr का उत्तर $formatted है।"
                    LanguageMode.ENGLISH -> "$expr equals $formatted."
                    else -> "$expr ka jawab $formatted hai."
                }
                return OfflineBrainReply(text = "$prefix$msg", shouldQueueForOnlineSync = false)
            }
        }

        // 2. Unit conversions (km/m, kg/g, C/F, GB/MB)
        tryUnitConversion(lower, languageMode)?.let { conv ->
            return OfflineBrainReply(text = "$prefix$conv", shouldQueueForOnlineSync = false)
        }

        // 3. Date, Time & Day of week
        if (containsAny(lower, "time", "samay", "baje", "date", "tarikh", "aaj", "din", "today")) {
            val now = Calendar.getInstance()
            val timeStr = SimpleDateFormat("hh:mm a", Locale.US).format(now.time)
            val dateStr = SimpleDateFormat("dd MMM yyyy, EEEE", Locale.US).format(now.time)
            val msg = when (languageMode) {
                LanguageMode.HINDI -> "अभी समय $timeStr है और आज $dateStr है।"
                LanguageMode.ENGLISH -> "Current time is $timeStr, and today is $dateStr."
                else -> "Abhi samay $timeStr hai aur aaj $dateStr hai."
            }
            return OfflineBrainReply(text = "$prefix$msg", shouldQueueForOnlineSync = false)
        }

        // 4. Battery & Device Telemetry
        if (containsAny(lower, "battery", "charge", "charging") && telemetry != null) {
            val charging = if (telemetry.isCharging) "charging ON" else "not charging"
            val msg = when (languageMode) {
                LanguageMode.HINDI -> "फ़ोन की बैटरी ${telemetry.batteryPercent}% है (${if (telemetry.isCharging) "चार्जिंग चालू है" else "चार्ज नहीं हो रही"})."
                LanguageMode.ENGLISH -> "Device battery is ${telemetry.batteryPercent}% ($charging)."
                else -> "Device battery ${telemetry.batteryPercent}% hai (${if (telemetry.isCharging) "charging chal rahi hai" else "charging off hai"})."
            }
            return OfflineBrainReply(text = "$prefix$msg", shouldQueueForOnlineSync = false)
        }

        // 5. Personal Memory lookup
        if (memories.isNotEmpty() && containsAny(lower, "memory", "yaad", "note", "saved", "mere notes", "batao")) {
            val queryTokens = lower.split(Regex("\\s+")).filter { it.length >= 3 && it !in STOP_WORDS }
            val matches = if (queryTokens.isEmpty()) {
                memories.take(3)
            } else {
                memories.filter { item ->
                    val hay = "${item.title} ${item.content}".lowercase(Locale.ROOT)
                    queryTokens.any { hay.contains(it) }
                }.ifEmpty { memories.take(2) }
            }
            if (matches.isNotEmpty()) {
                val summary = matches.joinToString("; ") { "${it.title}: ${it.content}" }
                val msg = when (languageMode) {
                    LanguageMode.HINDI -> "आपकी सेव की गई मेमोरी: $summary"
                    LanguageMode.ENGLISH -> "From your saved Memory Vault: $summary"
                    else -> "Aapki saved memory ke mutabik: $summary"
                }
                return OfflineBrainReply(text = "$prefix$msg", shouldQueueForOnlineSync = false)
            }
        }

        // 6. Greetings & Small Talk
        if (isGreeting(lower)) {
            val msg = when (languageMode) {
                LanguageMode.HINDI -> "नमस्ते! मैं SARA हूँ। आपका ऑनलाइन और ऑफ़लाइन सिस्टम दोनों तैयार हैं — बताइए क्या मदद करूँ?"
                LanguageMode.ENGLISH -> "Hello! I am SARA. Both online and offline engines are active and synced. How can I help you?"
                else -> "Namaste! Main SARA hoon. Online aur Offline dono engine sync hokar ready hain — boliye kya kaam karna hai?"
            }
            return OfflineBrainReply(text = "$prefix$msg", shouldQueueForOnlineSync = false)
        }

        // 7. Capabilities & Help
        if (containsAny(lower, "kya kar sakti", "what can you do", "help", "madad", "features", "capabilities")) {
            val msg = when (languageMode) {
                LanguageMode.HINDI ->
                    "मैं आपकी आवाज़ से ऐप्स खोल/अनइंस्टॉल कर सकती हूँ, सेटिंग्स, वाई-फ़ाई, ब्लूटूथ, टॉर्च, कॉल, अलार्म और स्क्रीन कंट्रोल कर सकती हूँ, और ऑनलाइन होने पर जेमिनी AI के साथ हर सवाल का जवाब बोलकर दे सकती हूँ।"
                LanguageMode.ENGLISH ->
                    "I can execute Android commands by voice (open/uninstall apps, settings, Wi-Fi, Bluetooth, torch, alarms, screen automation), do offline math and memory lookup, and sync with Gemini Cloud AI whenever online."
                else ->
                    "Main aapki aawaz se apps khol/uninstall kar sakti hoon, Settings, Wi-Fi, Bluetooth, Torch, Call, Alarm chala sakti hoon, offline math aur notes handle karti hoon, aur internet aate hi Online AI se auto-sync ho jaati hoon."
            }
            return OfflineBrainReply(text = "$prefix$msg", shouldQueueForOnlineSync = false)
        }

        // 8. General open-ended prompt while offline or cloud unreachable -> helpful reply + queue for auto-sync
        val fallbackMsg = when (languageMode) {
            LanguageMode.HINDI ->
                "अभी नेटवर्क या क्लाउड AI उपलब्ध नहीं है, इसलिए मैंने इसे ऑफ़लाइन सिंक कतार में जोड़ दिया है। इंटरनेट जुड़ते ही पूर्ण AI उत्तर सिंक हो जाएगा। तब तक आप सेटिंग्स, ऐप्स, गणित या डिवाइस कमांड चला सकते हैं।"
            LanguageMode.ENGLISH ->
                "Cloud AI is currently unreachable, so I saved \"$prompt\" to the offline-to-online sync queue and will enrich it automatically when internet returns. Local Android commands, calculations, and saved notes continue working seamlessly."
            else ->
                "Offline mode active hai, isliye maine \"$prompt\" ko auto-sync queue mein save kar liya hai. Internet connect hote hi SARA full Cloud AI jawab sync kar degi. Tab tak apps, Settings, math, notes aur device control offline chal rahe hain."
        }
        return OfflineBrainReply(
            text = "$prefix$fallbackMsg",
            shouldQueueForOnlineSync = true,
        )
    }

    private fun isGreeting(lower: String): Boolean {
        val cleaned = lower.replace(Regex("[^a-z0-9\\s\\u0900-\\u097F]"), "").trim()
        return cleaned in GREETINGS ||
            cleaned.startsWith("hello sara") ||
            cleaned.startsWith("hi sara") ||
            cleaned.startsWith("hey sara") ||
            cleaned.startsWith("namaste") ||
            cleaned.contains("kaise ho") ||
            cleaned.contains("how are you")
    }

    private fun containsAny(text: String, vararg keywords: String): Boolean {
        return keywords.any { text.contains(it) }
    }

    private fun evaluatePercentage(lower: String): String? {
        val match = PERCENT_REGEX.find(lower) ?: return null
        val pct = match.groupValues[1].toDoubleOrNull() ?: return null
        val base = match.groupValues[2].toDoubleOrNull() ?: return null
        val ans = (pct / 100.0) * base
        return "${formatNumber(pct)}% of ${formatNumber(base)} = ${formatNumber(ans)}"
    }

    private fun tryUnitConversion(lower: String, languageMode: LanguageMode): String? {
        val match = CONVERSION_REGEX.find(lower) ?: return null
        val amount = match.groupValues[1].toDoubleOrNull() ?: return null
        val from = match.groupValues[2].lowercase(Locale.ROOT)
        val to = match.groupValues[3].lowercase(Locale.ROOT)
        val converted: Pair<Double, String>? = when {
            from == "km" && (to == "m" || to == "meter" || to == "meters") -> (amount * 1000.0) to "meters"
            (from == "m" || from == "meter") && to == "km" -> (amount / 1000.0) to "km"
            from == "km" && (to == "mile" || to == "miles") -> (amount * 0.621371) to "miles"
            (from == "mile" || from == "miles") && to == "km" -> (amount * 1.60934) to "km"
            from == "kg" && (to == "g" || to == "gram" || to == "grams") -> (amount * 1000.0) to "grams"
            (from == "g" || from == "gram") && to == "kg" -> (amount / 1000.0) to "kg"
            from == "gb" && to == "mb" -> (amount * 1024.0) to "MB"
            from == "mb" && to == "gb" -> (amount / 1024.0) to "GB"
            (from == "c" || from == "celsius") && (to == "f" || to == "fahrenheit") -> ((amount * 9.0 / 5.0) + 32.0) to "°F"
            (from == "f" || from == "fahrenheit") && (to == "c" || to == "celsius") -> ((amount - 32.0) * 5.0 / 9.0) to "°C"
            else -> null
        }
        val (value, label) = converted ?: return null
        val formatted = formatNumber(value)
        return when (languageMode) {
            LanguageMode.HINDI -> "${formatNumber(amount)} $from = $formatted $label।"
            LanguageMode.ENGLISH -> "${formatNumber(amount)} $from equals $formatted $label."
            else -> "${formatNumber(amount)} $from = $formatted $label hota hai."
        }
    }

    private fun extractMathExpression(prompt: String): String? {
        val candidate = prompt
            .replace(Regex("(?i)(calculate|calc|solve|kitna hota hai|kitna hoga|batao|what is|=|\\?)"), " ")
            .trim()
        if (candidate.isBlank()) return null
        if (!MATH_EXPR_REGEX.matches(candidate)) return null
        if (!candidate.any { it == '+' || it == '-' || it == '*' || it == '/' }) return null
        return candidate
    }

    internal fun evaluateMathSafely(expr: String): Double? {
        val src = expr.replace(" ", "")
        return runCatching {
            val parser = MathParser(src)
            val res = parser.parseExpr()
            if (parser.isAtEnd() && res.isFinite()) res else null
        }.getOrNull()
    }

    private class MathParser(private val src: String) {
        private var idx = 0

        fun isAtEnd(): Boolean = idx == src.length

        fun parseExpr(): Double {
            var value = parseTerm()
            while (idx < src.length && (src[idx] == '+' || src[idx] == '-')) {
                val op = src[idx++]
                val rhs = parseTerm()
                value = if (op == '+') value + rhs else value - rhs
            }
            return value
        }

        fun parseTerm(): Double {
            var value = parseFactor()
            while (idx < src.length && (src[idx] == '*' || src[idx] == '/')) {
                val op = src[idx++]
                val rhs = parseFactor()
                if (op == '/') {
                    require(rhs != 0.0)
                    value /= rhs
                } else {
                    value *= rhs
                }
            }
            return value
        }

        fun parseFactor(): Double {
            if (idx < src.length && src[idx] == '-') {
                idx++
                return -parseFactor()
            }
            if (idx < src.length && src[idx] == '+') {
                idx++
                return parseFactor()
            }
            if (idx < src.length && src[idx] == '(') {
                idx++
                val inner = parseExpr()
                require(idx < src.length && src[idx] == ')')
                idx++
                return inner
            }
            val start = idx
            while (idx < src.length && (src[idx].isDigit() || src[idx] == '.')) idx++
            require(idx > start)
            return src.substring(start, idx).toDouble()
        }
    }

    private fun formatNumber(value: Double): String {
        val rounded = (value * 1_000_000.0).roundToLong() / 1_000_000.0
        return if (rounded == rounded.toLong().toDouble()) {
            rounded.toLong().toString()
        } else {
            rounded.toString()
        }
    }

    companion object {
        private val GREETINGS = setOf(
            "hi", "hello", "hey", "namaste", "namaskar", "sara", "hey sara",
            "hii", "hlo", "good morning", "good evening", "good afternoon",
        )
        private val STOP_WORDS = setOf("mere", "meri", "mera", "what", "when", "where", "show", "tell", "about", "kya", "hai")
        private val MATH_EXPR_REGEX = Regex("^[0-9+\\-*/().\\s]+$")
        private val PERCENT_REGEX = Regex("(\\d+(?:\\.\\d+)?)\\s*%\\s*(?:of|ka)\\s*(\\d+(?:\\.\\d+)?)")
        private val CONVERSION_REGEX = Regex(
            "(\\d+(?:\\.\\d+)?)\\s*(km|m|meter|meters|mile|miles|kg|g|gram|grams|gb|mb|c|celsius|f|fahrenheit)\\s*(?:to|in|mein)\\s*(km|m|meter|meters|mile|miles|kg|g|gram|grams|gb|mb|c|celsius|f|fahrenheit)\\b",
        )
    }
}
