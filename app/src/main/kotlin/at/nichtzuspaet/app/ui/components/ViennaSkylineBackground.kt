package at.nichtzuspaet.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import at.nichtzuspaet.app.ui.theme.LocalViennaPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Full-bleed animated Vienna skyline background faithfully matching both designs
 * (Design A "Wiener Tag" & Design B "Wiener Nacht") from Öffi-Wecker.html.
 * Optimized for 120 Hz OLED rendering on Pixel 8a.
 */
@Composable
fun ViennaSkylineBackground(
    modifier: Modifier = Modifier,
    forceNight: Boolean = false,
) {
    val palette = LocalViennaPalette.current
    val isNight = forceNight || palette.isNight

    val skyTop = if (forceNight) Color(0xFF0C1230) else palette.skyTop
    val skyBottom = if (forceNight) Color(0xFF1D2752) else palette.skyBottom

    val transition = rememberInfiniteTransition(label = "vienna_city")
    val ubahnProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing)),
        label = "ubahn",
    )
    val tramProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(13000, easing = LinearEasing)),
        label = "tram",
    )
    val busProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(11000, easing = LinearEasing)),
        label = "bus",
    )
    val cloudDrift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 60f,
        animationSpec = infiniteRepeatable(
            tween(15000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "cloud",
    )
    val starTwinkle by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(2600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "stars",
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        // Reference viewport in HTML prototype is 390 x 844; scale horizontally & anchor skyline at bottom
        val sx = w / 390f
        fun x(v: Float) = v * sx
        // Anchor bottom skyline so y=844 maps to canvas bottom h
        fun y(v: Float) = h - (844f - v) * sx

        // 1. Sky gradient
        drawRect(
            brush = Brush.verticalGradient(listOf(skyTop, skyBottom)),
            size = size,
        )

        // 2. Celestial body + clouds (day) or stars (night)
        if (!isNight) {
            drawCircle(
                color = Color(0xFFFFD97A),
                radius = x(22f),
                center = Offset(x(330f), (54f * sx).coerceAtLeast(88f)),
            )
            drawOval(
                color = Color.White.copy(alpha = 0.92f),
                topLeft = Offset(x(18f + cloudDrift * 0.7f), (78f * sx).coerceAtLeast(110f)),
                size = Size(x(84f), x(26f)),
            )
            drawOval(
                color = Color.White.copy(alpha = 0.85f),
                topLeft = Offset(x(208f + cloudDrift), (164f * sx).coerceAtLeast(185f)),
                size = Size(x(84f), x(26f)),
            )
        } else {
            drawCircle(
                color = Color(0xFFFFF4C9),
                radius = x(18f),
                center = Offset(x(330f), (54f * sx).coerceAtLeast(88f)),
            )
            val starPoints = listOf(
                30f to 62f, 97f to 53f, 194f to 106f, 291f to 159f, 365f to 212f,
                95f to 265f, 192f to 318f, 289f to 371f, 145f to 42f, 240f to 140f,
                55f to 180f, 340f to 280f, 120f to 350f, 260f to 70f, 180f to 210f,
            )
            starPoints.forEachIndexed { i, (px, py) ->
                val alpha = if (i % 2 == 0) starTwinkle else (1.25f - starTwinkle).coerceIn(0.25f, 1f)
                drawCircle(
                    color = Color.White.copy(alpha = alpha),
                    radius = x(1.6f),
                    center = Offset(x(px), py * sx),
                )
            }
        }

        // 3. Riesenrad (Prater Ferris wheel)
        val landmarkColor = if (isNight) Color(0xFF1D2752) else Color(0xFFB7CBE0)
        val wheelCenter = Offset(x(78f), y(600f))
        val wheelR = x(70f)
        drawCircle(
            color = landmarkColor,
            radius = wheelR,
            center = wheelCenter,
            style = Stroke(width = x(4f)),
        )
        for (deg in 0 until 180 step 45) {
            val rad = deg * PI / 180.0
            val dx = (cos(rad) * wheelR).toFloat()
            val dy = (sin(rad) * wheelR).toFloat()
            drawLine(
                color = landmarkColor,
                start = Offset(wheelCenter.x - dx, wheelCenter.y - dy),
                end = Offset(wheelCenter.x + dx, wheelCenter.y + dy),
                strokeWidth = x(3.5f),
            )
        }
        drawLine(landmarkColor, wheelCenter, Offset(x(38f), y(720f)), strokeWidth = x(4f))
        drawLine(landmarkColor, wheelCenter, Offset(x(118f), y(720f)), strokeWidth = x(4f))

        // 4. Stephansdom silhouette
        val domPath = Path().apply {
            moveTo(x(262f), y(730f))
            lineTo(x(262f), y(600f))
            lineTo(x(274f), y(578f))
            lineTo(x(274f), y(540f))
            lineTo(x(282f), y(470f))
            lineTo(x(290f), y(540f))
            lineTo(x(290f), y(578f))
            lineTo(x(302f), y(600f))
            lineTo(x(346f), y(600f))
            lineTo(x(360f), y(630f))
            lineTo(x(360f), y(730f))
            close()
        }
        drawPath(domPath, color = landmarkColor)

        // 5. Buildings + lit windows
        val bldgColor = if (isNight) Color(0xFF2A3566) else Color(0xFF94ABC6)
        val windowColor = if (isNight) Color(0xFFFFD97A) else Color(0xFFEAF6FF)
        val buildings = listOf(
            -4f to 656f, 36f to 622f, 76f to 668f, 116f to 640f, 156f to 674f,
            196f to 610f, 236f to 650f, 276f to 664f, 316f to 632f, 356f to 660f,
        )
        buildings.forEachIndexed { bi, (bx, by) ->
            val bh = 780f - by
            drawRect(
                color = bldgColor,
                topLeft = Offset(x(bx), y(by)),
                size = Size(x(37f), bh * sx),
            )
            var wy = by + 10f
            var row = 0
            while (wy < 712f) {
                for (col in 0..2) {
                    val lit = ((bi + row + col) % 3) != 0
                    drawRoundRect(
                        color = windowColor.copy(alpha = if (lit) 0.9f else 0.35f),
                        topLeft = Offset(x(bx + 6f + col * 11f), y(wy)),
                        size = Size(x(6f), x(9f)),
                        cornerRadius = CornerRadius(x(1f)),
                    )
                }
                wy += 18f
                row++
            }
        }

        // 6. Viaduct (U-Bahn bridge)
        val viaductColor = Color(0xFF7B6F68)
        drawRect(viaductColor, Offset(0f, y(742f)), Size(w, x(8f)))
        listOf(18f, 90f, 162f, 234f, 306f, 378f).forEach { px ->
            drawRect(viaductColor, Offset(x(px), y(750f)), Size(x(10f), x(26f)))
        }

        // 7. Road + tram rails
        val roadColor = if (isNight) Color(0xFF171B2C) else Color(0xFF6D7480)
        drawRect(roadColor, Offset(0f, y(774f)), Size(w, h - y(774f)))
        drawRect(Color(0xFFAAAABB), Offset(0f, y(811f)), Size(w, x(2f)))

        // 8. Animated Silberpfeil U-Bahn on viaduct (left -> right)
        val ubahnX = -280f + ubahnProgress * 680f
        drawUbahn(ubahnX, ::x, ::y, sx, windowColor)

        // 9. Animated red Wiener Straßenbahn (left -> right)
        val tramX = -180f + tramProgress * 580f
        drawTram(tramX, ::x, ::y, sx, windowColor)

        // 10. Animated red Wiener Linien Bus (right -> left)
        val busX = 400f - busProgress * 520f
        drawBus(busX, ::x, ::y, sx, windowColor)
    }
}

