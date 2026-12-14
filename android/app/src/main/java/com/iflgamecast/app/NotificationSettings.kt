package com.iflgamecast.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** One team as a selectable chip: badge, abbreviation and a check mark when picked. */
@Composable
private fun TeamChip(team: Team, selected: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = onClick, shape = RoundedCornerShape(6.dp),
        color = if (selected) c.primaryContainer else c.surfaceContainerLow,
        border = BorderStroke(1.dp, if (selected) c.primary else c.outlineVariant),
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            TeamBadge(team, 22.dp)
            Spacer(Modifier.width(6.dp))
            Text(team.abbr, style = MaterialTheme.typography.labelLarge, color = if (selected) c.onPrimaryContainer else c.onSurface)
            if (selected) { Spacer(Modifier.width(4.dp)); Icon(Icons.Filled.Check, null, Modifier.size(14.dp), tint = c.primary) }
        }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/**
 * What to be notified about, shown once game alerts are on: which games (all, or the teams you pick), which alerts (kickoff, live score,
 * final score) and whose scores go in them (every game above, or one team). Changing any of it re-plans the alarms (see IflRoot).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotificationOptionsSection(s: AppSettings, teams: List<Team>) {
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // ---- which games
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Which games", style = MaterialTheme.typography.titleSmall)
            EqualTabs(listOf("All games", "Selected teams"), if (s.notifyMode == "teams") 1 else 0, Modifier.androidClip()) { s.changeNotifyMode(if (it == 1) "teams" else "all") }
            if (s.notifyMode == "teams") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (t in teams) TeamChip(t, t.id in s.notifyTeams) { s.toggleNotifyTeam(t.id) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when (s.notifyTeams.size) { 0 -> "Pick at least one team (no games match yet)"; 1 -> "1 team selected"; else -> "${s.notifyTeams.size} teams selected" },
                        Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = if (s.notifyTeams.isEmpty()) c.error else c.onSurfaceVariant,
                    )
                    val fav = s.favId
                    if (fav != null && fav !in s.notifyTeams) TextButton(onClick = { s.toggleNotifyTeam(fav) }) { Text("Add my team") }
                    if (s.notifyTeams.isNotEmpty()) TextButton(onClick = { s.changeNotifyTeams(emptySet()) }) { Text("Clear") }
                }
            }
        }

        // ---- which alerts
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Alerts", style = MaterialTheme.typography.titleSmall)
            ToggleRow("Kickoff", "A heads-up the moment a game goes on air (even if the game before it ran long)", s.notifyKickoff) { s.changeNotifyKickoff(it) }
            ToggleRow("Live score", "One quiet notification that follows the live broadcast and updates after every play", s.notifyLive) { s.changeNotifyLive(it) }
            ToggleRow("Final score", "The result the moment the game ends", s.notifyFinal) { s.changeNotifyFinal(it) }
        }

        // ---- whose scores
        if (s.notifyLive || s.notifyFinal) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Show scores for", style = MaterialTheme.typography.titleSmall)
            EqualTabs(listOf("Every game above", "One team"), if (s.scoreMode == "team") 1 else 0, Modifier.androidClip()) {
                s.changeScoreMode(if (it == 1) "team" else "same")
                if (it == 1 && s.scoreTeam == null) s.changeScoreTeam(s.favId ?: teams.firstOrNull()?.id)
            }
            if (s.scoreMode == "team") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (t in teams) TeamChip(t, t.id == s.scoreTeam) { s.changeScoreTeam(t.id) }
                }
                Text("Only this team's games get live and final scores. Kickoff alerts still follow the games you picked above.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("See what they look like", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            TextButton(onClick = { Notify.sendTest(ctx); Toast.makeText(ctx, "Sent three sample notifications", Toast.LENGTH_SHORT).show() }) { Text("Send a test") }
        }

        if (!GameAlarms.canExact(ctx)) FilledCard(color = c.secondaryContainer) {
            Row(Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Alerts may arrive a few minutes late. Allow exact alarms for on-time kickoff alerts and live scores.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = {
                    if (Build.VERSION.SDK_INT >= 31) ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + ctx.packageName)))
                }) { Text("Allow") }
            }
        }
    }
}

private fun Modifier.androidClip(): Modifier = this.then(Modifier.clip(CardShape))
