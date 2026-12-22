package at.nichtzuspaet.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import at.nichtzuspaet.app.alarm.AlarmReceiver
import at.nichtzuspaet.app.model.DesignTheme
import at.nichtzuspaet.app.ui.MainViewModel
import at.nichtzuspaet.app.ui.components.BottomTab
import at.nichtzuspaet.app.ui.components.FloatingPillNavBar
import at.nichtzuspaet.app.ui.components.ViennaSkylineBackground
import at.nichtzuspaet.app.ui.screens.AlarmEditorScreen
import at.nichtzuspaet.app.ui.screens.AlarmListScreen
import at.nichtzuspaet.app.ui.screens.PlacesScreen
import at.nichtzuspaet.app.ui.screens.RouteDetailScreen
import at.nichtzuspaet.app.ui.screens.SettingsScreen
import at.nichtzuspaet.app.ui.theme.NichtZuSpaetTheme

sealed interface AppScreen {
    data object List : AppScreen
    data class Editor(val alarmId: String?) : AppScreen
    data class Detail(val alarmId: String) : AppScreen
    data object Places : AppScreen
    data object Settings : AppScreen
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val settings by viewModel.settings.collectAsState()
            val alarms by viewModel.alarms.collectAsState()
            val places by viewModel.places.collectAsState()

