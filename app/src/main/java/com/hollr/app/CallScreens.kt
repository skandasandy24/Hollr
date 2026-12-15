package com.hollr.app

import android.content.Context
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Skins for the "Phone" call theme, always picked from the detected phone (brand + UI family + UI version).
 * The "Hollr" theme lives in CallLook.kt.
 */
enum class Skin(val label: String) {
    ONE_UI("Samsung One UI 7 and newer"),
    ONE_UI_CLASSIC("Samsung One UI 6 and older"),
    HYPEROS("Xiaomi / Redmi / POCO (HyperOS, MIUI)"),
    COLOROS("OPPO / OnePlus / realme (ColorOS, OxygenOS)"),
    ORIGINOS("vivo / iQOO (OriginOS, Funtouch)"),
    PIXEL("Pixel / stock Android"),
}

object Skins {
    fun brand(): String = DeviceInfo.current.brand

    fun detected(): Skin {
        val d = DeviceInfo.current
        return when (d.family) {
            UiFamily.ONE_UI -> if (d.major >= 7) Skin.ONE_UI else Skin.ONE_UI_CLASSIC
            UiFamily.HYPEROS, UiFamily.MIUI -> Skin.HYPEROS
            UiFamily.COLOROS, UiFamily.OXYGENOS, UiFamily.REALME_UI -> Skin.COLOROS
            UiFamily.ORIGINOS, UiFamily.FUNTOUCH -> Skin.ORIGINOS
            UiFamily.PIXEL, UiFamily.STOCK -> Skin.PIXEL
        }
    }

    /** Always the detected style: users cannot change it. */
    fun resolve(@Suppress("UNUSED_PARAMETER") c: Context): Skin = detected()
}

/* ---------------- Look and feel helpers ---------------- */

// Measured from One UI 9's own incoming call preview
private val OneAnswer = Color(0xFF11A85F)
private val OneDecline = Color(0xFFD93E36)
private val Answer = Color(0xFF2FBF65)
private val Decline = Color(0xFFEF4136)

/** The phone's own system font: Samsung's "sec" family on Galaxy, the default sans elsewhere (MiSans, OPPO Sans...). */
private fun systemFont(weight: Int): FontFamily {
    val samsung = DeviceInfo.current.family == UiFamily.ONE_UI
    val base = if (samsung) Typeface.create("sec", Typeface.NORMAL) else Typeface.SANS_SERIF
    return FontFamily(Typeface.create(base, weight, false))
}

private val Regular by lazy { systemFont(400) }
private val Medium by lazy { systemFont(500) }
private val SemiBold by lazy { systemFont(600) }

@Composable
private fun CallText(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalTextStyle provides TextStyle(fontFamily = Regular, color = Color.White), content = content)

/** One UI 9 default call background: dark top, violet/blue middle, peach on the right, lavender bottom. */
@Composable
private fun OneUiBackground() {
    LocalCallScene.current.full?.let { FullPhoto(it); return }
    val left = arrayOf(
        0f to Color(0xFF121318), 0.12f to Color(0xFF14141B), 0.25f to Color(0xFF252230), 0.35f to Color(0xFF3E3659),
        0.45f to Color(0xFF56599A), 0.55f to Color(0xFF6964A0), 0.65f to Color(0xFF827A99), 0.75f to Color(0xFF8E8799),
        0.85f to Color(0xFF958EA0), 1f to Color(0xFFA59FB1)
    )
    val right = arrayOf(
        0f to Color(0xFF13121F), 0.12f to Color(0xFF1E1828), 0.25f to Color(0xFF3F2638), 0.35f to Color(0xFF683A48),
        0.45f to Color(0xFF9A6563), 0.55f to Color(0xFFB98F7C), 0.65f to Color(0xFFC4B092), 0.75f to Color(0xFFCAB99D),
        0.85f to Color(0xFFD4BAA4), 1f to Color(0xFFD9BBB0)
    )
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(*left)))
    // warm right column, faded in smoothly from the middle to the right edge
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawRect(Brush.verticalGradient(*right))
                drawRect(
                    Brush.horizontalGradient(0.3f to Color.Transparent, 0.65f to Color.Black.copy(alpha = 0.6f), 1f to Color.Black),
                    blendMode = BlendMode.DstIn
                )
            }
    )
    Canvas(Modifier.fillMaxSize()) {
        // soft blue-lilac bloom in the centre
        drawCircle(
            Brush.radialGradient(listOf(Color(0xAA7A7DB1), Color(0x007A7DB1)), center = Offset(size.width * 0.5f, size.height * 0.56f),
                radius = size.width * 0.75f),
            radius = size.width * 0.75f, center = Offset(size.width * 0.5f, size.height * 0.56f)
        )
    }
}

