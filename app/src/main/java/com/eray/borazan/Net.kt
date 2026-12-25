package com.eray.borazan

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import org.eclipse.paho.client.mqttv3.IMqttActionListener
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.IMqttToken
import org.eclipse.paho.client.mqttv3.MqttAsyncClient
import org.eclipse.paho.client.mqttv3.MqttCallback
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * İki bağımsız yol: MQTT (anlık) + ntfy (12 saat saklar). Biri çalışmazsa öteki taşır,
 * çift gelenler mesaj kimliğiyle ayıklanır.
 */
object Net {
    private const val NTFY = "https://ntfy.sh"
    /** Aynı sunucunun iki kapısı: 8883 kapalı ağlarda 8084. Herkes aynı sunucuda kalmalı; başka sunucu eklenirse taraflar birbirini duymaz. */
    private val BROKERS = listOf("ssl://broker.emqx.io:8883", "wss://broker.emqx.io:8084/mqtt")
    @Volatile private var brokerIx = 0
    val broker get() = BROKERS[brokerIx].substringAfter("//").substringBefore("/")
    val mqUp get() = mq?.isConnected == true
    private const val PREFIX = "borazan/v1/"

    class Gone : IOException("dosyanın süresi dolmuş")
    class Busy(val waitMs: Long) : IOException("kota")
    class TooBig : IOException("çok büyük")

    /** 0: kopuk, 1: bağlı */
    val state = MutableStateFlow(0)
    @Volatile private var started = false
    @Volatile private var mq: MqttAsyncClient? = null
    @Volatile private var ntConn: HttpURLConnection? = null
    @Volatile private var ntUp = false
    @Volatile private var lastNt = 0L
    @Volatile private var net: Network? = null
    @Volatile private var ntBlocked = 0L
    @Volatile private var upBlocked = 0L
    private val ntLock = Object()
    private val mqLock = Object()
    @Volatile private var ntReset = false
    @Volatile private var mqReset = false
    @Volatile private var mqDrop = false // bağlantıyı yalnızca mqtt iş parçacığı kapatır (yarış olmasın)
    private val inflight: MutableSet<Long> = Collections.synchronizedSet(HashSet())
    private val flusher = Executors.newSingleThreadScheduledExecutor()
    private val uploader = Executors.newSingleThreadExecutor()
    @Volatile private var uploading = false
    private var wake: PowerManager.WakeLock? = null

