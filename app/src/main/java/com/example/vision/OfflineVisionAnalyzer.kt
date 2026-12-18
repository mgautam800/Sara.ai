package com.example.vision

import android.graphics.Bitmap
import android.media.FaceDetector
import com.example.core.model.LanguageMode
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class OfflineVisionSnapshot(
    val lightingLabel: String,
    val averageLuminance: Int,
    val dominantColors: List<String>,
    val edgeSharpnessScore: Int,
    val likelyContainsDocumentOrText: Boolean,
    val faceCount: Int,
    val isFrontCamera: Boolean,
    val capturedAtMs: Long = System.currentTimeMillis(),
) {
    fun shortTelemetryLine(): String {
        val lens = if (isFrontCamera) "Front" else "Back"
        val colors = if (dominantColors.isEmpty()) "Neutral" else dominantColors.joinToString(", ")
        val facePart = if (faceCount > 0) " • Faces: $faceCount" else ""
        val docPart = if (likelyContainsDocumentOrText) " • High Text/Object Detail" else ""
        return "$lens Cam • $lightingLabel • Colors: $colors$facePart$docPart"
    }
}

class OfflineVisionAnalyzer {

    fun analyzeBitmap(
        bitmap: Bitmap,
        languageMode: LanguageMode,
        isFrontCamera: Boolean = false,
    ): OfflineVisionSnapshot {
        val targetW = 128
        val targetH = ((bitmap.height.toFloat() / bitmap.width.coerceAtLeast(1)) * targetW)
            .toInt()
            .coerceIn(48, 160)
        val scaled = if (bitmap.width == targetW && bitmap.height == targetH) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        }
        val pixels = IntArray(scaled.width * scaled.height)
        scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)

        val faces = detectFacesSafe(bitmap)
        if (scaled !== bitmap) {
            scaled.recycle()
        }

        return analyzeRgbPixels(
            argbPixels = pixels,
            width = targetW,
            height = targetH,
            languageMode = languageMode,
            faceCount = faces,
            isFrontCamera = isFrontCamera,
        )
    }

    fun analyzeRgbPixels(
        argbPixels: IntArray,
        width: Int,
        height: Int,
        @Suppress("UNUSED_PARAMETER") languageMode: LanguageMode,
        faceCount: Int = 0,
        isFrontCamera: Boolean = false,
    ): OfflineVisionSnapshot {
        if (argbPixels.isEmpty() || width <= 0 || height <= 0) {
            return OfflineVisionSnapshot(
                lightingLabel = "Unknown Lighting",
                averageLuminance = 0,
                dominantColors = emptyList(),
                edgeSharpnessScore = 0,
                likelyContainsDocumentOrText = false,
                faceCount = faceCount,
                isFrontCamera = isFrontCamera,
            )
        }

        var luminanceSum = 0L
        val colorBuckets = LinkedHashMap<String, Int>()
        var edgeSum = 0L
        var edgeSamples = 0

        val total = min(argbPixels.size, width * height)
        for (i in 0 until total) {
            val px = argbPixels[i]
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF

            val lum = (0.299f * r + 0.587f * g + 0.114f * b).toInt()
            luminanceSum += lum

            val colorName = classifyColorName(r, g, b)
            colorBuckets[colorName] = (colorBuckets[colorName] ?: 0) + 1

            val x = i % width
            val y = i / width
            if (x > 0 && y > 0 && i - 1 >= 0 && i - width >= 0) {
                val left = argbPixels[i - 1]
                val up = argbPixels[i - width]
                val leftLum = (((left shr 16) and 0xFF) * 30 + ((left shr 8) and 0xFF) * 59 + (left and 0xFF) * 11) / 100
                val upLum = (((up shr 16) and 0xFF) * 30 + ((up shr 8) and 0xFF) * 59 + (up and 0xFF) * 11) / 100
                edgeSum += abs(lum - leftLum) + abs(lum - upLum)
                edgeSamples++
            }
        }

        val avgLum = (luminanceSum / total).toInt().coerceIn(0, 255)
        val lighting = when {
            avgLum < 38 -> "Dark"
            avgLum < 88 -> "Dim"
            avgLum < 185 -> "Good Lighting"
            else -> "Bright"
        }

        val sortedColors = colorBuckets.entries
            .sortedByDescending { it.value }
            .filter { it.value * 100 / total >= 7 }
            .take(3)
            .map { it.key }
            .ifEmpty {
                colorBuckets.entries.maxByOrNull { it.value }?.let { listOf(it.key) } ?: emptyList()
            }

        val edgeAvg = if (edgeSamples > 0) (edgeSum / edgeSamples).toInt() else 0
        val sharpnessScore = (edgeAvg * 100 / 90).coerceIn(0, 100)
        val likelyTextOrEdges = sharpnessScore >= 24 && avgLum >= 45

        return OfflineVisionSnapshot(
            lightingLabel = lighting,
            averageLuminance = avgLum,
            dominantColors = sortedColors,
            edgeSharpnessScore = sharpnessScore,
            likelyContainsDocumentOrText = likelyTextOrEdges,
            faceCount = faceCount,
            isFrontCamera = isFrontCamera,
        )
    }

    fun formatOfflineAnswer(
        question: String,
        snapshot: OfflineVisionSnapshot,
        languageMode: LanguageMode,
        offlineReasonNote: Boolean,
    ): String {
        val lens = if (snapshot.isFrontCamera) "Front Camera" else "Back Camera"
        val colorsText = if (snapshot.dominantColors.isEmpty()) "Mixed" else snapshot.dominantColors.joinToString(", ")
        val lowerQ = question.lowercase()

        return when (languageMode) {
            LanguageMode.ENGLISH -> buildString {
                append("Live $lens check (Offline Vision): Lighting is ${snapshot.lightingLabel} (${snapshot.averageLuminance}/255), ")
                append("main colors visible are $colorsText, edge/detail clarity is ${snapshot.edgeSharpnessScore}%")
                if (snapshot.faceCount > 0) {
                    append(", and ${snapshot.faceCount} face(s) are detected")
                }
                if (snapshot.likelyContainsDocumentOrText) {
                    append(". Sharp high-contrast shapes or text edges are visible in front of the lens")
                }
                append(".")
                if (lowerQ.contains("mobile") || lowerQ.contains("model") || lowerQ.contains("price") ||
                    lowerQ.contains("likha") || lowerQ.contains("read") || lowerQ.contains("translate")
                ) {
                    append(" Exact object/device model, OCR text reading, and translation need an online Gemini Vision connection so I don't guess incorrectly.")
                } else if (offlineReasonNote) {
                    append(" Connect to internet for full AI object identification, OCR, and detailed Q&A.")
                }
            }
            LanguageMode.HINDI -> buildString {
                append("$lens लाइव व्यू (ऑफ़लाइन विज़न): रोशनी ${snapshot.lightingLabel} है, मुख्य रंग $colorsText दिख रहे हैं, ")
                append("और क्लैरिटी ${snapshot.edgeSharpnessScore}% है।")
                if (snapshot.faceCount > 0) {
                    append(" कैमरे के सामने ${snapshot.faceCount} चेहरा/चेहरे दिख रहे हैं।")
                }
                if (snapshot.likelyContainsDocumentOrText) {
                    append(" सामने तेज़ किनारे या लिखा हुआ कंटेंट/ऑब्जेक्ट मौजूद होने के संकेत हैं।")
                }
                if (offlineReasonNote) {
                    append(" सही ऑब्जेक्ट पहचान, मोबाइल मॉडल, टेक्स्ट पढ़ने और ट्रांसलेशन के लिए इंटरनेट ऑन होने पर ऑनलाइन विज़न अपने-आप काम करेगा।")
                }
            }
            LanguageMode.HINGLISH, LanguageMode.AUTO -> buildString {
                append("$lens live view (Offline Vision): Lighting ${snapshot.lightingLabel} (${snapshot.averageLuminance}/255) hai, ")
                append("saamne mukhya colors $colorsText dikh rahe hain, aur detail clarity ${snapshot.edgeSharpnessScore}% hai.")
                if (snapshot.faceCount > 0) {
                    append(" Camera ke saamne ${snapshot.faceCount} face(s) detect hue hain.")
                }
                if (snapshot.likelyContainsDocumentOrText) {
                    append(" Frame mein sharp edges / document ya clear object details dikh rahe hain.")
                }
                if (offlineReasonNote) {
                    append(" Exact object/mobile ki pehchan, text padhna (OCR), aur translation ke liye internet connect hote hi Cloud AI Vision detail mein batayega — main bina pakki jaankari ke andaza nahi lagaungi.")
                }
            }
        }
    }

    private fun detectFacesSafe(bitmap: Bitmap): Int {
        return runCatching {
            val w = (bitmap.width.coerceAtMost(320) / 2) * 2
            val h = ((bitmap.height.toFloat() / bitmap.width.coerceAtLeast(1)) * w).toInt().coerceAtLeast(32)
            if (w < 16 || h < 16) return 0
            val rgb565 = Bitmap.createScaledBitmap(bitmap, w, h, true).copy(Bitmap.Config.RGB_565, false)
            val detector = FaceDetector(rgb565.width, rgb565.height, 4)
            val faces = arrayOfNulls<FaceDetector.Face>(4)
            val found = detector.findFaces(rgb565, faces)
            rgb565.recycle()
            found
        }.getOrDefault(0)
    }

    private fun classifyColorName(r: Int, g: Int, b: Int): String {
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC

        if (maxC < 48) return "Black"
        if (minC > 205 && delta < 30) return "White"
        if (delta < 24) return "Gray"

        val hue = when (maxC) {
            r -> 60f * (((g - b).toFloat() / delta) % 6f)
            g -> 60f * (((b - r).toFloat() / delta) + 2f)
            else -> 60f * (((r - g).toFloat() / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }

        return when {
            hue < 18f || hue >= 340f -> "Red"
            hue < 45f -> "Orange"
            hue < 72f -> "Yellow"
            hue < 162f -> "Green"
            hue < 200f -> "Cyan"
            hue < 260f -> "Blue"
            hue < 305f -> "Purple"
            else -> "Pink"
        }
    }
}
