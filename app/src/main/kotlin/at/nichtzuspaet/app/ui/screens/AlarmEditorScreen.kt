package at.nichtzuspaet.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.nichtzuspaet.app.domain.AlarmCalculator
import at.nichtzuspaet.app.model.AppSettings
import at.nichtzuspaet.app.model.DesignTheme
import at.nichtzuspaet.app.model.OriginType
import at.nichtzuspaet.app.model.Place
import at.nichtzuspaet.app.model.TransitAlarm
import at.nichtzuspaet.app.model.TransitItinerary
import at.nichtzuspaet.app.ui.components.CardTone
import at.nichtzuspaet.app.ui.components.GlassCard
import at.nichtzuspaet.app.ui.components.LineChainRow
import at.nichtzuspaet.app.ui.components.PrimaryPillButton
import at.nichtzuspaet.app.ui.components.SecondaryPillButton
import at.nichtzuspaet.app.ui.components.ThemeTogglePill
import at.nichtzuspaet.app.ui.theme.LocalViennaPalette
import at.nichtzuspaet.app.ui.theme.ManropeFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmEditorScreen(
    existingAlarm: TransitAlarm?,
    savedPlaces: List<Place>,
    settings: AppSettings,
    onBack: () -> Unit,
    onToggleTheme: () -> Unit,
    onSearchPlaces: suspend (String) -> List<Place>,
    onPreviewRoutes: suspend (
        OriginType, Place, Place, Int, Int, Int, Int, Set<Int>, Boolean
    ) -> Result<at.nichtzuspaet.app.data.RoutePreviewResult>,
    onSave: (TransitAlarm) -> Unit,
    onDelete: ((String) -> Unit)? = null,
    onTestRinging: ((TransitAlarm) -> Unit)? = null,
) {
    val palette = LocalViennaPalette.current
    val scope = rememberCoroutineScope()

    val defaultHome = savedPlaces.firstOrNull { it.isHome }
        ?: savedPlaces.firstOrNull()
        ?: Place("home_fb", "Zuhause", "Wien Westbahnhof", 48.1966, 16.3378, true)
    val defaultDest = savedPlaces.firstOrNull { !it.isHome }
        ?: Place("uni_fb", "Uni Wien", "Universität Wien", 48.2132, 16.3600)

    var originType by remember { mutableStateOf(existingAlarm?.originType ?: OriginType.SAVED_PLACE) }
    var originPlace by remember { mutableStateOf(existingAlarm?.originPlace ?: defaultHome) }
    var destinationPlace by remember { mutableStateOf(existingAlarm?.destinationPlace ?: defaultDest) }
    var targetHour by remember { mutableIntStateOf(existingAlarm?.targetArrivalHour ?: 9) }
    var targetMinute by remember { mutableIntStateOf(existingAlarm?.targetArrivalMinute ?: 0) }
    var arrivalBuffer by remember { mutableIntStateOf(existingAlarm?.arrivalBufferMinutes ?: settings.defaultArrivalBufferMinutes) }
    var prepLead by remember { mutableIntStateOf(existingAlarm?.prepLeadMinutes ?: settings.defaultPrepLeadMinutes) }
    var maxPullForward by remember { mutableIntStateOf(existingAlarm?.maxPullForwardMinutes ?: settings.defaultMaxPullForwardMinutes) }
    var snoozeMinutes by remember { mutableIntStateOf(existingAlarm?.snoozeMinutes ?: 5) }
    var vibrate by remember { mutableStateOf(existingAlarm?.vibrate ?: true) }
    var departureReminderEnabled by remember {
        mutableStateOf(existingAlarm?.departureReminderEnabled ?: settings.defaultDepartureReminderEnabled)
    }
    var departureReminderMinutes by remember {
        mutableIntStateOf(existingAlarm?.departureReminderMinutesBeforeVehicle ?: settings.defaultDepartureReminderMinutes)
    }
    var liveCompanionEnabled by remember {
        mutableStateOf(existingAlarm?.liveCompanionEnabled ?: settings.liveCompanionFeatureEnabled)
    }
    var useUntisTimetable by remember {
        mutableStateOf(existingAlarm?.useUntisTimetable ?: false)
    }
    var repeatDays by remember { mutableStateOf(existingAlarm?.repeatDays ?: setOf(1, 2, 3, 4, 5)) }
    var showAdvanced by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var pickingForOrigin by remember { mutableStateOf<Boolean?>(null) }

    // Live preview state
    var previewItinerary by remember { mutableStateOf(existingAlarm?.selectedItinerary) }
    var previewAlternatives by remember { mutableStateOf(existingAlarm?.alternativeItineraries.orEmpty()) }
    var previewUntisNote by remember { mutableStateOf(existingAlarm?.untisNote) }
    var effectiveHour by remember { mutableIntStateOf(targetHour) }
    var effectiveMinute by remember { mutableIntStateOf(targetMinute) }
    var previewLoading by remember { mutableStateOf(false) }
    var previewError by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(
        originType,
        originPlace,
        destinationPlace,
        targetHour,
        targetMinute,
        arrivalBuffer,
        prepLead,
        repeatDays,
        useUntisTimetable,
    ) {
        previewLoading = true
        previewError = null
        delay(350) // debounce rapid edits
        val res = onPreviewRoutes(
            originType,
            originPlace,
            destinationPlace,
            targetHour,
            targetMinute,
            arrivalBuffer,
            prepLead,
            repeatDays,
            useUntisTimetable,
        )
        res.onSuccess { preview ->
            previewItinerary = preview.itineraries.firstOrNull()
            previewAlternatives = preview.itineraries.drop(1)
            previewUntisNote = preview.untisNote
            effectiveHour = preview.effectiveArrivalHour
            effectiveMinute = preview.effectiveArrivalMinute
            if (preview.itineraries.isEmpty()) previewError = "Keine Verbindung gefunden"
        }.onFailure {
            previewError = "Offline — nutzt sichere Schätzung"
        }
        previewLoading = false
    }

    val previewWakeText = remember(previewItinerary, prepLead, targetHour, targetMinute, arrivalBuffer, repeatDays) {
        val it = previewItinerary
        if (it != null) {
            val sched = AlarmCalculator.computeSchedule(it, prepLead, maxPullForward, null, false)
            AlarmCalculator.formatTime(sched.scheduledWakeEpochMillis)
        } else {
            val target = AlarmCalculator.nextTargetArrival(targetHour, targetMinute, repeatDays)
            val arr = AlarmCalculator.effectiveArrivalDeadline(target, arrivalBuffer)
            val estLeave = arr.minusMinutes(35)
            val estWake = estLeave.minusMinutes(prepLead.toLong())
            AlarmCalculator.formatTime(estWake.toInstant().toEpochMilli())
        }
    }
    val previewLeaveText = remember(previewItinerary, targetHour, targetMinute, arrivalBuffer, repeatDays) {
        previewItinerary?.let { AlarmCalculator.formatIsoTime(it.startTimeIso) } ?: run {
            val target = AlarmCalculator.nextTargetArrival(targetHour, targetMinute, repeatDays)
            val arr = AlarmCalculator.effectiveArrivalDeadline(target, arrivalBuffer)
            AlarmCalculator.formatTime(arr.minusMinutes(35).toInstant().toEpochMilli())
        }
    }
    val previewArrText = remember(previewItinerary, targetHour, targetMinute, arrivalBuffer, repeatDays) {
        previewItinerary?.let { AlarmCalculator.formatIsoTime(it.endTimeIso) } ?: run {
            val target = AlarmCalculator.nextTargetArrival(targetHour, targetMinute, repeatDays)
            val arr = AlarmCalculator.effectiveArrivalDeadline(target, arrivalBuffer)
            AlarmCalculator.formatTime(arr.toInstant().toEpochMilli())
        }
    }

    fun buildCurrentAlarm(): TransitAlarm {
        val base = TransitAlarm(
            id = existingAlarm?.id ?: UUID.randomUUID().toString(),
            enabled = true,
            originType = originType,
            originPlace = originPlace,
            destinationPlace = destinationPlace,
            targetArrivalHour = targetHour,
            targetArrivalMinute = targetMinute,
            arrivalBufferMinutes = arrivalBuffer,
            prepLeadMinutes = prepLead,
            maxPullForwardMinutes = maxPullForward,
            repeatDays = repeatDays,
            snoozeMinutes = snoozeMinutes,
            vibrate = vibrate,
            departureReminderEnabled = departureReminderEnabled,
            departureReminderMinutesBeforeVehicle = departureReminderMinutes,
            liveCompanionEnabled = liveCompanionEnabled,
            useUntisTimetable = useUntisTimetable,
            untisNote = previewUntisNote ?: existingAlarm?.untisNote,
            selectedItinerary = previewItinerary,
            alternativeItineraries = previewAlternatives,
        )
        return if (previewItinerary != null) {
            val s = AlarmCalculator.computeSchedule(previewItinerary!!, prepLead, maxPullForward, null, false)
            base.copy(
                baselineWakeEpochMillis = s.baselineWakeEpochMillis,
                scheduledWakeEpochMillis = s.scheduledWakeEpochMillis,
                scheduledLeaveEpochMillis = s.scheduledLeaveEpochMillis,
                scheduledArrivalEpochMillis = s.scheduledArrivalEpochMillis,
                status = s.status,
                statusMessage = s.statusMessage,
            )
        } else {
            val fb = AlarmCalculator.computeOfflineFallback(base)
            base.copy(
                baselineWakeEpochMillis = fb.baselineWakeEpochMillis,
                scheduledWakeEpochMillis = fb.scheduledWakeEpochMillis,
                scheduledLeaveEpochMillis = fb.scheduledLeaveEpochMillis,
                scheduledArrivalEpochMillis = fb.scheduledArrivalEpochMillis,
                status = fb.status,
                statusMessage = fb.statusMessage,
            )
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Zurück",
                            tint = palette.text,
                        )
                    }
                    Text(
                        text = if (existingAlarm == null) "Neuer Wecker" else "Wecker bearbeiten",
                        color = palette.text,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 24.sp,
                    )
                }
                ThemeTogglePill(currentTheme = settings.designTheme, onToggle = onToggleTheme)
            }
        }

        // Von / Nach Card
        item {
            GlassCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { pickingForOrigin = true }
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Von", color = palette.muted, fontFamily = ManropeFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(
                        text = if (originType == OriginType.CURRENT_GPS) "Aktueller Standort (GPS)" else originPlace.label,
                        color = palette.text,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                    )
                }
                HorizontalDivider(color = palette.edge)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { pickingForOrigin = false }
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Nach", color = palette.muted, fontFamily = ManropeFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(
                        text = destinationPlace.label,
                        color = palette.text,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                    )
                }
            }
        }

        // Quick favorite destination chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                savedPlaces.forEach { place ->
                    val selected = destinationPlace.id == place.id
                    Surface(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { destinationPlace = place },
                        shape = CircleShape,
                        color = if (selected) palette.accent else palette.card,
                        contentColor = if (selected) palette.onAccent else palette.text,
                        border = BorderStroke(1.dp, palette.edge),
                    ) {
                        Text(
                            text = place.label,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }

        // Times Card
        item {
            GlassCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showTimePicker = true }
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (useUntisTimetable) "Stundenbeginn (via WebUntis)" else "Ankunft",
                            color = palette.muted,
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                        )
                        if (useUntisTimetable) {
                            Text(
                                text = previewUntisNote ?: "Ersatzzeit: %02d:%02d".format(targetHour, targetMinute),
                                color = palette.accent,
                                fontFamily = ManropeFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                            )
                        }
                    }
                    Text(
                        text = if (useUntisTimetable) {
                            "%02d:%02d".format(effectiveHour, effectiveMinute)
                        } else {
                            "%02d:%02d".format(targetHour, targetMinute)
                        },
                        color = palette.accent,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                    )
                }
                HorizontalDivider(color = palette.edge)
                StepperRow(
                    label = "Ankunftspuffer",
                    valueText = "$arrivalBuffer min",
                    onDecrement = { arrivalBuffer = (arrivalBuffer - 1).coerceAtLeast(0) },
                    onIncrement = { arrivalBuffer = (arrivalBuffer + 1).coerceAtMost(45) },
                )
                HorizontalDivider(color = palette.edge)
                StepperRow(
                    label = "Vorlauf vor dem Losgehen",
                    valueText = "$prepLead min",
                    onDecrement = { prepLead = (prepLead - 5).coerceAtLeast(10) },
                    onIncrement = { prepLead = (prepLead + 5).coerceAtMost(240) },
                )
            }
        }

        // Weekday selector
        item {
            val dayPairs = listOf(1 to "Mo", 2 to "Di", 3 to "Mi", 4 to "Do", 5 to "Fr", 6 to "Sa", 7 to "So")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                dayPairs.forEach { (iso, label) ->
                    val on = iso in repeatDays
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(if (on) palette.accent else palette.card)
                            .border(1.dp, palette.edge, CircleShape)
                            .clickable {
                                repeatDays = if (on) repeatDays - iso else repeatDays + iso
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            color = if (on) palette.onAccent else palette.text,
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }

        // Post-wakeup Losgeh-Wecker & Live-Begleiter Card
        item {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Losgeh-Wecker nach dem Aufstehen",
                            color = palette.text,
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        )
                        Text(
                            text = "Weckt dich vor Abfahrt deines ersten Fahrzeugs",
                            color = palette.muted,
                            fontFamily = ManropeFontFamily,
                            fontSize = 12.sp,
                        )
                    }
                    Switch(checked = departureReminderEnabled, onCheckedChange = { departureReminderEnabled = it })
                }
                AnimatedVisibility(visible = departureReminderEnabled) {
                    Column {
                        HorizontalDivider(color = palette.edge, modifier = Modifier.padding(vertical = 4.dp))
                        StepperRow(
                            label = "Minuten vor 1. Fahrzeug",
                            valueText = "$departureReminderMinutes min",
                            onDecrement = { departureReminderMinutes = (departureReminderMinutes - 1).coerceAtLeast(2) },
                            onIncrement = { departureReminderMinutes = (departureReminderMinutes + 1).coerceAtMost(45) },
                        )
                    }
                }
                HorizontalDivider(color = palette.edge, modifier = Modifier.padding(vertical = 4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Live-Reisebegleiter (optional)",
                            color = palette.text,
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        )
                        Text(
                            text = "Zeigt nächsten Schritt & Alternativen bei Verspätung",
                            color = palette.muted,
                            fontFamily = ManropeFontFamily,
                            fontSize = 12.sp,
                        )
                    }
                    Switch(checked = liveCompanionEnabled, onCheckedChange = { liveCompanionEnabled = it })
                }
                HorizontalDivider(color = palette.edge, modifier = Modifier.padding(vertical = 4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Mit WebUntis-Stundenplan koppeln",
                            color = palette.text,
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        )
                        Text(
                            text = if (settings.untisConfig.connected) {
                                "Passt Wecker automatisch an, falls Stunden entfallen (${settings.untisConfig.schoolDisplayName})"
                            } else {
                                "Zuerst unter Einstellungen → WebUntis verbinden"
                            },
                            color = palette.muted,
                            fontFamily = ManropeFontFamily,
                            fontSize = 12.sp,
                        )
                    }
                    Switch(
                        checked = useUntisTimetable,
                        enabled = settings.untisConfig.connected,
                        onCheckedChange = { useUntisTimetable = it },
                    )
                }
            }
        }

        // Expandable Advanced Card
        item {
            GlassCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showAdvanced = !showAdvanced }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Erweitert", color = palette.muted, fontFamily = ManropeFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(if (showAdvanced) "▴" else "▾", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }

                AnimatedVisibility(visible = showAdvanced) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HorizontalDivider(color = palette.edge)
                        StepperRow(
                            label = "Max. automatisch vorziehen",
                            valueText = "$maxPullForward min",
                            onDecrement = { maxPullForward = (maxPullForward - 5).coerceAtLeast(0) },
                            onIncrement = { maxPullForward = (maxPullForward + 5).coerceAtMost(90) },
                        )
                        StepperRow(
                            label = "Schlummern (Snooze)",
                            valueText = "$snoozeMinutes min",
                            onDecrement = { snoozeMinutes = (snoozeMinutes - 1).coerceAtLeast(1) },
                            onIncrement = { snoozeMinutes = (snoozeMinutes + 1).coerceAtMost(20) },
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Vibration", color = palette.muted, fontFamily = ManropeFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Switch(checked = vibrate, onCheckedChange = { vibrate = it })
                        }
                        if (onTestRinging != null) {
                            SecondaryPillButton(
                                text = "Klingel-Screen testen",
                                onClick = { onTestRinging(buildCurrentAlarm()) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }

        // Live-Vorschau Hero Card
        item {
            GlassCard(tone = CardTone.HERO) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Live-Vorschau", color = palette.muted, fontFamily = ManropeFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    if (previewLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.accent)
                    } else if (previewError != null) {
                        Text(previewError!!, color = palette.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = previewWakeText,
                        color = palette.text,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 48.sp,
                        lineHeight = 52.sp,
                    )
                    LineChainRow(legs = previewItinerary?.legs.orEmpty())
                }
                Text(
                    text = "Losgehen $previewLeaveText → Ankunft $previewArrText",
                    color = palette.text,
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                )
            }
        }

        item {
            PrimaryPillButton(
                text = if (isSaving) "Speichere & plane…" else "Wecker speichern",
                enabled = !isSaving,
                onClick = {
                    isSaving = true
                    onSave(buildCurrentAlarm())
                },
            )
            if (existingAlarm != null && onDelete != null) {
                Spacer(Modifier.height(10.dp))
                SecondaryPillButton(
                    text = "Wecker löschen",
                    onClick = { onDelete(existingAlarm.id) },
                    modifier = Modifier.fillMaxWidth(),
                    minHeight = 48.dp,
                )
            }
        }
    }

    if (showTimePicker) {
        val state = rememberTimePickerState(initialHour = targetHour, initialMinute = targetMinute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Gewünschte Ankunftszeit", fontFamily = ManropeFontFamily, fontWeight = FontWeight.Bold) },
            text = { TimePicker(state = state) },
            confirmButton = {
                TextButton(onClick = {
                    targetHour = state.hour
                    targetMinute = state.minute
                    showTimePicker = false
                }) { Text("Übernehmen") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Abbrechen") }
            },
        )
    }

    val isOriginPick = pickingForOrigin
    if (isOriginPick != null) {
        PlaceSearchDialog(
            title = if (isOriginPick) "Startpunkt wählen" else "Zielort (Adresse oder Haltestelle)",
            allowGps = isOriginPick,
            savedPlaces = savedPlaces,
            onSearch = onSearchPlaces,
            onSelectGps = {
                originType = OriginType.CURRENT_GPS
                pickingForOrigin = null
            },
            onSelectPlace = { selected ->
                if (isOriginPick) {
                    originType = OriginType.SAVED_PLACE
                    originPlace = selected
                } else {
                    destinationPlace = selected
                }
                pickingForOrigin = null
            },
            onDismiss = { pickingForOrigin = null },
        )
    }
}

