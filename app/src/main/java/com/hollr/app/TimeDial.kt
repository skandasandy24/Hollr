package com.hollr.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.TimePickerState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Full-screen time picker: hours on the inner ring, minutes on the outer one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeScreen(r: Reminder, onClose: () -> Unit, onSet: (Int, Int) -> Unit) {
    var hour by remember { mutableIntStateOf(r.hour) }
    var minute by remember { mutableIntStateOf(r.minute) }
    var typing by remember { mutableStateOf(false) }
    val typed = remember(typing) { TimePickerState(hour, minute, is24Hour = false) }
    BackHandler(onBack = onClose)

    Column(
        // the empty tap handler keeps touches from reaching the editor underneath
        Modifier.fillMaxSize().background(Ui.Bg).pointerInput(Unit) { detectTapGestures {} }
            .statusBarsPadding()
    ) {
        PageBar("Call time", onClose, if (typing) Icons.Filled.Schedule else Icons.Filled.Keyboard,
            if (typing) "Use the clock" else "Type the time") {
            if (typing) { hour = typed.hour; minute = typed.minute }
            typing = !typing
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp)
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(Ui.Card)
                .verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(r.accent()).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CallerTile(r.copy(enabled = true), Modifier.size(60.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(r.message.ifBlank { "New reminder" }, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${r.callerName.ifBlank { "Reminder" }}, ${r.whenLabel()}", color = Color.White, fontSize = 14.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(24.dp))
            AnimatedContent(typing, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) }, label = "mode") { t ->
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (t) "Type the time" else "Select time", color = Ui.Muted, fontSize = 15.sp)
                    Spacer(Modifier.height(10.dp))
                    if (t) TimeInput(
                        state = typed,
                        colors = TimePickerDefaults.colors(
                            timeSelectorSelectedContainerColor = Ui.TileHigh, timeSelectorSelectedContentColor = Color.White,
                            timeSelectorUnselectedContainerColor = Ui.Tile, timeSelectorUnselectedContentColor = Color.White,
                            periodSelectorBorderColor = Color.Transparent, periodSelectorSelectedContainerColor = Ui.Purple,
                            periodSelectorSelectedContentColor = Color.White, periodSelectorUnselectedContainerColor = Ui.Tile,
                            periodSelectorUnselectedContentColor = Ui.Muted,
                        )
                    ) else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "%02d:%02d".format((hour + 11) % 12 + 1, minute), fontSize = 52.sp, fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum")
                            )
                            Spacer(Modifier.width(14.dp))
                            Row(Modifier.background(Ui.Tile, RoundedCornerShape(50)).padding(4.dp)) {
                                HalfDay("AM", hour < 12) { if (hour >= 12) hour -= 12 }
                                HalfDay("PM", hour >= 12) { if (hour < 12) hour += 12 }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        ClockDial(hour, minute, { hour = it + if (hour >= 12) 12 else 0 }, { minute = it },
                            Modifier.widthIn(max = 340.dp).fillMaxWidth().aspectRatio(1f))
                        Spacer(Modifier.height(8.dp))
                        Text("Inner ring: hour. Outer ring: minutes.", color = Ui.Muted, fontSize = 13.sp)
                    }
                }
            }
        }
        Box(Modifier.background(Ui.Card).navigationBarsPadding().imePadding().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp)) {
            BigButton("Set time", { if (typing) onSet(typed.hour, typed.minute) else onSet(hour, minute) })
        }
    }
}

@Composable
private fun HalfDay(text: String, on: Boolean, onClick: () -> Unit) {
    Text(
        text, color = if (on) Color.White else Ui.Muted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.bouncyClick(onClick = onClick).background(if (on) Ui.Purple else Ui.Tile)
            .semantics { selected = on; role = Role.RadioButton }.padding(horizontal = 16.dp, vertical = 12.dp)
    )
}

/** Springs to a new angle the short way round (from 11 to 12 is one step, not eleven back). */
@Composable
private fun rollingAngle(deg: Float): Float {
    val target = remember { floatArrayOf(deg) }
    target[0] += ((deg - target[0]) % 360f + 540f) % 360f - 180f
    val a by animateFloatAsState(target[0], spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium), label = "angle")
    return a
}

