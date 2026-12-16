package at.nichtzuspaet.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.nichtzuspaet.app.domain.AlarmCalculator
import at.nichtzuspaet.app.model.DesignTheme
import at.nichtzuspaet.app.model.TransitAlarm
import at.nichtzuspaet.app.model.TransitItinerary
import at.nichtzuspaet.app.model.TransitLeg
import at.nichtzuspaet.app.ui.components.GlassCard
import at.nichtzuspaet.app.ui.components.LineChainRow
import at.nichtzuspaet.app.ui.components.PrimaryPillButton
import at.nichtzuspaet.app.ui.components.SecondaryPillButton
import at.nichtzuspaet.app.ui.components.ThemeTogglePill
import at.nichtzuspaet.app.ui.components.parseHexColor
import at.nichtzuspaet.app.ui.theme.LocalViennaPalette
import at.nichtzuspaet.app.ui.theme.ManropeFontFamily

@Composable
fun RouteDetailScreen(
    alarm: TransitAlarm,
    designTheme: DesignTheme,
    liveCompanionFeatureEnabled: Boolean,
    onBack: () -> Unit,
    onToggleTheme: () -> Unit,
    onSelectItinerary: (TransitItinerary) -> Unit,
    onStartLiveCompanion: () -> Unit,
    onEditAlarm: () -> Unit,
) {
    val palette = LocalViennaPalette.current
    val allItineraries = remember(alarm) {
        buildList {
            alarm.selectedItinerary?.let { add(it) }
            addAll(alarm.alternativeItineraries)
        }.distinctBy { it.id }
    }
    var activeItinerary by remember(alarm) { mutableStateOf(alarm.selectedItinerary ?: allItineraries.firstOrNull()) }

    val transition = rememberInfiniteTransition(label = "ride_dot")
    val rideProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing)),
        label = "ride",
    )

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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Zurück",
                            tint = palette.text,
                        )
                    }
                    Text(
                        text = "Deine Verbindung",
                        color = palette.text,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 24.sp,
                    )
                }
                ThemeTogglePill(currentTheme = designTheme, onToggle = onToggleTheme)
            }
        }

        val itin = activeItinerary
        if (itin != null) {
            item {
                val startStr = AlarmCalculator.formatIsoTime(itin.startTimeIso)
                val endStr = AlarmCalculator.formatIsoTime(itin.endTimeIso)
                val transferLabel = if (itin.transfers == 1) "1 Umstieg" else "${itin.transfers} Umstiege"
                Text(
                    text = "$startStr – $endStr · ${itin.durationMinutes} min · $transferLabel · Abschnitte antippen für Halte",
                    color = palette.muted,
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            item {
                GlassCard(contentPaddingVertical = 16.dp) {
                    itin.legs.forEach { leg ->
                        RouteLegTimelineRow(leg = leg, rideProgress = rideProgress)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = AlarmCalculator.formatIsoTime(itin.endTimeIso),
                            color = palette.text,
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp,
                            modifier = Modifier.width(46.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = alarm.destinationPlace.label,
                                color = palette.text,
                                fontFamily = ManropeFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                            )
                            Text(
                                text = "${alarm.arrivalBufferMinutes} min vor deiner Ankunftszeit",
                                color = palette.muted,
                                fontFamily = ManropeFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                            )
                        }
                    }
                }
            }
        }

        val alternatives = allItineraries.filter { it.id != activeItinerary?.id }
        if (alternatives.isNotEmpty()) {
            item {
                Text(
                    text = "Alternative",
                    color = palette.muted,
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )
            }
            items(alternatives, key = { it.id }) { alt ->
                GlassCard(onClick = { activeItinerary = alt }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LineChainRow(legs = alt.legs, modifier = Modifier.weight(1f))
                        Text(
                            text = "Ankunft ${AlarmCalculator.formatIsoTime(alt.endTimeIso)}",
                            color = palette.text,
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        )
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            if (itin != null) {
                PrimaryPillButton(
                    text = "Diese Route verwenden",
                    onClick = { onSelectItinerary(itin) },
                )
            }
            if (liveCompanionFeatureEnabled) {
                Spacer(Modifier.height(8.dp))
                SecondaryPillButton(
                    text = "Live-Begleiter & Losgeh-Wecker jetzt starten",
                    onClick = onStartLiveCompanion,
                    modifier = Modifier.fillMaxWidth(),
                    minHeight = 48.dp,
                )
            }
            Spacer(Modifier.height(8.dp))
            SecondaryPillButton(
                text = "Wecker bearbeiten",
                onClick = onEditAlarm,
                modifier = Modifier.fillMaxWidth(),
                minHeight = 48.dp,
            )
        }
    }
}

@Composable
private fun RouteLegTimelineRow(
    leg: TransitLeg,
    rideProgress: Float,
) {
    val palette = LocalViennaPalette.current
    val lineColor = parseHexColor(leg.lineColorHex, Color(0xFFB5121B))
    var expanded by remember(leg.startTimeIso) { mutableStateOf(false) }
    val canExpand = !leg.isWalk

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(10.dp))
            .then(if (canExpand) Modifier.clickable { expanded = !expanded } else Modifier),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = AlarmCalculator.formatIsoTime(leg.startTimeIso),
            color = palette.text,
            fontFamily = ManropeFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 14.sp,
            modifier = Modifier.width(46.dp),
        )

        Box(
            modifier = Modifier
                .width(12.dp)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                if (leg.isWalk) {
                    drawLine(
                        color = Color(0xFF8A8F98),
                        start = Offset(cx, 6f),
                        end = Offset(cx, size.height - 6f),
                        strokeWidth = 6.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 16f), 0f),
                    )
                } else {
                    drawLine(
                        color = lineColor,
                        start = Offset(cx, 4f),
                        end = Offset(cx, size.height - 4f),
                        strokeWidth = 6.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    val yPos = 10f + (size.height - 20f).coerceAtLeast(0f) * rideProgress
                    val alpha = when {
                        rideProgress < 0.15f -> rideProgress / 0.15f
                        rideProgress > 0.85f -> (1f - rideProgress) / 0.15f
                        else -> 1f
                    }
                    drawCircle(
                        color = Color(0xFF222222).copy(alpha = alpha),
                        radius = 6.dp.toPx(),
                        center = Offset(cx, yPos),
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = alpha),
                        radius = 4.dp.toPx(),
                        center = Offset(cx, yPos),
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = 14.dp),
        ) {
            val title = if (leg.isWalk) {
                leg.fromName.ifBlank { "Fußweg" }
            } else {
                buildString {
                    append(leg.lineName ?: leg.mode)
                    if (!leg.headsign.isNullOrBlank()) {
                        append(" Richtung ")
                        append(leg.headsign)
                    }
                }
            }
            val sub = if (leg.isWalk) {
                "${leg.durationMinutes} min Fußweg"
            } else {
                val statusPart = when {
                    leg.cancelled -> "AUSFALL"
                    leg.delayMinutes > 0 -> "+${leg.delayMinutes} min Verspätung"
                    leg.realTime -> "pünktlich (Live)"
                    else -> "${leg.durationMinutes} min"
                }
                val trackPart = leg.track?.let { " · Steig $it" }.orEmpty()
                "ab ${leg.fromName}$trackPart · bis ${leg.toName} · $statusPart"
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    color = palette.text,
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.weight(1f),
                )
                if (canExpand) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = "Details aufklappen",
                        tint = palette.muted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Text(
                text = sub,
                color = palette.muted,
                fontFamily = ManropeFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
            )

            AnimatedVisibility(visible = expanded && canExpand) {
                Column(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val details = buildList {
                        leg.agencyName?.takeIf { it.isNotBlank() }?.let { add(it) }
                        add("Fahrtzeit ${leg.durationMinutes} min")
                        add("Ausstieg ${AlarmCalculator.formatIsoTime(leg.endTimeIso)}")
                    }.joinToString(" · ")
                    Text(
                        text = details,
                        color = palette.accent,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                    )
                    if (leg.intermediateStops.isNotEmpty()) {
                        Text(
                            text = "Zwischenhalte (${leg.intermediateStops.size}):",
                            color = palette.muted,
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                        )
                        leg.intermediateStops.forEach { stop ->
                            val timeStr = if (stop.timeIso.isNotBlank()) {
                                AlarmCalculator.formatIsoTime(stop.timeIso) + " · "
                            } else ""
                            Text(
                                text = "• $timeStr${stop.name}",
                                color = palette.text.copy(alpha = 0.88f),
                                fontFamily = ManropeFontFamily,
                                fontSize = 12.sp,
                            )
                        }
                    } else {
                        Text(
                            text = "Direkte Fahrt ohne Zwischenhalte",
                            color = palette.muted,
                            fontFamily = ManropeFontFamily,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }
    }
}
