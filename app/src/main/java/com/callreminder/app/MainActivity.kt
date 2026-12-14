package com.callreminder.app

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AColor
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PhoneCallback
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(AColor.TRANSPARENT, AColor.TRANSPARENT),
        )
        // Cheap and safe: also brings alarms back after a backup restore or anything else that lost them.
        Scheduler.rescheduleAll(this)
        NeuralVoice.prepareAll(this)
        Updater.schedule(this)
        Updater.checkAsync(this, userAsked = false)
        setContent { AppTheme { App() } }
    }

    override fun onResume() { super.onResume(); Updater.foreground = true }
    override fun onPause() { Updater.foreground = false; super.onPause() }
}

private val timeFmt = DateTimeFormatter.ofPattern("h:mm a")
private val dateFmt = DateTimeFormatter.ofPattern("EEE, d MMM")

fun Reminder.whenLabel(): String = when (repeat) {
    Repeat.NONE -> date.format(dateFmt)
    Repeat.WEEKLY -> "Every " + date.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }
    else -> repeat.label
}

private fun prefs(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

@Composable
fun App() {
    val c = LocalContext.current
    var onboarded by remember { mutableStateOf(prefs(c).getBoolean("onboarded", false)) }
    var editing by remember { mutableStateOf<Reminder?>(null) }
    var showSetup by remember { mutableStateOf(false) }
    BackHandler(enabled = editing != null) { editing = null }

    fun newReminder() {
        val t = LocalDateTime.now().plusMinutes(5)
        editing = Reminder(id = System.currentTimeMillis(), hour = t.hour, minute = t.minute, date = t.toLocalDate())
    }

    // Remember the last reminder being edited so the editor can animate out after closing.
    var lastEditing by remember { mutableStateOf<Reminder?>(null) }
    editing?.let { lastEditing = it }
    val screen = when {
        !onboarded -> "welcome"
        editing != null -> "edit:${editing!!.id}"
        else -> "home"
    }
    AnimatedContent(
        targetState = screen,
        transitionSpec = {
            val forward = targetState.startsWith("edit") || initialState == "welcome"
            val enter = slideInHorizontally(spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) { w ->
                if (forward) w / 3 else -w / 3
            } + fadeIn(tween(260))
            val exit = slideOutHorizontally(tween(260)) { w -> if (forward) -w / 6 else w / 6 } + fadeOut(tween(200))
            enter togetherWith exit
        },
        label = "screens"
    ) { s ->
        when {
            s == "welcome" -> Welcome(
                onStart = { prefs(c).edit().putBoolean("onboarded", true).apply(); onboarded = true },
                onSetup = { showSetup = true },
            )
            s == "home" -> HomeScreen(onAdd = ::newReminder, onEdit = { editing = it }, onSetup = { showSetup = true })
            else -> lastEditing?.let { EditScreen(it, onDone = { editing = null }) }
        }
    }
    if (showSetup) SetupDialog { showSetup = false }
}

/* ---------------- Welcome ---------------- */

@Composable
fun Welcome(onStart: () -> Unit, onSetup: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(0f to Color(0xFFEDE6FB), 0.35f to Color(0xFFB9A2F2), 0.62f to Color(0xFF5E40C8), 1f to Ui.Ink)
        )
    ) {
        // gentle float for the app icon
        val float = rememberInfiniteTransition(label = "float")
        val dy by float.animateFloat(0f, -10f, infiniteRepeatable(tween(2200), RepeatMode.Reverse), label = "dy")
        Column(
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painterResource(R.drawable.brand_icon), "Hollr icon",
                modifier = Modifier.offset(y = dy.dp).size(132.dp).clip(RoundedCornerShape(34.dp))
            )
            Spacer(Modifier.height(16.dp))
            Text("Hollr", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Ui.Ink)
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(24.dp)
        ) {
            Text(
                "REMINDERS\nTHAT CALL YOU", fontFamily = Narrow, fontWeight = FontWeight.Bold,
                fontSize = 46.sp, lineHeight = 46.sp, color = Color.White
            )
            Spacer(Modifier.height(14.dp))
            Text(
                "Your reminder rings like a real phone call. Answer it and hear the message in your own voice or a clear spoken voice.",
                color = Color.White.copy(alpha = 0.82f), fontSize = 16.sp, lineHeight = 23.sp
            )
            Spacer(Modifier.height(28.dp))
            Box(
                Modifier.fillMaxWidth().height(56.dp).bouncyClick(strong = true, pressed = 0.96f, onClick = onStart)
                    .clip(RoundedCornerShape(50)).background(Color.White),
                contentAlignment = Alignment.Center
            ) { Text("Get started", color = Ui.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier.fillMaxWidth().height(52.dp).bouncyClick(pressed = 0.96f, onClick = onSetup).clip(RoundedCornerShape(50)),
                contentAlignment = Alignment.Center
            ) { Text("Check permissions first", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
        }
    }
}

/* ---------------- Home ---------------- */

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(onAdd: () -> Unit, onEdit: (Reminder) -> Unit, onSetup: () -> Unit) {
    val c = LocalContext.current
    val list by ReminderStore.flow(c).collectAsState()
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }

    val shown = list
    val next = list.filter { it.enabled }.mapNotNull { r -> r.nextAt()?.let { r to it } }.minByOrNull { it.second }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    val groups = shown.sortedWith(compareBy<Reminder> { !it.enabled }.thenBy { it.nextAt() ?: Long.MAX_VALUE })
        .groupBy { r ->
            val at = r.nextAt()
            when {
                !r.enabled || at == null -> "Turned off"
                else -> when (val d = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()) {
                    today -> "Today"
                    today.plusDays(1) -> "Tomorrow"
                    else -> d.format(dateFmt)
                }
            }
        }

    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize().background(Ui.Sheet)) {
        item {
            HeroBackground(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 8.dp, bottom = 48.dp)) {
                    // app name + icons
                    Row(Modifier.padding(start = 16.dp, end = 12.dp).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painterResource(R.drawable.brand_icon), null,
                            modifier = Modifier.size(32.dp).clip(RoundedCornerShape(9.dp))
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Hollr", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(16.dp))
                    // stats strip, like the currency row
                    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        val todayCount = list.count { r -> r.enabled && r.nextAt()?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() == today } == true }
                        Stat(Icons.Filled.Today, Color(0xFFFF6B5A), "TODAY", todayCount.toString())
                        Stat(Icons.Filled.Repeat, Ui.Violet, "REPEATING", list.count { it.enabled && it.repeat != Repeat.NONE }.toString())
                        Stat(Icons.Filled.Mic, Color(0xFF22B573), "YOUR VOICE", list.count { it.recording != null && it.mode != VoiceMode.TTS }.toString())
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.12f)))
                    Spacer(Modifier.height(22.dp))
                    // the big number
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        Text(if (next != null) "Next call" else "No calls scheduled", color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)
                        Text(
                            next?.let { Instant.ofEpochMilli(it.second).atZone(zone).toLocalTime().format(timeFmt) } ?: "All clear",
                            color = Color.White, fontSize = 60.sp, fontWeight = FontWeight.Light, letterSpacing = (-1).sp
                        )
                        if (next != null) {
                            val mins = Duration.ofMillis(next.second - now).toMinutes().coerceAtLeast(0)
                            val inText = if (mins >= 60 * 24) "in ${mins / (60 * 24)} d" else if (mins >= 60) "in ${mins / 60} h ${mins % 60} min" else "in $mins min"
                            Text(
                                "$inText · ${next.first.message.ifBlank { next.first.callerName }}",
                                color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            next?.first?.let { r ->
                                MiniTag(r.whenLabel(), light = true)
                                MiniTag(if (r.mode == VoiceMode.TTS) LANGUAGES.first { it.first == r.language }.second else "My voice", light = false)
                            }
                            Box(
                                Modifier.size(30.dp).bouncyClick(CircleShape, pressed = 0.8f, onClick = onAdd).background(Color.White.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) { Icon(Icons.Filled.Add, "New reminder", tint = Color.White, modifier = Modifier.size(18.dp)) }
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                    // action tiles
                    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionTile(Icons.Filled.Add, "New", onAdd, Modifier.weight(1f))
                        ActionTile(Icons.AutoMirrored.Filled.PhoneCallback, "Test", {
                            val t = Reminder(id = ReminderStore.TEST_ID, callerName = "Test reminder",
                                message = "This is a test call. Your reminders will sound like this.")
                            ReminderStore.setTest(c, t)
                            if (NeuralVoice.ready(c, t)) {
                                Scheduler.testIn(c, 5)
                                Toast.makeText(c, "Test call in 5 seconds. Lock the phone to see the full screen.", Toast.LENGTH_LONG).show()
                            } else {
                                Toast.makeText(c, "Preparing the natural voice, then I'll call you.", Toast.LENGTH_LONG).show()
                                NeuralVoice.prepare(c, t) { Scheduler.testIn(c, 5) }
                            }
                        }, Modifier.weight(1f))
                        ActionTile(Icons.Filled.VerifiedUser, "Permissions", onSetup, Modifier.weight(1f))
                    }
                }
            }
        }
        // white sheet header, overlapping the hero with rounded corners
        item {
            Box(Modifier.fillMaxWidth().background(Ui.Blue)) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(Ui.Sheet)
                        .padding(start = 20.dp, end = 20.dp, top = 12.dp)
                ) {
                    Box(Modifier.align(Alignment.CenterHorizontally).size(width = 36.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(Ui.Line))
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Reminders", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Ui.Text, modifier = Modifier.weight(1f))
                        Text("${list.size} total", color = Ui.Muted, fontSize = 14.sp)
                    }
                    SetupBanner(onSetup)
                    UpdateBanner()
                }
            }
        }
        if (shown.isEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(Ui.Tile), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.PhoneInTalk, null, tint = Ui.Text)
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("No reminders yet", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                    Text("Create one and I'll call you at that time.", color = Ui.Muted, fontSize = 14.sp)
                    Spacer(Modifier.height(18.dp))
                    BigButton("Create a reminder", onAdd, Modifier.widthIn(max = 280.dp))
                }
            }
        }
        groups.forEach { (title, items) ->
            item(key = "h_$title") {
                Text(title, color = Ui.Muted, fontSize = 14.sp, modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 4.dp))
            }
            items(items, key = { it.id }) { r ->
                ReminderRow(r, modifier = Modifier.animateItem(), onClick = { onEdit(r) }, onLongClick = {
                    val n = r.copy(enabled = !r.enabled)
                    if (n.enabled && n.nextAt() == null) {
                        Toast.makeText(c, "That time has passed. Open it to pick a new time.", Toast.LENGTH_SHORT).show()
                    } else {
                        ReminderStore.save(c, n); Scheduler.schedule(c, n)
                        Toast.makeText(c, if (n.enabled) "Turned on" else "Turned off", Toast.LENGTH_SHORT).show()
                    }
                })
            }
        }
        item { Spacer(Modifier.navigationBarsPadding().height(32.dp)) }
    }
    Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Ui.Ink))
    }
}

