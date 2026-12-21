package com.example

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.LinearScale
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.SquareFoot
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.ToolsLogViewModel
import com.example.ui.compass.CompassScreen
import com.example.ui.flashlight.FlashlightScreen
import com.example.ui.history.HistoryScreen
import com.example.ui.level.LevelScreen
import com.example.ui.location.LocationScreen
import com.example.ui.magnifier.MagnifierScreen
import com.example.ui.measure.MeasureScreen
import com.example.ui.theme.ToolsLogTheme
import kotlinx.coroutines.launch

enum class ToolTab(val labelRes: Int, val icon: ImageVector) {
    FLASHLIGHT(R.string.nav_flashlight, Icons.Rounded.FlashlightOn),
    MAGNIFIER(R.string.nav_magnifier, Icons.Rounded.ZoomIn),
    COMPASS(R.string.nav_compass, Icons.Rounded.Explore),
    MEASURE(R.string.nav_measure, Icons.Rounded.SquareFoot),
    LOCATION(R.string.nav_location, Icons.Rounded.LocationOn)
}

private enum class OverlayScreen { NONE, HISTORY, LEVEL }

val LocalOpenLevelAction = compositionLocalOf<() -> Unit> { {} }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            ToolsLogTheme {
                ToolsLogApp()
            }
        }
    }
}

@Composable
fun ToolsLogApp(
    viewModel: ToolsLogViewModel = viewModel()
) {
    val measurements by viewModel.measurements.collectAsStateWithLifecycle()
    val savedLocations by viewModel.savedLocations.collectAsStateWithLifecycle()

    var activeTab by rememberSaveable { mutableStateOf(ToolTab.FLASHLIGHT) }
    var overlay by rememberSaveable { mutableStateOf(OverlayScreen.NONE) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun showMessage(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    val historyCount = measurements.size

    CompositionLocalProvider(LocalOpenLevelAction provides { overlay = OverlayScreen.LEVEL }) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    if (!useRail && overlay == OverlayScreen.NONE) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 4.dp,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            ToolTab.entries.forEach { tab ->
                                val selected = activeTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { activeTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = tab.icon,
                                            contentDescription = stringResource(tab.labelRes),
                                            modifier = Modifier.size(22.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(tab.labelRes),
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primary,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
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
                    if (useRail) {
                        NavigationRail(
                            modifier = Modifier.fillMaxHeight(),
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            ToolTab.entries.forEach { tab ->
                                val selected = overlay == OverlayScreen.NONE && activeTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = {
                                        overlay = OverlayScreen.NONE
                                        activeTab = tab
                                    },
                                    icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelRes)) },
                                    label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primary
                                    )
                                )
                            }
                            NavigationRailItem(
                                selected = overlay == OverlayScreen.LEVEL,
                                onClick = { overlay = OverlayScreen.LEVEL },
                                icon = { Icon(Icons.Rounded.LinearScale, contentDescription = "Nivel") },
                                label = { Text("Nivel", maxLines = 1) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        Crossfade(
                            targetState = overlay to activeTab,
                            animationSpec = tween(durationMillis = 180),
                            label = "screen_transition"
                        ) { (curOverlay, curTab) ->
                            when (curOverlay) {
                                OverlayScreen.HISTORY -> {
                                    HistoryScreen(
                                        records = measurements,
                                        onBack = { overlay = OverlayScreen.NONE },
                                        onUpdateNote = { id, label, note ->
                                            viewModel.updateMeasurementNote(id, label, note)
                                        },
                                        onDeleteRecord = { id ->
                                            viewModel.deleteMeasurement(id)
                                        },
                                        onShowMessage = ::showMessage
                                    )
                                }
                                OverlayScreen.LEVEL -> {
                                    LevelScreen(onBack = { overlay = OverlayScreen.NONE })
                                }
                                OverlayScreen.NONE -> {
                                    when (curTab) {
                                        ToolTab.FLASHLIGHT -> FlashlightScreen(
                                            historyCount = historyCount,
                                            onOpenHistory = { overlay = OverlayScreen.HISTORY }
                                        )
                                        ToolTab.MAGNIFIER -> MagnifierScreen(
                                            historyCount = historyCount,
                                            onOpenHistory = { overlay = OverlayScreen.HISTORY }
                                        )
                                        ToolTab.COMPASS -> CompassScreen(
                                            historyCount = historyCount,
                                            onOpenHistory = { overlay = OverlayScreen.HISTORY }
                                        )
                                        ToolTab.MEASURE -> MeasureScreen(
                                            historyCount = historyCount,
                                            onOpenHistory = { overlay = OverlayScreen.HISTORY },
                                            onSaveMeasurement = { viewModel.saveMeasurement(it) },
                                            onShowMessage = ::showMessage
                                        )
                                        ToolTab.LOCATION -> LocationScreen(
                                            savedPoints = savedLocations,
                                            historyCount = historyCount,
                                            onOpenHistory = { overlay = OverlayScreen.HISTORY },
                                            onSavePoint = { viewModel.saveLocationPoint(it) },
                                            onDeletePoint = { viewModel.deleteLocationPoint(it) },
                                            onShowMessage = ::showMessage
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
