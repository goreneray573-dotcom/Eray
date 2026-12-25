package com.eray.borazan

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import java.util.Calendar

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Engine.init(this)
        Notifier.channels(this)
        Horn.restoreIfNeeded(this)
        ListenService.start(this)
    }
}

/** Uygulama kapalıyken ve ekran kilitliyken bağlantıyı ayakta tutar. */
class ListenService : Service() {
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = NotificationCompat.Builder(this, Notifier.LISTEN)
            .setSmallIcon(R.drawable.ic_stat).setContentTitle("Borazan dinlemede").setContentText("Yeni mesajlar anında ulaşır")
            .setOngoing(true).setShowWhen(false).setPriority(NotificationCompat.PRIORITY_MIN).setGroup("servis")
            .setContentIntent(Notifier.openIntent(this, null)).build()
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING) else startForeground(1, n)
        } catch (e: Exception) { Log.w(Engine.TAG, "servis öne alınamadı", e); stopSelf(); return START_NOT_STICKY }
        Net.start(applicationContext)
        alarm(this)
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) { alarm(this, 3_000) }

    companion object {
        fun start(c: Context) {
            if (!Engine.registered) return
            try { ContextCompat.startForegroundService(c, Intent(c, ListenService::class.java)) }
            catch (e: Exception) { Log.w(Engine.TAG, "servis başlatılamadı", e); Net.start(c.applicationContext) }
        }
        fun alarm(c: Context, delay: Long = 10 * 60_000L) {
            val pi = PendingIntent.getBroadcast(c, 7, Intent(c, WakeReceiver::class.java).setAction("bekci"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            c.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + delay, pi)
        }
    }
}

/** Telefon açılınca, güncellemede ve 10 dakikada bir bağlantıyı yoklar. */
class WakeReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Engine.init(c)
        if (!Engine.registered) return
        ListenService.start(c); Net.watchdog(); ListenService.alarm(c)
    }
}

