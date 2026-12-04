package com.spotifyhome

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.widget.ImageView
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Carregador de imagens leve: cache LRU em RAM (limitado) + cache em disco + decodificação reduzida. */
object Img {
    private lateinit var dir: File
    private val mem = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 10).toInt().coerceIn(2_000_000, 16_000_000)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val pool = Executors.newFixedThreadPool(2)

    fun init(c: Context) {
        dir = File(c.cacheDir, "img").also { it.mkdirs() }
        pool.execute { trim() }
    }

    fun clear() {
        mem.evictAll()
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun trim() {
        val fs = dir.listFiles() ?: return
        var total = fs.sumOf { it.length() }
        if (total <= 80L * 1024 * 1024) return
        for (f in fs.sortedBy { it.lastModified() }) {
            if (total <= 50L * 1024 * 1024) break
            total -= f.length()
            f.delete()
        }
    }

    fun load(v: ImageView, url: String?, px: Int, cb: ((Bitmap) -> Unit)? = null) {
        v.tag = url
        val hit = if (url != null) mem.get(url) else null
        if (hit != null) {
            v.setImageBitmap(hit)
            cb?.invoke(hit)
            return
        }
        v.setImageDrawable(null)
        if (url == null) return
        pool.execute {
            val b = fetch(url, px) ?: return@execute
            Api.main.post {
                if (v.tag == url) {
                    v.setImageBitmap(b)
                    cb?.invoke(b)
                }
            }
        }
    }

    /** Mostra a capa da faixa atual (bitmap da sessão de mídia ou URL da Web API). */
    fun now(v: ImageView, px: Int, cb: ((Bitmap) -> Unit)? = null) {
        val b = Now.art
        if (b != null) {
            v.tag = null
            v.setImageBitmap(b)
            cb?.invoke(b)
        } else {
            load(v, Now.artUrl, px, cb)
        }
    }

    private fun fetch(url: String, px: Int): Bitmap? {
        try {
            val f = File(dir, Integer.toHexString(url.hashCode()) + "_" + url.length)
            if (!f.exists() || f.length() == 0L) {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 10000
                conn.readTimeout = 15000
                try {
                    if (conn.responseCode != 200) return null
                    val tmp = File(f.path + ".t")
                    conn.inputStream.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
                    tmp.renameTo(f)
                } finally {
                    conn.disconnect()
                }
            } else {
                f.setLastModified(System.currentTimeMillis())
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, bounds)
            var s = 1
            while (bounds.outWidth / (s * 2) >= px) s *= 2
            val opts = BitmapFactory.Options().apply {
                inSampleSize = s
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val b = BitmapFactory.decodeFile(f.path, opts) ?: return null
            mem.put(url, b)
            return b
        } catch (e: Throwable) {
            return null
        }
    }
}
