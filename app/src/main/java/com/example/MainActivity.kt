package com.example

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.ToolsLogViewModel
import com.example.ui.compass.CompassScreen
import com.example.ui.flashlight.FlashlightScreen
import com.example.ui.history.HistoryScreen
import com.example.ui.level.LevelScreen
import com.example.ui.location.LocationScreen
import com.example.ui.magnifier.MagnifierScreen
import com.example.ui.theme.ToolsLogTheme
import kotlinx.coroutines.launch

enum class ToolTab(
    val labelRes: Int,
    val icon: ImageVector? = null,
    val iconRes: Int? = null
) {
    FLASHLIGHT(R.string.nav_flashlight, icon = Icons.Rounded.FlashlightOn),
    MAGNIFIER(R.string.nav_magnifier, icon = Icons.Rounded.ZoomIn),
    COMPASS(R.string.nav_compass, icon = Icons.Rounded.Explore),
    LEVEL(R.string.nav_level, iconRes = R.drawable.ic_spirit_level),
    LOCATION(R.string.nav_location, icon = Icons.Rounded.LocationOn)
}

private enum class OverlayScreen { NONE, HISTORY }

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

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail && overlay == OverlayScreen.NONE) {
                    ToolsBottomBar(
                        activeTab = activeTab,
                        onSelectTab = { activeTab = it }
                    )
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
                                icon = {
                                    val label = stringResource(tab.labelRes)
                                    if (tab.iconRes != null) {
                                        Icon(
                                            painter = painterResource(tab.iconRes),
                                            contentDescription = label
                                        )
                                    } else if (tab.icon != null) {
                                        Icon(
                                            imageVector = tab.icon,
                                            contentDescription = label
                                        )
                                    }
                                },
                                label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }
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
                            OverlayScreen.NONE -> {
                                when (curTab) {
                                    ToolTab.FLASHLIGHT -> FlashlightScreen(
                                        historyCount = historyCount,
                                        onOpenHistory = { overlay = OverlayScreen.HISTORY }
                                    )
                                    ToolTab.MAGNIFIER -> MagnifierScreen(
                                        historyCount = historyCount,
                                        onOpenHistory = { overlay = OverlayScreen.HISTORY },
                                        onShowMessage = ::showMessage
                                    )
                                    ToolTab.COMPASS -> CompassScreen(
                                        historyCount = historyCount,
                                        onOpenHistory = { overlay = OverlayScreen.HISTORY }
                                    )
                                    ToolTab.LEVEL -> LevelScreen(
                                        historyCount = historyCount,
                                        onOpenHistory = { overlay = OverlayScreen.HISTORY }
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

@Composable
private fun ToolsBottomBar(
    activeTab: ToolTab,
    onSelectTab: (ToolTab) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolTab.entries.forEach { tab ->
                val selected = activeTab == tab
                val label = stringResource(tab.labelRes)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Tab) { onSelectTab(tab) }
                        .testTag("nav_tab_${tab.name.lowercase()}")
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(52.dp)
                            .height(30.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary
                                else Color.Transparent
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        val tint = if (selected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                        if (tab.iconRes != null) {
                            Icon(
                                painter = painterResource(tab.iconRes),
                                contentDescription = label,
                                tint = tint,
                                modifier = Modifier.size(22.dp)
                            )
                        } else if (tab.icon != null) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = label,
                                tint = tint,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            letterSpacing = 0.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
