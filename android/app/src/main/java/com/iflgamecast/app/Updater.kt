package com.iflgamecast.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.security.MessageDigest

/* ---------------------------------------------------------------- in-app updates from GitHub releases */

/** A release the app could update to. [sha256] is checked against the downloaded file when the release publishes one. */
data class UpdateInfo(
    val tag: String, val version: String, val name: String, val notes: String, val pageUrl: String,
    val apkUrl: String, val apkName: String, val apkBytes: Long, val sha256: String?, val prerelease: Boolean, val publishedAt: String,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val at: Long) : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState      // progress 0..1, or -1 when the size isn't known
    data class Ready(val info: UpdateInfo, val file: File) : UpdateState
    data class Failed(val message: String, val info: UpdateInfo? = null) : UpdateState
}

/** Version logic and release parsing, free of Android types so it can be unit-tested. */
object Releases {
    const val OWNER_REPO = "Soms-IFL/Gamecast-Android"
    const val LIST_URL = "https://api.github.com/repos/$OWNER_REPO/releases?per_page=15"
    /** Downloads are only accepted from this repository's releases. */
    const val DOWNLOAD_PREFIX = "https://github.com/$OWNER_REPO/releases/download/"

    /** "v0.3.0-alpha" -> ([0, 3, 0], "alpha"). Missing or non-numeric parts count as 0. */
    fun parse(version: String): Pair<List<Int>, String> {
        val v = version.trim().removePrefix("v").removePrefix("V")
        val core = v.substringBefore('-').substringBefore('+')
        val pre = if ('-' in v) v.substringAfter('-').substringBefore('+') else ""
        val nums = core.split('.').map { it.toIntOrNull() ?: 0 }
        return (nums + List(maxOf(0, 3 - nums.size)) { 0 }) to pre
    }