/** Bildirimden yanıtla / okundu yap. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == "arama_kapat") { Calls.hangup(); return }
        val room = i.getStringExtra("room") ?: return
        val text = RemoteInput.getResultsFromIntent(i)?.getCharSequence("yanit")?.toString()
        val pending = goAsync()
        Engine.io {
            try {
                Engine.markRead(room).join()
                if (!text.isNullOrBlank()) Engine.sendText(room, text)
                Notifier.clear(room)
            } finally { pending.finish() }
        }
    }
}

object Notifier {
    const val LISTEN = "dinleme"
    private const val MSG = "mesaj"
    private const val CALL = "arama"
    private const val ONGOING = "gorusme"

    fun channels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(LISTEN, "Bağlantı", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) })
        nm.createNotificationChannel(NotificationChannel(MSG, "Mesajlar", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Trompet sesini Borazan'ın kendisi çalar"; setSound(null, null); enableVibration(false); enableLights(true)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
        })
        nm.createNotificationChannel(NotificationChannel(CALL, "Gelen aramalar", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Trompet sesini Borazan'ın kendisi çalar"; setSound(null, null); enableVibration(false); lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
        })
        nm.createNotificationChannel(NotificationChannel(ONGOING, "Süren görüşme", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
    }

    private fun callOpen(c: Context, answer: Boolean) = PendingIntent.getActivity(c, if (answer) 91 else 90, CallActivity.intent(c, answer).setAction(if (answer) "cevapla" else "ac"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun callEnd(c: Context) = PendingIntent.getBroadcast(c, 92, Intent(c, ActionReceiver::class.java).setAction("arama_kapat"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun person(s: CallUi) = Person.Builder().setName(s.name).setIcon(IconCompat.createWithBitmap(face(s.avatar, s.color))).setImportant(true).build()

    fun incoming(s: CallUi) {
        val c = Engine.app
        put(2, NotificationCompat.Builder(c, CALL).setSmallIcon(R.drawable.ic_stat).setColor(0xFFE08A1E.toInt()).setContentTitle(s.name).setContentText("Sesli arama")
            .setCategory(NotificationCompat.CATEGORY_CALL).setPriority(NotificationCompat.PRIORITY_MAX).setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setOngoing(true).setGroup("arama")
            .setContentIntent(callOpen(c, false)).setFullScreenIntent(callOpen(c, false), true)
            .setStyle(NotificationCompat.CallStyle.forIncomingCall(person(s), callEnd(c), callOpen(c, true))).build())
    }
    fun ongoing(c: Context, s: CallUi?): android.app.Notification {
        val b = NotificationCompat.Builder(c, ONGOING).setSmallIcon(R.drawable.ic_stat).setColor(0xFF1E7A4C.toInt()).setContentTitle(s?.name ?: "Borazan").setOngoing(true).setGroup("arama")
            .setCategory(NotificationCompat.CATEGORY_CALL).setContentIntent(callOpen(c, false))
        if (s != null) {
            b.setContentText(if (s.ph == Ph.ACTIVE) "Sesli görüşme sürüyor" else "Sesli arama").addAction(R.drawable.ic_stat, "Kapat", callEnd(c))
            if (s.ph == Ph.ACTIVE) b.setWhen(s.since).setShowWhen(true).setUsesChronometer(true)
        }
        return b.build()
    }
    fun put(id: Int, n: android.app.Notification) = try { NotificationManagerCompat.from(Engine.app).notify(id, n) } catch (e: Exception) { Log.w(Engine.TAG, "arama bildirimi", e); Unit }
    fun callClear() = NotificationManagerCompat.from(Engine.app).cancel(2)

    fun openIntent(c: Context, room: String?): PendingIntent = PendingIntent.getActivity(c, room.hashCode(),
        Intent(c, MainActivity::class.java).putExtra("room", room).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun action(c: Context, room: String, code: Int, flags: Int) = PendingIntent.getBroadcast(c, room.hashCode() * 3 + code,
        Intent(c, ActionReceiver::class.java).setAction("a$code").putExtra("room", room), PendingIntent.FLAG_UPDATE_CURRENT or flags)

    fun face(emoji: String, color: Int): Bitmap {
        val s = 144; val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888); val cv = Canvas(b)
        val (a, z) = AvatarColors[Math.floorMod(color, AvatarColors.size)]
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(0f, 0f, s.toFloat(), s.toFloat(), a.toInt(), z.toInt(), Shader.TileMode.CLAMP) }
        cv.drawCircle(s / 2f, s / 2f, s / 2f, p)
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = s * .52f; textAlign = Paint.Align.CENTER }
        cv.drawText(emoji, s / 2f, s / 2f - (t.ascent() + t.descent()) / 2, t)
        return b
    }

    fun show(room: Room) {
        val c = Engine.app
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val list = Engine.db.unreadMsgs(room.id); if (list.isEmpty()) return
        val r = Engine.db.room(room.id) ?: room
        val me = Person.Builder().setName("Sen").build()
        val style = NotificationCompat.MessagingStyle(me).setGroupConversation(r.kind != "dm").setConversationTitle(if (r.kind != "dm") "${r.emoji} ${r.title}" else null)
        list.forEach { m ->
            val p = Person.Builder().setKey(m.uid).setName(m.name).setIcon(IconCompat.createWithBitmap(face(m.avatar, m.color))).build()
            style.addMessage(if (Prefs.preview) m.summary else "Yeni mesaj", m.ts, p)
        }
        val immut = PendingIntent.FLAG_IMMUTABLE
        val mut = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val reply = NotificationCompat.Action.Builder(R.drawable.ic_stat, "Yanıtla", action(c, r.id, 1, mut))
            .addRemoteInput(RemoteInput.Builder("yanit").setLabel("Mesaj yaz").build()).setAllowGeneratedReplies(true).build()
        val n = NotificationCompat.Builder(c, MSG).setSmallIcon(R.drawable.ic_stat).setColor(0xFFE08A1E.toInt()).setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE).setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).setGroup("oda_" + r.id)
            .setContentIntent(openIntent(c, r.id)).setNumber(Engine.db.unreadCount(r.id))
            .addAction(reply).addAction(R.drawable.ic_stat, "Okundu", action(c, r.id, 2, immut)).build()
        try { NotificationManagerCompat.from(c).notify(r.id.hashCode(), n) } catch (e: SecurityException) { }
    }

    fun clear(room: String) = NotificationManagerCompat.from(Engine.app).cancel(room.hashCode())
}

/** Trompet: alarm kanalından, isteğe bağlı en yüksek sesle çalar ve eski ses düzeyini geri verir. */
object Horn {
    val names = listOf("Zafer", "Kısa selam", "Hücum", "Kraliyet")
    private val res = listOf(R.raw.trompet_zafer, R.raw.trompet_kisa, R.raw.trompet_hucum, R.raw.trompet_kraliyet)
    private val main = Handler(Looper.getMainLooper())
    private var mp: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null
    private var last = 0L

