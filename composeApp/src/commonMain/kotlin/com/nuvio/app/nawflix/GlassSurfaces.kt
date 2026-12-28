package com.nuvio.app.nawflix

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The surface of cards and fields: smooth and even, a thin line around it, no shine and no grain.
 * Real glass is kept for what floats over the page: the menu, the chosen tab, buttons on a picture.
 * Draws nothing where the glass is off.
 */
fun Modifier.softSurface(radius: Dp, tint: Color = Color.White.copy(alpha = .045f)): Modifier =
    if (!Glass.on) this else drawBehind {
        val corner = radius.toPx().coerceAtMost(size.minDimension / 2)
        drawRoundRect(tint, cornerRadius = CornerRadius(corner))
        val line = 1.dp.toPx()
        drawRoundRect(
            Color.White.copy(alpha = .06f),
            topLeft = Offset(line / 2, line / 2),
            size = Size(size.width - line, size.height - line),
            cornerRadius = CornerRadius((corner - line / 2).coerceAtLeast(0f)),
            style = Stroke(line),
        )
    }

/**
 * The main button: the colour of the theme seen through glass, like a boiled sweet.
 * Dense enough for dark words to stay readable on any picture. [lit] under the pointer.
 */
@Composable
fun Modifier.candyGlass(radius: Dp, color: Color, lit: Boolean = false): Modifier {
    if (!Glass.on) return background(color, RoundedCornerShape(radius))
    val behind = LocalGlassBackdrop.current
    val density = if (lit) .94f else if (behind != null) .74f else .96f
    return liquidGlass(radius, behind, color.copy(alpha = density), shadow = .24f, light = 1.15f).drawBehind {
        // Light held at the top, sugar settled at the bottom.
        drawRoundRect(
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = if (lit) .55f else .38f),
                .48f to Color.White.copy(alpha = if (lit) .25f else 0f),
                .5f to sweeter(color).copy(alpha = if (lit) .1f else 0f),
                1f to sweeter(color).copy(alpha = if (lit) .35f else .7f),
            ),
            cornerRadius = CornerRadius(radius.toPx().coerceAtMost(size.minDimension / 2)),
        )
    }
}

/** The same colour, more saturated: what is not its strongest part steps back. */
private fun sweeter(color: Color): Color {
    val top = maxOf(color.red, color.green, color.blue)
    fun part(value: Float) = (value - (top - value) * 1.1f).coerceIn(0f, 1f)
    return Color(part(color.red), part(color.green), part(color.blue))
}

/** The panel of a dialog. */
internal val DeepGlass = Color(0xFF17161B)

/** The line around a chip. */
fun glassBorder(): BorderStroke = BorderStroke(1.dp, Color.White.copy(alpha = .08f))