/** [onHour] gets 0..11. */
@Composable
private fun ClockDial(hour: Int, minute: Int, onHour: (Int) -> Unit, onMinute: (Int) -> Unit, modifier: Modifier) {
    val view = LocalView.current
    val measurer = rememberTextMeasurer()
    val hourAngle = rollingAngle(hour % 12 * 30f)
    val minuteAngle = rollingAngle(minute * 6f)
    val h by rememberUpdatedState(hour % 12)
    val m by rememberUpdatedState(minute)
    val setHour by rememberUpdatedState(onHour)
    val setMinute by rememberUpdatedState(onMinute)

    Canvas(
        modifier
            .semantics { contentDescription = "Clock dial. Use the keyboard button above to type the time." }
            .pointerInput(Unit) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val outer = min(size.width, size.height) / 2f - 26.dp.toPx()
                val inner = outer * INNER
                fun knob(deg: Float, rad: Float) = c + spot(deg, rad)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val toHour = (down.position - knob(h * 30f, inner)).getDistance()
                    val toMinute = (down.position - knob(m * 6f, outer)).getDistance()
                    val grab = 34.dp.toPx()
                    val onKnob = min(toHour, toMinute) < grab
                    val isHour = if (onKnob) toHour < toMinute
                    else hypot(down.position.x - c.x, down.position.y - c.y) < (inner + outer) / 2
                    fun apply(p: Offset, snap: Boolean) {
                        val deg = ((atan2(p.y - c.y, p.x - c.x) * 180 / PI + 450) % 360).toFloat()
                        if (isHour) {
                            val v = (deg / 30).roundToInt() % 12
                            if (v != h) { view.tick(); setHour(v) }
                        } else {
                            val v = if (snap) (deg / 30).roundToInt() * 5 % 60 else (deg / 6).roundToInt() % 60
                            if (v != m) { if (v % 5 == 0 || snap) view.tick(); setMinute(v) }
                        }
                    }
                    down.consume()
                    // a tap on the ring jumps to the nearest 5 minutes; dragging moves minute by minute
                    if (!onKnob) apply(down.position, snap = true)
                    while (true) {
                        val ch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        if ((ch.position - down.position).getDistance() > viewConfiguration.touchSlop || ch.isConsumed) apply(ch.position, snap = false)
                        ch.consume()
                    }
                }
            }
    ) {
        val outer = size.minDimension / 2 - 26.dp.toPx()
        val inner = outer * INNER
        val ring = 6.dp.toPx()
        drawCircle(Ui.TileHigh, outer, style = Stroke(ring))
        drawCircle(Ui.Tile, inner, style = Stroke(ring + 2.dp.toPx()))
        // quiet marks every 5 minutes / every hour
        for (i in 0 until 12) {
            drawCircle(Color.White.copy(alpha = 0.35f), 1.8.dp.toPx(), center + spot(i * 30f, outer))
            drawCircle(Color.White.copy(alpha = 0.25f), 1.8.dp.toPx(), center + spot(i * 30f, inner))
        }
        val sweep = (hourAngle % 360 + 360) % 360
        drawArc(Color.White, -90f, sweep, false, center - Offset(inner, inner), Size(inner * 2, inner * 2),
            style = Stroke(ring + 2.dp.toPx(), cap = StrokeCap.Round))
        val mk = center + spot(minuteAngle, outer)
        val hk = center + spot(hourAngle, inner)
        drawLine(Color(0xFF85858F), center, mk, 3.dp.toPx())
        drawLine(Ui.Purple, center, hk, 4.dp.toPx())
        drawCircle(Color.White, 7.dp.toPx())
        fun DrawScope.knob(at: Offset, color: Color, text: String) {
            drawCircle(color, 23.dp.toPx(), at)
            val t = measurer.measure(text, TextStyle(color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, fontFamily = Inter))
            drawText(t, topLeft = at - Offset(t.size.width / 2f, t.size.height / 2f))
        }
        knob(mk, Color(0xFF6C6C76), "%02d".format(minute))
        knob(hk, Ui.Purple, ((hour + 11) % 12 + 1).toString())
    }
}

private const val INNER = 0.66f

/** Offset from the centre at [deg] clockwise from 12 o'clock. */
private fun spot(deg: Float, radius: Float): Offset {
    val a = (deg - 90) * PI / 180
    return Offset((cos(a) * radius).toFloat(), (sin(a) * radius).toFloat())
}
