package at.nichtzuspaet.app.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.nichtzuspaet.app.model.AlarmStatus
import at.nichtzuspaet.app.model.DesignTheme
import at.nichtzuspaet.app.model.TransitLeg
import at.nichtzuspaet.app.ui.theme.LocalViennaPalette
import at.nichtzuspaet.app.ui.theme.ManropeFontFamily

enum class CardTone {
    DEFAULT,
    HERO,
    WARN,
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    tone: CardTone = CardTone.DEFAULT,
    onClick: (() -> Unit)? = null,
    contentPaddingVertical: Dp = 14.dp,
    contentPaddingHorizontal: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalViennaPalette.current
    val bg = when (tone) {
        CardTone.DEFAULT -> palette.card
        CardTone.HERO -> palette.heroCard
        CardTone.WARN -> palette.warn
    }
    val shape = RoundedCornerShape(28.dp)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = bg,
        border = BorderStroke(1.dp, palette.edge),
        contentColor = if (tone == CardTone.WARN) palette.onWarn else palette.text,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = contentPaddingHorizontal, vertical = contentPaddingVertical),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
    }
}

@Composable
fun LineBadge(
    lineName: String,
    bgHex: String,
    fgHex: String,
    modifier: Modifier = Modifier,
) {
    val bg = parseHexColor(bgHex, Color(0xFFB5121B))
    val fg = parseHexColor(fgHex, Color.White)
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 36.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = lineName,
            color = fg,
            fontFamily = ManropeFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

@Composable
fun LineChainRow(
    legs: List<TransitLeg>,
    modifier: Modifier = Modifier,
) {
    val palette = LocalViennaPalette.current
    val transit = legs.filter { !it.isWalk && !it.lineName.isNullOrBlank() }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (transit.isEmpty()) {
            Text(
                text = "Fußweg",
                color = palette.muted,
                fontFamily = ManropeFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
            )
        } else {
            transit.take(4).forEachIndexed { idx, leg ->
                if (idx > 0) {
                    Text(
                        text = "→",
                        color = palette.text,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                    )
                }
                LineBadge(
                    lineName = leg.lineName.orEmpty(),
                    bgHex = leg.lineColorHex,
                    fgHex = leg.textColorHex,
                )
            }
        }
    }
}

@Composable
fun StatusChip(
    status: AlarmStatus,
    pulledForwardMinutes: Int = 0,
    modifier: Modifier = Modifier,
) {
    val palette = LocalViennaPalette.current
    val transition = rememberInfiniteTransition(label = "chip_blink")
    val dotAlpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "dot",
    )

    val (bg, fg, label, showDot) = when (status) {
        AlarmStatus.ON_TIME -> Quad(palette.okBg, palette.okFg, "pünktlich", true)
        AlarmStatus.PULLED_FORWARD -> Quad(palette.warn, palette.onWarn, "-$pulledForwardMinutes min früher", true)
        AlarmStatus.OFFLINE_FALLBACK -> Quad(palette.card, palette.text, "Offline-Plan", false)
        AlarmStatus.CALCULATING -> Quad(palette.card, palette.muted, "Prüfe…", true)
    }

    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, if (status == AlarmStatus.ON_TIME || status == AlarmStatus.PULLED_FORWARD) Color.Transparent else palette.edge, CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (showDot) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .alpha(dotAlpha)
                    .clip(CircleShape)
                    .background(fg),
            )
        }
        Text(
            text = label,
            color = fg,
            fontFamily = ManropeFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            maxLines = 1,
        )
    }
}

@Composable
fun OkStatusChip(
    text: String = "aktiv",
    modifier: Modifier = Modifier,
) {
    val palette = LocalViennaPalette.current
    val transition = rememberInfiniteTransition(label = "ok_blink")
    val dotAlpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "ok_dot",
    )
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(palette.okBg)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .alpha(dotAlpha)
                .clip(CircleShape)
                .background(palette.okFg),
        )
        Text(
            text = text,
            color = palette.okFg,
            fontFamily = ManropeFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
        )
    }
}

@Composable
fun PrimaryPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    minHeight: Dp = 52.dp,
    enabled: Boolean = true,
) {
    val palette = LocalViennaPalette.current
    val shape = CircleShape
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = minHeight)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.5f),
        shape = shape,
        color = palette.accent,
        contentColor = palette.onAccent,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = minHeight)
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                fontFamily = ManropeFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp,
            )
        }
    }
}

@Composable
fun SecondaryPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    minHeight: Dp = 44.dp,
) {
    val palette = LocalViennaPalette.current
    val shape = CircleShape
    Surface(
        modifier = modifier
            .defaultMinSize(minHeight = minHeight)
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = palette.card,
        contentColor = palette.text,
        border = BorderStroke(1.dp, palette.edge),
    ) {
        Box(
            modifier = Modifier
                .defaultMinSize(minHeight = minHeight)
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                fontFamily = ManropeFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp,
            )
        }
    }
}

@Composable
fun ThemeTogglePill(
    currentTheme: DesignTheme,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalViennaPalette.current
    val isNight = currentTheme == DesignTheme.NIGHT
    Surface(
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onToggle),
        shape = CircleShape,
        color = palette.card,
        border = BorderStroke(1.dp, palette.edge),
        contentColor = palette.text,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = if (isNight) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                contentDescription = "Design wechseln",
                modifier = Modifier.size(16.dp),
                tint = palette.accent,
            )
            Text(
                text = if (isNight) "Nacht" else "Tag",
                fontFamily = ManropeFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
            )
        }
    }
}

enum class BottomTab(val label: String) {
    ALARMS("Wecker"),
    PLACES("Orte"),
    SETTINGS("Einstellungen"),
}

@Composable
fun FloatingPillNavBar(
    selectedTab: BottomTab,
    onSelect: (BottomTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalViennaPalette.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        shape = CircleShape,
        color = palette.navBg,
        border = BorderStroke(1.dp, palette.edge),
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            BottomTab.entries.forEach { tab ->
                val active = tab == selectedTab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(CircleShape)
                        .background(if (active) palette.accent else Color.Transparent)
                        .clickable { onSelect(tab) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tab.label,
                        color = if (active) palette.onAccent else palette.text,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

fun parseHexColor(hex: String, fallback: Color): Color {
    return runCatching {
        val clean = hex.removePrefix("#")
        val value = clean.toLong(16)
        when (clean.length) {
            6 -> Color((0xFF000000L or value).toInt())
            8 -> Color(value.toInt())
            else -> fallback
        }
    }.getOrDefault(fallback)
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
