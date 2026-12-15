package com.hollr.app

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PhoneCallback
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

/* ---------------- Editor ---------------- */

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditScreen(initial: Reminder, onDone: () -> Unit) {
    val c = LocalContext.current
    var r by remember { mutableStateOf(initial) }
    val isNew = remember { ReminderStore.get(c, initial.id) == null }
    var showTime by remember { mutableStateOf(false) }
    var showDate by remember { mutableStateOf(false) }
    var framing by remember { mutableStateOf<PickedPhoto?>(null) }
    var lastFraming by remember { mutableStateOf<PickedPhoto?>(null) } // still drawn while the screen slides away
    framing?.let { lastFraming = it }

    /** Swaps the photo; one picked earlier in this visit is thrown away, the saved one only when saving. */
    fun setPhoto(path: String?) {
        if (r.photo != initial.photo) Photos.delete(r.photo)
        r = r.copy(photo = path)
    }

    fun save() {
        val n = r.copy(enabled = true, callerName = r.callerName.trim().ifBlank { "Reminder" })
        val at = n.nextAt()
        if (at == null) {
            Toast.makeText(c, "That time has already passed. Pick a later time.", Toast.LENGTH_SHORT).show()
            return
        }
        if (initial.recording != null && initial.recording != n.recording) File(initial.recording).delete()
        if (initial.photo != n.photo) Photos.delete(initial.photo)
        ReminderStore.save(c, n)
        Scheduler.schedule(c, n)
        NeuralVoice.prepare(c, n)
        val whenText = LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("EEE h:mm a"))
        Toast.makeText(c, "I'll call you $whenText", Toast.LENGTH_SHORT).show()
        onDone()
    }

    Box(Modifier.fillMaxSize().background(Ui.Bg)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            PageBar(
                if (isNew) "New reminder" else "Edit reminder", onDone,
                if (isNew) Icons.Filled.Close else Icons.Outlined.Delete, if (isNew) "Close" else "Delete"
            ) {
                if (!isNew) { Scheduler.cancel(c, r.id); ReminderStore.delete(c, r.id) }
                onDone()
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                CallerSection(r, onName = { r = r.copy(callerName = it) }, onPicked = { framing = it }, onRemove = { setPhoto(null) })
                SheetField(r.message, { r = r.copy(message = it) }, "What should the call say?", singleLine = false, minLines = 2,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IconTile(Icons.Outlined.RecordVoiceOver, "Read text", r.mode == VoiceMode.TTS, Modifier.weight(1f)) { r = r.copy(mode = VoiceMode.TTS) }
                    IconTile(Icons.Outlined.Mic, "My voice", r.mode == VoiceMode.RECORDING, Modifier.weight(1f)) { r = r.copy(mode = VoiceMode.RECORDING) }
                    IconTile(Icons.Outlined.GraphicEq, "Both", r.mode == VoiceMode.BOTH, Modifier.weight(1f)) { r = r.copy(mode = VoiceMode.BOTH) }
                }
                AnimatedVisibility(r.mode != VoiceMode.TTS, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    RecorderCard(r.id, r.recording) { path -> r = r.copy(recording = path) }
                }

                CardBox(Modifier.animateContentSize(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))) {
                    SectionLabel("When", Ui.Morning, Icons.Outlined.Schedule)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        WhenTile("Time", LocalTime.of(r.hour, r.minute).format(timeFmt), Modifier.weight(1f)) { showTime = true }
                        if (r.repeat == Repeat.NONE || r.repeat == Repeat.WEEKLY) WhenTile(
                            if (r.repeat == Repeat.WEEKLY) "Day" else "Date",
                            if (r.repeat == Repeat.WEEKLY) r.date.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() } + "s"
                            else r.date.format(dateFmt),
                            Modifier.weight(1f)
                        ) { showDate = true }
                    }
                    Spacer(Modifier.height(14.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Repeat.entries.forEach { rp -> Pill(rp.label, r.repeat == rp) { r = r.copy(repeat = rp) } }
                    }
                    Spacer(Modifier.height(12.dp))
                    val next = r.nextAt()
                    Text(
                        if (next == null) "That time has already passed. Pick a later date or time."
                        else "Calls you " + LocalDateTime.ofInstant(Instant.ofEpochMilli(next), ZoneId.systemDefault())
                            .format(DateTimeFormatter.ofPattern("EEEE, d MMMM 'at' h:mm a")) +
                            (if (r.repeat != Repeat.NONE) ", then ${r.repeat.label.replaceFirst("Every", "every")}" else ""),
                        fontSize = 13.sp, lineHeight = 18.sp, color = if (next == null) Ui.Bad else Ui.Muted
                    )
                }

                CardBox {
                    SectionLabel("If I miss the call", Ui.Afternoon, Icons.AutoMirrored.Filled.PhoneCallback)
                    DotSlider(r.retries.coerceIn(0, 5), 6, "Extra calls", { it.toString() }) { r = r.copy(retries = it) }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        when (r.retries) { 0 -> "Don't call again"; 1 -> "Call 1 more time, after"; else -> "Call ${r.retries} more times, each after" },
                        fontSize = 13.sp, color = Ui.Muted
                    )
                    AnimatedVisibility(r.retries > 0, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                        FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(2, 5, 10).forEach { m -> Pill("$m min", r.retryGapMin == m) { r = r.copy(retryGapMin = m) } }
                        }
                    }
                }

                if (r.mode != VoiceMode.RECORDING) CardBox {
                    SectionLabel("Voice", Ui.Evening, Icons.Outlined.RecordVoiceOver)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LANGUAGES.forEach { (tag, name) -> Pill(name, r.language == tag) { r = r.copy(language = tag) } }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Text typed in Telugu or Hindi script is read in that language automatically.", fontSize = 13.sp, lineHeight = 18.sp, color = Ui.Muted)
                    AnimatedVisibility(r.language.startsWith("en"), enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                        Column(Modifier.padding(top = 18.dp)) {
                            SectionLabel("Who speaks")
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                NeuralVoice.VOICES.forEach { (id, name) -> Pill(name, r.voice == id) { r = r.copy(voice = id) } }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text("Natural voices sound human and are made on your phone when you save. Phone voice is Android's built-in speech.",
                                fontSize = 13.sp, lineHeight = 18.sp, color = Ui.Muted)
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    SectionLabel("Speed")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SPEEDS.forEach { (rate, name) -> Pill(name, r.speechRate == rate) { r = r.copy(speechRate = rate) } }
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Say it twice", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text("Repeats the message after a short pause.", fontSize = 13.sp, color = Ui.Muted)
                        }
                        Switch(checked = r.sayTwice, onCheckedChange = { r = r.copy(sayTwice = it) }, colors = switchColors())
                    }
                    Spacer(Modifier.height(14.dp))
                    HearItButton(r)
                }
                BigButton("Test call in 5 seconds", { testCall(c, r) }, main = false, icon = Icons.AutoMirrored.Filled.PhoneCallback)
                Spacer(Modifier.height(4.dp))
            }
            BigButton("Save reminder", ::save, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp))
        }
        AnimatedVisibility(
            showTime,
            enter = slideInVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) { it / 3 } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(220)) { it / 4 } + fadeOut(tween(180))
        ) {
            TimeScreen(r, onClose = { showTime = false }) { h, m -> r = r.copy(hour = h, minute = m); showTime = false }
        }
        AnimatedVisibility(
            framing != null,
            enter = slideInVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) { it / 3 } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(220)) { it / 4 } + fadeOut(tween(180))
        ) {
            lastFraming?.let { p ->
                AdjustScreen(p.picture, p.plain, p.edge, onClose = { framing = null }) { f ->
                    if (framing != null) {
                        val path = Photos.save(c, r.id, p, f)
                        if (path != null) setPhoto(path) else Toast.makeText(c, "Couldn't save that picture", Toast.LENGTH_SHORT).show()
                        framing = null
                    }
                }
            }
        }
    }
    if (showDate) DateDialog(r.date, { showDate = false }) { r = r.copy(date = it); showDate = false }
}