@Composable
private fun Stat(icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(8.dp))
        Column {
            Text(label, style = Caps.copy(fontSize = 10.sp), color = Color.White.copy(alpha = 0.6f))
            Text(value, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun MiniTag(text: String, light: Boolean) {
    Box(
        Modifier.height(30.dp).clip(RoundedCornerShape(7.dp)).background(if (light) Color.White else Ui.Ink.copy(alpha = 0.75f))
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, color = if (light) Ui.Text else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ReminderRow(r: Reminder, modifier: Modifier = Modifier, onClick: () -> Unit, onLongClick: () -> Unit) {
    val icon = when {
        r.mode != VoiceMode.TTS && r.recording != null -> Icons.Filled.Mic
        r.repeat != Repeat.NONE -> Icons.Filled.Repeat
        else -> Icons.Filled.NotificationsActive
    }
    val source = remember { MutableInteractionSource() }
    val view = LocalView.current
    val photo = remember(r.photo) { Photos.load(r.photo)?.asImageBitmap() }
    Row(
        modifier.fillMaxWidth().padding(horizontal = 8.dp).pressScale(source, 0.97f).clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                interactionSource = source, indication = ripple(color = Color.Gray),
                onClick = { view.tick(); onClick() },
                onLongClick = { view.tick(strong = true); onLongClick() }
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Ui.Tile), contentAlignment = Alignment.Center) {
            if (photo != null) {
                Image(photo, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                    alpha = if (r.enabled) 1f else 0.5f)
            } else {
                Icon(icon, null, tint = if (r.enabled) Ui.Text else Ui.Muted, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                r.message.ifBlank { r.callerName }, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                color = if (r.enabled) Ui.Text else Ui.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text("${r.callerName} · ${r.mode.label}", fontSize = 13.sp, color = Ui.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(LocalTime.of(r.hour, r.minute).format(timeFmt), fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                color = if (r.enabled) Ui.Text else Ui.Muted)
            Text(if (r.enabled) r.whenLabel() else "Off", fontSize = 12.sp,
                color = if (r.enabled && r.repeat != Repeat.NONE) Ui.Good else Ui.Muted)
        }
    }
}

/* ---------------- Setup checks ---------------- */

private data class Check(val title: String, val why: String, val ok: Boolean, val fix: () -> Unit)

@Composable
private fun rememberChecks(): List<Check> {
    val c = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) c.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName))
        tick++
    }
    val pkg = Uri.parse("package:" + c.packageName)
    return remember(tick) {
        val nm = c.getSystemService(NotificationManager::class.java)
        val pm = c.getSystemService(PowerManager::class.java)
        listOf(
            Check("Notifications", "Needed to show the incoming call.",
                c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            },
            Check("Full-screen calls", "Lets the call fill the screen, even when locked.",
                Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent()) {
                c.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg))
            },
            Check("Exact alarms", "Rings at the exact minute.", Scheduler.canExact(c)) {
                c.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg))
            },
            Check("No battery limits", "Stops the phone from blocking calls to save battery.",
                pm.isIgnoringBatteryOptimizations(c.packageName)) {
                c.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg))
            },
        )
    }
}

