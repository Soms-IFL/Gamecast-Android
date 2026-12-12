package com.iflgamecast.app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private fun sizeText(bytes: Long) = if (bytes >= 1_000_000) "%.1f MB".format(bytes / 1_000_000.0) else "%.0f KB".format(bytes / 1_000.0)

/** A slim bar under the header while an update is waiting (or downloading / ready to install). Tapping it opens Settings, where the update lives. */
@Composable
fun UpdateBanner(s: AppSettings, onOpen: () -> Unit) {
    val st = Updater.state
    val c = MaterialTheme.colorScheme
    val (text, canDismiss) = when (st) {
        is UpdateState.Available -> if (s.updateSkip == st.info.version) return else "Update available · ${st.info.version}" to true
        is UpdateState.Downloading -> "Downloading ${st.info.version}…" to false
        is UpdateState.Ready -> "${st.info.version} is ready to install" to false
        else -> return
    }
    Row(Modifier.fillMaxWidth().background(c.primaryContainer).clickable(onClick = onOpen).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.SystemUpdate, null, Modifier.size(18.dp), tint = c.onPrimaryContainer)
        Spacer(Modifier.width(10.dp))
        Text(text, Modifier.weight(1f).padding(vertical = 10.dp), style = MaterialTheme.typography.labelLarge, color = c.onPrimaryContainer)
        Text("VIEW", style = MaterialTheme.typography.labelLarge, color = c.primary)
        if (canDismiss) IconButton(onClick = { (st as? UpdateState.Available)?.let { s.skipUpdate(it.info.version) } }) { Icon(Icons.Filled.Close, "Dismiss", Modifier.size(18.dp), tint = c.onPrimaryContainer) }
        else Spacer(Modifier.width(12.dp))
    }
}

/** True while there is something to act on, so Settings puts the section first. */
fun updatePending(): Boolean = Updater.state.let { it is UpdateState.Available || it is UpdateState.Downloading || it is UpdateState.Ready }

/** App updates: the installed version, a check button, the newest release with its notes, download progress and install. */
@Composable
fun UpdateSection(s: AppSettings) {
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    val st = Updater.state
    val installed = Updater.installedVersion(ctx)
    fun check() { Updater.check(ctx, s.updatePre) { s.markUpdateChecked(it) } }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CaptionHeader("App updates")
        Text("Installed version $installed", style = MaterialTheme.typography.bodyMedium)
        when (st) {
            is UpdateState.Idle -> TextButton(onClick = ::check) { Text("Check for updates") }
            is UpdateState.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp))
                Text("Checking GitHub…", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            }
            is UpdateState.UpToDate -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("You're up to date.", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                TextButton(onClick = ::check) { Text("Check again") }
            }
            is UpdateState.Available -> UpdateCard(st.info) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppButton(onClick = { Updater.download(ctx, st.info) }) { Text("Download update") }
                    if (s.updateSkip != st.info.version) AppOutlinedButton(onClick = { s.skipUpdate(st.info.version) }) { Text("Hide banner") }
                }
            }
            is UpdateState.Downloading -> UpdateCard(st.info) {
                if (st.progress >= 0f) LinearProgressIndicator(progress = { st.progress }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(if (st.progress >= 0f) "Downloading… ${Math.round(st.progress * 100)}%" else "Downloading…", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            }
            is UpdateState.Ready -> UpdateCard(st.info) {
                Text("Downloaded and checked. Android will ask you to confirm the install; the first time it also asks to let this app install updates.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                AppButton(onClick = { Updater.install(ctx) }) { Text("Install") }
            }
            is UpdateState.Failed -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(st.message, style = MaterialTheme.typography.bodyMedium, color = c.error)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppButton(onClick = { if (st.info != null) Updater.download(ctx, st.info) else check() }) { Text("Try again") }
                    st.info?.let { info -> AppOutlinedButton(onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.pageUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) { Text("Open release page") } }
                }
            }
        }
        ToggleRowSimple("Check when the app opens", s.updateAuto) { s.changeUpdateAuto(it) }
        ToggleRowSimple("Include pre-releases (alphas)", s.updatePre) { s.changeUpdatePre(it) }
    }
}

@Composable
private fun UpdateCard(info: UpdateInfo, actions: @Composable () -> Unit) {
    val c = MaterialTheme.colorScheme
    FilledCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.SystemUpdate, null, Modifier.size(22.dp), tint = c.primary)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("Version ${info.version}", style = MaterialTheme.typography.titleMedium)
                    Text(listOf(if (info.prerelease) "pre-release" else "", sizeText(info.apkBytes), info.publishedAt.take(10)).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                }
            }
            if (info.notes.isNotEmpty()) Text(info.notes, style = MaterialTheme.typography.bodySmall)
            actions()
        }
    }
}

@Composable
private fun ToggleRowSimple(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
