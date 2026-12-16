package at.nichtzuspaet.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.nichtzuspaet.app.domain.AlarmCalculator
import at.nichtzuspaet.app.model.ActiveCountdown
import at.nichtzuspaet.app.model.DesignTheme
import at.nichtzuspaet.app.model.TransitAlarm
import at.nichtzuspaet.app.ui.components.CardTone
import at.nichtzuspaet.app.ui.components.GlassCard
import at.nichtzuspaet.app.ui.components.LineBadge
import at.nichtzuspaet.app.ui.components.LineChainRow
import at.nichtzuspaet.app.ui.components.PrimaryPillButton
import at.nichtzuspaet.app.ui.components.SecondaryPillButton
import at.nichtzuspaet.app.ui.components.StatusChip
import at.nichtzuspaet.app.ui.components.ThemeTogglePill
import at.nichtzuspaet.app.ui.theme.LocalViennaPalette
import at.nichtzuspaet.app.ui.theme.ManropeFontFamily

@Composable
fun AlarmListScreen(
    alarms: List<TransitAlarm>,
    activeCountdown: ActiveCountdown?,
    designTheme: DesignTheme,
    onToggleTheme: () -> Unit,
    onAddAlarm: () -> Unit,
    onOpenRouteDetail: (TransitAlarm) -> Unit,
    onEditAlarm: (TransitAlarm) -> Unit,
    onDeleteAlarm: (String) -> Unit,
    onToggleAlarm: (String, Boolean) -> Unit,
    onRefreshAlarm: (String) -> Unit,
    onRerouteCompanion: () -> Unit,
    onAcceptCompanionAlternative: () -> Unit,
    onDismissCountdown: () -> Unit,
) {
    val palette = LocalViennaPalette.current
    var pendingDeleteAlarm by remember { mutableStateOf<TransitAlarm?>(null) }

    val nextActive = alarms
        .filter { it.enabled && it.scheduledWakeEpochMillis != null }
        .minByOrNull { it.scheduledWakeEpochMillis ?: Long.MAX_VALUE }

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
                    text = "Deine Wecker",
                    color = palette.text,
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 28.sp,
                )
                ThemeTogglePill(
                    currentTheme = designTheme,
                    onToggle = onToggleTheme,
                )
            }
        }

        if (activeCountdown != null) {
            item {
                GlassCard(tone = CardTone.WARN) {
                    Text(
                        text = "Live-Reisebegleiter · ${activeCountdown.destinationName}",
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = palette.onWarn.copy(alpha = 0.75f),
                    )
                    Text(
                        text = activeCountdown.nextStepTitle.ifBlank {
                            "Losgehen in ${AlarmCalculator.formatCountdown(activeCountdown.leaveEpochMillis)}"
                        },
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 19.sp,
                        color = palette.onWarn,
                    )
                    Text(
                        text = activeCountdown.nextStepSubtitle.ifBlank {
                            "um ${AlarmCalculator.formatTime(activeCountdown.leaveEpochMillis)} · ${activeCountdown.lineSummary}"
                        },
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = palette.onWarn.copy(alpha = 0.85f),
                    )
                    if (activeCountdown.departureReminderEpochMillis != null &&
                        activeCountdown.departureReminderEpochMillis > System.currentTimeMillis()
                    ) {
                        Text(
                            text = "Losgeh-Wecker aktiv um ${AlarmCalculator.formatTime(activeCountdown.departureReminderEpochMillis)}",
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = palette.onWarn.copy(alpha = 0.85f),
                        )
                    }
                    if (activeCountdown.alternativeSuggestion != null) {
                        Text(
                            text = "⚠️ ${activeCountdown.alternativeSuggestion}",
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp,
                            color = palette.onWarn,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (activeCountdown.alternativeItinerary != null) {
                            SecondaryPillButton(
                                text = "Neue Route nehmen",
                                onClick = onAcceptCompanionAlternative,
                                minHeight = 40.dp,
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            SecondaryPillButton(
                                text = "Verpasst / Neu planen",
                                onClick = onRerouteCompanion,
                                minHeight = 40.dp,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        SecondaryPillButton(
                            text = "Fertig",
                            onClick = onDismissCountdown,
                            minHeight = 40.dp,
                        )
                    }
                }
            }
        }

        if (nextActive != null && nextActive.scheduledWakeEpochMillis != null) {
            item {
                val wakeMillis = nextActive.scheduledWakeEpochMillis
                val leaveText = nextActive.scheduledLeaveEpochMillis?.let { AlarmCalculator.formatTime(it) } ?: "--:--"
                val arrText = nextActive.scheduledArrivalEpochMillis?.let { AlarmCalculator.formatTime(it) } ?: "--:--"
                GlassCard(
                    tone = CardTone.HERO,
                    onClick = { onOpenRouteDetail(nextActive) },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Nächster Wecker in ${AlarmCalculator.formatCountdown(wakeMillis)}",
                            color = palette.muted,
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        )
                        IconButton(
                            onClick = { onRefreshAlarm(nextActive.id) },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Live aktualisieren",
                                tint = palette.muted,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Text(
                        text = AlarmCalculator.formatTime(wakeMillis),
                        color = palette.text,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 72.sp,
                        lineHeight = 76.sp,
                    )
                    Text(
                        text = "Losgehen $leaveText · Ankunft $arrText · ${nextActive.destinationPlace.label}",
                        color = palette.text,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                    )
                }
            }
        }

        if (alarms.isEmpty()) {
            item {
                GlassCard {
                    Text(
                        text = "Noch kein Öffi-Wecker aktiv",
                        color = palette.text,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                    )
                    Text(
                        text = "Lege deinen ersten Wecker an — wir berechnen automatisch deine Wiener-Linien- & ÖBB-Verbindung, damit du immer pünktlich ankommst.",
                        color = palette.muted,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                    )
                }
            }
        } else {
            items(alarms, key = { it.id }) { alarm ->
                AlarmListItemCard(
                    alarm = alarm,
                    onOpenDetail = { onOpenRouteDetail(alarm) },
                    onEdit = { onEditAlarm(alarm) },
                    onDeleteRequest = { pendingDeleteAlarm = alarm },
                    onToggle = { enabled -> onToggleAlarm(alarm.id, enabled) },
                )
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            PrimaryPillButton(
                text = "+ Neuer Wecker",
                onClick = onAddAlarm,
            )
        }
    }

    val toDelete = pendingDeleteAlarm
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteAlarm = null },
            title = { Text("Wecker löschen?", fontFamily = ManropeFontFamily, fontWeight = FontWeight.ExtraBold) },
            text = {
                Text(
                    "Soll der Wecker nach „${toDelete.destinationPlace.label}“ wirklich gelöscht werden?",
                    fontFamily = ManropeFontFamily,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteAlarm(toDelete.id)
                    pendingDeleteAlarm = null
                }) { Text("Löschen") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteAlarm = null }) { Text("Abbrechen") }
            },
        )
    }
}

