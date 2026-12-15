package com.hollr.app

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.PhoneCallback
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs
import kotlin.math.roundToInt

enum class Tab { HOME, ALL, SETTINGS }

/** What the main screen shows; kept above the screens so it survives a trip to the editor. */
class MainState {
    var tab by mutableStateOf(Tab.HOME)
    var day by mutableStateOf(LocalDate.now())
    /** 1 = whole month showing, 0 = just the chosen week. */
    val calendar = Animatable(1f)
    /** The silent call preview is covering the screen. */
    var preview by mutableStateOf(false)
}

private enum class Part(val label: String, val color: Color, val icon: ImageVector) {
    MORNING("Morning", Ui.Morning, Icons.Outlined.WbTwilight),
    AFTERNOON("Afternoon", Ui.Afternoon, Icons.Outlined.WbSunny),
    EVENING("Evening", Ui.Evening, Icons.Outlined.NightsStay),
    NIGHT("Night", Ui.Night, Icons.Outlined.Bedtime),
}

private fun partOf(hour: Int) = when (hour) {
    in 0..11 -> Part.MORNING
    in 12..16 -> Part.AFTERNOON
    in 17..20 -> Part.EVENING
    else -> Part.NIGHT
}

/** Same time? Keep the order they were made in, so switching one off never shuffles the cards. */
private val byTime = compareBy<Reminder>({ it.hour * 60 + it.minute }, { it.id })

private val BAR_HEIGHT = 68.dp

/** Rings in 5 seconds with [r], or with a sample reminder. */
fun testCall(c: Context, r: Reminder? = null) {
    val t = (r ?: Reminder(id = ReminderStore.TEST_ID, callerName = "Test reminder",
        message = "This is a test call. Your reminders will sound like this."))
    ReminderStore.setTest(c, t)
    if (r != null || NeuralVoice.ready(c, t)) {
        Scheduler.testIn(c, 5)
        Toast.makeText(c, "Test call in 5 seconds. Lock the phone to see the full screen.", Toast.LENGTH_LONG).show()
    } else {
        Toast.makeText(c, "Preparing the natural voice, then I'll call you.", Toast.LENGTH_LONG).show()
        NeuralVoice.prepare(c, t) { Scheduler.testIn(c, 5) }
    }
}

/** Turns a reminder on or off. One whose time has passed opens in the editor instead. */
private fun toggle(c: Context, r: Reminder, onEdit: (Reminder) -> Unit) {
    val n = r.copy(enabled = !r.enabled)
    if (n.enabled && n.nextAt() == null) {
        Toast.makeText(c, "That time has passed. Pick a new one.", Toast.LENGTH_SHORT).show()
        onEdit(r)
    } else {
        ReminderStore.save(c, n)
        Scheduler.schedule(c, n)
    }
}

@Composable
fun MainScreen(s: MainState, onAdd: (LocalDate) -> Unit, onEdit: (Reminder) -> Unit) {
    val c = LocalContext.current
    val list by ReminderStore.flow(c).collectAsState()
    Box(Modifier.fillMaxSize().background(Ui.Bg)) {
        AnimatedContent(s.tab, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(140)) }, label = "tab") { t ->
            when (t) {
                Tab.HOME -> HomeTab(s, list, onAdd, onEdit)
                Tab.ALL -> AllTab(list, { onAdd(LocalDate.now()) }, onEdit)
                Tab.SETTINGS -> SettingsTab { s.preview = true }
            }
        }
        BottomBar(s, { testCall(c) }, Modifier.align(Alignment.BottomCenter))
        AnimatedVisibility(s.preview, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) { CallPreview { s.preview = false } }
    }
}

/* ---------------- Bottom bar ---------------- */

@Composable
private fun BottomBar(s: MainState, onTest: () -> Unit, modifier: Modifier) {
    val back = if (s.tab == Tab.HOME) Ui.Card else Ui.Bg
    Box(
        modifier.fillMaxWidth()
            .background(Brush.verticalGradient(0f to back.copy(alpha = 0f), 0.35f to back))
            .navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().height(BAR_HEIGHT).clip(RoundedCornerShape(50)).background(Ui.Tile).padding(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BarItem(Icons.Outlined.Home, "Home", s.tab == Tab.HOME) { s.tab = Tab.HOME }
            BarItem(Icons.Outlined.GridView, "All reminders", s.tab == Tab.ALL) { s.tab = Tab.ALL }
            BarItem(Icons.AutoMirrored.Filled.PhoneCallback, "Test call", false, tab = false, onClick = onTest)
            BarItem(Icons.Outlined.Settings, "Settings", s.tab == Tab.SETTINGS) { s.tab = Tab.SETTINGS }
        }
    }
}