@Composable
private fun Backdrop(skin: Skin) {
    LocalCallScene.current.full?.let { FullPhoto(it); return }
    val s = dynamicDarkColorScheme(LocalContext.current)
    when (skin) {
        Skin.ONE_UI -> OneUiBackground()
        Skin.ONE_UI_CLASSIC -> Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            listOf(lerp(s.primaryContainer, Color.Black, 0.35f), lerp(s.surface, Color.Black, 0.5f), Color(0xFF07080A)))))
        Skin.HYPEROS -> Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2E3440), Color(0xFF15181E), Color(0xFF0B0C0F)))))
        Skin.COLOROS -> Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1F2A3A), Color(0xFF121821), Color(0xFF090B0F)))))
        Skin.ORIGINOS -> Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF262B33), Color(0xFF14171C), Color(0xFF07080A)))))
        else -> Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(s.surfaceContainerHigh, s.surface))))
    }
}

@Composable
fun Avatar(name: String, size: Int, skin: Skin, photo: String? = null) {
    // The photo already fills the screen: keep the space, skip the circle.
    if (LocalCallScene.current.full != null) { Spacer(Modifier.size(size.dp)); return }
    val s = dynamicDarkColorScheme(LocalContext.current)
    val initial = name.trim().firstOrNull()?.uppercaseChar()
    val bmp = remember(photo) { Photos.load(photo)?.asImageBitmap() }
    Box(
        Modifier.size(size.dp).clip(CircleShape)
            .background(if (skin == Skin.PIXEL) s.primaryContainer else Color.White.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        if (bmp != null) {
            Image(bmp, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else if (initial != null && initial.isLetter()) {
            Text(initial.toString(), fontSize = (size / 2.4).sp, color = Color.White)
        } else {
            Icon(Icons.Filled.NotificationsActive, null, tint = Color.White, modifier = Modifier.size((size / 2.2).dp))
        }
    }
}

/** Places a child so that its centre sits at (fx, fy) of the screen. */
@Composable
private fun BoxWithConstraintsScope.At(fx: Float, fy: Float, size: Dp, content: @Composable () -> Unit) {
    Box(Modifier.offset(x = maxWidth * fx - size / 2, y = maxHeight * fy - size / 2).size(size), contentAlignment = Alignment.Center) {
        content()
    }
}

/* ---------------- Ringing ---------------- */

@Composable
fun RingScreen(skin: Skin, r: Reminder, onAnswer: () -> Unit, onDecline: () -> Unit, onSnooze: () -> Unit) = CallText {
    if (LocalCallScene.current.theme == CallTheme.HOLLR) { HollrRing(r, onAnswer, onDecline, onSnooze); return@CallText }
    when (skin) {
        Skin.ONE_UI -> OneUiRing(r, onAnswer, onDecline, onSnooze)
        Skin.ONE_UI_CLASSIC -> OneUiClassicRing(r, onAnswer, onDecline, onSnooze)
        Skin.HYPEROS, Skin.COLOROS, Skin.ORIGINOS -> LabeledRing(skin, r, onAnswer, onDecline, onSnooze)
        else -> PixelRing(r, onAnswer, onDecline, onSnooze)
    }
}

private fun nameSize(name: String, big: Int) = when {
    name.length <= 10 -> big.sp
    name.length <= 16 -> (big * 0.78f).sp
    else -> (big * 0.62f).sp
}

/** One UI 7+ / 9: large semi-bold name up top, small subtitle, green and red circles low on the screen. */
@Composable
private fun OneUiRing(r: Reminder, onAnswer: () -> Unit, onDecline: () -> Unit, onSnooze: () -> Unit) {
    val name = r.callerName.ifBlank { "Reminder" }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        OneUiBackground()
        Column(
            Modifier.fillMaxWidth().padding(top = maxHeight * 0.141f - 32.dp, start = 28.dp, end = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(name, fontFamily = SemiBold, fontSize = nameSize(name, 54), lineHeight = 64.sp,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("Reminder call", fontSize = 19.sp, color = Color.White.copy(alpha = 0.92f))
        }
        if (r.photo != null) At(0.5f, 0.37f, 132.dp) { Avatar(name, 132, Skin.ONE_UI, r.photo) }
        At(0.228f, 0.806f, 76.dp) { SwipeCircle(OneAnswer, Icons.Filled.Call, "Answer", 72.dp, onAnswer) }
        At(0.772f, 0.806f, 76.dp) { SwipeCircle(OneDecline, Icons.Filled.CallEnd, "Decline", 72.dp, onDecline) }
        Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 22.dp)) {
            Row(
                Modifier.bouncyClick(onClick = onSnooze).padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Snooze, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Remind me in 10 min", fontFamily = Medium, fontSize = 15.sp)
            }
        }
    }
}

/** One UI 6 and older: lighter name, subtitle, big avatar circle. */
@Composable
private fun OneUiClassicRing(r: Reminder, onAnswer: () -> Unit, onDecline: () -> Unit, onSnooze: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Backdrop(Skin.ONE_UI_CLASSIC)
        Column(
            Modifier.fillMaxWidth().statusBarsPadding().padding(top = 72.dp, start = 24.dp, end = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(r.callerName.ifBlank { "Reminder" }, fontSize = 36.sp, textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            Text("Reminder call", color = Color.White.copy(alpha = 0.72f), fontSize = 17.sp)
            Spacer(Modifier.height(56.dp))
            Avatar(r.callerName, 140, Skin.ONE_UI_CLASSIC, r.photo)
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(bottom = 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Remind me in 10 min", fontSize = 15.sp,
                modifier = Modifier.bouncyClick(onClick = onSnooze).background(Color.White.copy(alpha = 0.14f))
                    .padding(horizontal = 22.dp, vertical = 12.dp))
            Spacer(Modifier.height(40.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 48.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                SwipeCircle(Answer, Icons.Filled.Call, "Answer", 76.dp, onAnswer)
                SwipeCircle(Decline, Icons.Filled.CallEnd, "Decline", 76.dp, onDecline)
            }
        }
    }
}

/** Xiaomi, OPPO/OnePlus/realme and vivo: name and avatar up top, Decline left, Accept right, labels under. */
@Composable
private fun LabeledRing(skin: Skin, r: Reminder, onAnswer: () -> Unit, onDecline: () -> Unit, onSnooze: () -> Unit) {
    val name = r.callerName.ifBlank { "Reminder" }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Backdrop(skin)
        Column(
            Modifier.fillMaxWidth().statusBarsPadding().padding(top = maxHeight * 0.08f, start = 28.dp, end = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (skin == Skin.HYPEROS) { Avatar(name, 84, skin, r.photo); Spacer(Modifier.height(20.dp)) }
            Text(name, fontFamily = Medium, fontSize = nameSize(name, 34), textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            Text("Reminder call", fontSize = 16.sp, color = Color.White.copy(alpha = 0.7f))
            if (skin != Skin.HYPEROS) { Spacer(Modifier.height(44.dp)); Avatar(name, 108, skin, r.photo) }
        }
        At(0.5f, 0.70f, 120.dp) {
            Column(Modifier.bouncyClick(RoundedCornerShape(20.dp), onClick = onSnooze).padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Snooze, null, tint = Color.White, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.height(6.dp))
                Text("Remind later", fontSize = 13.sp, color = Color.White.copy(alpha = 0.8f))
            }
        }
        val label = if (skin == Skin.COLOROS) "Swipe up to answer" else "Swipe to answer"
        At(0.25f, 0.85f, 120.dp) { Labeled("Decline") { SwipeCircle(Decline, Icons.Filled.CallEnd, "Decline", 68.dp, onDecline) } }
        At(0.75f, 0.85f, 120.dp) { Labeled(label) { SwipeCircle(Answer, Icons.Filled.Call, "Answer", 68.dp, onAnswer) } }
    }
}

@Composable
private fun Labeled(label: String, content: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) { content() }
        Spacer(Modifier.height(8.dp))
        Text(label, fontSize = 13.sp, color = Color.White.copy(alpha = 0.8f), textAlign = TextAlign.Center)
    }
}

/** Drag the round button outwards in any direction past the threshold. */
@Composable
private fun SwipeCircle(color: Color, icon: ImageVector, label: String, size: Dp, onTrigger: () -> Unit) =
    SwipeCircle(SolidColor(color), rememberVectorPainter(icon), label, size, 0.44f, onTrigger)

@Composable
internal fun SwipeCircle(fill: Brush, icon: Painter, label: String, size: Dp, iconPart: Float, onTrigger: () -> Unit) {
    val offset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val scope = rememberCoroutineScope()
    val threshold = with(LocalDensity.current) { 110.dp.toPx() }
    val base = with(LocalDensity.current) { (size / 2).toPx() }
    val ring = with(LocalDensity.current) { 2.dp.toPx() }
    var fired by remember { mutableStateOf(false) }
    val pulse = rememberInfiniteTransition(label = "pulse")
    val p by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Restart), label = "p")
    val progress = (offset.value.getDistance() / threshold).coerceIn(0f, 1f)

    Box(Modifier.size(size + 4.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            if (progress > 0f) {
                drawCircle(Color.White.copy(alpha = 0.10f + 0.12f * progress), radius = base + offset.value.getDistance())
            } else {
                drawCircle(Color.White.copy(alpha = 0.22f * (1f - p)), radius = base * (1f + 0.45f * p))
            }
            // thin light halo, as on One UI
            drawCircle(Color.White.copy(alpha = 0.28f), radius = base + ring, style = Stroke(ring))
        }
        Box(
            Modifier
                .offset { IntOffset(offset.value.x.roundToInt(), offset.value.y.roundToInt()) }
                .size(size).clip(CircleShape).background(fill)
                .semantics { onClick(label) { onTrigger(); true } }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragEnd = { scope.launch { if (!fired) offset.animateTo(Offset.Zero, spring()) } },
                        onDragCancel = { scope.launch { offset.animateTo(Offset.Zero, spring()) } }
                    ) { change, drag ->
                        change.consume()
                        if (fired) return@detectDragGestures
                        val next = offset.value + drag
                        scope.launch { offset.snapTo(next) }
                        if (next.getDistance() > threshold) { fired = true; onTrigger() }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, label, tint = Color.White, modifier = Modifier.size(size * iconPart))
        }
    }
}

