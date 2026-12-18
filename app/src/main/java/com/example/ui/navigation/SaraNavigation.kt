package com.example.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R

object SaraRoutes {
    const val SPLASH = "splash"
    const val HOME = "home_dashboard"
    const val VOICE_ASSISTANT = "voice_assistant"
    const val LIVE_CONTROL = "live_control"
    const val MEMORY = "personal_memory"
    const val AGENTS = "agent_dashboard"
    const val TASK_HISTORY = "task_history"
    const val SETTINGS = "app_settings"
    const val AI_PROVIDER_SETTINGS = "ai_provider_settings"
    const val PERMISSIONS_DASHBOARD = "permissions_dashboard"
    const val PRIVACY_SECURITY_SETTINGS = "privacy_security_settings"
    const val AGENT_DETAIL = "agent_detail/{agentId}"
    const val DIAGNOSTICS = "diagnostics"
    const val BATTERY_OPTIMIZATION = "battery_optimization"
    const val SCREENSHOT_PERMISSION = "screenshot_permission"
    const val SCREENSHOT_VIEWER = "screenshot_viewer"
    const val WEB_CONSOLE = "web_console"
    const val VISION_CAMERA = "vision_camera"

    fun agentDetail(agentId: String): String = "agent_detail/$agentId"
}

enum class SaraTopLevelDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    HOME(
        route = SaraRoutes.HOME,
        labelRes = R.string.nav_home,
        selectedIcon = Icons.Filled.Memory,
        unselectedIcon = Icons.Outlined.Memory,
        testTag = "nav_home",
    ),
    LIVE(
        route = SaraRoutes.LIVE_CONTROL,
        labelRes = R.string.nav_live,
        selectedIcon = Icons.Filled.Tune,
        unselectedIcon = Icons.Outlined.Tune,
        testTag = "nav_live",
    ),
    MEMORY(
        route = SaraRoutes.MEMORY,
        labelRes = R.string.nav_memory,
        selectedIcon = Icons.Filled.Psychology,
        unselectedIcon = Icons.Outlined.Psychology,
        testTag = "nav_memory",
    ),
    AGENTS(
        route = SaraRoutes.AGENTS,
        labelRes = R.string.nav_agents,
        selectedIcon = Icons.Filled.Hub,
        unselectedIcon = Icons.Outlined.Hub,
        testTag = "nav_agents",
    ),
    SETTINGS(
        route = SaraRoutes.SETTINGS,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_settings",
    ),
}
