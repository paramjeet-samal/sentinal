package com.sentinel.antitheft

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.sentinel.antitheft.ui.navigation.SentinelRoute
import com.sentinel.antitheft.ui.navigation.SentinelTopDestination
import com.sentinel.antitheft.ui.screens.ActivityLogScreen
import com.sentinel.antitheft.ui.screens.DashboardScreen
import com.sentinel.antitheft.ui.screens.SecuritySettingsScreen
import com.sentinel.antitheft.ui.screens.SetupScreen
import com.sentinel.antitheft.ui.screens.SplashScreen
import com.sentinel.antitheft.ui.theme.SentinelCyan
import com.sentinel.antitheft.ui.theme.SentinelCyanContainer
import com.sentinel.antitheft.ui.theme.SentinelObsidian
import com.sentinel.antitheft.ui.theme.SentinelSurface
import com.sentinel.antitheft.ui.theme.SentinelTextMuted
import com.sentinel.antitheft.ui.theme.SentinelTheme
import com.sentinel.antitheft.ui.viewmodel.SentinelViewModel
import kotlinx.coroutines.flow.collectLatest

class MainActivity : ComponentActivity() {

    private val viewModel: SentinelViewModel by viewModels {
        val app = application as SentinelApplication
        SentinelViewModel.provideFactory(app.container.repository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleOAuthIntentIfPresent(intent)

        setContent {
            SentinelTheme {
                SentinelAppShell(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshSystemStatus()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOAuthIntentIfPresent(intent)
    }

    private fun handleOAuthIntentIfPresent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "com.sentinel.antitheft" && data.path == "/oauth2redirect") {
            viewModel.handleOAuthRedirect(data)
        }
    }
}

@Composable
fun SentinelAppShell(viewModel: SentinelViewModel) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val allEvents by viewModel.allEvents.collectAsStateWithLifecycle()
    val recentEvents by viewModel.recentEvents.collectAsStateWithLifecycle()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isSplash = currentDestination?.hasRoute<SentinelRoute.Splash>() ?: true

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collectLatest { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    fun navigateTopLevel(route: SentinelRoute) {
        navController.navigate(route) {
            popUpTo(SentinelRoute.Dashboard) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp && !isSplash

        Scaffold(
            containerColor = SentinelObsidian,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!isSplash && !useNavigationRail) {
                    NavigationBar(
                        containerColor = SentinelSurface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        SentinelTopDestination.entries.forEach { dest ->
                            val selected = currentDestination?.hasRoute(dest.route::class) == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = SentinelCyan,
                                    selectedTextColor = SentinelCyan,
                                    indicatorColor = SentinelCyanContainer,
                                    unselectedIconColor = SentinelTextMuted,
                                    unselectedTextColor = SentinelTextMuted
                                ),
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = SentinelSurface,
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        SentinelTopDestination.entries.forEach { dest ->
                            val selected = currentDestination?.hasRoute(dest.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = SentinelCyan,
                                    selectedTextColor = SentinelCyan,
                                    indicatorColor = SentinelCyanContainer,
                                    unselectedIconColor = SentinelTextMuted,
                                    unselectedTextColor = SentinelTextMuted
                                ),
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = SentinelRoute.Splash
                    ) {
                        composable<SentinelRoute.Splash> {
                            SplashScreen(
                                onFinished = {
                                    navController.navigate(SentinelRoute.Dashboard) {
                                        popUpTo(SentinelRoute.Splash) { inclusive = true }
                                    }
                                }
                            )
                        }

                        composable<SentinelRoute.Dashboard> {
                            DashboardScreen(
                                uiState = uiState,
                                recentEvents = recentEvents,
                                viewModel = viewModel,
                                onNavigateToSetup = { navigateTopLevel(SentinelRoute.Setup) },
                                onNavigateToSettings = { navigateTopLevel(SentinelRoute.Settings) },
                                onNavigateToLog = { navigateTopLevel(SentinelRoute.ActivityLog) }
                            )
                        }

                        composable<SentinelRoute.Setup> {
                            SetupScreen(
                                uiState = uiState,
                                viewModel = viewModel
                            )
                        }

                        composable<SentinelRoute.Settings> {
                            SecuritySettingsScreen(
                                uiState = uiState,
                                viewModel = viewModel
                            )
                        }

                        composable<SentinelRoute.ActivityLog> {
                            ActivityLogScreen(
                                uiState = uiState,
                                events = allEvents,
                                viewModel = viewModel
                            )
                        }
                    }
                }
            }
        }
    }
}
