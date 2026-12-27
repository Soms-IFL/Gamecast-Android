package com.iflgamecast.app

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dispatcher
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ApiException(val code: Int, message: String) : Exception(message)

/** One HTTP client for the whole app: the API and the team logos share its connection (one TLS handshake, HTTP/2). */
object Http {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .dispatcher(Dispatcher().apply { maxRequests = 64; maxRequestsPerHost = 16 })
        .build()
}

/** Coroutine-context marker: Api calls made inside answer from stored data only (of any age) and fail when nothing is stored. */
class CacheOnlyContext : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<CacheOnlyContext>
}

val cacheOnly = CacheOnlyContext()

/** Client for the public, read-only IFL Gamecast API (/api/v1) plus the site's own data endpoints used by the game viewer. */
object Api {
    const val DEFAULT_BASE = "https://iflgamecast.colebolebole.xyz"

    private class Entry(val at: Long, val json: JSONObject)

    // Short-lived in-memory cache: moving between tabs (or re-opening a screen) doesn't hit the network again.
    // Live data (single games, plays) is never cached; status and the live game for 1.5 s only.
    private val cache = ConcurrentHashMap<String, Entry>()

    // Identical requests made at the same moment (a screen and the start-up prefetch, say) share one network call.
    private val inflight = ConcurrentHashMap<String, Deferred<JSONObject>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // The last good answer for slow-changing data is also kept on disk, so screens can show it instantly on the next launch.
    @Volatile private var diskDir: File? = null

    @Volatile
    var base: String = DEFAULT_BASE
        set(v) { field = v; cache.clear() }

    fun init(ctx: Context) {
        val dir = File(ctx.cacheDir, "api").also { it.mkdirs() }
        diskDir = dir
        scope.launch {
            val cutoff = System.currentTimeMillis() - 7 * 24 * 3600_000L
            dir.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
        }
    }

    private fun ttlFor(path: String): Long = when {
        path == "status" || path.startsWith("games/live") -> 1_500L
        path == "games" -> 8_000L          // below the 10 s at which Scores refreshes, or every other refresh would show old scores
        path.startsWith("games/") -> 0L
        path.startsWith("players") -> 120_000L
        path.startsWith("seasons") -> 60_000L
        path == "records" -> 120_000L           // big and slow-changing (it only moves when a game ends)
        else -> 30_000L                       // teams, standings, leaders
    }

    private fun persistable(path: String): Boolean =
        path == "records" || path == "status" || path == "teams" || path == "standings" || path == "games" || path == "leaders" || path == "seasons" ||
            path.startsWith("teams/") || path.startsWith("seasons/") || path == "players/former"

    private fun parse(text: String): JSONObject = try { JSONObject(text) } catch (e: Exception) { throw ApiException(0, "Unexpected response from the server.") }

    /**
     * Tidies a typed server address. A bare host gets https, except a local one (localhost, 127.x, 10.x, 192.168.x, 172.16-31.x, 10.0.2.2,
     * *.local), which gets http because a development server on your own machine or network rarely has a certificate.
     */
    fun normalize(raw: String): String {
        var v = raw.trim().trimEnd('/')
        if (v.endsWith("/api/v1")) v = v.removeSuffix("/api/v1").trimEnd('/')
        if (v.isNotEmpty() && !v.startsWith("http://", true) && !v.startsWith("https://", true)) v = (if (isLocalHost(hostOf(v))) "http://" else "https://") + v
        return v
    }

    private fun hostOf(addr: String): String {
        val rest = addr.substringAfter("://")
        val authority = rest.substringBefore('/').substringAfterLast('@')
        return if (authority.startsWith("[")) authority.substringAfter('[').substringBefore(']') else authority.substringBefore(':')
    }

    /** True for addresses that only exist on your own device or network: where plain http is allowed. */
    fun isLocalHost(host: String): Boolean {
        val h = host.lowercase()
        if (h == "localhost" || h.endsWith(".localhost") || h.endsWith(".local") || h == "::1" || h == "[::1]") return true
        val p = h.split('.').mapNotNull { it.toIntOrNull() }
        if (p.size != 4 || h.split('.').size != 4 || p.any { it !in 0..255 }) return false
        return p[0] == 127 || p[0] == 10 || (p[0] == 192 && p[1] == 168) || (p[0] == 172 && p[1] in 16..31) || (p[0] == 169 && p[1] == 254)
    }

    /** Null when [addr] is acceptable, otherwise what to tell the user: https for anything but a local server. */
    fun problemWith(addr: String): String? = when {
        addr.isEmpty() -> "Enter a server address."
        addr.startsWith("http://", true) && !isLocalHost(hostOf(addr)) -> "Plain http is only allowed for localhost and private-network addresses. Use https for this server."
        else -> null
    }

