package com.hollr.app

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AColor.TRANSPARENT),
        )
        // Cheap and safe: also brings alarms back after a backup restore or anything else that lost them.
        Scheduler.rescheduleAll(this)
        NeuralVoice.prepareAll(this)
        Updater.schedule(this)
        val fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState != null || fromHistory || !updateTapped(intent)) Updater.checkAsync(this, userAsked = false)
        setContent { AppTheme { App() } }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); updateTapped(intent) }

    /** Opened from the "new version" notification: allow updates first if needed, otherwise start right away. */
    private fun updateTapped(i: Intent): Boolean {
        if (!i.getBooleanExtra(Updater.EXTRA_UPDATE, false)) return false
        Updater.checkAsync(this, userAsked = true)
        if (!packageManager.canRequestPackageInstalls()) runCatching { startActivity(Updater.permissionIntent(this)) }
        return true
    }

    override fun onResume() {
        super.onResume()
        Updater.foreground = true
        // Back from Android's "Install unknown apps" page: carry on with the update.
        if (Updater.state.value is Updater.State.NeedsPermission && packageManager.canRequestPackageInstalls())
            Updater.checkAsync(this, userAsked = true)
    }
    override fun onPause() { Updater.foreground = false; super.onPause() }
}

val timeFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a")
val dateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d MMM")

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

    val main = remember { MainState() }

    /** A new reminder for the day picked in the calendar: 9 AM on a later day, otherwise five minutes from now. */
    fun newReminder(day: LocalDate) {
        val t = LocalDateTime.now().plusMinutes(5)
        editing = if (day.isAfter(LocalDate.now())) Reminder(id = System.currentTimeMillis(), date = day)
        else Reminder(id = System.currentTimeMillis(), hour = t.hour, minute = t.minute, date = t.toLocalDate())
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
            s == "home" -> MainScreen(main, onAdd = ::newReminder, onEdit = { editing = it })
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
            Brush.radialGradient(0f to Color(0xFF3B2880), 1f to Ui.Bg, center = Offset(540f, 560f), radius = 900f)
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
                modifier = Modifier.offset(y = dy.dp).size(148.dp).clip(RoundedCornerShape(42.dp))
            )
            Spacer(Modifier.height(16.dp))
            Text("Hollr", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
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
            BigButton("Get started", onStart)
            Spacer(Modifier.height(10.dp))
            BigButton("Check permissions first", onSetup, main = false)
        }
    }
}

/* ---------------- Setup checks ---------------- */

/** [forCalls]: without it a call may not ring. */
private data class Check(val title: String, val why: String, val ok: Boolean, val forCalls: Boolean = true, val fix: () -> Unit)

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
            Check("App updates", "Lets new versions of Hollr install.", c.packageManager.canRequestPackageInstalls(), forCalls = false) {
                c.startActivity(Updater.permissionIntent(c))
            },
        )
    }
}

@Composable
private fun CheckRows(checks: List<Check>) {
    checks.forEach { ck ->
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (ck.ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline, null,
                tint = if (ck.ok) Ui.Good else Ui.Bad)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(ck.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Ui.Text)
                Text(ck.why, fontSize = 13.sp, color = Ui.Muted)
            }
            if (!ck.ok) {
                Box(
                    Modifier.bouncyClick { runCatching { ck.fix() } }.background(Ui.Purple)
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                ) { Text("Allow", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
fun SetupBanner(onOpen: () -> Unit) {
    val checks = rememberChecks()
    val missing = checks.count { !it.ok && it.forCalls }
    if (missing == 0) return
    Row(
        Modifier.fillMaxWidth().bouncyClick(RoundedCornerShape(18.dp), pressed = 0.97f, onClick = onOpen).background(Color(0xFF3A211B)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.ErrorOutline, null, tint = Ui.Bad)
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
        containerColor = Ui.Card,
        title = { Text(if (checks.all { it.ok }) "All set" else "Finish setup") },
        text = { Column { CheckRows(checks) } },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done", color = Ui.Text, fontSize = 16.sp) } }
    )
}

@Composable
fun PermissionsCard() {
    val checks = rememberChecks()
    CardBox {
        SectionLabel(if (checks.all { it.ok }) "Permissions: all set" else "Permissions")
        CheckRows(checks)
    }
}