@Composable
fun StepperRow(
    label: String,
    valueText: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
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
            color = palette.muted,
            fontFamily = ManropeFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SmallRoundStepButton("−", onDecrement)
            Text(
                text = valueText,
                color = palette.text,
                fontFamily = ManropeFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
            )
            SmallRoundStepButton("+", onIncrement)
        }
    }
}

@Composable
private fun SmallRoundStepButton(text: String, onClick: () -> Unit) {
    val palette = LocalViennaPalette.current
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(palette.card)
            .border(1.dp, palette.edge, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = palette.text, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
    }
}

@Composable
fun PlaceSearchDialog(
    title: String,
    allowGps: Boolean,
    savedPlaces: List<Place>,
    onSearch: suspend (String) -> List<Place>,
    onSelectGps: () -> Unit,
    onSelectPlace: (Place) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect(query) {
        if (query.trim().length < 2) {
            results = emptyList()
            return@LaunchedEffect
        }
        loading = true
        delay(300)
        results = onSearch(query)
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontFamily = ManropeFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Adresse oder Haltestelle suchen…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (allowGps) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onSelectGps),
                        shape = RoundedCornerShape(14.dp),
                        tonalElevation = 2.dp,
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Aktueller Standort (GPS)", fontFamily = ManropeFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }
                }
                if (loading) {
                    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    }
                } else {
                    val listToShow = if (query.trim().length >= 2) results else savedPlaces
                    LazyColumn(
                        modifier = Modifier.height(220.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(listToShow, key = { it.id }) { place ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectPlace(place) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Text(place.label, fontFamily = ManropeFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                if (place.name != place.label) {
                                    Text(place.name, fontFamily = ManropeFontFamily, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Schließen") }
        },
    )
}