    private fun quietNow(): Boolean {
        if (!Prefs.quiet) return false
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY); val a = Prefs.quietFrom; val b = Prefs.quietTo
        return if (a == b) false else if (a < b) h in a until b else h >= a || h < b
    }

    fun play(room: Room, long: Boolean) = main.post {
        if (quietNow() || room.muted) return@post
        if (Prefs.vibrate) buzz(longArrayOf(0, 90, 60, 90, 60, 90, 60, 420))
        if (Prefs.horn) start(if (long) 3 else Prefs.tune)
    }
    fun test(tune: Int) = main.post { stop(); start(tune) }

    @Volatile private var ringing = false
    private var phone: android.media.Ringtone? = null

    /** Gelen arama: cevaplanana kadar durmadan çalar. */
    fun ring(room: Room) = main.post {
        stop()
        if (quietNow() || room.muted) return@post
        ringing = true
        if (Prefs.vibrate) buzz(longArrayOf(0, 500, 300, 500, 900), 0)
        if (Prefs.horn) start(3, true) else try {
            phone = android.media.RingtoneManager.getRingtone(Engine.app, android.provider.Settings.System.DEFAULT_RINGTONE_URI)?.apply { if (android.os.Build.VERSION.SDK_INT >= 28) isLooping = true; play() }
        } catch (e: Exception) { }
    }
    fun stopRing() = main.post {
        if (!ringing) return@post
        ringing = false
        try { phone?.stop() } catch (e: Exception) { }; phone = null
        try { @Suppress("DEPRECATION") (Engine.app.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator).cancel() } catch (e: Exception) { }
        stop()
    }

    private fun start(tune: Int, loop: Boolean = false) {
        if (mp != null) return
        val c = Engine.app; val am = c.getSystemService(AudioManager::class.java)
        if (am.mode != AudioManager.MODE_NORMAL) return // görüşme sırasında kulağa trompet çalma
        val attr = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        try {
            if (Prefs.hornMax) {
                val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                val ears = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in earTypes }
                val want = if (ears) max / 2 else max // kulaklık takılıyken işitmeyi koru
                val cur = am.getStreamVolume(AudioManager.STREAM_ALARM)
                if (!Prefs.sp.contains("vol")) Prefs.sp.edit().putInt("vol", cur).commit()
                try { am.setStreamVolume(AudioManager.STREAM_ALARM, want, 0) } catch (e: SecurityException) { }
            }
            focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attr).build().also { am.requestAudioFocus(it) }
            Net.hold(10_000)
            mp = MediaPlayer().apply {
                setAudioAttributes(attr); setWakeMode(c, PowerManager.PARTIAL_WAKE_LOCK)
                c.resources.openRawResourceFd(res[tune.coerceIn(0, 3)]).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                setOnCompletionListener { stop() }
                setOnErrorListener { _, _, _ -> ringing = false; stop(); true }
                isLooping = loop; prepare(); start()
            }
            last = SystemClock.elapsedRealtime(); val mine = last
            if (!loop) main.postDelayed({ if (last == mine) stop() }, 8000)
            Log.i(Engine.TAG, "TROMPET çalıyor: ${names[tune.coerceIn(0, 3)]}, ses ${am.getStreamVolume(AudioManager.STREAM_ALARM)}/${am.getStreamMaxVolume(AudioManager.STREAM_ALARM)}")
        } catch (e: Exception) { Log.w(Engine.TAG, "trompet çalamadı", e); stop() }
    }

    fun stop() {
        if (ringing) return
        try { mp?.release() } catch (e: Exception) { }
        mp = null
        focus?.let { Engine.app.getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }; focus = null
        restoreIfNeeded(Engine.app)
    }

    fun restoreIfNeeded(c: Context) {
        val v = Prefs.sp.getInt("vol", -1); if (v < 0) return
        try { c.getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, v, 0) } catch (e: SecurityException) { }
        Prefs.sp.edit().remove("vol").apply()
        Log.i(Engine.TAG, "ses düzeyi geri verildi: $v")
    }

    private val earTypes = setOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_USB_HEADSET, 26 /* BLE_HEADSET */)

    private fun buzz(p: LongArray, repeat: Int = -1) = try {
        @Suppress("DEPRECATION") (Engine.app.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator).vibrate(VibrationEffect.createWaveform(p, repeat))
    } catch (e: Exception) { }

    fun tap() { if (Engine.foreground && Prefs.vibrate) main.post { buzz(longArrayOf(0, 25)) } }
    fun pop() = small(R.raw.gelen)
    fun sent() = small(R.raw.giden)
    private fun small(r: Int) {
        if (!Prefs.chatSounds || !Engine.foreground) return
        main.post {
            val am = Engine.app.getSystemService(AudioManager::class.java)
            if (am.ringerMode == AudioManager.RINGER_MODE_NORMAL) try {
                MediaPlayer.create(Engine.app, r, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build(), 0)?.apply {
                    setVolume(.6f, .6f); setOnCompletionListener { it.release() }; start() }
            } catch (e: Exception) { }
        }
    }
}
