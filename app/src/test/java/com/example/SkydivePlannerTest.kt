package com.example

import com.example.core.automation.GlobalActionType
import com.example.core.automation.OverlayBounds
import com.example.core.automation.OverlayNodeCandidate
import com.example.core.automation.PlannedStepAction
import com.example.core.automation.SaraOverlayController
import com.example.core.automation.SecurityApprovalPreferences
import com.example.core.automation.SkydiveActionPlanner
import com.example.core.automation.SkydiveSessionContext
import com.example.core.automation.SwipeDir
import com.example.core.model.AgentId
import com.example.services.AccessibilityEditorAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkydivePlannerTest {

    private val planner = SkydiveActionPlanner()
    private val defaultPrefs = SecurityApprovalPreferences()

    @Test
    fun `youtube play song Hinglish command plans multi-step search and playback`() {
        val plan = planner.tryPlan(
            rawCommand = "Sara YouTube kholo aur Kyunki Tum Hi Ho song play karo",
            prefs = defaultPrefs,
        )

        assertNotNull(plan)
        assertEquals(AgentId.WEB_RESEARCH, plan!!.agentId)
        assertEquals("YouTube", plan.targetAppName)
        assertEquals(SkydiveActionPlanner.PKG_YOUTUBE, plan.targetPackage)
        assertTrue(plan.steps.any { it.action is PlannedStepAction.OpenAppOrUri })
        assertTrue(plan.steps.any { it.action is PlannedStepAction.EnterTextAndSubmit })
        val typed = plan.steps.mapNotNull { it.action as? PlannedStepAction.EnterTextAndSubmit }.first()
        assertEquals("Kyunki Tum Hi Ho", typed.text)
    }

    @Test
    fun `instagram profile command sets context and follow-up opens latest post`() {
        val firstPlan = planner.tryPlan(
            rawCommand = "Instagram kholo aur Salman Khan ki profile open karo",
            prefs = defaultPrefs,
        )

        assertNotNull(firstPlan)
        assertEquals(AgentId.SOCIAL_MEDIA, firstPlan!!.agentId)
        assertEquals("Instagram", firstPlan.nextContext.lastAppDisplayName)
        assertEquals("Salman Khan", firstPlan.nextContext.lastSearchSubject)

        val followUp = planner.tryPlan(
            rawCommand = "Uski latest post kholo",
            prefs = defaultPrefs,
            context = firstPlan.nextContext,
        )
        assertNotNull(followUp)
        assertEquals("Instagram", followUp!!.targetAppName)
        assertTrue(followUp.steps.any { it.action is PlannedStepAction.TapElement })
    }

    @Test
    fun `chrome search command plans browser search and screen summary`() {
        val plan = planner.tryPlan(
            rawCommand = "Chrome kholo aur Android development tutorials search karo aur summarize karo",
            prefs = defaultPrefs,
        )

        assertNotNull(plan)
        assertEquals("Chrome", plan!!.targetAppName)
        assertTrue(
            plan.steps.any {
                val act = it.action
                act is PlannedStepAction.VerifyScreenContent && act.summarizeVisibleScreen
            },
        )
    }

    @Test
    fun `direct navigation gestures plan back home and scroll actions`() {
        val backPlan = planner.tryPlan("Back jao", defaultPrefs)
        assertNotNull(backPlan)
        assertEquals(
            GlobalActionType.BACK,
            (backPlan!!.steps.first().action as PlannedStepAction.GlobalNavAction).actionType,
        )

        val scrollPlan = planner.tryPlan("Neeche scroll karo", defaultPrefs)
        assertNotNull(scrollPlan)
        assertTrue((scrollPlan!!.steps.first().action as PlannedStepAction.ScrollDirection).forward)
    }

    @Test
    fun `sensitive message or purchase command adds approval checkpoint when enabled`() {
        val msgPlan = planner.tryPlan("Send message to Rahul on WhatsApp", defaultPrefs)
        assertNotNull(msgPlan)
        assertTrue(msgPlan!!.steps.any { it.action is PlannedStepAction.SensitiveApprovalCheckpoint })

        val disabledPrefs = defaultPrefs.copy(confirmBeforeMessages = false)
        val whatsappNoGate = planner.tryPlan("Send message to Rahul on WhatsApp", disabledPrefs)
        assertNotNull(whatsappNoGate)
        assertTrue(whatsappNoGate!!.steps.none { it.action is PlannedStepAction.SensitiveApprovalCheckpoint })

        val genericNoGate = planner.tryPlan("Send message to Rahul", disabledPrefs)
        assertNull(genericNoGate)
    }

    @Test
    fun `simple non-skydive query leaves fast intent router path untouched`() {
        val batteryPlan = planner.tryPlan("Battery kitni hai?", defaultPrefs, SkydiveSessionContext())
        assertNull(batteryPlan)
    }

    @Test
    fun `hands free overlay marker commands and directional swipe plan accurately`() {
        val showMarkers = planner.tryPlan("Screen par number dikhao", defaultPrefs)
        assertNotNull(showMarkers)
        assertEquals(
            PlannedStepAction.ToggleScreenMarkers(true),
            showMarkers!!.steps.first().action,
        )

        val tapNum = planner.tryPlan("Number 3 dabao", defaultPrefs)
        assertNotNull(tapNum)
        assertEquals(
            PlannedStepAction.TapMarkerNumber(3),
            tapNum!!.steps.first().action,
        )

        val typeAtNum = planner.tryPlan("Number 2 par Android tutorials likho", defaultPrefs)
        assertNotNull(typeAtNum)
        val typeAction = typeAtNum!!.steps.first().action as PlannedStepAction.EnterTextAtMarker
        assertEquals(2, typeAction.markerNumber)
        assertEquals("Android tutorials", typeAction.text)

        val swipeLeft = planner.tryPlan("Left swipe karo", defaultPrefs)
        assertNotNull(swipeLeft)
        assertEquals(
            PlannedStepAction.SwipeDirection(SwipeDir.LEFT),
            swipeLeft!!.steps.first().action,
        )
    }

    @Test
    fun `overlay controller numbers interactive elements and clears on secure window`() {
        val controller = SaraOverlayController()
        controller.setShowNumberedMarkers(true)
        controller.updateMarkersFromNodes(
            nodes = listOf(
                OverlayNodeCandidate("Search", OverlayBounds(10, 20, 200, 90), clickable = true, editable = true),
                OverlayNodeCandidate("Title", OverlayBounds(10, 100, 300, 140), clickable = false, editable = false),
                OverlayNodeCandidate("Play", OverlayBounds(10, 160, 220, 240), clickable = true, editable = false),
            ),
            isSecuredWindow = false,
        )

        assertEquals(2, controller.state.value.markers.size)
        assertEquals("Search", controller.findMarker(1)?.label)
        assertEquals("Play", controller.findMarker(2)?.label)

        controller.updateMarkersFromNodes(emptyList(), isSecuredWindow = true)
        assertTrue(controller.state.value.isSecuredWindow)
        assertEquals(0, controller.state.value.markers.size)
    }

    @Test
    fun `compound camera open click photo and minimize command plans complete multi-step sequence`() {
        val plan = planner.tryPlan(
            rawCommand = "Pahle camera open kro photo click kro fir camera minimum kro",
            prefs = defaultPrefs,
        )

        assertNotNull(plan)
        assertEquals("Camera", plan!!.targetAppName)
        assertEquals(5, plan.steps.size)

        val openStep = plan.steps[0].action as PlannedStepAction.OpenAppOrUri
        assertEquals(SkydiveActionPlanner.ACTION_STILL_IMAGE_CAMERA, openStep.intentAction)
        assertTrue(plan.steps[1].action is PlannedStepAction.WaitForUi)
        assertTrue(plan.steps[2].action is PlannedStepAction.ClickCameraShutter)
        assertTrue(plan.steps[3].action is PlannedStepAction.WaitForUi)
        val minStep = plan.steps[4].action as PlannedStepAction.MinimizeActiveApp
        assertEquals("Camera", minStep.appName)
    }

    @Test
    fun `any app minimize and compound open then minimize and recents commands plan cleanly`() {
        val standaloneMin = planner.tryPlan("YouTube minimize karo", defaultPrefs)
        assertNotNull(standaloneMin)
        val minAction = standaloneMin!!.steps.first().action as PlannedStepAction.MinimizeActiveApp
        assertEquals("YouTube", minAction.appName)

        val compoundMin = planner.tryPlan("Pahle WhatsApp open karo fir minimize karo", defaultPrefs)
        assertNotNull(compoundMin)
        assertEquals(3, compoundMin!!.steps.size)
        val openApp = compoundMin.steps[0].action as PlannedStepAction.OpenAppOrUri
        assertEquals("com.whatsapp", openApp.packageName)
        assertTrue(compoundMin.steps[2].action is PlannedStepAction.MinimizeActiveApp)

        val recents = planner.tryPlan("Recent apps kholo", defaultPrefs)
        assertNotNull(recents)
        assertEquals(
            GlobalActionType.RECENTS,
            (recents!!.steps.first().action as PlannedStepAction.GlobalNavAction).actionType,
        )
    }

    @Test
    fun `whatsapp multi-step command plans approval checkpoint and recipient search`() {
        val plan = planner.tryPlan(
            rawCommand = "WhatsApp kholo aur Rahul ko message bhejo Hello",
            prefs = defaultPrefs,
        )

        assertNotNull(plan)
        assertEquals("WhatsApp", plan!!.targetAppName)
        assertEquals(SkydiveActionPlanner.PKG_WHATSAPP, plan.targetPackage)
        assertTrue(plan.steps.first().action is PlannedStepAction.SensitiveApprovalCheckpoint)
        assertTrue(plan.steps.any { (it.action as? PlannedStepAction.EnterTextAndSubmit)?.text == "Rahul" })
        assertTrue(plan.steps.any { (it.action as? PlannedStepAction.EnterTextAndSubmit)?.text == "Hello" })
    }

    @Test
    fun `system panels and multi-window global actions plan cleanly`() {
        val notif = planner.tryPlan("Notifications kholo", defaultPrefs)
        assertNotNull(notif)
        assertEquals(
            GlobalActionType.NOTIFICATIONS,
            (notif!!.steps.first().action as PlannedStepAction.GlobalNavAction).actionType,
        )

        val quickSettings = planner.tryPlan("Quick settings kholo", defaultPrefs)
        assertNotNull(quickSettings)
        assertEquals(
            GlobalActionType.QUICK_SETTINGS,
            (quickSettings!!.steps.first().action as PlannedStepAction.GlobalNavAction).actionType,
        )

        val allApps = planner.tryPlan("All apps kholo", defaultPrefs)
        assertNotNull(allApps)
        assertEquals(
            GlobalActionType.ALL_APPS,
            (allApps!!.steps.first().action as PlannedStepAction.GlobalNavAction).actionType,
        )

        val splitScreen = planner.tryPlan("Split screen on karo", defaultPrefs)
        assertNotNull(splitScreen)
        assertEquals(
            GlobalActionType.SPLIT_SCREEN,
            (splitScreen!!.steps.first().action as PlannedStepAction.GlobalNavAction).actionType,
        )
    }

    @Test
    fun `universal voice typing editor commands double tap long press and scroll edge plan accurately`() {
        val dictate = planner.tryPlan("Type hello world", defaultPrefs)
        assertNotNull(dictate)
        val typeStep = dictate!!.steps.first().action as PlannedStepAction.EnterTextAndSubmit
        assertEquals("hello world", typeStep.text)
        assertEquals(null, typeStep.fieldHint)
        assertEquals(false, typeStep.submit)

        val fieldDictate = planner.tryPlan("Search mein Android tablet likho", defaultPrefs)
        assertNotNull(fieldDictate)
        val fieldStep = fieldDictate!!.steps.first().action as PlannedStepAction.EnterTextAndSubmit
        assertEquals("Android tablet", fieldStep.text)
        assertEquals("Search", fieldStep.fieldHint)

        val clearCmd = planner.tryPlan("Clear text", defaultPrefs)
        assertEquals(
            PlannedStepAction.EditorCommand(AccessibilityEditorAction.CLEAR_TEXT),
            clearCmd!!.steps.first().action,
        )

        val pasteCmd = planner.tryPlan("Paste karo", defaultPrefs)
        assertEquals(
            PlannedStepAction.EditorCommand(AccessibilityEditorAction.PASTE),
            pasteCmd!!.steps.first().action,
        )

        val doubleTap = planner.tryPlan("Double tap Settings", defaultPrefs)
        assertEquals(
            PlannedStepAction.DoubleTapElement("Settings"),
            doubleTap!!.steps.first().action,
        )

        val longPress = planner.tryPlan("Long press Wi-Fi", defaultPrefs)
        assertEquals(
            PlannedStepAction.LongPressElement(listOf("Wi-Fi")),
            longPress!!.steps.first().action,
        )

        val scrollBottom = planner.tryPlan("Scroll to bottom", defaultPrefs)
        assertEquals(
            PlannedStepAction.ScrollToEdge(toBottom = true),
            scrollBottom!!.steps.first().action,
        )

        val tabletMarker = planner.tryPlan("Number 30 dabao", defaultPrefs)
        assertEquals(
            PlannedStepAction.TapMarkerNumber(30),
            tabletMarker!!.steps.first().action,
        )
    }
}
