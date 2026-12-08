package com.pocketllm.app.nav

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.pocketllm.app.ui.benchmarks.BenchmarksScreen
import com.pocketllm.app.ui.chat.ChatScreen
import com.pocketllm.app.ui.history.HistoryScreen
import com.pocketllm.app.ui.models.ModelsScreen
import com.pocketllm.app.ui.settings.PrivacyScreen
import com.pocketllm.app.ui.settings.SettingsScreen
import com.pocketllm.app.ui.settings.StorageScreen

private fun NavHostController.switchTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun PocketLLMNav() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                Destination.All.forEach { dest ->
                    val selected = currentDestination?.hierarchy?.any {
                        it.route == dest.route || (dest == Destination.Settings && it.route in SubRoute.All)
                    } == true
                    NavigationBarItem(
                        selected = selected,
                        onClick = { if (!selected || currentDestination?.route in SubRoute.All) navController.switchTab(dest.route) },
                        icon = { Icon(dest.icon, contentDescription = dest.label) },
                        label = { Text(dest.label, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Destination.Start.route,
            // Consuming the bar's padding lets each screen's imePadding()/top bars compute insets correctly.
            modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding),
            enterTransition = { fadeIn() },
            exitTransition = { fadeOut() },
        ) {
            composable(Destination.Chat.route) { ChatScreen(onOpenModels = { navController.switchTab(Destination.Models.route) }) }
            composable(Destination.Models.route) { ModelsScreen() }
            composable(Destination.History.route) { HistoryScreen(onOpenChat = { navController.switchTab(Destination.Chat.route) }) }
            composable(Destination.Benchmarks.route) { BenchmarksScreen() }
            composable(Destination.Settings.route) {
                SettingsScreen(
                    onOpenStorage = { navController.navigate(SubRoute.STORAGE) },
                    onOpenPrivacy = { navController.navigate(SubRoute.PRIVACY) },
                )
            }
            composable(SubRoute.STORAGE) { StorageScreen(onBack = { navController.popBackStack() }) }
            composable(SubRoute.PRIVACY) { PrivacyScreen(onBack = { navController.popBackStack() }) }
        }
    }
}
