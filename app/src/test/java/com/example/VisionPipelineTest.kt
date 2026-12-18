package com.example

import com.example.core.engine.CameraVisionSubAction
import com.example.core.engine.CommandClassifier
import com.example.core.engine.CommandIntentType
import com.example.core.model.LanguageMode
import com.example.vision.OfflineVisionAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VisionPipelineTest {

    private val analyzer = OfflineVisionAnalyzer()
    private val classifier = CommandClassifier()

    @Test
    fun `offline vision analyzer detects bright red scene accurately`() {
        val width = 32
        val height = 32
        val redPixel = (0xFF shl 24) or (235 shl 16) or (25 shl 8) or 25
        val pixels = IntArray(width * height) { redPixel }

        val snap = analyzer.analyzeRgbPixels(
            argbPixels = pixels,
            width = width,
            height = height,
            languageMode = LanguageMode.HINGLISH,
            isFrontCamera = false,
        )

        assertTrue(snap.dominantColors.contains("Red"))
        assertFalse(snap.isFrontCamera)
        assertTrue(snap.averageLuminance > 60)
    }

    @Test
    fun `offline vision analyzer flags dark scene and high contrast edges`() {
        val width = 32
        val height = 32
        val darkPixels = IntArray(width * height) { 0xFF0A0A0A.toInt() }
        val darkSnap = analyzer.analyzeRgbPixels(darkPixels, width, height, LanguageMode.ENGLISH)
        assertEquals("Dark", darkSnap.lightingLabel)

        val checkerboard = IntArray(width * height) { idx ->
            val x = idx % width
            val y = idx / width
            if ((x + y) % 2 == 0) 0xFFFFFFFF.toInt() else 0xFF101010.toInt()
        }
        val textLikeSnap = analyzer.analyzeRgbPixels(checkerboard, width, height, LanguageMode.ENGLISH)
        assertTrue(textLikeSnap.edgeSharpnessScore >= 24)
        assertTrue(textLikeSnap.likelyContainsDocumentOrText)
    }

    @Test
    fun `classifier routes Sara live, front, back, background, stop, and scene Q&A to CAMERA_VISION`() {
        val openLive = classifier.classify("Sara camera on karo")
        assertEquals(CommandIntentType.CAMERA_VISION, openLive.intentType)
        assertEquals(CameraVisionSubAction.OPEN_LIVE, openLive.cameraVisionSubAction)

        val openFront = classifier.classify("Front camera kholo")
        assertEquals(CommandIntentType.CAMERA_VISION, openFront.intentType)
        assertEquals(CameraVisionSubAction.OPEN_FRONT, openFront.cameraVisionSubAction)

        val openBack = classifier.classify("Back camera on karo")
        assertEquals(CommandIntentType.CAMERA_VISION, openBack.intentType)
        assertEquals(CameraVisionSubAction.OPEN_BACK, openBack.cameraVisionSubAction)

        val startBg = classifier.classify("Sara background camera chalu karo")
        assertEquals(CommandIntentType.CAMERA_VISION, startBg.intentType)
        assertEquals(CameraVisionSubAction.START_BACKGROUND, startBg.cameraVisionSubAction)

        val stopCam = classifier.classify("Sara camera band karo")
        assertEquals(CommandIntentType.CAMERA_VISION, stopCam.intentType)
        assertEquals(CameraVisionSubAction.STOP_CAMERA, stopCam.cameraVisionSubAction)

        val askScene = classifier.classify("Sara mere saamne kya dikhai de raha hai?")
        assertEquals(CommandIntentType.CAMERA_VISION, askScene.intentType)
        assertEquals(CameraVisionSubAction.ASK_SCENE, askScene.cameraVisionSubAction)

        val mobileInfo = classifier.classify("Is mobile ki jaankari do")
        assertEquals(CommandIntentType.CAMERA_VISION, mobileInfo.intentType)
        assertEquals(CameraVisionSubAction.ASK_SCENE, mobileInfo.cameraVisionSubAction)
    }

    @Test
    fun `classifier keeps system photo click separate from AI vision`() {
        val photoClick = classifier.classify("System camera kholo")
        assertEquals(CommandIntentType.PHONE_CONTROL, photoClick.intentType)
    }
}