@Composable
private fun PixelRing(r: Reminder, onAnswer: () -> Unit, onDecline: () -> Unit, onSnooze: () -> Unit) {
    val s = dynamicDarkColorScheme(LocalContext.current)
    val drag = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val limit = with(LocalDensity.current) { 110.dp.toPx() }
    var fired by remember { mutableStateOf(false) }
    val bob = rememberInfiniteTransition(label = "bob")
    val b by bob.animateFloat(0f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "b")
    val handleColor = if (drag.value > limit * 0.4f) Decline else Answer

    Box(Modifier.fillMaxSize()) {
        Backdrop(Skin.PIXEL)
        Column(
            Modifier.fillMaxWidth().statusBarsPadding().padding(top = 64.dp, start = 24.dp, end = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Incoming call", color = s.onSurfaceVariant, fontSize = 15.sp)
            Spacer(Modifier.height(10.dp))
            Text(r.callerName.ifBlank { "Reminder" }, color = s.onSurface, fontSize = 38.sp,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Text("Reminder", color = s.onSurfaceVariant, fontSize = 15.sp)
            Spacer(Modifier.height(48.dp))
            Avatar(r.callerName, 124, Skin.PIXEL, r.photo)
        }
        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Filled.KeyboardArrowUp, null, tint = s.onSurface.copy(alpha = 0.4f + 0.6f * b),
                modifier = Modifier.size(32.dp).offset(y = (-6 * b).dp))
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .offset { IntOffset(0, drag.value.roundToInt()) }
                    .size(76.dp).clip(CircleShape).background(handleColor)
                    .semantics { onClick("Answer") { onAnswer(); true } }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = { scope.launch { if (!fired) drag.animateTo(0f, spring()) } },
                            onDragCancel = { scope.launch { drag.animateTo(0f, spring()) } }
                        ) { change, dy ->
                            change.consume()
                            if (fired) return@detectVerticalDragGestures
                            val next = (drag.value + dy).coerceIn(-limit * 1.3f, limit * 1.3f)
                            scope.launch { drag.snapTo(next) }
                            if (abs(next) > limit) {
                                fired = true
                                if (next < 0) onAnswer() else onDecline()
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(if (drag.value > limit * 0.4f) Icons.Filled.CallEnd else Icons.Filled.Call, null,
                    tint = Color.White, modifier = Modifier.size(34.dp))
            }
            Spacer(Modifier.height(8.dp))
            Icon(Icons.Filled.KeyboardArrowDown, null, tint = s.onSurface.copy(alpha = 0.35f), modifier = Modifier.size(28.dp))
            Text("Swipe up to answer, down to decline", color = s.onSurfaceVariant, fontSize = 14.sp)
            Spacer(Modifier.height(18.dp))
            Text("Remind me in 10 min", color = s.onSurface, fontSize = 15.sp,
                modifier = Modifier.bouncyClick(onClick = onSnooze).background(s.surfaceContainerHighest)
                    .padding(horizontal = 20.dp, vertical = 11.dp))
        }
    }
}

