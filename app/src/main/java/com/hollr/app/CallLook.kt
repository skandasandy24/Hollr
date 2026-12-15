package com.hollr.app

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.outlined.PhoneInTalk
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import kotlin.math.roundToInt

/** PHONE copies the phone's own call screen; HOLLR is black and purple like the logo. */
enum class CallTheme(val label: String) { PHONE("Phone"), HOLLR("Hollr") }

enum class CallPhoto(val label: String) { CIRCLE("Circle"), FULL("Full screen") }

data class CallLook(val theme: CallTheme = CallTheme.PHONE, val photo: CallPhoto = CallPhoto.CIRCLE) {
    /** The photo style belongs to the Hollr theme; the Phone theme ignores it but it stays remembered. */
    val fullPhoto get() = theme == CallTheme.HOLLR && photo == CallPhoto.FULL
}

/** The chosen call look. Kept with the reminders, so it is readable before the phone is first unlocked. */
object CallLooks {
    private val state = MutableStateFlow(CallLook())
    private var loaded = false

    private fun file(c: Context) = File(Storage.dir(c), "call_look.txt")

    @Synchronized
    fun flow(c: Context): StateFlow<CallLook> {
        if (!loaded) {
            state.value = parse(runCatching { file(c).readText() }.getOrDefault(""))
            loaded = true
        }
        return state
    }

    @Synchronized
    fun save(c: Context, look: CallLook) {
        loaded = true
        state.value = look
        runCatching { file(c).writeText("${look.theme.name} ${look.photo.name}") }
    }

    /** Anything missing or unknown falls back to the phone's own look. */
    fun parse(text: String): CallLook {
        val p = text.trim().split(' ')
        return CallLook(
            CallTheme.entries.find { it.name == p.getOrNull(0) } ?: CallTheme.PHONE,
            CallPhoto.entries.find { it.name == p.getOrNull(1) } ?: CallPhoto.CIRCLE,
        )
    }
}

/** What the call screens need to know about the look; [full] is set when the photo fills the screen. */
class CallScene(val theme: CallTheme, val full: PickedPhoto?)

val LocalCallScene = compositionLocalOf { CallScene(CallTheme.PHONE, null) }

@Composable
fun WithCallLook(look: CallLook, r: Reminder, content: @Composable () -> Unit) {
    val scene = remember(look, r.photo) {
        CallScene(look.theme, if (look.fullPhoto) r.photo?.let(Photos::reopen) else null)
    }
    CompositionLocalProvider(LocalCallScene provides scene, content = content)
}

/** The caller's photo over the whole screen, dimmed, and darker behind the name and the buttons. */
@Composable
private fun FullPhoto(p: PickedPhoto) {
    val image = remember(p) { p.picture.asImageBitmap() }
    val low = Color(0xFF160A38)
    Canvas(Modifier.fillMaxSize().background(Color(p.edge))) {
        val w = image.width.toFloat(); val h = image.height.toFloat()
        val plain = p.plain
        // A logo stays whole, on its own background colour; a photo covers the screen.
        val k: Float; val left: Float; val top: Float
        if (plain != null) {
            k = 0.78f * size.width / (maxOf((plain.right - plain.left) * w, (plain.bottom - plain.top) * h))
            left = size.width / 2 - (plain.left + plain.right) / 2 * w * k
            top = size.height * 0.45f - (plain.top + plain.bottom) / 2 * h * k
        } else {
            k = maxOf(size.width / w, size.height / h)
            left = (size.width - w * k) / 2
            top = (size.height - h * k) / 2
        }
        drawImage(image, dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
            dstSize = IntSize((w * k).roundToInt(), (h * k).roundToInt()), filterQuality = FilterQuality.Medium)
        drawRect(Color.Black.copy(alpha = 0.4f))
        drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.7f), 0.28f to Color.Black.copy(alpha = 0.45f), 0.42f to Color.Transparent))
        drawRect(Brush.verticalGradient(0.5f to Color.Transparent, 0.78f to low.copy(alpha = 0.7f), 1f to low.copy(alpha = 0.92f)))
    }
}

/* ---------------- The Hollr theme ---------------- */

private val HandFill = Brush.linearGradient(listOf(Color(0xFF9B7BFF), Color(0xFF5A35D0)))
private val CutFill = SolidColor(Color(0xFFD93E36))

@Composable
private fun HollrText(content: @Composable () -> Unit) = CompositionLocalProvider(
    LocalTextStyle provides TextStyle(fontFamily = Inter, color = Color.White, letterSpacing = 0.sp), content = content
)