@Composable
private fun AlarmListItemCard(
    alarm: TransitAlarm,
    onOpenDetail: () -> Unit,
    onEdit: () -> Unit,
    onDeleteRequest: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val palette = LocalViennaPalette.current
    var expanded by remember { mutableStateOf(false) }

    val wakeText = alarm.scheduledWakeEpochMillis?.let { AlarmCalculator.formatTime(it) } ?: "--:--"
    val leaveText = alarm.scheduledLeaveEpochMillis?.let { AlarmCalculator.formatTime(it) } ?: "--:--"
    val legs = alarm.selectedItinerary?.legs.orEmpty()

    GlassCard(
        modifier = Modifier.alpha(if (alarm.enabled) 1f else 0.62f),
        onClick = onOpenDetail,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = wakeText,
                color = palette.text,
                fontFamily = ManropeFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 44.sp,
                lineHeight = 48.sp,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusChip(
                    status = alarm.status,
                    pulledForwardMinutes = alarm.pulledForwardMinutes,
                )
                Switch(
                    checked = alarm.enabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = palette.onAccent,
                        checkedTrackColor = palette.accent,
                    ),
                )
            }
        }

        Text(
            text = buildString {
                append("Losgehen um $leaveText · ${alarm.destinationPlace.label}")
                if (alarm.departureReminderEnabled) {
                    append(" · +Losgeh-Wecker")
                }
            },
            color = palette.text,
            fontFamily = ManropeFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
        )

        if (!alarm.untisNote.isNullOrBlank()) {
            Text(
                text = "📚 ${alarm.untisNote}",
                color = palette.accent,
                fontFamily = ManropeFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LineChainRow(
                legs = legs,
                modifier = Modifier.weight(1f),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = AlarmCalculator.formatRepeatDays(alarm.repeatDays),
                    color = palette.muted,
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                )
                IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Wecker bearbeiten",
                        tint = palette.muted,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(onClick = onDeleteRequest, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Wecker löschen",
                        tint = palette.muted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        // Expandable inline timetable preview
        if (legs.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { expanded = !expanded }
                    .padding(top = 4.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (expanded) "Fahrplan ausblenden" else "Fahrplan aufklappen (${legs.size} Abschnitte)",
                    color = palette.accent,
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                )
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(18.dp),
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    HorizontalDivider(color = palette.edge)
                    legs.forEach { leg ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = AlarmCalculator.formatIsoTime(leg.startTimeIso),
                                color = palette.text,
                                fontFamily = ManropeFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp,
                                modifier = Modifier.width(42.dp),
                            )
                            if (!leg.isWalk && !leg.lineName.isNullOrBlank()) {
                                LineBadge(leg.lineName, leg.lineColorHex, leg.textColorHex)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                val title = if (leg.isWalk) {
                                    "Fußweg (${leg.durationMinutes} min)"
                                } else {
                                    "${leg.fromName} → ${leg.toName}"
                                }
                                Text(
                                    text = title,
                                    color = palette.text,
                                    fontFamily = ManropeFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                )
                                val meta = buildList {
                                    if (!leg.isWalk && !leg.track.isNullOrBlank()) add("Steig ${leg.track}")
                                    if (leg.delayMinutes > 0) add("+${leg.delayMinutes} min")
                                    if (!leg.isWalk && leg.intermediateStops.isNotEmpty()) add("${leg.intermediateStops.size + 1} Halte")
                                }.joinToString(" · ")
                                if (meta.isNotBlank()) {
                                    Text(
                                        text = meta,
                                        color = palette.muted,
                                        fontFamily = ManropeFontFamily,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        SecondaryPillButton(
                            text = "Alle Details & Alternativen",
                            onClick = onOpenDetail,
                            minHeight = 36.dp,
                        )
                    }
                }
            }
        }
    }
}