/* ---------------- In call ---------------- */

@Composable
fun InCallScreen(
    skin: Skin, r: Reminder, seconds: Int, status: String, speakerOn: Boolean,
    onSpeaker: () -> Unit, onReplay: () -> Unit, onSnooze: () -> Unit, onEnd: () -> Unit,
) = CallText {
    if (LocalCallScene.current.theme == CallTheme.HOLLR) { HollrInCall(r, clock(seconds), status, speakerOn, onSpeaker, onReplay, onSnooze, onEnd); return@CallText }
    if (skin == Skin.ONE_UI) OneUiInCall(r, seconds, status, speakerOn, onSpeaker, onReplay, onSnooze, onEnd)
    else ClassicInCall(skin, r, seconds, status, speakerOn, onSpeaker, onReplay, onSnooze, onEnd)
}

private fun clock(seconds: Int) = "%02d:%02d".format(seconds / 60, seconds % 60)

/** One UI 7+ in-call: same backdrop, name stays put, timer replaces the subtitle, round buttons, red end circle centred. */
@Composable
private fun OneUiInCall(
    r: Reminder, seconds: Int, status: String, speakerOn: Boolean,
    onSpeaker: () -> Unit, onReplay: () -> Unit, onSnooze: () -> Unit, onEnd: () -> Unit,
) {
    val name = r.callerName.ifBlank { "Reminder" }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        OneUiBackground()
        Column(
            Modifier.fillMaxWidth().padding(top = maxHeight * 0.141f - 32.dp, start = 28.dp, end = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(name, fontFamily = SemiBold, fontSize = nameSize(name, 54), lineHeight = 64.sp,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(clock(seconds), fontSize = 19.sp, color = Color.White.copy(alpha = 0.92f))
            Spacer(Modifier.height(4.dp))
            Text(status, fontSize = 15.sp, color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center)
        }
        if (r.photo != null) At(0.5f, 0.37f, 132.dp) { Avatar(name, 132, Skin.ONE_UI, r.photo) }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).offset(y = maxHeight * 0.60f),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            CallButton(Skin.ONE_UI, Icons.AutoMirrored.Filled.VolumeUp, "Speaker", speakerOn, onSpeaker)
            CallButton(Skin.ONE_UI, Icons.Filled.Replay, "Replay", false, onReplay)
            CallButton(Skin.ONE_UI, Icons.Filled.Snooze, "Snooze 10m", false, onSnooze)
        }
        At(0.5f, 0.806f, 76.dp) {
            Box(
                Modifier.size(72.dp).bouncyClick(CircleShape, strong = true, pressed = 0.88f, onClick = onEnd).background(OneDecline),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.CallEnd, "End call", tint = Color.White, modifier = Modifier.size(32.dp)) }
        }
    }
}