    /** <0 if [a] is older than [b], 0 if the same, >0 if newer. A release without a suffix beats the same numbers with one ("0.4.0" > "0.4.0-alpha"). */
    fun compare(a: String, b: String): Int {
        val (an, ap) = parse(a); val (bn, bp) = parse(b)
        for (i in 0 until maxOf(an.size, bn.size)) {
            val c = an.getOrElse(i) { 0 }.compareTo(bn.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return when { ap == bp -> 0; ap.isEmpty() -> 1; bp.isEmpty() -> -1; else -> comparePre(ap, bp) }
    }

    /** Pre-release suffixes compared part by part, numbers as numbers: "alpha.10" is newer than "alpha.9", "beta" newer than "alpha". */
    private fun comparePre(a: String, b: String): Int {
        val ap = a.split('.'); val bp = b.split('.')
        for (i in 0 until minOf(ap.size, bp.size)) {
            val x = ap[i]; val y = bp[i]
            val xn = x.toIntOrNull(); val yn = y.toIntOrNull()
            val c = when {
                xn != null && yn != null -> xn.compareTo(yn)
                xn != null -> -1                          // a number ranks below a word
                yn != null -> 1
                else -> x.compareTo(y)
            }
            if (c != 0) return c
        }
        return ap.size.compareTo(bp.size)                 // "alpha.1" is newer than "alpha"
    }

    fun isNewer(remote: String, installed: String) = compare(remote, installed) > 0

    /** The newest published release that has an APK (pre-releases only if [includePre]); null when there is none. */
    fun newest(releases: JSONArray, includePre: Boolean): UpdateInfo? {
        var best: UpdateInfo? = null
        for (r in releases.mapObjs { it }) {
            if (r.b("draft") || (r.b("prerelease") && !includePre)) continue
            val asset = r.a("assets").mapObjs { it }.firstOrNull { it.s("name").endsWith(".apk", true) && it.s("browser_download_url").startsWith(DOWNLOAD_PREFIX) } ?: continue
            val tag = r.s("tag_name")
            val info = UpdateInfo(
                tag = tag, version = tag.removePrefix("v"), name = r.s("name").ifEmpty { tag }, notes = highlights(r.s("body")), pageUrl = r.s("html_url"),
                apkUrl = asset.s("browser_download_url"), apkName = asset.s("name"), apkBytes = asset.l("size"),
                sha256 = checksum(asset.s("digest"), r.s("body")), prerelease = r.b("prerelease"), publishedAt = r.s("published_at"),
            )
            if (best == null || compare(info.version, best.version) > 0) best = info
        }
        return best
    }

    /** The asset's own digest ("sha256:…") if GitHub provides one, else the "SHA-256: …" line of the release notes. */
    fun checksum(digest: String, body: String): String? {
        if (digest.startsWith("sha256:", true)) digest.substringAfter(':').trim().takeIf { it.length == 64 }?.let { return it.lowercase() }
        return Regex("SHA-256:?\\s*`?([0-9a-fA-F]{64})`?").find(body)?.groupValues?.get(1)?.lowercase()
    }

    /** The part of a release's notes worth showing in the app: no download block or checksum, no markdown marks, cut at "Notes". */
    fun highlights(body: String, max: Int = 900): String {
        val out = ArrayList<String>()
        var skip = false
        for (raw in body.replace("\r", "").lines()) {
            val line = raw.trim()
            if (line.startsWith("## ")) {
                val h = line.removePrefix("## ").trim().lowercase()
                if (h == "notes") break
                skip = h == "download"
                if (!skip) out.add(line.removePrefix("## ").trim().uppercase())
                continue
            }
            if (skip || line.isEmpty() || line.startsWith("SHA-256") || line.startsWith("Full changes")) continue
            out.add(line.replace("**", "").replace("`", "").replace(Regex("\\[([^]]*)]\\([^)]*\\)"), "$1"))
        }
        val text = out.joinToString("\n").trim()
        return if (text.length <= max) text else text.take(max).substringBeforeLast('\n').trimEnd() + "\n…"
    }

    fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { s -> val buf = ByteArray(64 * 1024); while (true) { val n = s.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}

object Updater {
    var state by mutableStateOf<UpdateState>(UpdateState.Idle)
        private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun installedVersion(ctx: Context): String = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "0"

    private fun dir(ctx: Context) = File(ctx.cacheDir, "updates").also { it.mkdirs() }

    /** Asks GitHub for the newest release. [onDone] gets the time of the check (for "check every few hours"), only when it succeeded. */
    fun check(ctx: Context, includePre: Boolean, onDone: (Long) -> Unit = {}) {
        if (state is UpdateState.Checking || state is UpdateState.Downloading || state is UpdateState.Ready) return     // Ready: keep the finished download
        val app = ctx.applicationContext
        state = UpdateState.Checking
        scope.launch {
            state = try {
                val req = Request.Builder().url(Releases.LIST_URL).header("Accept", "application/vnd.github+json").build()
                val body = Http.client.newCall(req).execute().use { r ->
                    if (r.code == 403 || r.code == 429) throw IllegalStateException("GitHub is limiting requests right now. Try again in a little while.")
                    if (!r.isSuccessful) throw IllegalStateException("GitHub answered ${r.code}.")
                    r.body?.string().orEmpty()
                }
                val now = System.currentTimeMillis()
                val best = Releases.newest(JSONArray(body), includePre)
                onDone(now)
                if (best != null && Releases.isNewer(best.version, installedVersion(app))) UpdateState.Available(best) else UpdateState.UpToDate(now)
            } catch (e: Exception) {
                UpdateState.Failed(if (e is IllegalStateException) e.message.orEmpty() else "Couldn't reach GitHub. Check your connection.")
            }
        }
    }

    /** Downloads the APK into the app's cache (checking its SHA-256 when the release publishes one), leaving it ready to install. */
    fun download(ctx: Context, info: UpdateInfo) {
        if (state is UpdateState.Downloading) return
        val app = ctx.applicationContext
        state = UpdateState.Downloading(info, 0f)
        scope.launch {
            state = try {
                require(info.apkUrl.startsWith(Releases.DOWNLOAD_PREFIX)) { "Unexpected download address." }
                val d = dir(app)
                d.listFiles()?.forEach { it.delete() }                                  // older downloads
                val part = File(d, info.apkName + ".part")
                val req = Request.Builder().url(info.apkUrl).build()
                Http.client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) throw IllegalStateException("Download failed (${r.code}).")
                    val body = r.body ?: throw IllegalStateException("Download failed.")
                    val total = body.contentLength().takeIf { it > 0 } ?: info.apkBytes
                    var done = 0L; var lastShown = 0f
                    body.byteStream().use { input ->
                        part.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buf); if (n < 0) break
                                out.write(buf, 0, n); done += n
                                val p = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else -1f
                                if (p < 0 || p - lastShown >= 0.01f) { lastShown = p; state = UpdateState.Downloading(info, p) }
                            }
                        }
                    }
                }
                info.sha256?.let { want -> if (!Releases.sha256(part).equals(want, true)) { part.delete(); throw IllegalStateException("The download didn't match its checksum, so it was discarded.") } }
                val apk = File(d, info.apkName)
                if (apk.exists()) apk.delete()
                if (!part.renameTo(apk)) throw IllegalStateException("Couldn't save the download.")
                UpdateState.Ready(info, apk)
            } catch (e: Exception) {
                UpdateState.Failed(if (e is IllegalStateException || e is IllegalArgumentException) e.message.orEmpty() else "The download was interrupted. Check your connection.", info)
            }
        }
    }

    /** Hands the downloaded APK to Android's installer. Android asks once to allow this app to install apps; the user comes back and taps Install again. */
    fun install(ctx: Context): Boolean {
        val ready = state as? UpdateState.Ready ?: return false
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return false
        }
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", ready.file)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return true
    }

    /** Removes downloaded installers left over from a previous run (their state lives in memory only). */
    fun tidy(ctx: Context) { scope.launch { File(ctx.cacheDir, "updates").listFiles()?.forEach { it.delete() } } }

    fun dismissError() { if (state is UpdateState.Failed) state = UpdateState.Idle }
}

