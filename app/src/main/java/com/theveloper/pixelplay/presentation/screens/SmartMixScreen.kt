package com.theveloper.pixelplay.presentation.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.theveloper.pixelplay.presentation.viewmodel.PlayerViewModel
import com.theveloper.pixelplay.presentation.viewmodel.SmartMixViewModel

/**
 * Legacy route kept for deep links: opens the shared Smart Mix floating composer on the activity
 * host and returns to the previous screen immediately.
 */
@Composable
fun SmartMixScreen(
    playerViewModel: PlayerViewModel,
    navController: NavController,
    viewModel: SmartMixViewModel = hiltViewModel(),
) {
    LaunchedEffect(Unit) {
        viewModel.open()
        navController.popBackStack()
    }
}
