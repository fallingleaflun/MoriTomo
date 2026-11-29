package dev.moritomo.dictionary.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.moritomo.dictionary.ui.screens.EntryDetailScreen
import dev.moritomo.dictionary.ui.screens.SearchScreen
import dev.moritomo.dictionary.ui.screens.SearchBottomBar
import dev.moritomo.dictionary.ui.screens.SettingsScreen
import dev.moritomo.dictionary.ui.screens.VocabularyDetailScreen
import dev.moritomo.dictionary.ui.screens.VocabularyScreen

private data class MainDestination(
    val route: String,
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
)

private val destinations = listOf(
    MainDestination("search", "查词", Icons.Default.Search),
    MainDestination("vocabulary", "生词本", Icons.Default.BookmarkBorder),
    MainDestination("settings", "设置", Icons.Default.Settings),
)

@Composable
fun MoriTomoApp(viewModel: MainViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route.orEmpty()
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val showNavigationBar = route in destinations.map { it.route } && !imeVisible
    val showSearchBar = route == "search"
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel.message) {
        viewModel.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (showSearchBar || showNavigationBar) {
                Column(modifier = if (imeVisible) Modifier.imePadding() else Modifier) {
                    if (showSearchBar) {
                        SearchBottomBar(viewModel)
                    }
                    if (showNavigationBar) {
                        NavigationBar {
                            destinations.forEach { destination ->
                                NavigationBarItem(
                                    selected = route == destination.route,
                                    onClick = {
                                        navController.navigate(destination.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = { Icon(destination.icon, contentDescription = destination.label) },
                                    label = { Text(destination.label) },
                                )
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            NavHost(navController = navController, startDestination = "search") {
                composable("search") {
                    SearchScreen(
                        viewModel = viewModel,
                        onOpenEntry = { navController.navigate("entry/$it") },
                    )
                }
                composable("vocabulary") {
                    VocabularyScreen(
                        viewModel = viewModel,
                        onOpenRecord = { navController.navigate("vocabulary/$it") },
                    )
                }
                composable("settings") {
                    SettingsScreen(viewModel)
                }
                composable("entry/{id}") { entry ->
                    EntryDetailScreen(
                        viewModel = viewModel,
                        id = entry.arguments?.getString("id").orEmpty(),
                        onBack = { navController.popBackStack() },
                    )
                }
                composable("vocabulary/{id}") { entry ->
                    VocabularyDetailScreen(
                        viewModel = viewModel,
                        id = entry.arguments?.getString("id").orEmpty(),
                        onBack = { navController.popBackStack() },
                    )
                }
            }
            if (viewModel.isBusy) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(3.dp),
                )
            }
        }
    }
}