@Composable
private fun ClassicInCall(
    skin: Skin, r: Reminder, seconds: Int, status: String, speakerOn: Boolean,
    onSpeaker: () -> Unit, onReplay: () -> Unit, onSnooze: () -> Unit, onEnd: () -> Unit,
) {
    val s = dynamicDarkColorScheme(LocalContext.current)
    val fg = if (skin == Skin.PIXEL) s.onSurface else Color.White
    val panel = skin == Skin.ONE_UI_CLASSIC
    Box(Modifier.fillMaxSize()) {
        Backdrop(skin)
        Column(
            Modifier.fillMaxWidth().statusBarsPadding().padding(top = 64.dp, start = 24.dp, end = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(r.callerName.ifBlank { "Reminder" }, color = fg, fontSize = 34.sp, textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            Text(clock(seconds), color = fg.copy(alpha = 0.8f), fontSize = 18.sp)
            Spacer(Modifier.height(4.dp))
            Text(status, color = fg.copy(alpha = 0.6f), fontSize = 14.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(40.dp))
            Avatar(r.callerName, 112, skin, r.photo)
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(bottom = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp)
                    .then(if (panel) Modifier.clip(RoundedCornerShape(28.dp)).background(Color.White.copy(alpha = 0.08f)).padding(vertical = 18.dp) else Modifier),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                CallButton(skin, Icons.AutoMirrored.Filled.VolumeUp, "Speaker", speakerOn, onSpeaker)
                CallButton(skin, Icons.Filled.Replay, "Replay", false, onReplay)
                CallButton(skin, Icons.Filled.Snooze, "Snooze 10m", false, onSnooze)
            }
            Spacer(Modifier.height(44.dp))
            Box(
                Modifier.size(76.dp).bouncyClick(CircleShape, strong = true, pressed = 0.88f, onClick = onEnd).background(Decline),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.CallEnd, "End call", tint = Color.White, modifier = Modifier.size(34.dp)) }
        }
    }
}

