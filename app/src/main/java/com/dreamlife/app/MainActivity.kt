package com.dreamlife.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.dreamlife.app.remote.ChannelResolver
import com.dreamlife.app.repository.BoardRepository
import com.dreamlife.app.repository.ChannelsRepository
import com.dreamlife.app.repository.JournalRepository
import com.dreamlife.app.ui.export.ExportImportController
import com.dreamlife.app.ui.navigation.Screen
import com.dreamlife.app.ui.navigation.bottomNavScreens
import com.dreamlife.app.ui.screens.JournalingScreen
import com.dreamlife.app.ui.screens.VisionboardScreen
import com.dreamlife.app.ui.screens.YoutubeScreen
import com.dreamlife.app.ui.theme.DreamlifeTheme

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            val app = application as DreamlifeApplication
            DreamlifeTheme {
                DreamlifeApp(
                    isLargeScreen = windowSizeClass.widthSizeClass >= WindowWidthSizeClass.Medium,
                    exportImportController = app.exportImportController,
                    boardRepository = app.boardRepository,
                    journalRepository = app.journalRepository,
                    channelsRepository = app.channelsRepository,
                    channelResolver = app.youTubeChannelResolver
                )
            }
        }
    }
}

@Composable
fun DreamlifeApp(
    isLargeScreen: Boolean,
    exportImportController: ExportImportController?,
    boardRepository: BoardRepository,
    journalRepository: JournalRepository,
    channelsRepository: ChannelsRepository,
    channelResolver: ChannelResolver
) {
    val navController = rememberNavController()

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        if (isLargeScreen) {
            LargeScreenLayout(navController, exportImportController, boardRepository, journalRepository, channelsRepository, channelResolver)
        } else {
            SmallScreenLayout(navController, exportImportController, boardRepository, journalRepository, channelsRepository, channelResolver)
        }
    }
}

@Composable
private fun SmallScreenLayout(
    navController: NavHostController,
    exportImportController: ExportImportController?,
    boardRepository: BoardRepository,
    journalRepository: JournalRepository,
    channelsRepository: ChannelsRepository,
    channelResolver: ChannelResolver
) {
    Scaffold(
        bottomBar = {
            NavigationBar {
                NavItems(navController) { screen, selected, onClick ->
                    NavigationBarItem(
                        icon = { Icon(screen.icon, contentDescription = stringResource(screen.titleRes)) },
                        label = { Text(stringResource(screen.titleRes)) },
                        selected = selected,
                        onClick = onClick
                    )
                }
            }
        }
    ) { contentPadding ->
        AppNavHost(
            navController = navController,
            exportImportController = exportImportController,
            boardRepository = boardRepository,
            journalRepository = journalRepository,
            channelsRepository = channelsRepository,
            channelResolver = channelResolver,
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
        )
    }
}

@Composable
private fun LargeScreenLayout(
    navController: NavHostController,
    exportImportController: ExportImportController?,
    boardRepository: BoardRepository,
    journalRepository: JournalRepository,
    channelsRepository: ChannelsRepository,
    channelResolver: ChannelResolver
) {
    Row(modifier = Modifier.fillMaxSize()) {
        NavigationRail {
            NavItems(navController) { screen, selected, onClick ->
                NavigationRailItem(
                    icon = { Icon(screen.icon, contentDescription = stringResource(screen.titleRes)) },
                    label = { Text(stringResource(screen.titleRes)) },
                    selected = selected,
                    onClick = onClick
                )
            }
        }
        AppNavHost(
            navController = navController,
            exportImportController = exportImportController,
            boardRepository = boardRepository,
            journalRepository = journalRepository,
            channelsRepository = channelsRepository,
            channelResolver = channelResolver,
            modifier = Modifier
                .weight(1f)
                .fillMaxSize()
        )
    }
}

@Composable
private fun NavItems(
    navController: NavHostController,
    item: @Composable (Screen, Boolean, () -> Unit) -> Unit
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    bottomNavScreens.forEach { screen ->
        val selected = currentDestination?.hierarchy?.any { it.route == screen.route } == true
        item(screen, selected) {
            navController.navigate(screen.route) {
                popUpTo(navController.graph.startDestinationId) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }
}

@Composable
private fun AppNavHost(
    navController: NavHostController,
    exportImportController: ExportImportController?,
    boardRepository: BoardRepository,
    journalRepository: JournalRepository,
    channelsRepository: ChannelsRepository,
    channelResolver: ChannelResolver,
    modifier: Modifier = Modifier
) {
    NavHost(
        navController = navController,
        startDestination = Screen.Visionboard.route,
        modifier = modifier
    ) {
        composable(Screen.Visionboard.route) {
            VisionboardScreen(boardRepository, exportImportController)
        }
        composable(Screen.Journaling.route) { JournalingScreen(journalRepository, exportImportController) }
        composable(Screen.Youtube.route) {
            YoutubeScreen(channelsRepository, channelResolver, exportImportController)
        }
    }
}