    private fun query(params: Array<out Pair<String, Any?>>): String {
        val parts = params.filter { it.second != null && it.second.toString().isNotEmpty() }
            .map { URLEncoder.encode(it.first, "UTF-8") + "=" + URLEncoder.encode(it.second.toString(), "UTF-8") }
        return if (parts.isEmpty()) "" else "?" + parts.joinToString("&")
    }

    /* ---- disk ---- */

    private fun sha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
    private fun diskFile(url: String): File? = diskDir?.let { File(it, sha1(url)) }
    private fun writeDisk(url: String, text: String) { runCatching { diskFile(url)?.writeText(text) } }

    /** Whatever we have for [url], however old: memory first, then disk. */
    private fun stale(url: String, persist: Boolean): JSONObject? {
        cache[url]?.let { return it.json }
        if (!persist) return null
        val f = diskFile(url) ?: return null
        return runCatching { if (f.exists()) JSONObject(f.readText()).also { cache[url] = Entry(f.lastModified(), it) } else null }.getOrNull()
    }

    /* ---- network ---- */

    private suspend fun fetch(url: String): String {
        val httpUrl = url.toHttpUrlOrNull() ?: throw ApiException(0, "Bad server address")
        val req = Request.Builder().url(httpUrl).header("Accept", "application/json").build()
        return suspendCancellableCoroutine { cont ->
            val call = Http.client.newCall(req)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) { cont.resumeWithException(ApiException(0, "Could not reach the server.")) }
                override fun onResponse(call: Call, response: Response) {
                    response.use { r ->
                        try {
                            val code = r.code
                            val text = r.body?.string().orEmpty()
                            if (code !in 200..299) {
                                val msg = try { JSONObject(text).optString("error", "") } catch (e: Exception) { "" }
                                throw ApiException(code, if (code == 429) "Too many requests — slow down for a moment." else msg.ifEmpty { "Request failed ($code)" })
                            }
                            cont.resume(text)
                        } catch (e: Exception) {
                            cont.resumeWithException(if (e is ApiException) e else ApiException(0, "Could not reach the server."))
                        }
                    }
                }
            })
        }
    }

    private suspend fun get(url: String, ttl: Long, persist: Boolean, fresh: Boolean = false): JSONObject {
        if (coroutineContext[CacheOnlyContext] != null) return stale(url, persist) ?: throw ApiException(-1, "Not stored yet")
        if (ttl > 0 && !fresh) cache[url]?.let { if (System.currentTimeMillis() - it.at < ttl) return it.json }
        val job = inflight.computeIfAbsent(url) {
            scope.async(start = CoroutineStart.LAZY) {
                val text = fetch(url)
                val obj = parse(text)
                if (ttl > 0) {
                    cache[url] = Entry(System.currentTimeMillis(), obj)
                    if (persist) writeDisk(url, text)
                }
                obj
            }.also { j -> j.invokeOnCompletion { inflight.remove(url, j) } }
        }
        job.start()
        return job.await()
    }

    /** A game started or ended: forget the remembered answers that depend on results, so the next request for them goes to the server. */
    fun expireResults() {
        val api = "$base/api/v1/"
        cache.keys.removeAll { url ->
            val path = url.removePrefix(api).substringBefore('?')
            path == "status" || path == "games" || path == "standings" || path == "leaders" || path == "records" || path.startsWith("games/live") || path.startsWith("teams")
        }
    }

    /** GET /api/v1/{path}. Pass [season] for an archived season (null = current) and [fresh] to skip the short-lived memory cache. */
    suspend fun v1(path: String, season: Int? = null, vararg params: Pair<String, Any?>, fresh: Boolean = false): JSONObject {
        val all = if (season != null) arrayOf<Pair<String, Any?>>("season" to season, *params) else arrayOf(*params)
        return get("$base/api/v1/$path${query(all)}", ttlFor(path), persistable(path), fresh)
    }

    /** One of the site's own data endpoints (/api/state, /api/history/N). They carry the game seeds the viewer needs. */
    suspend fun internal(path: String, ttlMs: Long = 0L): JSONObject {
        require(path == "/api/state" || path.matches(Regex("/api/history/[0-9]+")))
        return get("$base$path", ttlMs, false)
    }

    /** Every game of a season (the API returns 200 per request; further pages are fetched together). */
    suspend fun allGames(season: Int?, vararg params: Pair<String, Any?>): List<Game> = coroutineScope {
        val first = v1("games", season, "limit" to 200, "offset" to 0, *params)
        val total = first.i("total")
        val rest = (200 until total step 200).map { off -> async { v1("games", season, "limit" to 200, "offset" to off, *params) } }
        (listOf(first) + rest.awaitAll()).flatMap { r -> r.a("games").mapObjs { gameOf(it) } }
    }
}