@Composable
private fun HollrBackdrop() {
    val full = LocalCallScene.current.full
    if (full != null) { FullPhoto(full); return }
    val breathe by rememberInfiniteTransition(label = "glow")
        .animateFloat(0.75f, 1f, infiniteRepeatable(tween(2600), RepeatMode.Reverse), label = "g")
    Canvas(Modifier.fillMaxSize().background(Ui.Bg)) {
        val c = Offset(size.width / 2, size.height * 0.4f)
        val rad = size.width * 0.95f
        drawRect(Brush.radialGradient(listOf(Color(0xFF4A2FA8).copy(alpha = 0.75f * breathe), Color(0x004A2FA8)), c, rad))
    }
}

/** Round caller photo in a purple ring; the logo's hand when there is no photo. */
@Composable
private fun HollrAvatar(r: Reminder, size: Int, ringing: Boolean) {
    if (LocalCallScene.current.full != null) { Spacer(Modifier.size(size.dp)); return }
    val photo = remember(r.photo) { (if (r.photo?.endsWith("_framed.jpg") == true) Photos.load(r.photo) else Photos.tile(r.photo))?.asImageBitmap() }
    val p by rememberInfiniteTransition(label = "waves")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(2000), RepeatMode.Restart), label = "w")
    Box(Modifier.size(size.dp), contentAlignment = Alignment.Center) {
        if (ringing) Canvas(Modifier.matchParentSize()) {
            for (i in 0..1) {
                val t = (p + i * 0.5f) % 1f
                drawCircle(Ui.Purple.copy(alpha = 0.5f * (1 - t)), this.size.width / 2 * (1 + 0.35f * t), style = Stroke(2.dp.toPx()))
            }
        }
        Box(
            Modifier.matchParentSize().border(3.dp, HandFill, CircleShape).padding(7.dp).clip(CircleShape)
                .background(if (photo == null) HandFill else SolidColor(Ui.Tile)),
            contentAlignment = Alignment.Center
        ) {
            if (photo != null) Image(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Icon(painterResource(R.drawable.ic_stat_call), null, tint = Color.White, modifier = Modifier.fillMaxSize(0.56f))
        }
    }
}