@Composable
private fun CheckRows(checks: List<Check>) {
    checks.forEach { ck ->
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (ck.ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline, null,
                tint = if (ck.ok) Ui.Good else Color(0xFFD9480F))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(ck.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Ui.Text)
                Text(ck.why, fontSize = 13.sp, color = Ui.Muted)
            }
            if (!ck.ok) {
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(Ui.Purple).clickable { runCatching { ck.fix() } }
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                ) { Text("Allow", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
fun SetupBanner(onOpen: () -> Unit) {
    val checks = rememberChecks()
    val missing = checks.count { !it.ok }
    if (missing == 0) return
    Spacer(Modifier.height(12.dp))
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Ui.Warn).clickable(onClick = onOpen).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.ErrorOutline, null, tint = Color(0xFFD9480F))
        Spacer(Modifier.width(10.dp))
        Text("$missing setting${if (missing > 1) "s" else ""} could stop calls from ringing. Tap to fix.",
            fontSize = 14.sp, color = Ui.Text, modifier = Modifier.weight(1f))
    }
}

@Composable
fun SetupDialog(onDismiss: () -> Unit) {
    val checks = rememberChecks()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Ui.Sheet,
        title = { Text(if (checks.all { it.ok }) "All set" else "Finish setup") },
        text = { Column { CheckRows(checks); UpdateSection() } },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

/* ---------------- Editor ---------------- */

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditScreen(initial: Reminder, onDone: () -> Unit) {
    val c = LocalContext.current
    var r by remember { mutableStateOf(initial) }
    val isNew = remember { ReminderStore.get(c, initial.id) == null }
    var showTime by remember { mutableStateOf(false) }
    var showDate by remember { mutableStateOf(false) }

    fun save() {
        val n = r.copy(enabled = true, callerName = r.callerName.trim().ifBlank { "Reminder" })
        val at = n.nextAt()
        if (at == null) {
            Toast.makeText(c, "That time has already passed. Pick a later time.", Toast.LENGTH_SHORT).show()
            return
        }
        if (initial.recording != null && initial.recording != n.recording) File(initial.recording).delete()
        if (initial.photo != null && initial.photo != n.photo) File(initial.photo).delete()
        ReminderStore.save(c, n)
        Scheduler.schedule(c, n)
        NeuralVoice.prepare(c, n)
        val whenText = LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("EEE h:mm a"))
        Toast.makeText(c, "I'll call you $whenText", Toast.LENGTH_SHORT).show()
        onDone()
    }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(Ui.Sheet).verticalScroll(rememberScrollState())) {
        HeroBackground(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 52.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircleIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onDone)
                    Spacer(Modifier.width(12.dp))
                    Text(if (isNew) "New reminder" else "Edit reminder", color = Color.White, fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    if (!isNew) CircleIconButton(Icons.Filled.Delete, "Delete", {
                        Scheduler.cancel(c, r.id); ReminderStore.delete(c, r.id); onDone()
                    })
                }
                Spacer(Modifier.height(28.dp))
                Text("Calls you at", color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp, modifier = Modifier.padding(start = 4.dp))
                AnimatedContent(
                    targetState = LocalTime.of(r.hour, r.minute).format(timeFmt),
                    transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) },
                    label = "heroTime"
                ) { t ->
                    Text(
                        t, color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Light, letterSpacing = (-1).sp,
                        modifier = Modifier.bouncyClick(RoundedCornerShape(12.dp), pressed = 0.96f) { showTime = true }.padding(horizontal = 4.dp)
                    )
                }
                if (r.repeat == Repeat.NONE) {
                    Text(r.date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy")), color = Color.White.copy(alpha = 0.8f),
                        fontSize = 16.sp, modifier = Modifier.padding(start = 4.dp))
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 4.dp)) {
                    if (r.repeat == Repeat.NONE || r.repeat == Repeat.WEEKLY) {
                        Row(
                            Modifier.height(34.dp).bouncyClick(RoundedCornerShape(8.dp)) { showDate = true }.background(Color.White)
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Event, null, tint = Ui.Text, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (r.repeat == Repeat.NONE) r.date.format(dateFmt)
                                else r.date.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() } + "s",
                                color = Ui.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    Box(
                        Modifier.height(34.dp).bouncyClick(RoundedCornerShape(8.dp)) { showTime = true }.background(Ui.Ink.copy(alpha = 0.7f))
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) { Text("Change time", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
                }
            }
        }

        // White sheet
        Box(Modifier.fillMaxWidth().background(Ui.Blue)) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(Ui.Sheet)
                    .padding(horizontal = 20.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                CallerSection(r, onChange = { r = it })
                SheetField(r.message, { r = r.copy(message = it) }, "What should the call say?", singleLine = false, minLines = 3,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))

                Column {
                    SectionLabel("Repeat")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Repeat.entries.forEach { rp -> Pill(rp.label, r.repeat == rp) { r = r.copy(repeat = rp) } }
                    }
                }

                Column(Modifier.animateContentSize(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))) {
                    SectionLabel("When")
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AnimatedVisibility(
                            visible = r.repeat == Repeat.NONE || r.repeat == Repeat.WEEKLY,
                            modifier = Modifier.weight(1f),
                            enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()
                        ) {
                            WhenTile(
                                Icons.Filled.Event,
                                if (r.repeat == Repeat.WEEKLY) "Day" else "Date",
                                if (r.repeat == Repeat.WEEKLY) r.date.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() } + "s"
                                else r.date.format(DateTimeFormatter.ofPattern("EEE, d MMM")),
                            ) { showDate = true }
                        }
                        WhenTile(Icons.Filled.Schedule, "Time", LocalTime.of(r.hour, r.minute).format(timeFmt), Modifier.weight(1f)) { showTime = true }
                    }
                    Spacer(Modifier.height(10.dp))
                    val next = r.nextAt()
                    AnimatedContent(
                        targetState = when {
                            next == null -> "That time has already passed. Pick a later date or time."
                            else -> "Calls you " + LocalDateTime.ofInstant(Instant.ofEpochMilli(next), ZoneId.systemDefault())
                                .format(DateTimeFormatter.ofPattern("EEEE, d MMMM 'at' h:mm a")) +
                                (if (r.repeat != Repeat.NONE) ", then ${r.repeat.label.lowercase()}" else "")
                        },
                        transitionSpec = { (fadeIn(tween(220)) + slideInVertically { it / 2 }) togetherWith fadeOut(tween(120)) },
                        label = "summary"
                    ) { txt ->
                        Text(txt, fontSize = 14.sp, color = if (next == null) Color(0xFFD9480F) else Ui.Muted)
                    }
                }
                Column {
                    SectionLabel("When I answer, play")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        VoiceMode.entries.forEach { m -> Pill(m.label, r.mode == m) { r = r.copy(mode = m) } }
                    }
                }
                AnimatedVisibility(r.mode != VoiceMode.TTS, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    RecorderCard(r.id, r.recording) { path -> r = r.copy(recording = path) }
                }
                if (r.mode != VoiceMode.RECORDING) {
                    Column {
                        SectionLabel("Voice language")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            LANGUAGES.forEach { (tag, name) -> Pill(name, r.language == tag) { r = r.copy(language = tag) } }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text("Text typed in Telugu or Hindi script is read in that language automatically.",
                            fontSize = 13.sp, color = Ui.Muted)
                    }
                    AnimatedVisibility(r.language.startsWith("en"), enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                        Column {
                            SectionLabel("Voice")
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                NeuralVoice.VOICES.forEach { (id, name) -> Pill(name, r.voice == id) { r = r.copy(voice = id) } }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text("Natural voices sound human and are made on your phone when you save. Phone voice is Android's built-in speech.",
                                fontSize = 13.sp, color = Ui.Muted)
                        }
                    }
                    Column {
                        SectionLabel("Voice speed")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SPEEDS.forEach { (rate, name) -> Pill(name, r.speechRate == rate) { r = r.copy(speechRate = rate) } }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Ui.Tile).padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Say it twice", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ui.Text)
                            Text("Repeats the message after a short pause.", fontSize = 13.sp, color = Ui.Muted)
                        }
                        Switch(
                            checked = r.sayTwice, onCheckedChange = { r = r.copy(sayTwice = it) },
                            colors = SwitchDefaults.colors(checkedTrackColor = Ui.Purple, checkedThumbColor = Color.White)
                        )
                    }
                    HearItButton(r)
                }
                Column {
                    SectionLabel("If I miss the call")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Pill("Don't call again", r.retries == 0) { r = r.copy(retries = 0) }
                        Pill("Call 2 more times", r.retries == 2) { r = r.copy(retries = 2) }
                        Pill("Keep trying (5)", r.retries == 5) { r = r.copy(retries = 5) }
                    }
                    AnimatedVisibility(r.retries > 0, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                        Column(Modifier.padding(top = 20.dp)) {
                            SectionLabel("Call again after")
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                listOf(2, 5, 10).forEach { m -> Pill("$m minutes", r.retryGapMin == m) { r = r.copy(retryGapMin = m) } }
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton("Save reminder", ::save)
                    BigButton("Test call in 5 seconds", {
                        ReminderStore.setTest(c, r)
                        Scheduler.testIn(c, 5)
                        Toast.makeText(c, "Test call in 5 seconds. Lock the phone to see the full screen.", Toast.LENGTH_LONG).show()
                    }, dark = false, icon = Icons.AutoMirrored.Filled.PhoneCallback)
                }
                Spacer(Modifier.navigationBarsPadding())
            }
        }
    }
    // dark strip behind the status bar so its icons stay readable while scrolling
    Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Ui.Ink))
    }

    if (showTime) {
        TimeDialog(r.hour, r.minute, onDismiss = { showTime = false }) { h, m -> r = r.copy(hour = h, minute = m); showTime = false }
    }
    if (showDate) {
        val todayUtc = LocalDate.now().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val ds = rememberDatePickerState(
            initialSelectedDateMillis = maxOf(todayUtc, r.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= todayUtc
                override fun isSelectableYear(year: Int) = year >= LocalDate.now().year
            }
        )
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    ds.selectedDateMillis?.let { ms -> r = r.copy(date = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()) }
                    showDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text("Cancel") } }
        ) { DatePicker(state = ds) }
    }
}