@Composable
private fun CallButton(skin: Skin, icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    val s = dynamicDarkColorScheme(LocalContext.current)
    val pixel = skin == Skin.PIXEL
    Column(
        Modifier.bouncyClick(RoundedCornerShape(18.dp), pressed = 0.88f, onClick = onClick).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val bg = when {
            pixel && active -> s.primary
            pixel -> s.surfaceContainerHighest
            active -> Color.White
            skin == Skin.ONE_UI -> Color.White.copy(alpha = 0.16f)
            else -> Color.Transparent
        }
        val tint = when {
            pixel && active -> s.onPrimary
            pixel -> s.onSurface
            active -> Color.Black
            else -> Color.White
        }
        Box(
            Modifier.size(if (pixel) 64.dp else 56.dp).clip(if (pixel) RoundedCornerShape(20.dp) else CircleShape).background(bg),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = tint, modifier = Modifier.size(26.dp)) }
        Spacer(Modifier.height(8.dp))
        Text(label, color = if (pixel) s.onSurface else Color.White, fontSize = 13.sp)
    }
}

@Composable
fun EndedScreen(skin: Skin, r: Reminder) = CallText {
    if (LocalCallScene.current.theme == CallTheme.HOLLR) { HollrEnded(r); return@CallText }
    val name = r.callerName.ifBlank { "Reminder" }
    if (skin == Skin.ONE_UI) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            OneUiBackground()
            Column(
                Modifier.fillMaxWidth().padding(top = maxHeight * 0.141f - 32.dp, start = 28.dp, end = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(name, fontFamily = SemiBold, fontSize = nameSize(name, 54), lineHeight = 64.sp,
                    textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("Call ended", fontSize = 19.sp, color = Color.White.copy(alpha = 0.92f))
            }
            if (r.photo != null) At(0.5f, 0.37f, 132.dp) { Avatar(name, 132, Skin.ONE_UI, r.photo) }
        }
        return@CallText
    }
    val s = dynamicDarkColorScheme(LocalContext.current)
    val fg = if (skin == Skin.PIXEL) s.onSurface else Color.White
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Backdrop(skin)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Avatar(r.callerName, 96, skin, r.photo)
            Spacer(Modifier.height(20.dp))
            Text(name, color = fg, fontSize = 28.sp)
            Spacer(Modifier.height(6.dp))
            Text("Call ended", color = fg.copy(alpha = 0.65f), fontSize = 16.sp)
        }
    }
}
