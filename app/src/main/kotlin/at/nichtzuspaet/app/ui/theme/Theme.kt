package at.nichtzuspaet.app.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import at.nichtzuspaet.app.model.DesignTheme

@Immutable
data class ViennaPalette(
    val isNight: Boolean,
    val skyTop: Color,
    val skyBottom: Color,
    val card: Color,
    val heroCard: Color,
    val edge: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val onAccent: Color,
    val warn: Color,
    val onWarn: Color,
    val okBg: Color,
    val okFg: Color,
    val navBg: Color,
)

val DayPalette = ViennaPalette(
    isNight = false,
    skyTop = Color(0xFFCFE8FB),
    skyBottom = Color(0xFFFDF3EE),
    card = Color(0xDBFFFFFF), // rgba(255,255,255,0.86)
    heroCard = Color(0xEBFFDAD8), // #ffdad8
    edge = Color(0xFFE3D9D9),
    text = Color(0xFF201A1B),
    muted = Color(0xFF5D5254),
    accent = Color(0xFFA50F22),
    onAccent = Color(0xFFFFFFFF),
    warn = Color(0xFFFFDDB5),
    onWarn = Color(0xFF2B1700),
    okBg = Color(0xFFC9EFD2),
    okFg = Color(0xFF0B3D1C),
    navBg = Color(0xEBFFFFFF),
)

val NightPalette = ViennaPalette(
    isNight = true,
    skyTop = Color(0xFF0C1230),
    skyBottom = Color(0xFF1D2752),
    card = Color(0x990E122A), // rgba(14,18,42,0.60)
    heroCard = Color(0xA6465082), // rgba(70,80,130,0.65)
    edge = Color(0x3DFFFFFF), // rgba(255,255,255,0.24)
    text = Color(0xFFFFFFFF),
    muted = Color(0xFFD5DBEA),
    accent = Color(0xFFFFB4AB),
    onAccent = Color(0xFF410006),
    warn = Color(0xFFFFDDB5),
    onWarn = Color(0xFF2B1700),
    okBg = Color(0xFFC9EFD2),
    okFg = Color(0xFF0B3D1C),
    navBg = Color(0xB30E122A),
)

val LocalViennaPalette = staticCompositionLocalOf { DayPalette }

@Composable
fun NichtZuSpaetTheme(
    designTheme: DesignTheme,
    content: @Composable () -> Unit,
) {
    val target = if (designTheme == DesignTheme.NIGHT) NightPalette else DayPalette
    val anim = tween<Color>(durationMillis = 360)

    val animatedPalette = ViennaPalette(
        isNight = target.isNight,
        skyTop = animateColorAsState(target.skyTop, anim, label = "skyTop").value,
        skyBottom = animateColorAsState(target.skyBottom, anim, label = "skyBottom").value,
        card = animateColorAsState(target.card, anim, label = "card").value,
        heroCard = animateColorAsState(target.heroCard, anim, label = "heroCard").value,
        edge = animateColorAsState(target.edge, anim, label = "edge").value,
        text = animateColorAsState(target.text, anim, label = "text").value,
        muted = animateColorAsState(target.muted, anim, label = "muted").value,
        accent = animateColorAsState(target.accent, anim, label = "accent").value,
        onAccent = animateColorAsState(target.onAccent, anim, label = "onAccent").value,
        warn = target.warn,
        onWarn = target.onWarn,
        okBg = target.okBg,
        okFg = target.okFg,
        navBg = animateColorAsState(target.navBg, anim, label = "navBg").value,
    )

    val m3Scheme = if (target.isNight) {
        darkColorScheme(
            primary = animatedPalette.accent,
            onPrimary = animatedPalette.onAccent,
            background = animatedPalette.skyTop,
            surface = Color(0xFF161C38),
            onBackground = animatedPalette.text,
            onSurface = animatedPalette.text,
            outline = animatedPalette.edge,
        )
    } else {
        lightColorScheme(
            primary = animatedPalette.accent,
            onPrimary = animatedPalette.onAccent,
            background = animatedPalette.skyBottom,
            surface = Color(0xFFFFFFFF),
            onBackground = animatedPalette.text,
            onSurface = animatedPalette.text,
            outline = animatedPalette.edge,
        )
    }

    CompositionLocalProvider(LocalViennaPalette provides animatedPalette) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = ViennaTypography,
            content = content,
        )
    }
}
