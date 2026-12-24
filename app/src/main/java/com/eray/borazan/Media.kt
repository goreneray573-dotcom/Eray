package com.eray.borazan

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.LruCache
import androidx.core.content.FileProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.io.File
import kotlin.math.max
import kotlin.math.sqrt

object Media {
    private val cache = object : LruCache<String, Bitmap>(48 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024 }

    /** Fotoğrafı döndürme bilgisine uyarak küçültür; sunucu sınırının altında kalır. */
    fun compress(c: Context, uri: Uri): Triple<File, Int, Int> {
        val maxSide = 1600
        val bmp: Bitmap = if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val s = max(info.size.width, info.size.height).toFloat() / maxSide
            if (s > 1) d.setTargetSize((info.size.width / s).toInt().coerceAtLeast(1), (info.size.height / s).toInt().coerceAtLeast(1))
        } else {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            c.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, o) }
            var n = 1; while (max(o.outWidth, o.outHeight) / (n * 2) >= maxSide) n *= 2
            c.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = n }) } ?: error("resim yok")
        }
        val f = Engine.mediaFile(Crypto.newId() + ".jpg")
        var q = 84
        do { f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, q, it) }; q -= 12 } while (f.length() > 900_000 && q > 30)
        return Triple(f, bmp.width, bmp.height)
    }

    fun bitmap(path: String, side: Int): Bitmap? {
        val k = "$path@$side"; cache.get(k)?.let { return it }
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o); if (o.outWidth <= 0) return null
        var n = 1; while (max(o.outWidth, o.outHeight) / (n * 2) >= side) n *= 2
        return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = n })?.also { cache.put(k, it) }
    }

    fun nameSize(c: Context, u: Uri): Pair<String, Long> {
        c.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst()) return (it.getString(0) ?: "dosya") to (if (it.isNull(1)) -1L else it.getLong(1))
        }
        return "dosya" to -1L
    }

    fun uri(c: Context, f: File): Uri = FileProvider.getUriForFile(c, "com.eray.borazan.files", f)

    fun openFile(c: Context, m: Msg): Boolean = try {
        val mime = m.file?.str("m").orEmpty().ifEmpty { "*/*" }
        c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri(c, File(m.path)), mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); true
    } catch (e: Exception) { false }

    fun shareFile(c: Context, m: Msg) = try {
        val i = Intent(Intent.ACTION_SEND).setType(m.file?.str("m").orEmpty().ifEmpty { "*/*" }).putExtra(Intent.EXTRA_STREAM, uri(c, File(m.path))).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        c.startActivity(Intent.createChooser(i, "Paylaş"))
    } catch (e: Exception) { }

    fun saveImage(c: Context, path: String): Boolean = try {
        if (Build.VERSION.SDK_INT < 29) false else {
            val v = ContentValues().apply { put(MediaStore.Images.Media.DISPLAY_NAME, "Borazan_${System.currentTimeMillis()}.jpg"); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg"); put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Borazan") }
            val u = c.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!
            c.contentResolver.openOutputStream(u)!!.use { o -> File(path).inputStream().use { it.copyTo(o) } }; true
        }
    } catch (e: Exception) { false }
}

/** Sesli mesaj kaydı */
object Recorder {
    data class S(val on: Boolean = false, val ms: Long = 0, val amps: List<Int> = emptyList())
    val state = MutableStateFlow(S())
    private var mr: MediaRecorder? = null
    private var file: File? = null
    private var t0 = 0L
    private var job: Job? = null

    fun start(c: Context): Boolean {
        if (mr != null) return true
        Player.stop()
        val f = Engine.mediaFile(Crypto.newId() + ".m4a")
        @Suppress("DEPRECATION") val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(c) else MediaRecorder()
        return try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC); r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44100); r.setAudioEncodingBitRate(48000); r.setAudioChannels(1); r.setOutputFile(f.absolutePath)
            r.prepare(); r.start()
            mr = r; file = f; t0 = SystemClock.elapsedRealtime(); state.value = S(true)
            job = Engine.scope.launch {
                while (true) {
                    delay(90)
                    val a = try { mr?.maxAmplitude ?: 0 } catch (e: Exception) { 0 }
                    state.update { it.copy(ms = SystemClock.elapsedRealtime() - t0, amps = it.amps + (sqrt(a / 32767f) * 100).toInt()) }
                }
            }
            true
        } catch (e: Exception) { try { r.release() } catch (x: Exception) { }; f.delete(); state.value = S(); false }
    }

    private fun end(): Triple<File, Long, List<Int>>? {
        val s = state.value; val f = file; job?.cancel()
        val ok = try { mr?.stop(); true } catch (e: Exception) { false }
        try { mr?.release() } catch (e: Exception) { }
        mr = null; file = null; state.value = S()
        if (!ok || f == null || s.ms < 600) { f?.delete(); return null }
        return Triple(f, s.ms, s.amps)
    }

    fun cancel() { end()?.first?.delete() }
    fun send(room: String, reply: Msg?): Boolean {
        val (f, ms, a) = end() ?: return false
        val n = 36
        val w = JSONArray((0 until n).map { i -> val x = a.subList(i * a.size / n, max(i * a.size / n + 1, (i + 1) * a.size / n).coerceAtMost(a.size)); if (x.isEmpty()) 5 else x.max().coerceIn(5, 100) })
        Engine.io { Engine.sendFile(room, "voice", f, jo("n" to "ses.m4a", "m" to "audio/mp4", "d" to ms, "wf" to w), "", reply) }
        return true
    }
}

/** Sesli mesaj oynatıcı */
object Player {
    data class S(val id: String = "", val playing: Boolean = false, val pos: Float = 0f, val speed: Float = 1f)
    val state = MutableStateFlow(S())
    private var mp: MediaPlayer? = null
    private var job: Job? = null

    fun toggle(m: Msg) {
        if (m.path.isEmpty()) { Engine.load(m); return }
        val s = state.value
        val cur = mp
        if (s.id == m.id && cur != null) {
            if (cur.isPlaying) { cur.pause(); state.update { it.copy(playing = false) } } else { cur.start(); speed(cur, s.speed); state.update { it.copy(playing = true) }; watch() }
            return
        }
        stop()
        try {
            mp = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                setDataSource(m.path); setOnCompletionListener { this@Player.stop() }; prepare(); start()
            }
            state.value = S(m.id, true, 0f, s.speed); mp?.let { speed(it, s.speed) }; watch()
        } catch (e: Exception) { stop() }
    }

    private fun speed(p: MediaPlayer, v: Float) = try { p.playbackParams = p.playbackParams.setSpeed(v) } catch (e: Exception) { }
    fun nextSpeed() {
        val v = when (state.value.speed) { 1f -> 1.5f; 1.5f -> 2f; else -> 1f }
        state.update { it.copy(speed = v) }
        mp?.let { if (it.isPlaying) speed(it, v) }
    }
    fun seek(f: Float) { mp?.let { try { it.seekTo((it.duration * f).toInt()); state.update { s -> s.copy(pos = f) } } catch (e: Exception) { } } }
    private fun watch() {
        job?.cancel()
        job = Engine.scope.launch(kotlinx.coroutines.Dispatchers.Main) {
            while (mp?.isPlaying == true) { mp?.let { p -> state.update { it.copy(pos = p.currentPosition / max(1, p.duration).toFloat()) } }; delay(60) }
        }
    }
    fun stop() { job?.cancel(); try { mp?.release() } catch (e: Exception) { }; mp = null; state.update { S(speed = it.speed) } }
}