/** Month calendar in a dialog; days that are over can't be picked. */
@Composable
private fun DateDialog(date: LocalDate, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    val today = LocalDate.now()
    var chosen by remember { mutableStateOf(if (date.isBefore(today)) today else date) }
    var month by remember { mutableStateOf(YearMonth.from(chosen)) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.padding(16.dp).widthIn(max = 420.dp).clip(RoundedCornerShape(28.dp)).background(Ui.Card).padding(14.dp)) {
            MonthHeader(month, onMove = { by -> month.plusMonths(by).let { if (!it.isBefore(YearMonth.from(today))) month = it } })
            MonthGrid(month, chosen, today, emptyList(), from = today) { chosen = it; month = YearMonth.from(it) }
            Spacer(Modifier.height(14.dp))
            BigButton("Set " + chosen.format(dateFmt), { onPick(chosen) })
        }
    }
}

@Composable
private fun WhenTile(label: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.bouncyClick(RoundedCornerShape(18.dp), pressed = 0.95f, onClick = onClick).background(Ui.Tile)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(label, fontSize = 13.sp, color = Ui.Muted)
        Spacer(Modifier.height(4.dp))
        AnimatedContent(value, transitionSpec = { (fadeIn() + slideInVertically { it / 2 }) togetherWith fadeOut() }, label = "when") { v ->
            Text(v, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/* ---------------- Caller name + photo ---------------- */

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CallerSection(r: Reminder, onName: (String) -> Unit, onPicked: (PickedPhoto) -> Unit, onRemove: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val photo = remember(r.photo) { Photos.tile(r.photo)?.asImageBitmap() }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val p = withContext(Dispatchers.IO) { Photos.fromUri(c, uri) }
            if (p != null) onPicked(p) else Toast.makeText(c, "Couldn't use that picture", Toast.LENGTH_SHORT).show()
        }
    }
    val pickContact = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        if (uri != null) scope.launch {
            val (name, p) = withContext(Dispatchers.IO) { Photos.fromContact(c, uri) }
            name?.let(onName)
            if (p != null) onPicked(p) else Toast.makeText(c, "That contact has no photo. Name added.", Toast.LENGTH_SHORT).show()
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
    fun choose() = pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                SheetField(r.callerName, onName, "Name on the call screen",
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
            }
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier.padding(top = 6.dp).size(58.dp).bouncyClick(RoundedCornerShape(16.dp), pressed = 0.9f) { choose() }.background(Ui.Tile)
                    .border(1.dp, Color.White.copy(alpha = if (photo != null) 0.16f else 0f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                Crossfade(photo, label = "photo") { p ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (p != null) Image(p, "Caller photo", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        else Icon(Icons.Outlined.AddAPhoto, "Add photo", tint = Ui.Text, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(if (r.photo == null) "Choose photo" else "Change", false, radio = false) { choose() }
            Pill(if (r.photo == null) "From contacts" else "Contacts", false, radio = false) { fromContacts() }
            if (r.photo != null) {
                Pill("Adjust", false, radio = false) {
                    scope.launch { withContext(Dispatchers.IO) { Photos.reopen(r.photo) }?.let(onPicked) }
                }
                Pill("Remove", false, radio = false, onClick = onRemove)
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
        main = false,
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

    CardBox {
        SectionLabel("Your voice")
        when {
            recording -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.FiberManualRecord, null, tint = Color(0xFFE53935))
                Spacer(Modifier.width(8.dp))
                Text("Recording  %d:%02d".format(seconds / 60, seconds % 60), Modifier.weight(1f), fontWeight = FontWeight.Medium)
                Box(
                    Modifier.bouncyClick(strong = true, onClick = ::stopRec).background(Ui.Purple).padding(horizontal = 18.dp, vertical = 10.dp)
                ) { Text("Stop", color = Color.White, fontWeight = FontWeight.SemiBold) }
            }
            hasFile -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Play", false, radio = false) {
                    player?.release()
                    player = MediaPlayer().apply {
                        setDataSource(path); setOnCompletionListener { it.release(); player = null }; prepare(); start()
                    }
                }
                Pill("Re-record", false, radio = false) { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                Pill("Remove", false, radio = false) { player?.release(); player = null; onChange(null) }
            }
            else -> BigButton("Record my voice", { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }, main = false, icon = Icons.Filled.Mic)
        }
        if (!hasFile && !recording) {
            Spacer(Modifier.height(8.dp))
            Text("Until you record, the call will read your text aloud.", fontSize = 13.sp, color = Ui.Muted)
        }
    }
}
