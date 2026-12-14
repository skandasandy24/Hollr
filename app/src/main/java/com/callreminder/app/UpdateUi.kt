package com.callreminder.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.callreminder.app.Updater.State

private fun State.line(): String? = when (this) {
    State.Idle -> null
    State.Checking -> "Checking for updates…"
    State.UpToDate -> "You're on the latest version."
    is State.Available -> "Version $version is out."
    is State.Downloading -> "Downloading $version… $percent%"
    is State.Installing -> "Installing $version…"
    is State.NeedsTap -> "Version $version is ready to install."
    is State.NeedsPermission -> "Version $version is out. Allow Hollr to install updates."
    is State.Failed -> message
}

/** Home screen: only shows up while there is something to do or watch. */
@Composable
fun UpdateBanner() {
    val c = LocalContext.current
    val s by Updater.state.collectAsState()
    val show = s is State.Available || s is State.Downloading || s is State.Installing ||
        s is State.NeedsTap || s is State.NeedsPermission
    if (!show) return
    val action: (() -> Unit)? = when (s) {
        is State.Available, is State.NeedsTap -> { { Updater.checkAsync(c, userAsked = true) } }
        is State.NeedsPermission -> { { runCatching { c.startActivity(Updater.permissionIntent(c)) } } }
        else -> null
    }
    Spacer(Modifier.height(12.dp))
    Row(
        Modifier.fillMaxWidth()
            .then(if (action != null) Modifier.bouncyClick(RoundedCornerShape(16.dp), pressed = 0.97f, onClick = action) else Modifier)
            .background(Color(0xFFEFEAFD), RoundedCornerShape(16.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.SystemUpdate, null, tint = Ui.Purple)
        Spacer(Modifier.width(10.dp))
        Text(
            (s.line() ?: "") + if (action != null) " Tap to update." else "",
            fontSize = 14.sp, color = Ui.Text, modifier = Modifier.weight(1f)
        )
    }
}

/** Inside the Permissions dialog: version, status, the install permission and a "Check now" button. */
@Composable
fun UpdateSection() {
    val c = LocalContext.current
    val s by Updater.state.collectAsState()
    val canInstall = c.packageManager.canRequestPackageInstalls()
    Spacer(Modifier.height(8.dp))
    Column(Modifier.fillMaxWidth().background(Ui.Tile, RoundedCornerShape(16.dp)).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("App updates", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Ui.Text)
                Text("Hollr ${Updater.currentVersion(c)}. Updates install by themselves on Wi-Fi.",
                    fontSize = 13.sp, color = Ui.Muted)
            }
        }
        s.line()?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, fontSize = 13.sp, color = Ui.Text)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!canInstall) UpdatePill("Allow updates") { runCatching { c.startActivity(Updater.permissionIntent(c)) } }
            val busy = s is State.Checking || s is State.Downloading || s is State.Installing
            if (!busy) UpdatePill(if (s is State.Available || s is State.NeedsTap) "Update now" else "Check now") {
                Updater.checkAsync(c, userAsked = true)
            }
        }
    }
}

@Composable
private fun UpdatePill(label: String, onClick: () -> Unit) {
    Text(
        label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.bouncyClick(RoundedCornerShape(50), pressed = 0.92f, onClick = onClick)
            .background(Ui.Purple, RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 9.dp)
    )
}
