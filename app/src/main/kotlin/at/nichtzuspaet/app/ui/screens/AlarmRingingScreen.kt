package at.nichtzuspaet.app.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.nichtzuspaet.app.domain.AlarmCalculator
import at.nichtzuspaet.app.model.DesignTheme
import at.nichtzuspaet.app.model.TransitAlarm
import at.nichtzuspaet.app.ui.components.CardTone
import at.nichtzuspaet.app.ui.components.GlassCard
import at.nichtzuspaet.app.ui.components.LineChainRow
import at.nichtzuspaet.app.ui.components.ViennaSkylineBackground
import at.nichtzuspaet.app.ui.theme.LocalViennaPalette
import at.nichtzuspaet.app.ui.theme.ManropeFontFamily
import at.nichtzuspaet.app.ui.theme.NichtZuSpaetTheme
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@Composable
fun AlarmRingingScreen(
    alarm: TransitAlarm?,
    isDepartureReminder: Boolean = false,
    onWakeUp: () -> Unit,
    onSnooze: () -> Unit,
) {
    NichtZuSpaetTheme(designTheme = DesignTheme.NIGHT) {
        val palette = LocalViennaPalette.current
        val transition = rememberInfiniteTransition(label = "ringing_anim")
        val clockScale by transition.animateFloat(
            initialValue = 1.0f,
            targetValue = 1.05f,
            animationSpec = infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "breathe",
        )
        val buttonScale by transition.animateFloat(
            initialValue = 1.0f,
            targetValue = 1.03f,
            animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "pulse",
        )

        val nowText = LocalTime.now(AlarmCalculator.VIENNA_ZONE).format(DateTimeFormatter.ofPattern("HH:mm"))
        val leaveMillis = alarm?.scheduledLeaveEpochMillis
        val arrMillis = alarm?.scheduledArrivalEpochMillis
        val firstLeg = alarm?.selectedItinerary?.transitLegs?.firstOrNull()
        val leaveCountdown = leaveMillis?.let { AlarmCalculator.formatCountdown(it) } ?: "${alarm?.prepLeadMinutes ?: 90} min"
        val leaveTimeStr = leaveMillis?.let { AlarmCalculator.formatTime(it) } ?: "--:--"
        val arrTimeStr = arrMillis?.let { AlarmCalculator.formatTime(it) } ?: "--:--"
        val snoozeMin = if (isDepartureReminder) 3 else (alarm?.snoozeMinutes ?: 5)

        Box(modifier = Modifier.fillMaxSize()) {
            ViennaSkylineBackground(forceNight = true)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Spacer(Modifier.height(16.dp))

                Text(
                    text = if (isDepartureReminder) "Zeit loszugehen!" else "Guten Morgen",
                    color = palette.muted,
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = nowText,
                    color = palette.text,
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 96.sp,
                    lineHeight = 98.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .scale(clockScale),
                )

                if (isDepartureReminder) {
                    GlassCard(tone = CardTone.WARN) {
                        val depMin = alarm?.departureReminderMinutesBeforeVehicle ?: 10
                        Text(
                            text = if (firstLeg != null) {
                                "Linie ${firstLeg.lineName} in $depMin min"
                            } else {
                                "Abfahrt in $depMin min"
                            },
                            color = palette.onWarn,
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 20.sp,
                        )
                        Text(
                            text = if (firstLeg != null) {
                                "ab ${firstLeg.fromName} um ${AlarmCalculator.formatIsoTime(firstLeg.startTimeIso)}"
                            } else {
                                "Jetzt fertig machen & losgehen"
                            },
                            color = palette.onWarn,
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 15.sp,
                        )
                    }
                } else if (alarm != null && alarm.pulledForwardMinutes > 0) {
                    GlassCard(tone = CardTone.WARN) {
                        Text(
                            text = "${alarm.pulledForwardMinutes} min früher geweckt",
                            color = palette.onWarn,
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 20.sp,
                        )
                        Text(
                            text = alarm.statusMessage ?: "Fahrplanänderung auf deiner Strecke",
                            color = palette.onWarn,
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 15.sp,
                        )
                    }
                }

                GlassCard {
                    Text(
                        text = if (isDepartureReminder) "Ziel: ${alarm?.destinationPlace?.label ?: "Ziel"}" else "Losgehen in $leaveCountdown",
                        color = palette.text,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 24.sp,
                    )
                    Text(
                        text = "um $leaveTimeStr · Ankunft $arrTimeStr",
                        color = palette.muted,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    LineChainRow(legs = alarm?.selectedItinerary?.legs.orEmpty())
                }

                Spacer(Modifier.weight(1f))

                val wakeShape = RoundedCornerShape(40.dp)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(112.dp)
                        .scale(buttonScale)
                        .clip(wakeShape)
                        .clickable(onClick = onWakeUp),
                    shape = wakeShape,
                    color = palette.accent,
                    contentColor = palette.onAccent,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (isDepartureReminder) "Ich gehe los" else "Aufstehen",
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 28.sp,
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onSnooze),
                    shape = CircleShape,
                    color = palette.card,
                    contentColor = palette.text,
                    border = BorderStroke(1.dp, palette.edge),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "Schlummern · $snoozeMin min",
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp,
                        )
                    }
                }
            }
        }
    }
}