private fun DrawScope.drawUbahn(
    baseX: Float,
    x: (Float) -> Float,
    y: (Float) -> Float,
    sx: Float,
    windowColor: Color,
) {
    for (car in 0..2) {
        val cx = baseX + car * 89f
        drawRoundRect(
            color = Color(0xFFE9ECF0),
            topLeft = Offset(x(cx), y(712f)),
            size = Size(x(86f), x(26f)),
            cornerRadius = CornerRadius(x(7f)),
        )
        drawRect(Color(0xFFC4121A), Offset(x(cx), y(731f)), Size(x(86f), x(5f)))
        for (wi in 0..3) {
            drawRoundRect(
                color = windowColor,
                topLeft = Offset(x(cx + 6f + wi * 20f), y(716f)),
                size = Size(x(14f), x(11f)),
                cornerRadius = CornerRadius(x(2f)),
            )
        }
        drawRoundRect(
            color = Color(0xFFC4121A),
            topLeft = Offset(x(cx + 25f), y(715f)),
            size = Size(x(9f), x(21f)),
            cornerRadius = CornerRadius(x(1f)),
        )
        drawCircle(Color(0xFF1D1D22), x(4f), Offset(x(cx + 14f), y(739f)))
        drawCircle(Color(0xFF1D1D22), x(4f), Offset(x(cx + 72f), y(739f)))
    }
}

