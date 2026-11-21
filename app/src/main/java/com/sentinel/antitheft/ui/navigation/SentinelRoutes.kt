package com.sentinel.antitheft.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.serialization.Serializable

@Serializable
sealed interface SentinelRoute {
    @Serializable
    data object Splash : SentinelRoute

    @Serializable
    data object Dashboard : SentinelRoute

    @Serializable
    data object Setup : SentinelRoute

    @Serializable
    data object Settings : SentinelRoute

    @Serializable
    data object ActivityLog : SentinelRoute
}

enum class SentinelTopDestination(
    val route: SentinelRoute,
    val label: String,
    val testTag: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    DASHBOARD(
        route = SentinelRoute.Dashboard,
        label = "Dashboard",
        testTag = "nav_dashboard",
        selectedIcon = Icons.Filled.Shield,
        unselectedIcon = Icons.Outlined.Shield
    ),
    SETUP(
        route = SentinelRoute.Setup,
        label = "Setup",
        testTag = "nav_setup",
        selectedIcon = Icons.Filled.Build,
        unselectedIcon = Icons.Outlined.Build
    ),
    SETTINGS(
        route = SentinelRoute.Settings,
        label = "Security",
        testTag = "nav_settings",
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings
    ),
    ACTIVITY_LOG(
        route = SentinelRoute.ActivityLog,
        label = "Log",
        testTag = "nav_activity_log",
        selectedIcon = Icons.Filled.History,
        unselectedIcon = Icons.Outlined.History
    )
}