/* ---------------- When: date + time tiles ---------------- */

@Composable
fun WhenTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.fillMaxWidth().bouncyClick(RoundedCornerShape(18.dp), pressed = 0.95f, onClick = onClick).background(Ui.Tile)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)).background(Ui.Purple), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(15.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(label.uppercase(), style = Caps, color = Ui.Muted)
        }
        Spacer(Modifier.height(10.dp))
        AnimatedContent(value, transitionSpec = { (fadeIn() + slideInVertically { it / 2 }) togetherWith fadeOut() }, label = "when") { v ->
            Text(v, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Ui.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("Tap to change", fontSize = 12.sp, color = Ui.Muted)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeDialog(hour: Int, minute: Int, onDismiss: () -> Unit, onSet: (Int, Int) -> Unit) {
    val st = rememberTimePickerState(hour, minute, is24Hour = false)
    var typing by remember { mutableStateOf(false) }
    val view = LocalView.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(28.dp), color = Ui.Sheet, modifier = Modifier.padding(16.dp).widthIn(max = 420.dp)) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Set the call time", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Ui.Text,
                    modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(18.dp))
                AnimatedContent(typing, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) }, label = "tp") { t ->
                    val colors = TimePickerDefaults.colors(
                        clockDialColor = Ui.Tile, selectorColor = Ui.Purple, timeSelectorSelectedContainerColor = Ui.Purple,
                        timeSelectorSelectedContentColor = Color.White, timeSelectorUnselectedContainerColor = Ui.Tile,
                        periodSelectorSelectedContainerColor = Ui.Purple, periodSelectorSelectedContentColor = Color.White,
                    )
                    if (t) TimeInput(state = st, colors = colors) else TimePicker(state = st, colors = colors)
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    CircleIconButton(if (typing) Icons.Filled.Schedule else Icons.Filled.Keyboard,
                        if (typing) "Use clock" else "Type the time", { typing = !typing }, light = false)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("Cancel", color = Ui.Muted, fontSize = 16.sp) }
                    Spacer(Modifier.width(4.dp))
                    Box(
                        Modifier.bouncyClick(strong = true) { onSet(st.hour, st.minute) }.clip(RoundedCornerShape(50))
                            .background(Ui.Purple).padding(horizontal = 22.dp, vertical = 12.dp)
                    ) { Text("Set", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}

/* ---------------- Caller name + photo ---------------- */

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CallerSection(r: Reminder, onChange: (Reminder) -> Unit) {
    val c = LocalContext.current
    val photo = remember(r.photo) { Photos.load(r.photo)?.asImageBitmap() }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) Photos.fromUri(c, r.id, uri)?.let { onChange(r.copy(photo = it)) }
            ?: Toast.makeText(c, "Couldn't use that picture", Toast.LENGTH_SHORT).show()
    }
    val pickContact = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        if (uri != null) {
            val (name, path) = Photos.fromContact(c, r.id, uri)
            onChange(r.copy(callerName = name ?: r.callerName, photo = path ?: r.photo))
            if (path == null) Toast.makeText(c, "That contact has no photo. Name added.", Toast.LENGTH_SHORT).show()
        }
    }
    val contactsPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pickContact.launch(null)
        else Toast.makeText(c, "Contacts permission is needed to use a contact's photo", Toast.LENGTH_SHORT).show()
    }
    fun fromContacts() {
        if (c.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) pickContact.launch(null)
        else contactsPerm.launch(Manifest.permission.READ_CONTACTS)
    }

    Column {
        SectionLabel("Caller")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(76.dp).bouncyClick(CircleShape, pressed = 0.9f) {
                    pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }.clip(CircleShape).background(Ui.Tile),
                contentAlignment = Alignment.Center
            ) {
                Crossfade(photo, label = "photo") { p ->
                    if (p != null) Image(p, "Caller photo", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else Icon(Icons.Filled.AddAPhoto, "Add photo", tint = Ui.Text, modifier = Modifier.size(28.dp))
                }
            }
            Spacer(Modifier.width(14.dp))
            Box(Modifier.weight(1f)) {
                SheetField(r.callerName, { onChange(r.copy(callerName = it)) }, "Name on the call screen",
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
            }
        }
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill(if (r.photo == null) "Choose photo" else "Change photo", false) {
                pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            Pill("From contacts", false) { fromContacts() }
            AnimatedVisibility(r.photo != null, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                Pill("Remove photo", false) { onChange(r.copy(photo = null)) }
            }
        }
    }
}

