package com.hollr.app

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A picture on a plain background (a logo, say): the background [color] and where the content sits, as 0..1 of the picture. */
class Plain(val color: Int, val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * Finds out whether a picture has one plain colour all the way round. A person in front of a white wall does not count:
 * they reach the bottom edge, so that edge is not plain.
 */
fun findPlain(px: IntArray, w: Int, h: Int): Plain? {
    if (w < 8 || h < 8) return null
    val edges = listOf(
        IntArray(w) { px[it] }, IntArray(w) { px[(h - 1) * w + it] },
        IntArray(h) { px[it * w] }, IntArray(h) { px[it * w + w - 1] },
    )
    val all = edges.flatMap { it.asIterable() }
    fun median(shift: Int) = all.map { (it shr shift) and 255 }.sorted()[all.size / 2]
    val r = median(16); val g = median(8); val b = median(0)
    fun far(p: Int) = max(abs(((p shr 16) and 255) - r), max(abs(((p shr 8) and 255) - g), abs((p and 255) - b))) > 26
    if (edges.any { e -> e.count(::far) > e.size * 0.3f } || all.count(::far) > all.size * 0.15f) return null
    var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
    for (y in 0 until h) for (x in 0 until w) if (far(px[y * w + x])) {
        x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, y); y1 = max(y1, y)
    }
    if (x1 < 0) return null
    return Plain((255 shl 24) or (r shl 16) or (g shl 8) or b,
        x0 / w.toFloat(), y0 / h.toFloat(), (x1 + 1) / w.toFloat(), (y1 + 1) / h.toFloat())
}

/**
 * How a [w] x [h] picture sits in a square frame with side 1: [scale] is frame units per pixel,
 * ([cx], [cy]) is where the middle of the picture lands.
 */
data class Framing(val scale: Float, val cx: Float = 0.5f, val cy: Float = 0.5f)

/** Covers the whole frame; whatever sticks out is hidden. */
fun fillFraming(w: Int, h: Int) = Framing(1f / min(w, h))

/** Shows everything. On a plain background the content itself is centred with even space around it. */
fun fitFraming(w: Int, h: Int, plain: Plain?): Framing {
    if (plain == null) return Framing(1f / max(w, h))
    val cw = (plain.right - plain.left) * w
    val ch = (plain.bottom - plain.top) * h
    val s = 0.8f / max(cw, ch)
    return Framing(s, 0.5f - ((plain.left + plain.right) / 2 - 0.5f) * w * s, 0.5f - ((plain.top + plain.bottom) / 2 - 0.5f) * h * s)
}

/** Keeps the picture in reach: no gaps at the sides while it covers the frame, never dragged out of sight otherwise. */
fun Framing.limited(w: Int, h: Int, plain: Boolean): Framing {
    val s = scale.coerceIn(0.4f / max(w, h), 8f / min(w, h))
    fun axis(c: Float, d: Float) = if (plain) c.coerceIn(0.25f - d / 2, 0.75f + d / 2) else c.coerceIn(min(d / 2, 1 - d / 2), max(d / 2, 1 - d / 2))
    return Framing(s, axis(cx, w * s), axis(cy, h * s))
}

private enum class Preset { FIT, FILL }

/** Drag and pinch the picture inside a square frame. [onDone] gets the chosen framing. */
@Composable
fun AdjustScreen(picture: Bitmap, plain: Plain?, edge: Int, onClose: () -> Unit, onDone: (Framing) -> Unit) {
    val w = picture.width
    val h = picture.height
    val image = remember(picture) { picture.asImageBitmap() }
    val first = if (plain != null) Preset.FIT else Preset.FILL
    fun of(p: Preset) = if (p == Preset.FIT) fitFraming(w, h, plain) else fillFraming(w, h)
    var preset by remember(picture) { mutableStateOf<Preset?>(first) }
    var f by remember(picture) { mutableStateOf(of(first)) }
    // Buttons glide to the new framing; fingers move it directly.
    val soft = spring<Float>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
    val quick = spring<Float>(stiffness = Spring.StiffnessHigh * 10)
    val anim = if (preset != null) soft else quick
    val s by animateFloatAsState(f.scale * max(w, h), anim, label = "s")
    val x by animateFloatAsState(f.cx, anim, label = "x")
    val y by animateFloatAsState(f.cy, anim, label = "y")
    BackHandler(onBack = onClose)

    Column(
        Modifier.fillMaxSize().background(Ui.Bg).pointerInput(Unit) { detectTapGestures {} }.statusBarsPadding().navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        PageBar("Adjust photo", onClose, Icons.Filled.Refresh, "Start over") { preset = first; f = of(first) }
        Column(Modifier.weight(1f).padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Canvas(
                Modifier.widthIn(max = 420.dp).fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(40.dp)).background(Color(edge))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(40.dp))
                    .semantics { contentDescription = "Photo in its frame. Drag to move, pinch to zoom." }
                    .pointerInput(picture) {
                        detectTransformGestures { at, pan, zoom, _ ->
                            val side = size.width.toFloat()
                            val px = at.x / side; val py = at.y / side
                            preset = null
                            val z = (f.scale * zoom).coerceIn(0.4f / max(w, h), 8f / min(w, h)) / f.scale
                            // zoom around the fingers, not the middle
                            f = Framing(f.scale * z, px + (f.cx - px) * z + pan.x / side, py + (f.cy - py) * z + pan.y / side)
                                .limited(w, h, plain != null)
                        }
                    }
            ) {
                val side = size.width
                val k = s / max(w, h) * side
                drawImage(
                    image, dstOffset = IntOffset((x * side - w * k / 2).roundToInt(), (y * side - h * k / 2).roundToInt()),
                    dstSize = IntSize((w * k).roundToInt().coerceAtLeast(1), (h * k).roundToInt().coerceAtLeast(1)),
                    filterQuality = FilterQuality.Medium
                )
                // what a round call photo shows
                drawCircle(Color.Black.copy(alpha = 0.25f), side / 2 - 2.dp.toPx(), style = Stroke(3.dp.toPx()))
                drawCircle(Color.White.copy(alpha = 0.75f), side / 2 - 2.dp.toPx(), style = Stroke(1.dp.toPx()))
            }
            Spacer(Modifier.height(16.dp))
            Text("Drag to move, pinch to zoom.\nThe circle is what a round call photo shows.", color = Ui.Muted, fontSize = 14.sp,
                lineHeight = 20.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Fit", preset == Preset.FIT) { preset = Preset.FIT; f = of(Preset.FIT) }
                Pill("Fill", preset == Preset.FILL) { preset = Preset.FILL; f = of(Preset.FILL) }
            }
        }
        BigButton("Done", { onDone(f) }, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp))
    }
}