@Composable
private fun RowScope.BarItem(icon: ImageVector, label: String, selected: Boolean, tab: Boolean = true, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) Color.White else Color.White.copy(alpha = 0f), tween(200), label = "barBg")
    val fg by animateColorAsState(if (selected) Ui.OnWhite else Ui.Text, tween(200), label = "barFg")
    Column(
        Modifier.weight(1f).fillMaxHeight().bouncyClick(pressed = 0.9f, onClick = onClick).background(bg)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                role = if (tab) Role.Tab else Role.Button
                if (tab) this.selected = selected
            },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) { Icon(icon, null, tint = fg, modifier = Modifier.size(23.dp)) }
}

/* ---------------- Home: one day ---------------- */

@Composable
private fun HomeTab(s: MainState, list: List<Reminder>, onAdd: (LocalDate) -> Unit, onEdit: (Reminder) -> Unit) {
    val c = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }
    val zone = ZoneId.systemDefault()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    // Left open past midnight: move on to the new day if "today" was showing.
    var lastToday by remember { mutableStateOf(today) }
    LaunchedEffect(today) { if (s.day == lastToday) s.day = today; lastToday = today }
    val next = remember(list, now) {
        list.filter { it.enabled }.mapNotNull { r -> r.nextAt()?.let { r to it } }.minByOrNull { it.second }
    }
    val groups = remember(list, s.day) {
        list.filter { it.ringsOn(s.day) }.sortedWith(byTime).groupBy { partOf(it.hour) }
    }
    var sheetPx by remember { mutableIntStateOf(0) }
    val sheet = with(LocalDensity.current) { sheetPx.toDp() }

    Box(Modifier.fillMaxSize().statusBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.brand_icon), null, Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        when (s.day) {
                            today -> "Today's Calls"
                            today.plusDays(1) -> "Tomorrow's Calls"
                            else -> s.day.format(DateTimeFormatter.ofPattern("EEE, d MMMM"))
                        },
                        fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(next?.let { "Next: " + nextLabel(it.second, now, zone) } ?: "No calls scheduled", fontSize = 13.sp, color = Ui.Muted)
                }
                CircleIconButton(Icons.Filled.Add, "New reminder") { onAdd(s.day) }
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = sheet + 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "banners") { Column { SetupBanner { s.tab = Tab.SETTINGS }; UpdateBanner() } }
                if (groups.isEmpty()) item(key = "empty") { EmptyDay(list.isEmpty()) { onAdd(s.day) } }
                Part.entries.forEach { p ->
                    val items = groups[p] ?: return@forEach
                    item(key = p.name) {
                        Row(Modifier.fillMaxWidth().animateItem(), horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(p.label, color = p.color, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.width(6.dp))
                            Icon(p.icon, null, tint = p.color, modifier = Modifier.size(16.dp))
                        }
                    }
                    items(items, key = { it.id }) { r ->
                        CallCard(r, Modifier.animateItem(), onClick = { onEdit(r) }, onToggle = { toggle(c, r, onEdit) })
                    }
                }
            }
        }
        CalendarSheet(s, list, today, Modifier.align(Alignment.BottomCenter).onSizeChanged { sheetPx = it.height })
    }
}

private fun nextLabel(at: Long, now: Long, zone: ZoneId): String {
    val t = Instant.ofEpochMilli(at).atZone(zone).toLocalTime().format(timeFmt)
    val mins = Duration.ofMillis(at - now).toMinutes().coerceAtLeast(0)
    val gap = when {
        mins >= 60 * 24 -> "in ${mins / (60 * 24)} d"
        mins >= 60 -> "in ${mins / 60} h ${mins % 60} min"
        else -> "in $mins min"
    }
    return "$t, $gap"
}