/* ---------------- Voice preview ---------------- */

@Composable
fun HearItButton(r: Reminder) {
    val c = LocalContext.current
    val audio = remember { CallAudio(c, preview = true) }
    var playing by remember { mutableStateOf(false) }
    var waiting by remember { mutableStateOf(false) }
    val main = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    DisposableEffect(Unit) { onDispose { audio.release() } }
    val rr = r.copy(mode = VoiceMode.TTS)
    BigButton(
        when { waiting -> "Preparing natural voice..."; playing -> "Stop"; else -> "Hear it" },
        {
            if (playing || waiting) { audio.stop(); playing = false; waiting = false }
            else if (NeuralVoice.usable(rr) && !NeuralVoice.ready(c, rr)) {
                waiting = true
                NeuralVoice.prepare(c, rr) {
                    main.post {
                        if (waiting) { waiting = false; playing = true; audio.play(rr) { playing = false } }
                    }
                }
            } else { playing = true; audio.play(rr) { playing = false } }
        },
        dark = false,
        icon = if (playing) Icons.Filled.Stop else Icons.Filled.RecordVoiceOver
    )
}

/* ---------------- Voice recorder ---------------- */

@Composable
fun RecorderCard(id: Long, path: String?, onChange: (String?) -> Unit) {
    val c = LocalContext.current
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var tmp by remember { mutableStateOf<File?>(null) }
    var seconds by remember { mutableIntStateOf(0) }
    val recording = recorder != null
    val hasFile = path != null && File(path).exists()

    fun startRec() {
        player?.release(); player = null
        val f = File(Storage.dir(c), "voice_${id}_tmp.m4a")
        try {
            recorder = MediaRecorder(c).apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(128_000)
                setAudioSamplingRate(44_100)
                setOutputFile(f.path)
                prepare()
                start()
            }
            tmp = f; seconds = 0
        } catch (e: Exception) {
            recorder = null
            Toast.makeText(c, "Couldn't start recording", Toast.LENGTH_SHORT).show()
        }
    }

    fun stopRec() {
        val rec = recorder ?: return
        recorder = null
        val ok = runCatching { rec.stop() }.isSuccess
        rec.release()
        val t = tmp ?: return
        if (ok && seconds >= 1) {
            val final = File(Storage.dir(c), "voice_${id}_${System.currentTimeMillis()}.m4a")
            t.renameTo(final)
            onChange(final.path)
        } else {
            t.delete()
            Toast.makeText(c, "Recording too short", Toast.LENGTH_SHORT).show()
        }
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRec() else Toast.makeText(c, "Microphone permission is needed to record", Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(recording) { while (recording) { delay(1000); seconds++ } }
    DisposableEffect(Unit) {
        onDispose { runCatching { recorder?.stop() }; recorder?.release(); player?.release() }
    }

    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ui.Tile).padding(16.dp)) {
        SectionLabel("Your voice")
        when {
            recording -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.FiberManualRecord, null, tint = Color(0xFFE53935))
                Spacer(Modifier.width(8.dp))
                Text("Recording  %d:%02d".format(seconds / 60, seconds % 60), Modifier.weight(1f), fontWeight = FontWeight.Medium)
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(Ui.Purple).clickable(onClick = ::stopRec).padding(horizontal = 18.dp, vertical = 10.dp)
                ) { Text("Stop", color = Color.White, fontWeight = FontWeight.SemiBold) }
            }
            hasFile -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Play", false) {
                    player?.release()
                    player = MediaPlayer().apply {
                        setDataSource(path); setOnCompletionListener { it.release(); player = null }; prepare(); start()
                    }
                }
                Pill("Re-record", false) { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                Pill("Remove", false) { player?.release(); player = null; onChange(null) }
            }
            else -> BigButton("Record my voice", { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }, icon = Icons.Filled.Mic)
        }
        if (!hasFile && !recording) {
            Spacer(Modifier.height(8.dp))
            Text("Until you record, the call will read your text aloud.", fontSize = 13.sp, color = Ui.Muted)
        }
    }
}