private fun DrawScope.drawTram(
    baseX: Float,
    x: (Float) -> Float,
    y: (Float) -> Float,
    sx: Float,
    windowColor: Color,
) {
    for (car in 0..2) {
        val cx = baseX + car * 55f
        drawRoundRect(
            color = Color(0xFFC4121A),
            topLeft = Offset(x(cx), y(778f)),
            size = Size(x(52f), x(30f)),
            cornerRadius = CornerRadius(x(6f)),
        )
        drawRoundRect(
            color = Color(0xFFF4F4F4),
            topLeft = Offset(x(cx), y(778f)),
            size = Size(x(52f), x(8f)),
            cornerRadius = CornerRadius(x(4f)),
        )
        for (wi in 0..2) {
            drawRoundRect(
                color = windowColor,
                topLeft = Offset(x(cx + 4f + wi * 16f), y(789f)),
                size = Size(x(12f), x(11f)),
                cornerRadius = CornerRadius(x(2f)),
            )
        }
        drawCircle(Color(0xFF1D1D22), x(4f), Offset(x(cx + 12f), y(809f)))
        drawCircle(Color(0xFF1D1D22), x(4f), Offset(x(cx + 42f), y(809f)))
    }
    // Pantograph on middle car
    val pPath = Path().apply {
        moveTo(x(baseX + 70f), y(778f))
        lineTo(x(baseX + 80f), y(766f))
        lineTo(x(baseX + 90f), y(778f))
    }
    drawPath(pPath, color = Color(0xFF555555), style = Stroke(width = x(2f)))
}

private fun DrawScope.drawBus(
    baseX: Float,
    x: (Float) -> Float,
    y: (Float) -> Float,
    sx: Float,
    windowColor: Color,
) {
    drawRoundRect(
        color = Color(0xFFC4121A),
        topLeft = Offset(x(baseX), y(815f)),
        size = Size(x(104f), x(24f)),
        cornerRadius = CornerRadius(x(7f)),
    )
    drawRoundRect(
        color = Color(0xFFF4F4F4),
        topLeft = Offset(x(baseX), y(815f)),
        size = Size(x(104f), x(6f)),
        cornerRadius = CornerRadius(x(3f)),
    )
    for (wi in 0..4) {
        drawRoundRect(
            color = windowColor,
            topLeft = Offset(x(baseX + 6f + wi * 19f), y(823f)),
            size = Size(x(15f), x(9f)),
            cornerRadius = CornerRadius(x(2f)),
        )
    }
    drawCircle(Color(0xFF1D1D22), x(4f), Offset(x(baseX + 18f), y(839f)))
    drawCircle(Color(0xFF1D1D22), x(4f), Offset(x(baseX + 86f), y(839f)))
}