    @Synchronized fun start(c: Context) {
        if (started || !Engine.registered) return
        started = true
        wake = c.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "borazan:mesaj").apply { setReferenceCounted(false) }
        c.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val changed = net != null && net != network
                net = network; brokerIx = 0
                if (changed) reconnect() else { signal(ntLock) { ntReset = true }; signal(mqLock) { mqReset = true } }
                kick()
            }
            override fun onLost(network: Network) { net = null; publishState() }
        })
        Thread({ ntfyLoop() }, "ntfy").start()
        Thread({ mqttLoop() }, "mqtt").start()
        flusher.scheduleWithFixedDelay({ safeFlush() }, 5, 20, TimeUnit.SECONDS)
    }

    private inline fun signal(l: Object, b: () -> Unit) = synchronized(l) { b(); l.notifyAll() }
    fun hold(ms: Long) = try { wake?.acquire(ms) } catch (e: Exception) { }
    private fun publishState() { state.value = if (net != null && (ntUp || mq?.isConnected == true)) 1 else 0 }

    fun reconnect() {
        io { try { ntConn?.disconnect() } catch (e: Exception) { } }
        signal(ntLock) { ntReset = true }; signal(mqLock) { mqDrop = true; mqReset = true }
    }
    private fun io(b: () -> Unit) = Thread { try { b() } catch (e: Exception) { } }.start()

    /** Alarm bekçisi: uyku sırasında sessizce ölen bağlantıyı yeniler. */
    fun watchdog() {
        hold(20_000)
        if (mq?.isConnected == true) Prefs.sp.edit().putLong("alive", System.currentTimeMillis()).apply()
        if (SystemClock.elapsedRealtime() - lastNt > 150_000) io { ntConn?.disconnect() }
        signal(ntLock) { ntReset = true }; signal(mqLock) { mqReset = true }
        kick()
    }

    fun roomsChanged() { io { ntConn?.disconnect() }; signal(ntLock) { ntReset = true }
        io { mq?.takeIf { it.isConnected }?.let { subscribe(it); Engine.onLive() } } }
    fun left(r: Room) { roomsChanged(); io { mq?.takeIf { it.isConnected }?.unsubscribe(arrayOf(PREFIX + r.topic + "/m", PREFIX + r.topic + "/e")) } }

    // ---------------------------------------------------------------- ntfy (kalıcı yol)

    private fun open(url: String, method: String = "GET", timeout: Int = 30_000) = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = method; connectTimeout = 20_000; readTimeout = timeout; useCaches = false
        setRequestProperty("User-Agent", "Borazan/1.0 (Android)"); setRequestProperty("Accept-Encoding", "identity")
    }

    private fun ntfyLoop() {
        var back = 2L
        while (true) {
            val topics = try { Engine.db.rooms().map { it.topic } } catch (e: Exception) { emptyList() }
            if (topics.isNotEmpty()) try {
                val since = Prefs.sp.getLong("nt_since", 0L)
                val c = open("$NTFY/${topics.joinToString(",")}/json?since=${if (since == 0L) "all" else (since - 60).toString()}", timeout = 110_000)
                ntConn = c
                if (c.responseCode == 429) { back = 120; throw IOException("429") }
                if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
                ntUp = true; publishState(); back = 2; Log.i(Engine.TAG, "ntfy bağlandı"); lastNt = SystemClock.elapsedRealtime()
                if (since == 0L) Prefs.sp.edit().putLong("nt_since", System.currentTimeMillis() / 1000).apply()
                c.inputStream.bufferedReader().use { r ->
                    while (true) { val line = r.readLine() ?: break; lastNt = SystemClock.elapsedRealtime(); handle(line) }
                }
            } catch (e: Exception) {
                Log.d(Engine.TAG, "ntfy koptu: ${e.message}")
            } finally {
                ntUp = false; publishState()
                try { ntConn?.disconnect() } catch (e: Exception) { }
                ntConn = null
            }
            val again = synchronized(ntLock) { if (!ntReset) ntLock.wait(back * 1000); ntReset.also { ntReset = false } }
            if (again) { back = if (back > 60) back else 2; Thread.sleep(300) } else back = minOf(back * 2, 300)
        }
    }

    private fun handle(line: String) {
        val j = try { JSONObject(line) } catch (e: Exception) { return }
        if (j.str("event") != "message") return
        hold(15_000)
        Engine.incoming(j.str("topic"), j.str("message"))
        val t = j.optLong("time")
        if (t > Prefs.sp.getLong("nt_since", 0L)) Prefs.sp.edit().putLong("nt_since", t).apply()
    }

    /** Yeni odanın son 12 saatini çeker. */
    fun poll(r: Room) = io {
        val c = open("$NTFY/${r.topic}/json?poll=1&since=all")
        if (c.responseCode == 200) c.inputStream.bufferedReader().forEachLine { l ->
            val j = try { JSONObject(l) } catch (e: Exception) { null }
            if (j != null && j.str("event") == "message") Engine.incoming(r.topic, j.str("message"))
        }
        c.disconnect()
    }

    private fun postNtfy(topic: String, body: String): Int {
        val c = open("$NTFY/$topic", "POST")
        try {
            c.doOutput = true; c.setRequestProperty("Firebase", "no"); c.setRequestProperty("Content-Type", "text/plain")
            c.outputStream.use { it.write(body.toByteArray()) }
            val code = c.responseCode
            if (code == 429) ntBlocked = System.currentTimeMillis() + ((c.getHeaderField("Retry-After")?.toLongOrNull() ?: 60L).coerceIn(15L, 1800L)) * 1000
            return code
        } finally { c.disconnect() }
    }

    // ---------------------------------------------------------------- MQTT (anlık yol)

    private fun mqttLoop() {
        var back = 2L
        while (true) {
            if (mqDrop) { mqDrop = false; dropMq() }
            if (mq?.isConnected != true && net != null) {
                try { connectMq(); back = 2; Log.i(Engine.TAG, "mqtt bağlandı $broker") } catch (e: Exception) {
                    Log.d(Engine.TAG, "mqtt bağlanamadı $broker: ${e.message}"); dropMq()
                    brokerIx = (brokerIx + 1) % BROKERS.size
                    back = if (brokerIx != 0) 1 else minOf(maxOf(back, 2) * 2, 300)
                }
                publishState()
            }
            synchronized(mqLock) {
                if (!mqReset) mqLock.wait(if (mq?.isConnected == true) 30_000 else back * 1000)
                if (mqReset) { mqReset = false; back = 2 }
            }
        }
    }

    private fun dropMq() {
        val c = mq; mq = null; inflight.clear()
        if (c != null) { try { c.disconnectForcibly(0, 0, false) } catch (e: Exception) { }; try { c.close(true) } catch (e: Exception) { } }
    }

    private fun connectMq() {
        dropMq()
        val c = MqttAsyncClient(BROKERS[brokerIx], "brz" + Engine.uid, MemoryPersistence())
        c.setCallback(object : MqttCallback {
            override fun connectionLost(cause: Throwable?) { publishState(); signal(mqLock) { mqReset = true } }
            override fun messageArrived(topic: String, m: MqttMessage) {
                if (topic.endsWith("/a")) { try { Calls.relayIn(topic.removePrefix(PREFIX).substringBefore('/'), m.payload) } catch (e: Throwable) { }; return }
                hold(15_000)
                try { Engine.incoming(topic.removePrefix(PREFIX).substringBefore('/'), String(m.payload)) } catch (e: Throwable) { Log.w(Engine.TAG, "mqtt mesaj", e) }
            }
            override fun deliveryComplete(token: IMqttDeliveryToken?) {}
        })
        mq = c
        c.connect(MqttConnectOptions().apply { isCleanSession = false; connectionTimeout = 8; keepAliveInterval = 60; maxInflight = 300 }).waitForCompletion(10_000)
        subscribe(c)
        kick(); Engine.onLive()
    }

    private fun subscribe(c: MqttAsyncClient) {
        val t = Engine.db.rooms().flatMap { listOf(PREFIX + it.topic + "/m" to 1, PREFIX + it.topic + "/e" to 0) } + listOfNotNull(callTopic?.let { it to 0 })
        t.chunked(8).forEach { p -> c.subscribe(p.map { it.first }.toTypedArray(), p.map { it.second }.toIntArray()).waitForCompletion(15_000) }
    }

    // Yedek arama hattı
    @Volatile private var callTopic: String? = null
    fun audioOn(r: Room) { val t = PREFIX + r.topic + "/a"; callTopic = t; io { mq?.takeIf { it.isConnected }?.subscribe(t, 0) } }
    fun audioOff(r: Room) { callTopic = null; io { mq?.takeIf { it.isConnected }?.unsubscribe(PREFIX + r.topic + "/a") } }
    fun audio(r: Room, d: ByteArray) { val c = mq ?: return; try { if (c.isConnected) c.publish(PREFIX + r.topic + "/a", d, 0, false) } catch (e: Exception) { } }

    /** Arama başlarken hattı gerçekten yoklar: ölü ama "bağlı" görünen soketi hemen yeniler. */
    fun probe(done: (String) -> Unit) = io {
        val c = mq; val t = SystemClock.elapsedRealtime()
        val ok = try { if (c?.isConnected != true) false else { c.publish("borazan/v1/yokla/" + Engine.uid, ByteArray(1), 1, false).waitForCompletion(3000); true } } catch (e: Exception) { false }
        if (!ok && mq === c) signal(mqLock) { mqDrop = true; mqReset = true }
        done(if (ok) "canlı hat iyi: $broker, ${SystemClock.elapsedRealtime() - t} ms" else "canlı hat ölüydü, yenileniyor")
    }

    /** Arama sinyali: aynı anda iki sunucudan gider, biri yetişmezse öteki yetişir. */
    fun urgent(r: Room, data: String) {
        live(r, data, true)
        if (data.length <= 4000) io { for (k in 0..2) { val code = try { postNtfy(r.topic, data) } catch (e: Exception) { 0 }; if (code in 200..299) break; Calls.trace("ntfy sinyali gitmedi: $code"); Thread.sleep(1500) } }
        else Calls.trace("sinyal ntfy için büyük: ${data.length}")
    }

    fun live(r: Room, data: String, sure: Boolean) {
        val c = mq ?: return
        try { if (c.isConnected) c.publish(PREFIX + r.topic + (if (sure) "/m" else "/e"), data.toByteArray(), if (sure) 1 else 0, false) } catch (e: Exception) { }
    }

    // ---------------------------------------------------------------- giden kutusu

    fun kick() { if (started) { flusher.execute { safeFlush() }; flusher.schedule({ safeFlush() }, 1200, TimeUnit.MILLISECONDS) } }

    private fun safeFlush() { try { flush() } catch (e: Throwable) { Log.d(Engine.TAG, "gönderim bekliyor: ${e.message}") } }

    private fun flush() {
        startUploads()
        val rows = Engine.db.outbox(); if (rows.isEmpty()) return
        val rooms = Engine.db.rooms().associateBy { it.id }
        val c = mq
        if (c?.isConnected == true) rows.filter { !it.mq && it.seq !in inflight }.forEach { o ->
            val r = rooms[o.room] ?: return@forEach
            inflight.add(o.seq)
            try {
                c.publish(PREFIX + r.topic + "/m", o.data.toByteArray(), 1, false, null, object : IMqttActionListener {
                    override fun onSuccess(t: IMqttToken?) { inflight.remove(o.seq); Engine.db.sent(listOf(o.seq), "mq"); Engine.bump() }
                    override fun onFailure(t: IMqttToken?, e: Throwable?) { inflight.remove(o.seq) }
                })
            } catch (e: Exception) { inflight.remove(o.seq) }
        }
        val now = System.currentTimeMillis()
        if (now < ntBlocked || net == null) return
        // Anlık yol açıkken ntfy'ye kısa süre biriktirip tek pakette yollar (günlük kota için).
        val due = rows.filter { !it.nt && (c?.isConnected != true || now - it.ts > 900) }
        due.groupBy { it.room }.forEach { (rid, list) ->
            val r = rooms[rid] ?: return@forEach
            var i = 0
            while (i < list.size) {
                val pack = ArrayList<Out>(); var size = 0
                while (i < list.size && (pack.isEmpty() || size + list[i].data.length + 1 <= 4000)) { size += list[i].data.length + 1; pack.add(list[i]); i++ }
                val code = postNtfy(r.topic, pack.joinToString("\n") { it.data })
                if (code == 429) return
                if (code in 200..299 || code == 400 || code == 413) { Engine.db.sent(pack.map { it.seq }, "nt"); Engine.bump() } else throw IOException("HTTP $code")
            }
        }
    }

    // ---------------------------------------------------------------- dosyalar

    private fun startUploads() {
        if (uploading || net == null || System.currentTimeMillis() < upBlocked) return
        val list = Engine.db.msgs("m.status=2 AND m.uid=? ORDER BY m.ts LIMIT 10", Engine.uid); if (list.isEmpty()) return
        uploading = true
        uploader.execute {
            try {
                list.forEach { m ->
                    hold(60_000)
                    val r = Engine.db.room(m.room) ?: return@forEach
                    try { val (u, k) = upload(r, File(m.path)); Engine.uploaded(m, u, k) }
                    catch (e: TooBig) { Engine.db.exec("UPDATE msgs SET status=3 WHERE id=?", m.id); Engine.bump() }
                    catch (e: java.io.FileNotFoundException) { Engine.db.exec("UPDATE msgs SET status=3 WHERE id=?", m.id); Engine.bump() }
                }
            } catch (e: Busy) { upBlocked = System.currentTimeMillis() + e.waitMs
            } catch (e: Exception) { Log.d(Engine.TAG, "yükleme bekliyor: ${e.message}"); upBlocked = System.currentTimeMillis() + 10_000
            } finally { uploading = false }
            kick()
        }
    }

    fun upload(r: Room, f: File): Pair<String, String> {
        val key = Crypto.random(32)
        val data = Crypto.sealBytes(key, f.readBytes())
        if (data.size > 2_000_000) throw TooBig()
        val c = open("$NTFY/${r.topic}f", "PUT", 60_000)
        try {
            c.doOutput = true; c.setFixedLengthStreamingMode(data.size)
            c.setRequestProperty("Filename", "b.bin"); c.setRequestProperty("Firebase", "no"); c.setRequestProperty("Content-Type", "application/octet-stream")
            c.outputStream.use { it.write(data) }
            when (val code = c.responseCode) {
                in 200..299 -> {
                    val url = JSONObject(c.inputStream.bufferedReader().readText()).getJSONObject("attachment").getString("url")
                    return url to Crypto.b64(key)
                }
                413 -> throw Busy(600_000)
                429 -> throw Busy(120_000)
                else -> throw IOException("HTTP $code")
            }
        } finally { c.disconnect() }
    }

    fun download(url: String): ByteArray {
        val c = open(url, timeout = 60_000)
        try {
            val code = c.responseCode
            if (code == 404 || code == 410) throw Gone()
            if (code != 200) throw IOException("HTTP $code")
            return c.inputStream.use { it.readBytes() }
        } finally { c.disconnect() }
    }
}
