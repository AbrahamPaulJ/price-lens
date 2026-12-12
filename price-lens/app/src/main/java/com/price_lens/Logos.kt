package com.price_lens

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/** Coin logos, as CoinGecko has them, by way of the Price Lens server. Each is asked for once: it is kept in memory and in the
 *  app's cache folder. A coin with no logo, or no network, shows its letters instead. The camera screen never asks for one. */
object Logos {
    private const val SIDE = 128
    private const val MAX_BYTES = 400_000
    private const val RETRY_MS = 10 * 60_000L
    private val ID = Regex("^[a-z0-9-]{1,80}$")
    private val memory by lazy { LruCache<String, ImageBitmap>(48) }
    private val missing = ConcurrentHashMap<String, Long>()

    fun cached(id: String): ImageBitmap? = memory.get(id)

    /** How far a picture of [w] by [h] can be halved and still be at least [side] on its short edge: 1, 2, 4, ... */
    fun sample(w: Int, h: Int, side: Int = SIDE): Int { var n = 1; while (minOf(w, h) / (n * 2) >= side) n *= 2; return n }

    /** Whether a coin that had no logo a moment ago should be left alone for now. */
    fun waits(id: String, now: Long = System.currentTimeMillis()): Boolean = missing[id]?.let { now - it < RETRY_MS } ?: false

    suspend fun load(context: Context, id: String, server: String = BuildConfig.SERVER): ImageBitmap? = withContext(Dispatchers.IO) {
        memory.get(id)?.let { return@withContext it }
        if (!ID.matches(id) || waits(id)) return@withContext null
        val file = File(File(context.cacheDir, "logos").apply { mkdirs() }, "$id.img")
        val bytes = runCatching { if (file.length() > 0) file.readBytes() else fetch("$server/api/logo?id=$id") }.getOrNull()
        val picture = bytes?.let { decode(it) }
        if (picture == null) { missing[id] = System.currentTimeMillis(); file.delete(); return@withContext null }
        // Written beside the file and renamed, so a half-written picture is never read back.
        if (file.length() == 0L) runCatching { File(file.path + ".part").let { t -> t.writeBytes(bytes); t.renameTo(file) } }
        picture.also { memory.put(id, it) }
    }

    private fun fetch(url: String): ByteArray? {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 6000; c.readTimeout = 8000
        return try {
            if (c.responseCode != 200 || c.contentType?.startsWith("image/") != true) null
            else c.inputStream.use { it.readNBytesCompat(MAX_BYTES + 1) }.takeIf { it.size <= MAX_BYTES }
        } finally { c.disconnect() }
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192)
        while (out.size() < limit) { val n = read(buf, 0, minOf(buf.size, limit - out.size())); if (n < 0) break; out.write(buf, 0, n) }
        return out.toByteArray()
    }

    private fun decode(bytes: ByteArray): ImageBitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample(bounds.outWidth, bounds.outHeight) })?.asImageBitmap()
    }.getOrNull()
}