@Composable
private fun HollrHeader(r: Reminder, line: String, small: String? = null) {
    val name = r.callerName.ifBlank { "Reminder" }
    Column(
        Modifier.fillMaxWidth().statusBarsPadding().padding(top = 52.dp, start = 28.dp, end = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(line, fontSize = 17.sp, color = Color.White.copy(alpha = 0.85f), fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Text(name, fontSize = if (name.length <= 12) 44.sp else 34.sp, lineHeight = if (name.length <= 12) 50.sp else 40.sp,
            fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (small != null) {
            Spacer(Modifier.height(6.dp))
            Text(small, fontSize = 15.sp, color = Color.White.copy(alpha = 0.75f), textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun Under(label: String, content: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        content()
        Spacer(Modifier.height(10.dp))
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun HollrRing(r: Reminder, onAnswer: () -> Unit, onDecline: () -> Unit, onSnooze: () -> Unit) = HollrText {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        HollrBackdrop()
        HollrHeader(r, "Reminder call")
        Box(Modifier.align(Alignment.TopCenter).offset(y = maxHeight * 0.43f - 92.dp)) { HollrAvatar(r, 184, ringing = true) }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Swipe a button to answer or decline", fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f))
            Spacer(Modifier.height(26.dp))
            // Answer on the left, like Samsung's call screen, so the thumb finds it in either theme.
            Row(Modifier.fillMaxWidth().padding(horizontal = 46.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Under("Answer") { SwipeCircle(HandFill, painterResource(R.drawable.ic_stat_call), "Answer", 84.dp, 0.56f, onAnswer) }
                Under("Decline") { SwipeCircle(CutFill, rememberVectorPainter(Icons.Filled.ThumbDown), "Decline", 84.dp, 0.42f, onDecline) }
            }
            Spacer(Modifier.height(26.dp))
            Row(
                Modifier.bouncyClick(onClick = onSnooze).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Snooze, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Remind me in 10 min", fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
fun HollrInCall(
    r: Reminder, time: String, status: String, speakerOn: Boolean,
    onSpeaker: () -> Unit, onReplay: () -> Unit, onSnooze: () -> Unit, onEnd: () -> Unit,
) = HollrText {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        HollrBackdrop()
        HollrHeader(r, time, status)
        Box(Modifier.align(Alignment.TopCenter).offset(y = maxHeight * 0.43f - 76.dp)) { HollrAvatar(r, 152, ringing = false) }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(bottom = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                HollrKey(Icons.AutoMirrored.Filled.VolumeUp, "Speaker", speakerOn, onSpeaker)
                HollrKey(Icons.Filled.Replay, "Replay", false, onReplay)
                HollrKey(Icons.Filled.Snooze, "Snooze 10m", false, onSnooze)
            }
            Spacer(Modifier.height(40.dp))
            Under("End call") {
                Box(
                    Modifier.size(84.dp).bouncyClick(CircleShape, strong = true, pressed = 0.88f, onClick = onEnd).background(CutFill),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Filled.ThumbDown, null, tint = Color.White, modifier = Modifier.size(34.dp)) }
            }
        }
    }
}

@Composable
private fun HollrKey(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.bouncyClick(RoundedCornerShape(20.dp), pressed = 0.88f, onClick = onClick).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(62.dp).background(if (on) Color.White else Color.White.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = if (on) Ui.Purple else Color.White, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(label, fontSize = 13.sp)
    }
}

@Composable
fun HollrEnded(r: Reminder) = HollrText {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        HollrBackdrop()
        HollrHeader(r, "Call ended")
        Box(Modifier.align(Alignment.TopCenter).offset(y = maxHeight * 0.43f - 76.dp)) { HollrAvatar(r, 152, ringing = false) }
    }
}

/* ---------------- Settings ---------------- */

/** The reminder shown in previews: one with a photo if there is any, so the photo styles mean something. */
@Composable
private fun sample(): Reminder {
    val c = LocalContext.current
    val list by ReminderStore.flow(c).collectAsState()
    return remember(list) {
        list.firstOrNull { it.photo != null && File(it.photo).exists() }
            ?: Reminder(id = ReminderStore.TEST_ID, callerName = "Reminder", photo = Photos.sample(c))
    }
}

@Composable
fun CallScreenCard(onPreview: () -> Unit) {
    val c = LocalContext.current
    val look by CallLooks.flow(c).collectAsState()
    val r = sample()
    CardBox {
        SectionLabel("Call screen", Ui.Evening, Icons.Outlined.PhoneInTalk)
        Text("Theme", fontSize = 13.sp, color = Ui.Muted)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CallTheme.entries.forEach { t ->
                LookChoice(look.copy(theme = t), r, t.label, "${t.label} call theme", look.theme == t, Modifier.weight(1f)) { CallLooks.save(c, look.copy(theme = t)) }
            }
        }
        // The Phone theme copies the phone's own call screen, so only Hollr has photo styles.
        AnimatedVisibility(look.theme == CallTheme.HOLLR, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column {
                Spacer(Modifier.height(16.dp))
                Text("Caller photo", fontSize = 13.sp, color = Ui.Muted)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CallPhoto.entries.forEach { p ->
                        LookChoice(CallLook(CallTheme.HOLLR, p), r, p.label, "${p.label} caller photo", look.photo == p, Modifier.weight(1f)) {
                            CallLooks.save(c, CallLook(CallTheme.HOLLR, p))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("The small banner you get while using the phone always has Android's own style.", fontSize = 13.sp, lineHeight = 18.sp, color = Ui.Muted)
        Spacer(Modifier.height(12.dp))
        BigButton("Preview without ringing", onPreview, main = false, icon = Icons.Outlined.Visibility)
    }
}

/** A choice with the real call screen, shrunk to a thumbnail. */
@Composable
private fun LookChoice(look: CallLook, r: Reminder, label: String, spoken: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.bouncyClick(shape, pressed = 0.95f, onClick = onClick).background(if (on) Ui.TileHigh else Ui.Tile)
            .border(2.dp, if (on) Ui.Purple else Color.Transparent, shape)
            .clearAndSetSemantics { contentDescription = spoken; selected = on; role = Role.RadioButton }
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val d = LocalDensity.current
        Box(Modifier.size(96.dp, 200.dp).clip(RoundedCornerShape(12.dp)).consumeWindowInsets(WindowInsets.systemBars)) {
            CompositionLocalProvider(LocalDensity provides Density(d.density / 4, 1f)) {
                Box(Modifier.requiredSize(384.dp, 800.dp)) { WithCallLook(look, r) { RingScreen(Skins.detected(), r, {}, {}, {}) } }
            }
            // keeps touches off the tiny buttons underneath
            Box(Modifier.matchParentSize().bouncyClick(RoundedCornerShape(12.dp), pressed = 1f, onClick = onClick))
        }
        Spacer(Modifier.height(10.dp))
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** The whole call from ringing to the end, silent: nothing rings and no reminder changes. */
@Composable
fun CallPreview(onClose: () -> Unit) {
    val c = LocalContext.current
    val look by CallLooks.flow(c).collectAsState()
    val r = sample()
    val skin = Skins.detected()
    var step by remember { mutableIntStateOf(0) }
    var seconds by remember { mutableIntStateOf(0) }
    var speaker by remember { mutableStateOf(true) }
    LaunchedEffect(step) {
        if (step == 1) while (true) { delay(1000); seconds++ }
        if (step == 2) { delay(1300); onClose() }
    }
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        WithCallLook(look, r) {
            when (step) {
                0 -> RingScreen(skin, r, { step = 1 }, onClose, onClose)
                1 -> InCallScreen(skin, r, seconds, "Preview, no sound", speaker, { speaker = !speaker }, {}, onClose, { step = 2 })
                else -> EndedScreen(skin, r)
            }
        }
    }
}
