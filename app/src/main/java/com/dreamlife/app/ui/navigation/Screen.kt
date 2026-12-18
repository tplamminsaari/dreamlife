package com.dreamlife.app.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.graphics.vector.ImageVector
import com.dreamlife.app.R

sealed class Screen(val route: String, @StringRes val titleRes: Int, val icon: ImageVector) {
    data object Visionboard : Screen("visionboard", R.string.nav_visionboard, Icons.Filled.Home)
    data object Journaling : Screen("journaling", R.string.nav_journaling, Icons.Filled.Favorite)
    data object Youtube : Screen("youtube", R.string.nav_youtube, Icons.Filled.PlayArrow)
}

val bottomNavScreens = listOf(
    Screen.Visionboard,
    Screen.Journaling,
    Screen.Youtube
)