            val isNight = settings.designTheme == DesignTheme.NIGHT
            LaunchedEffect(isNight) {
                enableEdgeToEdge(
                    statusBarStyle = if (isNight) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (isNight) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    },
                )
            }

            NichtZuSpaetTheme(designTheme = settings.designTheme) {
                NichtZuSpaetRoot(
                    viewModel = viewModel,
                    onTestRinging = { alarmId ->
                        startActivity(
                            Intent(this, AlarmRingingActivity::class.java).apply {
                                putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
                                putExtra(AlarmRingingActivity.EXTRA_IS_PREVIEW, true)
                            }
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun NichtZuSpaetRoot(
    viewModel: MainViewModel,
    onTestRinging: (String) -> Unit,
) {
    val alarms by viewModel.alarms.collectAsState()
    val places by viewModel.places.collectAsState()
    val settings by viewModel.settings.collectAsState()

    var currentScreen by remember { mutableStateOf<AppScreen>(AppScreen.List) }

    val selectedTab = when (currentScreen) {
        AppScreen.List -> BottomTab.ALARMS
        AppScreen.Places -> BottomTab.PLACES
        AppScreen.Settings -> BottomTab.SETTINGS
        else -> BottomTab.ALARMS
    }
    val showBottomNav = currentScreen is AppScreen.List || currentScreen is AppScreen.Places || currentScreen is AppScreen.Settings

    Box(modifier = Modifier.fillMaxSize()) {
        // Configurable background (Animated Skyline, Static Skyline, Material, or Liquid Style)
        ViennaSkylineBackground(style = settings.backgroundStyle)

        Crossfade(targetState = currentScreen, label = "screen_crossfade") { screen ->
            when (screen) {
                AppScreen.List -> AlarmListScreen(
                    alarms = alarms,
                    activeCountdown = if (settings.liveCompanionFeatureEnabled) settings.activeCountdown else null,
                    designTheme = settings.designTheme,
                    onToggleTheme = { viewModel.toggleTheme() },
                    onAddAlarm = { currentScreen = AppScreen.Editor(null) },
                    onOpenRouteDetail = { alarm -> currentScreen = AppScreen.Detail(alarm.id) },
                    onEditAlarm = { alarm -> currentScreen = AppScreen.Editor(alarm.id) },
                    onDeleteAlarm = { id -> viewModel.deleteAlarm(id) },
                    onToggleAlarm = { id, enabled -> viewModel.toggleAlarm(id, enabled) },
                    onRefreshAlarm = { id -> viewModel.refreshAlarm(id) },
                    onRerouteCompanion = { viewModel.rerouteActiveCompanion() },
                    onAcceptCompanionAlternative = { viewModel.acceptCompanionAlternative() },
                    onDismissCountdown = { viewModel.dismissActiveCountdown() },
                )

                is AppScreen.Editor -> {
                    val existing = screen.alarmId?.let { id -> alarms.firstOrNull { it.id == id } }
                    AlarmEditorScreen(
                        existingAlarm = existing,
                        savedPlaces = places,
                        settings = settings,
                        onBack = { currentScreen = AppScreen.List },
                        onToggleTheme = { viewModel.toggleTheme() },
                        onSearchPlaces = { q -> viewModel.searchPlaces(q) },
                        onPreviewRoutes = { ot, op, dp, h, m, buf, prep, days, useUntis ->
                            viewModel.previewRoutes(ot, op, dp, h, m, buf, prep, days, useUntis)
                        },
                        onSave = { updated ->
                            viewModel.saveAlarm(updated) {
                                currentScreen = AppScreen.List
                            }
                        },
                        onDelete = existing?.let { ex ->
                            {
                                viewModel.deleteAlarm(ex.id)
                                currentScreen = AppScreen.List
                            }
                        },
                        onTestRinging = { previewAlarm ->
                            viewModel.saveAlarm(previewAlarm) {
                                onTestRinging(previewAlarm.id)
                            }
                        },
                    )
                }

                is AppScreen.Detail -> {
                    val alarm = alarms.firstOrNull { it.id == screen.alarmId }
                    if (alarm == null) {
                        currentScreen = AppScreen.List
                    } else {
                        RouteDetailScreen(
                            alarm = alarm,
                            designTheme = settings.designTheme,
                            liveCompanionFeatureEnabled = settings.liveCompanionFeatureEnabled,
                            onBack = { currentScreen = AppScreen.List },
                            onToggleTheme = { viewModel.toggleTheme() },
                            onSelectItinerary = { itin ->
                                viewModel.selectItinerary(alarm.id, itin)
                                currentScreen = AppScreen.List
                            },
                            onStartLiveCompanion = {
                                viewModel.startLiveCompanionForAlarm(alarm)
                                currentScreen = AppScreen.List
                            },
                            onEditAlarm = { currentScreen = AppScreen.Editor(alarm.id) },
                        )
                    }
                }

                AppScreen.Places -> PlacesScreen(
                    places = places,
                    designTheme = settings.designTheme,
                    onToggleTheme = { viewModel.toggleTheme() },
                    onSavePlace = { viewModel.savePlace(it) },
                    onDeletePlace = { viewModel.deletePlace(it) },
                    onSearchPlaces = { q -> viewModel.searchPlaces(q) },
                )

                AppScreen.Settings -> SettingsScreen(
                    settings = settings,
                    onSetTheme = { viewModel.setTheme(it) },
                    onToggleTheme = { viewModel.toggleTheme() },
                    onSetBackgroundStyle = { viewModel.setBackgroundStyle(it) },
                    onSetDebugLogging = { viewModel.setDebugLoggingEnabled(it) },
                    onSetCityPreset = { viewModel.setCityPreset(it) },
                    onUpdateDefaults = { prep, buf, maxPull -> viewModel.updateDefaults(prep, buf, maxPull) },
                    onApplyDefaultsToAllAlarms = { prep, buf, maxPull ->
                        viewModel.applyDefaultsToAllAlarms(prep, buf, maxPull)
                    },
                    onUpdateCompanionDefaults = { depEn, depMin, liveEn ->
                        viewModel.updateCompanionDefaults(depEn, depMin, liveEn)
                    },
                    onSearchUntisSchools = { q -> viewModel.searchUntisSchools(q) },
                    onConnectUntis = { school, user, cred, useKey -> viewModel.connectUntis(school, user, cred, useKey) },
                    onDisconnectUntis = { viewModel.disconnectUntis() },
                    onSyncUntisAlarms = { viewModel.syncAllUntisAlarms() },
                )
            }
        }

        if (showBottomNav) {
            FloatingPillNavBar(
                selectedTab = selectedTab,
                onSelect = { tab ->
                    currentScreen = when (tab) {
                        BottomTab.ALARMS -> AppScreen.List
                        BottomTab.PLACES -> AppScreen.Places
                        BottomTab.SETTINGS -> AppScreen.Settings
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}
