package at.nichtzuspaet.app.ui.screens

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import at.nichtzuspaet.app.data.AppLogger
import at.nichtzuspaet.app.data.AppUpdater
import at.nichtzuspaet.app.data.UpdateInfo
import at.nichtzuspaet.app.model.AppSettings
import at.nichtzuspaet.app.model.BackgroundStyle
import at.nichtzuspaet.app.model.DesignTheme
import at.nichtzuspaet.app.model.UntisConfig
import at.nichtzuspaet.app.model.UntisSchool
import at.nichtzuspaet.app.ui.components.GlassCard
import at.nichtzuspaet.app.ui.components.OkStatusChip
import at.nichtzuspaet.app.ui.components.SecondaryPillButton
import at.nichtzuspaet.app.ui.components.ThemeTogglePill
import at.nichtzuspaet.app.ui.theme.LocalViennaPalette
import at.nichtzuspaet.app.ui.theme.ManropeFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onSetTheme: (DesignTheme) -> Unit,
    onToggleTheme: () -> Unit,
    onSetBackgroundStyle: (BackgroundStyle) -> Unit,
    onSetDebugLogging: (Boolean) -> Unit,
    onSetCityPreset: (String) -> Unit,
    onUpdateDefaults: (prepLead: Int, buffer: Int, maxPull: Int) -> Unit,
    onApplyDefaultsToAllAlarms: (prepLead: Int, buffer: Int, maxPull: Int) -> Unit,
    onUpdateCompanionDefaults: (depRemEnabled: Boolean, depRemMin: Int, liveCompanionEnabled: Boolean) -> Unit,
    onSearchUntisSchools: suspend (String) -> List<UntisSchool>,
    onConnectUntis: suspend (UntisSchool, String, String, Boolean) -> Result<UntisConfig>,
    onDisconnectUntis: () -> Unit,
    onSyncUntisAlarms: () -> Unit,
) {
    val palette = LocalViennaPalette.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showUntisDialog by remember { mutableStateOf(false) }
    var showCityDialog by remember { mutableStateOf(false) }
    var showLogDialog by remember { mutableStateOf(false) }
    var logSnapshot by remember { mutableStateOf("") }

    // In-app GitHub release updater state
    val updateScope = rememberCoroutineScope()
    val currentVersion = remember { AppUpdater.getCurrentVersionName(context) }
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var downloadingUpdate by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableStateOf(0f) }
    var updateError by remember { mutableStateOf<String?>(null) }

    // Live Pixel 8a permission statuses (refreshed on ON_RESUME)
    var refreshTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permStatus = remember(refreshTick) { checkReliabilityPermissions(context) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshTick++ }

    val locationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { refreshTick++ }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Einstellungen",
                    color = palette.text,
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 28.sp,
                )
                ThemeTogglePill(currentTheme = settings.designTheme, onToggle = onToggleTheme)
            }
        }

        // Design Switcher Card (both designs always switchable!)
        item {
            GlassCard(contentPaddingVertical = 14.dp) {
                Text(
                    text = "Design-Stimmung",
                    color = palette.muted,
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                )
                Surface(
                    shape = CircleShape,
                    color = palette.card,
                    border = BorderStroke(1.dp, palette.edge),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        DesignOptionPill(
                            label = "Tag",
                            selected = settings.designTheme == DesignTheme.DAY,
                            onClick = { onSetTheme(DesignTheme.DAY) },
                            modifier = Modifier.weight(1f),
                        )
                        DesignOptionPill(
                            label = "Nacht",
                            selected = settings.designTheme == DesignTheme.NIGHT,
                            onClick = { onSetTheme(DesignTheme.NIGHT) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                HorizontalDivider(color = palette.edge, modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    text = "Hintergrund-Stil",
                    color = palette.muted,
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BackgroundStyle.entries.forEach { style ->
                        val active = settings.backgroundStyle == style
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) palette.accent.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable { onSetBackgroundStyle(style) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = style.label,
                                    color = palette.text,
                                    fontFamily = ManropeFontFamily,
                                    fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                )
                                Text(
                                    text = style.subtitle,
                                    color = palette.muted,
                                    fontFamily = ManropeFontFamily,
                                    fontSize = 12.sp,
                                )
                            }
                            if (active) {
                                Text("✓", color = palette.accent, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                            }
                        }
                    }
                }
            }
        }

        // City / Transit Region Card (DACH: BVG, MVV, HVV, Wiener Linien, ÖBB, SBB, ...)
        item {
            val currentCity = AppSettings.CITY_PRESETS.firstOrNull { it.id == settings.cityPresetId }
                ?: AppSettings.CITY_PRESETS.first()
            GlassCard(
                contentPaddingVertical = 14.dp,
                onClick = { showCityDialog = true },
            ) {
                Text(
                    text = "Stadt & ÖPNV-Region",
                    color = palette.muted,
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = currentCity.name,
                        color = palette.text,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "Ändern",
                        color = palette.accent,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                    )
                }
                Text(
                    text = "Funktioniert in ganz DE/AT/CH (BVG, DB, MVV, HVV, Wiener Linien, ÖBB, SBB …).",
                    color = palette.muted,
                    fontFamily = ManropeFontFamily,
                    fontSize = 12.sp,
                )
            }
        }

        // Default timing values Card
        item {
            GlassCard(contentPaddingVertical = 14.dp) {
                Text(
                    text = "Standardwerte für neue Wecker",
                    color = palette.text,
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 17.sp,
                )
                StepperRow(
                    label = "Vorlaufzeit",
                    valueText = "${settings.defaultPrepLeadMinutes} min",
                    onDecrement = {
                        onUpdateDefaults(
                            (settings.defaultPrepLeadMinutes - 5).coerceAtLeast(10),
                            settings.defaultArrivalBufferMinutes,
                            settings.defaultMaxPullForwardMinutes,
                        )
                    },
                    onIncrement = {
                        onUpdateDefaults(
                            (settings.defaultPrepLeadMinutes + 5).coerceAtMost(240),
                            settings.defaultArrivalBufferMinutes,
                            settings.defaultMaxPullForwardMinutes,
                        )
                    },
                )
                HorizontalDivider(color = palette.edge)
                StepperRow(
                    label = "Ankunftspuffer",
                    valueText = "${settings.defaultArrivalBufferMinutes} min",
                    onDecrement = {
                        onUpdateDefaults(
                            settings.defaultPrepLeadMinutes,
                            (settings.defaultArrivalBufferMinutes - 1).coerceAtLeast(0),
                            settings.defaultMaxPullForwardMinutes,
                        )
                    },
                    onIncrement = {
                        onUpdateDefaults(
                            settings.defaultPrepLeadMinutes,
                            (settings.defaultArrivalBufferMinutes + 1).coerceAtMost(45),
                            settings.defaultMaxPullForwardMinutes,
                        )
                    },
                )
                HorizontalDivider(color = palette.edge)
                StepperRow(
                    label = "Max. vorziehen",
                    valueText = "${settings.defaultMaxPullForwardMinutes} min",
                    onDecrement = {
                        onUpdateDefaults(
                            settings.defaultPrepLeadMinutes,
                            settings.defaultArrivalBufferMinutes,
                            (settings.defaultMaxPullForwardMinutes - 5).coerceAtLeast(0),
                        )
                    },
                    onIncrement = {
                        onUpdateDefaults(
                            settings.defaultPrepLeadMinutes,
                            settings.defaultArrivalBufferMinutes,
                            (settings.defaultMaxPullForwardMinutes + 5).coerceAtMost(90),
                        )
                    },
                )
                HorizontalDivider(color = palette.edge)
                SecondaryPillButton(
                    text = "Auf alle bestehenden Wecker anwenden",
                    onClick = {
                        onApplyDefaultsToAllAlarms(
                            settings.defaultPrepLeadMinutes,
                            settings.defaultArrivalBufferMinutes,
                            settings.defaultMaxPullForwardMinutes,
                        )
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    minHeight = 42.dp,
                )
            }
        }

        // Optional Losgeh-Wecker & Battery-Friendly Live Companion Card
        item {
            GlassCard(contentPaddingVertical = 14.dp) {
                Text(
                    text = "Nach dem Aufstehen (optional)",
                    color = palette.text,
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 17.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Live-Reisebegleiter & Widget",
                            color = palette.text,
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                        )
                        Text(
                            text = "Akkuschonend (alle 3 min, kein Dauer-GPS). Schlägt bei Verspätung/Verpassen Alternativen vor.",
                            color = palette.muted,
                            fontFamily = ManropeFontFamily,
                            fontSize = 12.sp,
                        )
                    }
                    Switch(
                        checked = settings.liveCompanionFeatureEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateCompanionDefaults(
                                settings.defaultDepartureReminderEnabled,
                                settings.defaultDepartureReminderMinutes,
                                enabled,
                            )
                        },
                    )
                }
                HorizontalDivider(color = palette.edge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Standard: Losgeh-Wecker",
                            color = palette.text,
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                        )
                        Text(
                            text = "Klingelt vor Abfahrt deines ersten Fahrzeugs",
                            color = palette.muted,
                            fontFamily = ManropeFontFamily,
                            fontSize = 12.sp,
                        )
                    }
                    Switch(
                        checked = settings.defaultDepartureReminderEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateCompanionDefaults(
                                enabled,
                                settings.defaultDepartureReminderMinutes,
                                settings.liveCompanionFeatureEnabled,
                            )
                        },
                    )
                }
                if (settings.defaultDepartureReminderEnabled) {
                    StepperRow(
                        label = "Minuten vor 1. Fahrzeug",
                        valueText = "${settings.defaultDepartureReminderMinutes} min",
                        onDecrement = {
                            onUpdateCompanionDefaults(
                                true,
                                (settings.defaultDepartureReminderMinutes - 1).coerceAtLeast(2),
                                settings.liveCompanionFeatureEnabled,
                            )
                        },
                        onIncrement = {
                            onUpdateCompanionDefaults(
                                true,
                                (settings.defaultDepartureReminderMinutes + 1).coerceAtMost(45),
                                settings.liveCompanionFeatureEnabled,
                            )
                        },
                    )
                }
            }
        }

        // WebUntis Stundenplan Integration Card
        item {
            val untis = settings.untisConfig
            GlassCard(contentPaddingVertical = 14.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "WebUntis Stundenplan",
                        color = palette.text,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 17.sp,
                    )
                    if (untis.connected) {
                        OkStatusChip(text = "verbunden")
                    }
                }
                Text(
                    text = if (untis.connected) {
                        "${untis.schoolDisplayName} · ${untis.username}\nVerknüpfte Wecker passen sich automatisch an, falls Stunden entfallen."
                    } else {
                        "Verbinde deinen WebUntis-Stundenplan (wie bei UntisPlus, 100 % lokal auf deinem Handy), damit dein Wecker bei Stundenausfall automatisch angepasst wird."
                    },
                    color = palette.muted,
                    fontFamily = ManropeFontFamily,
                    fontSize = 13.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (untis.connected) {
                        SecondaryPillButton(
                            text = "Jetzt prüfen",
                            onClick = onSyncUntisAlarms,
                            minHeight = 40.dp,
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryPillButton(
                            text = "Trennen",
                            onClick = onDisconnectUntis,
                            minHeight = 40.dp,
                        )
                    } else {
                        SecondaryPillButton(
                            text = "Mit WebUntis verbinden",
                            onClick = { showUntisDialog = true },
                            minHeight = 42.dp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        // Reliability Check Card (Pixel 8a Android 15/16)
        item {
            val missingCore = listOf(
                permStatus.exactAlarmOk,
                permStatus.notificationsAndFullScreenOk,
                permStatus.batteryUnrestrictedOk,
            ).count { !it }

            GlassCard(contentPaddingVertical = 14.dp) {
                Text(
                    text = "Zuverlässigkeits-Check",
                    color = palette.text,
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                )
                Text(
                    text = when (missingCore) {
                        0 -> "Alle wichtigen Pixel-Freigaben aktiv"
                        1 -> "1 Freigabe fehlt noch"
                        else -> "$missingCore Freigaben fehlen noch"
                    },
                    color = palette.muted,
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                )

                PermissionCheckRow(
                    label = "Exakte Wecker",
                    isOk = permStatus.exactAlarmOk,
                    onAllow = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                )
                            }
                        }
                    },
                )
                PermissionCheckRow(
                    label = "Benachrichtigung & Vollbild",
                    isOk = permStatus.notificationsAndFullScreenOk,
                    onAllow = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                )
                            }
                        }
                    },
                )
                PermissionCheckRow(
                    label = "Akku-Optimierung aus",
                    isOk = permStatus.batteryUnrestrictedOk,
                    onAllow = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                            )
                        }
                    },
                )
                PermissionCheckRow(
                    label = "Standort (optional)",
                    isOk = permStatus.locationOk,
                    onAllow = {
                        locationPermLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                Manifest.permission.ACCESS_FINE_LOCATION,
                            )
                        )
                    },
                )
            }
        }

        // Optional local diagnostic log (off by default, privacy-safe)
        item {
            GlassCard(contentPaddingVertical = 14.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Diagnose-Log (freiwillig)",
                            color = palette.text,
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 17.sp,
                        )
                        Text(
                            text = "Speichert lokale Ereignisse (Routen, Wecker, Filter) ohne Passwörter oder GPS.",
                            color = palette.muted,
                            fontFamily = ManropeFontFamily,
                            fontSize = 12.sp,
                        )
                    }
                    Switch(
                        checked = settings.debugLoggingEnabled,
                        onCheckedChange = onSetDebugLogging,
                    )
                }
                if (settings.debugLoggingEnabled) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SecondaryPillButton(
                            text = "Log anzeigen",
                            onClick = {
                                logSnapshot = AppLogger.readAll().ifBlank { "Noch keine Einträge." }
                                showLogDialog = true
                            },
                            minHeight = 40.dp,
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryPillButton(
                            text = "Teilen",
                            onClick = {
                                val text = AppLogger.readAll().ifBlank { "Kein Log vorhanden." }
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "WeckPlan Diagnose-Log")
                                    putExtra(Intent.EXTRA_TEXT, text)
                                }
                                runCatching { context.startActivity(Intent.createChooser(send, "Log teilen")) }
                            },
                            minHeight = 40.dp,
                        )
                        SecondaryPillButton(
                            text = "Leeren",
                            onClick = {
                                AppLogger.clear()
                                logSnapshot = ""
                            },
                            minHeight = 40.dp,
                        )
                    }
                }
            }
        }

        // In-App GitHub Release Updater Card (UntisPlus-style, safe FileProvider handoff)
        item {
            GlassCard(contentPaddingVertical = 14.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "App-Updates",
                        color = palette.text,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 17.sp,
                    )
                    Text(
                        text = "v$currentVersion",
                        color = palette.muted,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                    )
                }

                val info = updateInfo
                when {
                    info != null && info.isUpdateAvailable -> {
                        Text(
                            text = "Neue Version ${info.latestVersion} verfügbar!",
                            color = palette.accent,
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp,
                        )
                        if (info.changelog.isNotBlank()) {
                            Text(
                                text = info.changelog.take(260),
                                color = palette.muted,
                                fontFamily = ManropeFontFamily,
                                fontSize = 12.sp,
                            )
                        }
                        if (downloadingUpdate) {
                            LinearProgressIndicator(
                                progress = { downloadProgress },
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                color = palette.accent,
                            )
                            Text(
                                text = "Lade herunter… ${(downloadProgress * 100).toInt()} %",
                                color = palette.muted,
                                fontSize = 12.sp,
                            )
                        } else if (info.apkDownloadUrl != null && info.apkFileName != null) {
                            SecondaryPillButton(
                                text = "Update installieren (${info.latestVersion})",
                                onClick = {
                                    downloadingUpdate = true
                                    downloadProgress = 0f
                                    updateError = null
                                    updateScope.launch {
                                        val res = AppUpdater.downloadAndInstallApk(
                                            context = context,
                                            apkUrl = info.apkDownloadUrl,
                                            fileName = info.apkFileName,
                                            onProgress = { p -> downloadProgress = p },
                                        )
                                        downloadingUpdate = false
                                        res.onFailure { updateError = it.message ?: "Download fehlgeschlagen" }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                minHeight = 42.dp,
                            )
                        }
                    }

                    info != null && !info.isUpdateAvailable -> {
                        Text(
                            text = "Du hast bereits die neueste Version (v$currentVersion).",
                            color = palette.muted,
                            fontFamily = ManropeFontFamily,
                            fontSize = 13.sp,
                        )
                    }

                    else -> {
                        Text(
                            text = "Prüft sicher direkt über GitHub Releases und nutzt den offiziellen Android-Installer.",
                            color = palette.muted,
                            fontFamily = ManropeFontFamily,
                            fontSize = 12.sp,
                        )
                    }
                }

                if (updateError != null) {
                    Text(
                        text = updateError!!,
                        color = Color(0xFFB5121B),
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                    )
                }

                if (!downloadingUpdate) {
                    SecondaryPillButton(
                        text = if (checkingUpdate) "Suche auf GitHub…" else "Nach Updates suchen",
                        onClick = {
                            checkingUpdate = true
                            updateError = null
                            updateScope.launch {
                                val res = AppUpdater.checkForUpdate(currentVersion)
                                checkingUpdate = false
                                res.onSuccess { updateInfo = it }
                                    .onFailure { updateError = it.message ?: "Update-Prüfung fehlgeschlagen" }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        minHeight = 40.dp,
                    )
                }
            }
        }
    }

    if (showLogDialog) {
        AlertDialog(
            onDismissRequest = { showLogDialog = false },
            title = {
                Text(
                    text = "Diagnose-Log",
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                )
            },
            text = {
                LazyColumn(modifier = Modifier.height(300.dp)) {
                    item {
                        Text(
                            text = logSnapshot,
                            fontFamily = ManropeFontFamily,
                            fontSize = 11.sp,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLogDialog = false }) { Text("Schließen") }
            },
        )
    }

    if (showUntisDialog) {
        WebUntisLoginDialog(
            onSearchSchools = onSearchUntisSchools,
            onConnect = onConnectUntis,
            onDismiss = { showUntisDialog = false },
        )
    }

    if (showCityDialog) {
        AlertDialog(
            onDismissRequest = { showCityDialog = false },
            title = {
                Text(
                    text = "Stadt / ÖPNV-Region",
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                )
            },
            text = {
                LazyColumn(
                    modifier = Modifier.height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(AppSettings.CITY_PRESETS, key = { it.id }) { preset ->
                        val selected = preset.id == settings.cityPresetId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) palette.accent.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable {
                                    onSetCityPreset(preset.id)
                                    showCityDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = preset.name,
                                fontFamily = ManropeFontFamily,
                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                fontSize = 14.sp,
                            )
                            if (selected) {
                                Text("✓", color = palette.accent, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCityDialog = false }) { Text("Schließen") }
            },
        )
    }
}

@Composable
private fun WebUntisLoginDialog(
    onSearchSchools: suspend (String) -> List<UntisSchool>,
    onConnect: suspend (UntisSchool, String, String, Boolean) -> Result<UntisConfig>,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var useLoginKey by remember { mutableStateOf(true) }
    var untisLinkInput by remember { mutableStateOf("") }
    var schoolQuery by remember { mutableStateOf("") }
    var schools by remember { mutableStateOf<List<UntisSchool>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var selectedSchool by remember { mutableStateOf<UntisSchool?>(null) }
    var username by remember { mutableStateOf("") }
    var credential by remember { mutableStateOf("") }
    var connecting by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(schoolQuery) {
        if (selectedSchool != null || schoolQuery.trim().length < 3) {
            schools = emptyList()
            return@LaunchedEffect
        }
        searching = true
        delay(350)
        schools = onSearchSchools(schoolQuery)
        searching = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "WebUntis verbinden",
                fontFamily = ManropeFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Mode switch: Schlüssel (App-Key / untis://) vs. Passwort
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DesignOptionPill(
                        label = "Schlüssel",
                        selected = useLoginKey,
                        onClick = { useLoginKey = true; errorMsg = null },
                        modifier = Modifier.weight(1f),
                    )
                    DesignOptionPill(
                        label = "Passwort",
                        selected = !useLoginKey,
                        onClick = { useLoginKey = false; errorMsg = null },
                        modifier = Modifier.weight(1f),
                    )
                }

                if (useLoginKey && selectedSchool == null) {
                    OutlinedTextField(
                        value = untisLinkInput,
                        onValueChange = { raw ->
                            untisLinkInput = raw
                            val parsed = at.nichtzuspaet.app.data.WebUntisClient.parseUntisUri(raw)
                            if (parsed != null) {
                                selectedSchool = UntisSchool(
                                    displayName = parsed.schoolLoginName,
                                    loginName = parsed.schoolLoginName,
                                    server = parsed.server,
                                )
                                if (parsed.username.isNotBlank()) username = parsed.username
                                credential = parsed.loginKey
                                errorMsg = null
                            }
                        },
                        label = { Text("Optional: untis://-Link einfügen") },
                        placeholder = { Text("untis://setschool?url=...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (selectedSchool == null) {
                    OutlinedTextField(
                        value = schoolQuery,
                        onValueChange = { schoolQuery = it },
                        label = { Text("Oder Schule suchen (min. 3 Zeichen)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (searching) {
                        Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(strokeWidth = 2.dp)
                        }
                    } else if (schools.isNotEmpty()) {
                        LazyColumn(
                            modifier = Modifier.height(150.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(schools, key = { "${it.server}_${it.loginName}" }) { school ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { selectedSchool = school }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                ) {
                                    Text(school.displayName, fontFamily = ManropeFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    if (school.address.isNotBlank()) {
                                        Text(school.address, fontFamily = ManropeFontFamily, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val school = selectedSchool!!
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(school.displayName, fontFamily = ManropeFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(school.server, fontFamily = ManropeFontFamily, fontSize = 11.sp)
                        }
                        TextButton(onClick = { selectedSchool = null }) { Text("Ändern") }
                    }
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Benutzername") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = credential,
                        onValueChange = { credential = it },
                        label = { Text(if (useLoginKey) "Anmeldeschlüssel (App-Key)" else "Passwort") },
                        placeholder = { if (useLoginKey) Text("z. B. 16-stelliger Schlüssel aus WebUntis") },
                        visualTransformation = if (useLoginKey) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (errorMsg != null) {
                    Text(
                        text = errorMsg!!,
                        color = Color(0xFFB5121B),
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                    )
                }
            }
        },
        confirmButton = {
            if (selectedSchool != null) {
                TextButton(
                    enabled = !connecting && username.isNotBlank() && credential.isNotBlank(),
                    onClick = {
                        connecting = true
                        errorMsg = null
                        scope.launch {
                            val res = onConnect(selectedSchool!!, username, credential, useLoginKey)
                            connecting = false
                            res.onSuccess { onDismiss() }
                                .onFailure { err -> errorMsg = err.message ?: "Anmeldung fehlgeschlagen" }
                        }
                    },
                ) {
                    Text(if (connecting) "Prüfe…" else "Verbinden")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        },
    )
}

@Composable
private fun DesignOptionPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalViennaPalette.current
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(CircleShape)
            .background(if (selected) palette.accent else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) palette.onAccent else palette.text,
            fontFamily = ManropeFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun PermissionCheckRow(
    label: String,
    isOk: Boolean,
    onAllow: () -> Unit,
) {
    val palette = LocalViennaPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = palette.text,
            fontFamily = ManropeFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            modifier = Modifier.weight(1f),
        )
        if (isOk) {
            OkStatusChip(text = "aktiv")
        } else {
            SecondaryPillButton(
                text = "Erlauben",
                onClick = onAllow,
                minHeight = 40.dp,
            )
        }
    }
}

private data class ReliabilityPermissions(
    val exactAlarmOk: Boolean,
    val notificationsAndFullScreenOk: Boolean,
    val batteryUnrestrictedOk: Boolean,
    val locationOk: Boolean,
)

private fun checkReliabilityPermissions(context: Context): ReliabilityPermissions {
    val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val exactOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.canScheduleExactAlarms() else true

    val notifPermOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    } else true
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val fullScreenOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        nm.canUseFullScreenIntent()
    } else true

    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    val batteryOk = pm.isIgnoringBatteryOptimizations(context.packageName)

    val locOk = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    return ReliabilityPermissions(
        exactAlarmOk = exactOk,
        notificationsAndFullScreenOk = notifPermOk && fullScreenOk,
        batteryUnrestrictedOk = batteryOk,
        locationOk = locOk,
    )
}
