package com.iflgamecast.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONObject

/** "1080p · 60 fps · 7:12 · 148 MB" from the `video` object of GET /api/v1/games/{id}. */
internal fun videoSummary(v: JSONObject): String {
    val parts = ArrayList<String>()
    val h = v.i("height"); if (h > 0) parts.add("${h}p")
    val fps = v.i("fps"); if (fps > 0) parts.add("$fps fps")
    val sec = v.d("seconds"); if (sec > 0) parts.add(mmss(Math.round(sec).toInt()))
    val bytes = v.l("bytes"); if (bytes > 0) parts.add(if (bytes >= 1_000_000) "%.0f MB".format(bytes / 1_000_000.0) else "%.0f KB".format(bytes / 1_000.0))
    return parts.joinToString(" · ")
}

private fun absolute(url: String) = if (url.startsWith("http")) url else Api.base + url

private fun open(ctx: Context, url: String, type: String?) {
    try {
        val i = Intent(Intent.ACTION_VIEW).apply { if (type != null) setDataAndType(Uri.parse(url), type) else data = Uri.parse(url) }
        ctx.startActivity(i)
    } catch (e: ActivityNotFoundException) {
        if (type != null) open(ctx, url, null)       // no video player claims the type: let the browser handle the link
        else Toast.makeText(ctx, "No app can open this video", Toast.LENGTH_SHORT).show()
    }
}

/**
 * A saved replay video of a finished game (the server keeps it once an admin saves one). "Play" streams it in the phone's video player
 * (the server supports seeking); "Download" hands the download link to the browser, which saves the MP4.
 */
@Composable
fun VideoCard(v: JSONObject) {
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    FilledCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Movie, null, Modifier.size(24.dp), tint = c.primary)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Replay video", style = MaterialTheme.typography.titleMedium)
                    Text(videoSummary(v), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton(onClick = { open(ctx, absolute(v.s("url")), "video/mp4") }) { Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Play") }
                AppOutlinedButton(onClick = { open(ctx, absolute(v.s("downloadUrl").ifEmpty { v.s("url") }), null) }) { Icon(Icons.Filled.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Download") }
            }
        }
    }
}
