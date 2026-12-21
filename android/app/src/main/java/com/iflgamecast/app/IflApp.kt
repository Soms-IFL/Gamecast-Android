package com.iflgamecast.app

import android.app.Application
import android.content.Context
import coil.Coil
import coil.ImageLoader
import coil.decode.SvgDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest

class IflApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Api.init(this)
        Updater.tidy(this)
        getSharedPreferences("ifl_settings", MODE_PRIVATE).getString("base", null)?.let { Api.base = it }

        // Team logos are PNG or SVG files served by the Gamecast server. They share the API's connection, are kept on disk
        // regardless of the server's cache headers (see Logos.request for the weekly refresh) and are decoded once per size class.
        Coil.setImageLoader(
            ImageLoader.Builder(this)
                .okHttpClient(Http.client)
                .components { add(SvgDecoder.Factory()) }
                .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.15).build() }
                .diskCache { DiskCache.Builder().directory(cacheDir.resolve("logos2")).maxSizeBytes(32L * 1024 * 1024).build() }
                .respectCacheHeaders(false)
                .crossfade(false)
                .build()
        )

        // Logos stored before 1.0.5 used weekly-changing keys and are never read again.
        Thread { cacheDir.resolve("logos").deleteRecursively() }.start()

        // Start the first screen's requests and the logo downloads now, while the UI is still being built.
        Prefetch.early(this)
    }
}

/** Team-logo image requests: one decode per size class (small / large) so every badge on screen reuses the same bitmap. */
object Logos {
    private fun memKey(url: String, big: Boolean) = "$url@${if (big) "L" else "S"}"

    /**
     * The server keeps resized copies of big logo files: `?w=128` / `?w=256` (a 380 KB PNG becomes 30 KB / 100 KB). SVGs ignore it.
     * Small badges ask for 128 px, large ones (team header, viewer, celebrations) for 256 px.
     */
    fun sized(url: String, big: Boolean): String = url + (if ('?' in url) "&" else "?") + "w=" + (if (big) 256 else 128)

    /** A stored logo older than this is downloaded again in the background; the old copy is shown until then. */
    private const val REFRESH_AFTER_MS = 7L * 24 * 60 * 60 * 1000

    fun request(ctx: Context, url: String, big: Boolean): ImageRequest {
        val src = sized(url, big)
        // Stable disk key: a stored logo is always shown straight from disk, never held back for a re-download.
        return ImageRequest.Builder(ctx).data(src).size(if (big) 256 else 112)
            .memoryCacheKey(memKey(url, big))
            .diskCacheKey(src)
            .build()
    }

    /** True when the bitmap is already in memory (the badge can skip its placeholder). */
    fun isCached(ctx: Context, url: String, big: Boolean): Boolean =
        Coil.imageLoader(ctx).memoryCache?.get(MemoryCache.Key(memKey(url, big))) != null

    /** Requests already started by [warm] in this process, so the stored and the fresh team list don't load a logo twice. */
    private val warmed = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

    /**
     * Loads logos into memory (from disk, or the network the first time) before any screen asks: every small badge first, as those
     * fill the first screen, then the large copies. Stored copies older than a week are refreshed afterwards, without blocking anything.
     */
    fun warm(ctx: Context, urls: Collection<String>) {
        val loader = Coil.imageLoader(ctx)
        val stale = ArrayList<Pair<String, Boolean>>()
        for (big in booleanArrayOf(false, true)) for (url in urls) {
            if (!warmed.add(memKey(url, big))) continue
            if (isStale(loader, sized(url, big))) stale += url to big
            if (!isCached(ctx, url, big)) loader.enqueue(request(ctx, url, big))
        }
        // Re-download over the old file; the next launch (or the next decode) picks up the new artwork.
        for ((url, big) in stale) loader.enqueue(
            request(ctx, url, big).newBuilder()
                .diskCachePolicy(CachePolicy.WRITE_ONLY)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .build()
        )
    }

    private fun isStale(loader: ImageLoader, key: String): Boolean {
        val snap = loader.diskCache?.openSnapshot(key) ?: return false   // not stored: the normal request downloads it
        return snap.use { System.currentTimeMillis() - it.data.toFile().lastModified() > REFRESH_AFTER_MS }
    }
}
