package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.AiViewModel
import com.example.ui.theme.CockpitCyan
import com.example.ui.theme.CockpitObsidian
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.CockpitSurfaceElevated
import com.example.ui.theme.TextSecondary

private data class NavTab(
    val title: String,
    val icon: ImageVector
)

@Composable
fun MainScreen(viewModel: AiViewModel) {
    var selectedTab by remember { mutableIntStateOf(0) }

    // Return to Cockpit Dashboard on back press from secondary screens
    BackHandler(enabled = selectedTab != 0) {
        selectedTab = 0
    }

    val tabs = listOf(
        NavTab("Cockpit", Icons.Default.Dashboard),
        NavTab("Avatares", Icons.Default.Face),
        NavTab("Memoria", Icons.Default.Psychology),
        NavTab("TS10", Icons.Default.Settings)
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(CockpitObsidian)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        val isWideHeadUnit = maxWidth >= 600.dp

        if (isWideHeadUnit) {
            // TS10 Landscape Car Head Unit Layout: Ergonomic left NavigationRail
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRail(
                    containerColor = CockpitSurface,
                    modifier = Modifier.fillMaxHeight()
                ) {
                    tabs.forEachIndexed { index, tab ->
                        NavigationRailItem(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            icon = { Icon(tab.icon, contentDescription = tab.title) },
                            label = { Text(tab.title, fontSize = 11.sp) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = CockpitObsidian,
                                selectedTextColor = CockpitCyan,
                                indicatorColor = CockpitCyan,
                                unselectedIconColor = TextSecondary,
                                unselectedTextColor = TextSecondary
                            )
                        )
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    ScreenContent(selectedTab = selectedTab, viewModel = viewModel)
                }
            }
        } else {
            // Compact Portrait Phone Layout: Bottom NavigationBar
            Scaffold(
                containerColor = CockpitObsidian,
                contentWindowInsets = WindowInsets.navigationBars,
                bottomBar = {
                    NavigationBar(
                        containerColor = CockpitSurface,
                        contentColor = CockpitCyan
                    ) {
                        tabs.forEachIndexed { index, tab ->
                            NavigationBarItem(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                icon = { Icon(tab.icon, contentDescription = tab.title) },
                                label = { Text(tab.title, fontSize = 11.sp) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = CockpitObsidian,
                                    selectedTextColor = CockpitCyan,
                                    indicatorColor = CockpitCyan,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                )
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    ScreenContent(selectedTab = selectedTab, viewModel = viewModel)
                }
            }
        }
    }
}

@Composable
private fun ScreenContent(selectedTab: Int, viewModel: AiViewModel) {
    when (selectedTab) {
        0 -> DashboardScreen(viewModel)
        1 -> VoiceProfileScreen(viewModel)
        2 -> MemoryScreen(viewModel)
        3 -> SettingsScreen(viewModel)
    }
}