@Composable
private fun EmptyDay(first: Boolean, onAdd: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (first) "No reminders yet" else "No calls on this day", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        Spacer(Modifier.height(4.dp))
        Text("Create one and I'll call you at that time.", color = Ui.Muted, fontSize = 14.sp)
        Spacer(Modifier.height(18.dp))
        BigButton("Create a reminder", onAdd, Modifier.widthIn(max = 260.dp))
    }
}

/** The tile on a card: the caller's photo, or an icon with a short word under it. */
@Composable
fun CallerTile(r: Reminder, modifier: Modifier = Modifier, back: Color = Color.Black.copy(alpha = 0.22f)) {
    val photo = remember(r.photo) { Photos.tile(r.photo)?.asImageBitmap() }
    val own = r.mode != VoiceMode.TTS && r.recording != null
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier.clip(shape).background(back)
            // the same thin outline on every picture, so dark ones don't melt into the card
            .then(if (photo != null) Modifier.drawWithContent {
                drawContent()
                drawRoundRect(Color.White.copy(alpha = 0.22f), cornerRadius = CornerRadius(16.dp.toPx()), style = Stroke(2.dp.toPx()))
            } else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (photo != null) {
            Image(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = if (r.enabled) 1f else 0.5f)
        } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(if (own) Icons.Outlined.Mic else Icons.Outlined.RecordVoiceOver, null, tint = Color.White, modifier = Modifier.size(20.dp))
            Spacer(Modifier.height(4.dp))
            Text(if (own) "My voice" else "Spoken", color = Color.White, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

@Composable
private fun CallCard(r: Reminder, modifier: Modifier, onClick: () -> Unit, onToggle: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val view = LocalView.current
    val accent = r.accent()
    val shade = Color.Black.copy(alpha = 0.22f)
    val bg by animateColorAsState(if (r.enabled) accent else Ui.Tile, tween(260), label = "card")
    val passed = !r.enabled && r.nextAt() == null
    Column(
        modifier.fillMaxWidth().pressScale(source, 0.97f).clip(RoundedCornerShape(26.dp)).background(bg)
            .clickable(interactionSource = source, indication = ripple(color = Color.White)) { view.tick(); onClick() }
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                r.repeat.label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.background(shade, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp)
            )
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.background(if (r.enabled) Color.White else shade, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(if (r.enabled) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsOff, null,
                    tint = if (r.enabled) Color(0xFF15A35B) else Color.White, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text(LocalTime.of(r.hour, r.minute).format(timeFmt), color = if (r.enabled) Ui.OnWhite else Color.White,
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            CallerTile(r, Modifier.size(68.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(r.message.ifBlank { r.callerName }, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Call, null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(r.callerName, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().height(44.dp).bouncyClick(strong = true, pressed = 0.96f, onClick = onToggle)
                .background(if (r.enabled) Color.White else Color.White.copy(alpha = 0.12f)),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
        ) {
            val fg = if (r.enabled) accent else Color.White
            Icon(
                when { r.enabled -> Icons.Filled.CheckCircle; passed -> Icons.Filled.Replay; else -> Icons.Filled.PowerSettingsNew },
                null, tint = fg, modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(when { r.enabled -> "On"; passed -> "Time passed. Set it again"; else -> "Off. Tap to turn on" },
                color = fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/* ---------------- Calendar ---------------- */

private val CELL = 44.dp

@Composable
private fun CalendarSheet(s: MainState, list: List<Reminder>, today: LocalDate, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val open = s.calendar
    var month by remember(s.day) { mutableStateOf(YearMonth.from(s.day)) }
    val range = with(LocalDensity.current) { (CELL * 4).toPx() }
    fun settle(up: Boolean) {
        if (!up) month = YearMonth.from(s.day)
        scope.launch { open.animateTo(if (up) 1f else 0f, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) }
    }
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(Ui.Card)
            .draggable(
                rememberDraggableState { dy ->
                    if (dy > 0) month = YearMonth.from(s.day)
                    scope.launch { open.snapTo((open.value - dy / range).coerceIn(0f, 1f)) }
                },
                Orientation.Vertical,
                onDragStopped = { v -> settle(if (abs(v) > 500f) v < 0 else open.value > 0.5f) }
            )
            .padding(horizontal = 12.dp)
    ) {
        Box(
            Modifier.fillMaxWidth().height(24.dp)
                .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Show or hide the month") { settle(open.targetValue < 0.5f) },
            contentAlignment = Alignment.Center
        ) { Box(Modifier.size(width = 40.dp, height = 4.dp).background(Ui.TileHigh, CircleShape)) }
        MonthHeader(month, onMove = { by ->
            // Squeezed to one week, the arrows step by week; otherwise by month.
            if (open.targetValue < 0.5f) s.day = s.day.plusWeeks(by) else month = month.plusMonths(by)
        }) {
            if (s.day != today) Text(
                "Today", color = Ui.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.bouncyClick { s.day = today }.background(Ui.Tile).padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
        MonthGrid(month, s.day, today, list, open = { open.value }) { s.day = it }
        Spacer(Modifier.navigationBarsPadding().height(BAR_HEIGHT + 20.dp))
    }
}

@Composable
fun MonthHeader(month: YearMonth, onMove: (Long) -> Unit, extra: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().height(44.dp).padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.CalendarMonth, null, tint = Ui.Text, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        extra()
        Arrow(Icons.AutoMirrored.Filled.ArrowBack, "Earlier") { onMove(-1) }
        Arrow(Icons.AutoMirrored.Filled.ArrowForward, "Later") { onMove(1) }
    }
}

@Composable
private fun Arrow(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).bouncyClick(CircleShape, pressed = 0.8f, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = Ui.Text, modifier = Modifier.size(22.dp))
    }
}

/**
 * A month of day tiles with a coloured dot per reminder. [open] squeezes it to the chosen week (0) or the whole month (1).
 * Days before [from] can't be picked.
 */
@Composable
fun MonthGrid(
    month: YearMonth, chosen: LocalDate, today: LocalDate, list: List<Reminder>,
    open: () -> Float = { 1f }, from: LocalDate = LocalDate.MIN, onPick: (LocalDate) -> Unit,
) {
    val first = remember(month) { month.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
    val rows = remember(month) { ChronoUnit.DAYS.between(first, month.atEndOfMonth()).toInt() / 7 + 1 }
    val dots = remember(list, first, rows, today) {
        (0 until rows * 7).map { i ->
            val d = first.plusDays(i.toLong())
            list.filter { it.ringsOn(d) && (it.enabled || d.isBefore(today)) }.sortedWith(byTime).take(3).map { it.accent() }
        }
    }
    val chosenRow = ChronoUnit.DAYS.between(first, chosen).toInt().floorDiv(7).coerceIn(0, rows - 1)
    val shownRows by animateFloatAsState(rows.toFloat(), spring(stiffness = Spring.StiffnessMediumLow), label = "rows")
    Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically) {
        DayOfWeek.entries.forEach { w ->
            val on = w == chosen.dayOfWeek
            Text(w.name.take(3).lowercase().replaceFirstChar { it.uppercase() }, textAlign = TextAlign.Center, fontSize = 12.sp,
                color = if (on) Ui.Text else Ui.Muted, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.weight(1f))
        }
    }
    Column(
        Modifier.fillMaxWidth().clipToBounds().layout { m, k ->
            val cell = CELL.toPx()
            val p = m.measure(k.copy(minHeight = 0, maxHeight = Constraints.Infinity))
            val o = open()
            layout(p.width, (cell + (shownRows - 1) * cell * o).roundToInt()) { p.place(0, (-chosenRow * cell * (1 - o)).roundToInt()) }
        }
    ) {
        for (w in 0 until rows) Row(Modifier.fillMaxWidth().height(CELL)) {
            for (i in 0..6) {
                val d = first.plusDays((w * 7 + i).toLong())
                val ok = !d.isBefore(from)
                DayTile(d, ok && YearMonth.from(d) == month, d == chosen, d == today, dots[w * 7 + i], ok) { onPick(d) }
            }
        }
    }
}

private val spokenDay = DateTimeFormatter.ofPattern("EEEE, d MMMM")

@Composable
private fun RowScope.DayTile(d: LocalDate, bright: Boolean, chosen: Boolean, today: Boolean, dots: List<Color>, canPick: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (chosen) Ui.Purple else if (bright) Ui.Tile else Ui.Tile.copy(alpha = 0.4f), tween(180), label = "day")
    val shape = RoundedCornerShape(13.dp)
    Column(
        Modifier.weight(1f).fillMaxHeight().padding(2.dp)
            .then(if (canPick) Modifier.bouncyClick(shape, pressed = 0.88f, onClick = onClick) else Modifier.clip(shape))
            .background(bg)
            .semantics(mergeDescendants = true) {
                selected = chosen
                contentDescription = d.format(spokenDay) + (if (dots.isEmpty()) "" else ", has calls")
            },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Text(
            d.dayOfMonth.toString(), fontSize = 15.sp, lineHeight = 18.sp,
            color = when { chosen -> Color.White; today -> Ui.Lilac; bright -> Ui.Text; else -> Ui.Muted.copy(alpha = 0.6f) },
            fontWeight = if (chosen || today) FontWeight.Bold else FontWeight.Medium
        )
        if (dots.isNotEmpty()) Row(Modifier.height(6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
            dots.forEach { Box(Modifier.size(4.dp).background(if (chosen) Color.White else lerp(it, Color.White, 0.3f), CircleShape)) }
        }
    }
}

/* ---------------- All reminders ---------------- */

@Composable
private fun PageTitle(title: String, sub: String, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, fontSize = 13.sp, color = Ui.Muted)
        }
        action()
    }
}

@Composable
private fun AllTab(list: List<Reminder>, onAdd: () -> Unit, onEdit: (Reminder) -> Unit) {
    val c = LocalContext.current
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    val groups = list.sortedWith(compareBy<Reminder> { !it.enabled }.thenBy { it.nextAt() ?: Long.MAX_VALUE }.thenBy { it.id }).groupBy { r ->
        val at = r.nextAt()
        if (!r.enabled || at == null) "Turned off" else when (val d = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()) {
            today -> "Today"
            today.plusDays(1) -> "Tomorrow"
            else -> d.format(dateFmt)
        }
    }
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = BAR_HEIGHT + 70.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "title") {
            PageTitle("All reminders", "${list.count { it.enabled }} on, ${list.count { !it.enabled }} off") {
                CircleIconButton(Icons.Filled.Add, "New reminder", onClick = onAdd)
            }
        }
        if (list.isEmpty()) item(key = "empty") { EmptyDay(true, onAdd) }
        groups.forEach { (title, items) ->
            item(key = "h_$title") { Text(title, color = Ui.Muted, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp).animateItem()) }
            items(items, key = { it.id }) { r -> ReminderRow(r, Modifier.animateItem(), { onEdit(r) }, { toggle(c, r, onEdit) }) }
        }
    }
}

@Composable
private fun ReminderRow(r: Reminder, modifier: Modifier, onClick: () -> Unit, onToggle: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val view = LocalView.current
    Row(
        modifier.fillMaxWidth().pressScale(source, 0.97f).clip(RoundedCornerShape(24.dp)).background(Ui.Card)
            .clickable(interactionSource = source, indication = ripple(color = Color.White)) { view.tick(); onClick() }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CallerTile(r, Modifier.size(60.dp), back = if (r.enabled) r.accent() else Ui.Tile)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(r.message.ifBlank { r.callerName }, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                color = if (r.enabled) Ui.Text else Ui.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text("${LocalTime.of(r.hour, r.minute).format(timeFmt)}, ${r.whenLabel()}", fontSize = 13.sp, color = Ui.Muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = r.enabled, onCheckedChange = { view.tick(); onToggle() }, colors = switchColors())
    }
}

/* ---------------- Settings ---------------- */

@Composable
private fun SettingsTab(onPreview: () -> Unit) {
    val c = LocalContext.current
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PageTitle("Settings", "Call screen, permissions and updates")
        CallScreenCard(onPreview)
        PermissionsCard()
        UpdateSection()
        CardBox {
            SectionLabel("Try it")
            Text("Hollr calls you in 5 seconds, just like a real reminder.", fontSize = 13.sp, color = Ui.Muted)
            Spacer(Modifier.height(12.dp))
            BigButton("Test call", { testCall(c) }, main = false, icon = Icons.AutoMirrored.Filled.PhoneCallback)
        }
        Spacer(Modifier.navigationBarsPadding().height(BAR_HEIGHT + 30.dp))
    }
}
