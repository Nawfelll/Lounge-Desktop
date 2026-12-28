package com.nuvio.app.nawflix.disk

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import com.nuvio.app.nawflix.MokaPose
import com.nuvio.app.nawflix.MokaStep
import com.nuvio.app.nawflix.paintMoka
import com.nuvio.app.nawflix.soft
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private const val SCENE_WIDTH = 232f
private const val SCENE_HEIGHT = 186f
private const val DRIVES = 6
private val shell = Color(0xff17131b)
private val drawer = Color(0xff2b2430)
private val rim = Color(0xffcc89a3)
private val felt = Color(0xfff8cfdf)
internal val ServerGreen = Color(0xffa3e6bf)

/**
 * Moka on top of the little server. Asleep when it is off, waving when it is on, at the projector when a
 * screen is watching. One drive lights up for each shared folder.
 */
@Composable
internal fun MokaServer(pose: MokaPose, on: Boolean, shared: Int, modifier: Modifier = Modifier) {
    val time = remember(pose) { mutableFloatStateOf(0f) }
    LaunchedEffect(time) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { time.floatValue = (it - start) / 1_000_000_000f }
    }
    val place = animateFloatAsState(if (pose == MokaPose.PROJECTION) 0f else 38f, soft(420))
    Canvas(modifier) {
        val t = time.floatValue
        val k = min(size.width / SCENE_WIDTH, size.height / SCENE_HEIGHT)
        translate((size.width - SCENE_WIDTH * k) / 2 + 78 * k, (size.height - SCENE_HEIGHT * k) / 2 + 112 * k) {
            scale(k, k, Offset.Zero) {
                rack(t, on, shared, pose == MokaPose.PROJECTION)
                val clock = when (pose) {
                    MokaPose.SLEEP -> if (t < .65f) t else .65f + .6f * (1 - cos(1.3f * (t - .65f)))
                    MokaPose.PROJECTION -> t * 2 * PI.toFloat() / 1.38f
                    else -> t
                }
                val breath = 1f + (if (pose == MokaPose.SLEEP) .018f else .009f) * sin(t * 1.9f)
                translate(place.value, 0f) {
                    scale(1f, breath, Offset.Zero) { paintMoka(MokaStep(clock, pose)) }
                }
            }
        }
    }
}

private fun DrawScope.rack(t: Float, on: Boolean, shared: Int, playing: Boolean) {
    for (x in listOf(-44f, 104f)) drawRoundRect(shell, Offset(x, 66f), Size(16f, 7f), CornerRadius(3f))
    drawRoundRect(shell, Offset(-62f, 0f), Size(200f, 69f), CornerRadius(9f))
    drawRoundRect(rim.copy(alpha = if (on) .75f else .32f), Offset(-62f, 0f), Size(200f, 69f), CornerRadius(9f), style = Stroke(1.6f))
    for (row in 0..1) drawRoundRect(drawer, Offset(-55f, 6f + row * 30), Size(186f, 27f), CornerRadius(5f))

    // The drives: one lit per shared folder.
    repeat(DRIVES) { i ->
        val x = -47f + i * 23f
        val lit = on && i < shared
        drawRoundRect(shell, Offset(x, 11f), Size(19f, 17f), CornerRadius(3f))
        drawLine(Color.White.copy(alpha = .16f), Offset(x + 5, 16f), Offset(x + 14, 16f), 1.6f, StrokeCap.Round)
        val glow = if (lit && playing) .45f + .55f * abs(sin(t * 5.2f + i * 1.7f)) else 1f
        drawCircle(if (lit) felt.copy(alpha = glow) else Color.White.copy(alpha = .13f), 2.1f, Offset(x + 9.5f, 23f))
    }
    // The power light breathes slowly.
    val power = Offset(112f, 19.5f)
    if (on) drawCircle(ServerGreen.copy(alpha = .13f + .09f * sin(t * 2.2f)), 9f, power)
    drawCircle(if (on) ServerGreen else Color.White.copy(alpha = .2f), 3.8f, power)

    // The level bars move only while a screen is watching.
    repeat(22) { i ->
        val wave = if (playing) 3f + 7f * abs(sin(t * 4.1f + i * .83f) * cos(t * 1.7f + i * .37f)) else 3f
        val x = -44f + i * 7.6f
        drawLine(
            if (on) felt.copy(alpha = if (playing) .85f else .38f) else Color.White.copy(alpha = .13f),
            Offset(x, 49.5f - wave), Offset(x, 49.5f + wave), 2.4f, StrokeCap.Round,
        )
    }
}
