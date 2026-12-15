package com.hollr.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.net.Uri
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Keeps Hollr up to date from the GitHub releases of [REPO].
 * Every push to main builds a new release (see .github/workflows/release.yml); the app checks
 * when it opens and every few hours in the background, downloads the APK (Wi-Fi only unless you
 * tap Update), and installs it. After the first update Android lets Hollr update itself quietly;
 * if it still wants a tap, the "Install" screen opens or a notification asks for it.
 * When it can't install by itself (mobile data, or updates not allowed yet) one notification per version says so.
 */
object Updater {
    private const val TAG = "Updater"
    const val REPO = "skandasandy24/Hollr"
    private const val API = "https://api.github.com/repos/$REPO/releases/latest"
    private const val OLD_JOB_ID = 4242 // checked on Wi-Fi only, up to 1.6
    private const val JOB_ID = 4244
    private const val DOWNLOAD_JOB_ID = 4245
    const val EXTRA_UPDATE = "update"
    private const val CH_UPDATES = "updates"
    private const val NID_UPDATE = 4243

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val version: String) : State
        data class Downloading(val version: String, val percent: Int) : State
        data class Installing(val version: String) : State
        data class NeedsTap(val version: String) : State
        data class NeedsPermission(val version: String) : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    /** Set while Hollr's main screen is open, so the install prompt can be shown straight away. */
    @Volatile var foreground = false

    private val worker = Executors.newSingleThreadExecutor { Thread(it, "updater") }
    @Volatile private var running = false

    fun currentVersion(c: Context): String =
        runCatching { c.packageManager.getPackageInfo(c.packageName, 0).versionName }.getOrNull() ?: "?"

    /** Every ~6 hours on any network (the check is tiny), also after a restart. */
    fun schedule(c: Context) {
        val js = c.getSystemService(JobScheduler::class.java)
        js.cancel(OLD_JOB_ID)
        if (js.getPendingJob(JOB_ID) != null) return
        js.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(c, UpdateJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(6 * 60 * 60 * 1000L)
                .setPersisted(true)
                .build()
        )
    }

    /** An update was found on mobile data: fetch it as soon as there is Wi-Fi. */
    private fun downloadOnWifi(c: Context) {
        val js = c.getSystemService(JobScheduler::class.java)
        if (js.getPendingJob(DOWNLOAD_JOB_ID) != null) return
        js.schedule(
            JobInfo.Builder(DOWNLOAD_JOB_ID, ComponentName(c, UpdateJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                .setPersisted(true)
                .build()
        )
    }

    /** Checks in the background. [userAsked]: download even on mobile data. */
    fun checkAsync(c: Context, userAsked: Boolean, done: (() -> Unit)? = null) {
        val app = c.applicationContext
        worker.execute {
            try { check(app, userAsked) } finally { done?.invoke() }
        }
    }

    private fun check(c: Context, userAsked: Boolean) {
        if (running) return
        running = true
        try {
            _state.value = State.Checking
            val rel = JSONObject(get(API))
            val tag = rel.getString("tag_name")
            val version = tag.removePrefix("v")
            if (!newer(version, currentVersion(c))) { _state.value = State.UpToDate; return }

            val assets = rel.getJSONArray("assets")
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                .firstOrNull { it.getString("name").endsWith(".apk") }
                ?: run { _state.value = State.Failed("The new release has no app file yet"); return }

            if (!c.packageManager.canRequestPackageInstalls()) {
                _state.value = State.NeedsPermission(version)
                announce(c, version, "Tap to allow updates and install it.")
                return
            }
            val metered = c.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
            if (metered && !userAsked) {
                _state.value = State.Available(version)
                downloadOnWifi(c)
                announce(c, version, "Tap to update now (${apk.getLong("size") / 1_000_000} MB), or it will download on Wi-Fi.")
                return
            }

            val file = download(c, apk.getString("browser_download_url"), apk.getLong("size"), version)
            // Never swap the app out in the middle of a reminder call.
            if (CallState.ringing.value != null || CallState.inCall.value != null) {
                _state.value = State.Available(version); return
            }
            install(c, file, version)
        } catch (e: Exception) {
            Log.w(TAG, "update check failed", e)
            _state.value = State.Failed(if (userAsked) "Couldn't reach GitHub. Check your internet." else "Update check failed")
        } finally {
            running = false
        }
    }

    /** "1.10" > "1.9"; missing parts count as 0. */
    fun newer(remote: String, local: String): Boolean {
        fun parts(v: String) = v.split('.', '-').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val a = parts(remote); val b = parts(local)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun open(url: String, range: Long = 0): HttpURLConnection {
        var u = url
        repeat(6) {
            val conn = (URL(u).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "Hollr-updater")
                setRequestProperty("Accept", "application/vnd.github+json, application/octet-stream")
                if (range > 0) setRequestProperty("Range", "bytes=$range-")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                u = conn.getHeaderField("Location") ?: error("redirect without location")
                conn.disconnect()
            } else {
                return conn
            }
        }
        error("too many redirects")
    }

    private fun get(url: String): String {
        val conn = open(url)
        if (conn.responseCode != 200) error("HTTP ${conn.responseCode}")
        return conn.inputStream.bufferedReader().use { it.readText() }
    }

    /** Downloads into the cache, resuming a half-finished download. */
    private fun download(c: Context, url: String, size: Long, version: String): File {
        val dir = File(c.cacheDir, "update").apply { mkdirs() }
        val file = File(dir, "Hollr-$version.apk")
        dir.listFiles()?.forEach { if (it.name != file.name) it.delete() }
        if (file.length() == size) return file
        if (file.length() > size) file.delete()

        var have = file.length()
        val conn = open(url, have)
        val append = conn.responseCode == 206
        if (!append) have = 0
        if (conn.responseCode != 200 && !append) error("HTTP ${conn.responseCode}")
        conn.inputStream.use { input ->
            FileOutputStream(file, append).use { out ->
                val buf = ByteArray(256 * 1024)
                var lastPct = -1
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    have += n
                    val pct = (have * 100 / size).toInt()
                    if (pct != lastPct) { lastPct = pct; _state.value = State.Downloading(version, pct) }
                }
            }
        }
        if (file.length() != size) error("download incomplete")
        return file
    }

    private fun install(c: Context, apk: File, version: String) {
        _state.value = State.Installing(version)
        val installer = c.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(c.packageName)
            setSize(apk.length())
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { s ->
            s.openWrite("hollr.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out, 256 * 1024) }
                s.fsync(out)
            }
            val result = PendingIntent.getBroadcast(
                c, id, Intent(c, UpdateReceiver::class.java).putExtra("version", version),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            s.commit(result.intentSender)
        }
    }

    internal fun onResult(c: Context, i: Intent) {
        val version = i.getStringExtra("version") ?: "?"
        when (val status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                _state.value = State.NeedsTap(version)
                if (foreground) runCatching { c.startActivity(confirm) }
                else notify(c, "Hollr $version is ready", "Tap to install the update.",
                    PendingIntent.getActivity(c, 7, confirm, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            }
            PackageInstaller.STATUS_SUCCESS -> _state.value = State.UpToDate
            PackageInstaller.STATUS_FAILURE_ABORTED -> _state.value = State.Available(version)
            else -> {
                Log.w(TAG, "install failed: $status ${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                _state.value = State.Failed("Install failed. Tap Check now to try again.")
            }
        }
    }

    /** Opens Android's "Install unknown apps" switch for Hollr. */
    fun permissionIntent(c: Context) =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + c.packageName))

    /** One notification per version; the home screen banner says the same while Hollr is open. */
    private fun announce(c: Context, version: String, text: String) {
        if (foreground || !c.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) return
        val p = c.getSharedPreferences("settings", Context.MODE_PRIVATE)
        if (p.getString("announced", null) == version) return
        p.edit().putString("announced", version).apply()
        notify(c, "Hollr $version is out", text, PendingIntent.getActivity(c, 9,
            Intent(c, MainActivity::class.java).putExtra(EXTRA_UPDATE, true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }

    fun notifyUpdated(c: Context) =
        notify(c, "Hollr updated", "You're on version ${currentVersion(c)}.",
            PendingIntent.getActivity(c, 8, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))

    private fun notify(c: Context, title: String, text: String, tap: PendingIntent) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_UPDATES, "App updates", NotificationManager.IMPORTANCE_DEFAULT))
        nm.notify(NID_UPDATE, Notification.Builder(c, CH_UPDATES)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle(title).setContentText(text)
            .setContentIntent(tap).setAutoCancel(true).build())
    }
}

class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) = Updater.onResult(c, i)
}

class UpdateJob : JobService() {
    override fun onStartJob(p: JobParameters): Boolean {
        Updater.checkAsync(this, userAsked = false) { jobFinished(p, false) }
        return true
    }
    override fun onStopJob(p: JobParameters) = true // try again later; the download resumes
}
