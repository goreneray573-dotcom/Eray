package com.eray.borazan

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.media.audiofx.AcousticEchoCanceler
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.AudioTrack as RtcTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.audio.JavaAudioDeviceModule
import java.nio.ByteBuffer
import java.util.Collections
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.TimeUnit

enum class Ph { INCOMING, DIALING, RINGING, CONNECTING, ACTIVE, ENDED }
data class CallUi(
    val id: String, val room: Room, val name: String, val avatar: String, val color: Int, val out: Boolean, val ph: Ph,
    val since: Long = 0, val muted: Boolean = false, val speaker: Boolean = false, val relay: Boolean = false, val note: String = "",
)

/**
 * Birebir sesli arama. Ses telefondan telefona (WebRTC) gider; ağ izin vermezse
 * ya da görüşme sırasında koparsa şifreli yedek hatta (MQTT) geçer.
 * Bütün durum değişiklikleri tek iş parçacığında (h) yapılır.
 */
object Calls {
    val state = MutableStateFlow<CallUi?>(null)
    private val h by lazy { Handler(HandlerThread("arama").apply { start() }.looper) }
    private val seen: MutableSet<String> = Collections.synchronizedSet(HashSet())
    private val app get() = Engine.app
    private val am get() = app.getSystemService(AudioManager::class.java)

    private var gen = 0
    private var factory: PeerConnectionFactory? = null
    private var pc: PeerConnection? = null
    private var src: AudioSource? = null
    private var track: RtcTrack? = null
    private var remoteSet = false
    private var sentSdp: JSONObject? = null
    private var relay: Relay? = null
    private var tone: ToneGenerator? = null
    private var focus: AudioFocusRequest? = null
    private var near: PowerManager.WakeLock? = null
    private var inAudio = false

    /** Son aramanın teknik kaydı (Ayarlar'dan görülür, kopyalanır). */
    private val lines = Collections.synchronizedList(ArrayList<String>())
    private var t0 = 0L
    fun trace(s: String) {
        Log.i(Engine.TAG, "ARAMA $s")
        if (lines.size < 200) lines.add("%5.1f  %s".format(java.util.Locale.ROOT, (Engine.now() - t0) / 1000f, s))
    }
    fun record(): String = synchronized(lines) { lines.joinToString("\n") }
    private fun fresh(c: CallUi) {
        lines.clear(); t0 = Engine.now()
        trace("${if (c.out) "giden" else "gelen"} · Borazan ${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL} · ${hhmm(t0)}")
        Net.probe { trace(it) }
    }

    val busy: Boolean get() = state.value.let { it != null && it.ph != Ph.ENDED }

    private fun upd(f: (CallUi) -> CallUi) { state.value = state.value?.let(f); CallService.refresh() }
    private fun later(ms: Long, b: () -> Unit) { val g = gen; h.postDelayed({ if (g == gen) b() }, ms) }
    private fun guard(b: () -> Unit) { val g = gen; h.post { if (g == gen) try { b() } catch (e: Exception) { Log.w(Engine.TAG, "arama", e); trace("hata: $e") } } }
    private fun say(c: CallUi, a: String, sure: Boolean = false, more: JSONObject = JSONObject()) {
        trace("→ $a")
        Engine.callSignal(c.room, more.put("c", c.id).put("a", a), sure)
    }

    // ------------------------------------------------------------ kullanıcı

    fun dial(roomId: String) = h.post {
        if (busy) { CallActivity.open(app); return@post }
        val r = Engine.db.room(roomId) ?: return@post
        if (r.kind != "dm") return@post
        gen++
        val id = Crypto.newId(); seen.add(id)
        state.value = CallUi(id, r, r.title, r.emoji, Engine.db.user(r.peer)?.color ?: 0, true, Ph.DIALING)
        Horn.stop(); Player.stop()
        fresh(state.value!!)
        Engine.callRow(r, id, Engine.uid, "Sesli arama", true)
        say(state.value!!, "ring", true)
        enterAudio(); CallService.start(app); CallActivity.open(app)
        later(50_000) { if (state.value?.ph in setOf(Ph.DIALING, Ph.RINGING)) finish("Cevap yok", "Cevap verilmedi", true) }
    }

    fun accept() = h.post {
        val c = state.value ?: return@post
        if (c.ph != Ph.INCOMING) return@post
        gen++
        Horn.stopRing(); Notifier.callClear()
        upd { it.copy(ph = Ph.CONNECTING) }
        enterAudio(); CallService.start(app)
        say(c, "acc", true)
        later(9_000) { toRelay(true) }
    }

    fun hangup() = h.post {
        val c = state.value ?: return@post
        when (c.ph) {
            Ph.INCOMING -> { say(c, "dec", true); finish("Reddedildi", "Reddedilen arama", false) }
            Ph.ENDED -> {}
            Ph.ACTIVE -> finish("Görüşme bitti", null, true)
            else -> finish("Arama sonlandı", if (c.out && c.ph != Ph.CONNECTING) "Cevap verilmedi" else null, true)
        }
    }

    fun mute() = h.post { upd { it.copy(muted = !it.muted) }; val m = state.value?.muted == true; track?.setEnabled(!m); relay?.muted = m }
    fun speaker() = h.post { upd { it.copy(speaker = !it.speaker) }; route() }

    // ------------------------------------------------------------ karşı taraftan gelen

    fun signal(room: Room, env: String, ts: Long, p: JSONObject) {
        val id = p.str("c"); val a = p.str("a")
        if (id.isEmpty() || !seen.add("e$env")) return // iki yoldan gelen aynı sinyal
        h.post {
            try {
                if (a == "ring") ring(room, id, ts) else {
                    if (a == "end") seen.add(id)
                    val c = state.value
                    if (c != null && c.id == id && c.room.id == room.id && c.ph != Ph.ENDED) { trace("← $a"); on(c, a, p) }
                }
            } catch (e: Exception) { Log.w(Engine.TAG, "arama sinyali", e) }
        }
    }

    private fun ring(room: Room, id: String, ts: Long) {
        if (Engine.db.msg(id) != null) return
        val gone = !seen.add(id)
        val from = Engine.db.user(room.peer) ?: return
        val old = gone || Engine.now() - ts > 60_000
        val cur = state.value
        if (!old && busy && cur != null && cur.room.id == room.id && cur.out && cur.ph in setOf(Ph.DIALING, Ph.RINGING)) {
            // İki kişi aynı anda birbirini aradı: küçük kimlikli olanın araması geçerli.
            if (Engine.uid < room.peer) return
            gen++; tone(false); Engine.callText(cur.id, "Sesli arama")
            Engine.callRow(room, id, room.peer, "Sesli arama", true)
            state.value = cur.copy(id = id, out = false, ph = Ph.CONNECTING)
            say(state.value!!, "acc", true); later(9_000) { toRelay(true) }
            return
        }
        val ghost = CallUi(id, room, from.name, from.avatar, from.color, false, Ph.INCOMING)
        val inCall = busy || am.mode != AudioManager.MODE_NORMAL
        val stranger = !Engine.callAllowed(room)
        if (old || inCall || stranger) {
            Engine.callRow(room, id, room.peer, "Cevapsız sesli arama", false)
            if (!room.muted) { Notifier.show(room); if (!inCall) Horn.play(room, false) }
            if (!old) say(ghost, if (stranger) "ask" else "busy", true)
            return
        }
        gen++
        Net.hold(60_000)
        Engine.callRow(room, id, room.peer, "Gelen sesli arama", true)
        state.value = ghost; fresh(ghost)
        say(ghost, "ringing")
        Notifier.incoming(ghost)
        Horn.ring(room)
        if (Engine.foreground) CallActivity.open(app)
        Log.i(Engine.TAG, "ARAMA geliyor")
        later(55_000) { if (state.value?.ph == Ph.INCOMING) finish("Cevapsız arama", "Cevapsız sesli arama", false) }
    }

    private fun on(c: CallUi, a: String, p: JSONObject) {
        when (a) {
            "ringing" -> if (c.ph == Ph.DIALING) { upd { it.copy(ph = Ph.RINGING) }; tone(true) }
            "acc" -> if (c.out && c.ph in setOf(Ph.DIALING, Ph.RINGING)) {
                gen++; tone(false); upd { it.copy(ph = Ph.CONNECTING) }
                peer(); offer()
                later(7_000) { toRelay(true) }
            }
            "dec" -> if (c.out) finish("Reddedildi", "Reddedildi", false)
            "busy" -> if (c.out) finish("Meşgul", "Meşgul", false)
            "ask" -> if (c.out) finish("Aramadan önce mesajlaşmanız gerekiyor", "Ulaşılamadı", false)
            "end" -> if (c.ph == Ph.INCOMING) finish("Cevapsız arama", "Cevapsız sesli arama", false) else finish("Görüşme bitti", null, false)
            "offer" -> if (!c.out && c.ph == Ph.CONNECTING && relay == null) {
                if (remoteSet) { sentSdp?.let { say(c, "answer", more = JSONObject(it.toString())) }; return }
                peer(); remoteSet = true
                pc?.setRemoteDescription(Sdp({ guard {
                    remoteReady()
                    pc?.createAnswer(Sdp({}, { d -> guard { local(d, "answer") } }), MediaConstraints())
                } }), SessionDescription(SessionDescription.Type.OFFER, unpack(p)))
            }
            "answer" -> if (c.out && !remoteSet && relay == null && pc != null) {
                remoteSet = true
                pc?.setRemoteDescription(Sdp({ guard { remoteReady() } }), SessionDescription(SessionDescription.Type.ANSWER, unpack(p)))
            }
            "ice" -> { val k = IceCandidate(p.str("m"), p.optInt("l"), p.str("s")); if (remoteOk) pc?.addIceCandidate(k) else early.add(k) }
            "relay" -> toRelay(false)
        }
    }

    // ------------------------------------------------------------ doğrudan bağlantı

    private class Sdp(val set: () -> Unit, val made: (SessionDescription) -> Unit = {}) : SdpObserver {
        override fun onCreateSuccess(d: SessionDescription) = made(d)
        override fun onSetSuccess() = set()
        override fun onCreateFailure(e: String?) { Log.w(Engine.TAG, "sdp: $e") }
        override fun onSetFailure(e: String?) { Log.w(Engine.TAG, "sdp: $e") }
    }

    private fun peer() {
        if (pc != null) return
        val f = factory ?: run {
            PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(app).createInitializationOptions())
            val adm = JavaAudioDeviceModule.builder(app).setUseHardwareAcousticEchoCanceler(true).setUseHardwareNoiseSuppressor(true).createAudioDeviceModule()
            PeerConnectionFactory.builder().setAudioDeviceModule(adm).createPeerConnectionFactory().also { adm.release(); factory = it }
        }
        val ice = listOf("stun:stun.l.google.com:19302", "stun:stun.cloudflare.com:3478").map { PeerConnection.IceServer.builder(it).createIceServer() }
        val cfg = PeerConnection.RTCConfiguration(ice).apply { sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN; bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE }
        remoteSet = false; sentSdp = null; found.clear(); remoteOk = false
        pc = f.createPeerConnection(cfg, object : PeerConnection.Observer {
            override fun onIceConnectionChange(s: PeerConnection.IceConnectionState) { ice(s) }
            override fun onSignalingChange(s: PeerConnection.SignalingState?) {}
            override fun onIceConnectionReceivingChange(b: Boolean) {}
            override fun onIceGatheringChange(s: PeerConnection.IceGatheringState?) { if (s == PeerConnection.IceGatheringState.COMPLETE) guard { if (found.isNotEmpty()) ship() } }
            override fun onIceCandidate(c: IceCandidate?) { if (c != null) guard { trace("adres bulundu: " + c.sdp.substringAfter(" typ ").substringBefore(' ')); found.add("a=" + c.sdp)
                if (sentSdp != null) state.value?.let { say(it, "ice", more = jo("m" to c.sdpMid, "l" to c.sdpMLineIndex, "s" to c.sdp)) } // geç bulunan adres
            } }
            override fun onIceCandidatesRemoved(c: Array<out IceCandidate>?) {}
            override fun onAddStream(s: MediaStream?) {}
            override fun onRemoveStream(s: MediaStream?) {}
            override fun onDataChannel(d: DataChannel?) {}
            override fun onRenegotiationNeeded() {}
        })
        src = f.createAudioSource(MediaConstraints()); track = f.createAudioTrack("ses", src)
        track?.setEnabled(state.value?.muted != true)
        pc?.addTrack(track, listOf("borazan"))
    }

    /** Sıkıştırılmış SDP, 4 KB sınırlı ntfy yoluna da sığar. */
    private fun pack(s: String): String {
        val o = java.io.ByteArrayOutputStream(); java.util.zip.DeflaterOutputStream(o, java.util.zip.Deflater(9)).use { it.write(s.toByteArray()) }
        return Crypto.b64(o.toByteArray())
    }
    private fun unpack(p: JSONObject): String = if (p.has("sdp")) p.str("sdp") else
        String(java.util.zip.InflaterInputStream(Crypto.unb64(p.str("z")).inputStream()).use { i -> val b = ByteArray(65536); var n = 0; while (n < b.size) { val k = i.read(b, n, b.size - n); if (k < 0) break; n += k }; b.copyOf(n) })

    private val found = ArrayList<String>()
    private val early = ArrayList<IceCandidate>()
    private var remoteOk = false
    private fun remoteReady() { remoteOk = true; early.forEach { pc?.addIceCandidate(it) }; early.clear() }
    private var shipKind = ""
    private fun offer() { pc?.createOffer(Sdp({}, { d -> guard { local(d, "offer") } }), MediaConstraints()) }

    /** Adresler toplanınca (en çok 0,6 sn) tek mesajla yollar; cevap gelmezse yineler. */
    private fun local(d: SessionDescription, kind: String) {
        shipKind = kind
        pc?.setLocalDescription(Sdp({}), d)
        later(600) { if (found.isNotEmpty()) ship() }; later(2200) { ship() }
    }
    /** localDescription bazı sürümlerde toplanan adresleri içermez; eksikleri kendimiz ekleriz. */
    private fun withCandidates(sdp: String): String {
        val extra = found.distinct().filter { it !in sdp }
        return if (extra.isEmpty()) sdp else sdp.trimEnd() + "\r\n" + extra.joinToString("") { it + "\r\n" }
    }
    private fun ship() {
        val c = state.value ?: return; val d = pc?.localDescription ?: return
        if (sentSdp != null || shipKind.isEmpty()) return
        val kind = shipKind
        val sdp = withCandidates(d.description)
        sentSdp = jo("z" to pack(sdp)); trace("adres: " + listOf("host", "srflx").joinToString { k -> k + "=" + Regex("typ $k").findAll(sdp).count() }); say(c, kind, more = JSONObject(sentSdp.toString()))
        if (kind == "offer") later(2500) { if (!remoteSet && relay == null) say(c, kind, more = JSONObject(sentSdp.toString())) }
    }

    private fun ice(s: PeerConnection.IceConnectionState) = guard {
        trace("doğrudan hat: $s")
        when (s) {
            PeerConnection.IceConnectionState.CONNECTED, PeerConnection.IceConnectionState.COMPLETED -> { weak = false; active() }
            PeerConnection.IceConnectionState.DISCONNECTED -> { weak = true; later(2500) { if (weak) toRelay(true) } }
            PeerConnection.IceConnectionState.FAILED -> toRelay(true)
            else -> {}
        }
    }
    @Volatile private var weak = false

    private fun active() {
        if (state.value?.ph != Ph.CONNECTING) return
        gen++ // bağlanma sayaçları bitti
        upd { it.copy(ph = Ph.ACTIVE, since = Engine.now()) }
        Engine.callText(state.value!!.id, "Sesli arama")
        trace("bağlandı, yedek=${relay != null}")
        if (relay == null) stats()
    }
    private fun stats() { later(3000) { pc?.getStats { r -> val n = r.statsMap.values.filter { it.type == "inbound-rtp" }.sumOf { (it.members["packetsReceived"] as? Number)?.toLong() ?: 0L }; trace("alınan paket: $n") } } }

    private fun closePc() {
        try { pc?.dispose() } catch (e: Exception) { }; pc = null
        try { track?.dispose() } catch (e: Exception) { }; track = null
        try { src?.dispose() } catch (e: Exception) { }; src = null
        try { factory?.dispose() } catch (e: Exception) { }; factory = null
        found.clear(); early.clear(); remoteOk = false
        remoteSet = false; sentSdp = null; shipKind = ""; weak = false
    }

    // ------------------------------------------------------------ yedek hat

    private fun toRelay(tell: Boolean) {
        val c = state.value ?: return
        if (relay != null || c.ph !in setOf(Ph.CONNECTING, Ph.ACTIVE)) return
        trace("yedek hatta geçiyor, canlı hat=${Net.mqUp} ${Net.broker}")
        if (tell) say(c, "relay")
        closePc()
        upd { it.copy(relay = true) }
        relay = Relay(c.room, c.id, c.out) { guard { active() } }.also { it.muted = c.muted; it.start() }
        check(relay!!)
    }
    private fun check(r: Relay) {
        val run = object : Runnable {
            override fun run() {
                if (relay !== r) return
                if (System.currentTimeMillis() - r.lastIn > 25_000) finish(when {
                    state.value?.ph == Ph.ACTIVE -> "Bağlantı koptu"
                    !Net.mqUp -> "Bağlanamadı: internetin ses sunucusuna izin vermiyor"
                    else -> "Bağlanamadı: karşı telefondan ses gelmedi" }, null, true) else h.postDelayed(this, 2000)
            }
        }
        h.postDelayed({ run.run() }, 2500)
    }
    fun relayIn(topic: String, data: ByteArray) { relay?.takeIf { it.room.topic == topic }?.input(data) }

    // ------------------------------------------------------------ bitiş

    private fun finish(note: String, row: String?, tell: Boolean) {
        val c = state.value ?: return
        if (c.ph == Ph.ENDED) return
        gen++
        if (tell) say(c, "end", true)
        Horn.stopRing(); tone(false); Notifier.callClear()
        closePc(); relay?.stop(); relay = null
        leaveAudio()
        val sec = if (c.since > 0) (Engine.now() - c.since) / 1000 else 0
        val text = row ?: if (c.since > 0) "Sesli arama · " + clock(sec) else "Bağlanamadı"
        Engine.callText(c.id, text)
        val missed = text == "Cevapsız sesli arama"
        if (missed) { Engine.callUnseen(c.id); if (!c.room.muted) Notifier.show(c.room) }
        state.value = c.copy(ph = Ph.ENDED, note = if (c.since > 0) note + " · " + clock(sec) else note)
        CallService.stop()
        trace("bitti: $text ($note)")
        val g = gen
        h.postDelayed({ if (g == gen) state.value = null }, 1900)
    }
    fun clock(s: Long): String = if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)

    // ------------------------------------------------------------ ses yönü

    private fun enterAudio() {
        if (inAudio) return
        inAudio = true
        val attr = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attr).build().also { am.requestAudioFocus(it) }
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        near = try {
            val pm = app.getSystemService(PowerManager::class.java)
            if (pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "borazan:kulak").apply { setReferenceCounted(false) } else null
        } catch (e: Exception) { null }
        route()
    }

    private fun route() {
        if (!inAudio) return
        val sp = state.value?.speaker == true
        var ear = !sp
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                val l = am.availableCommunicationDevices
                val want = if (sp) listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) else listOf(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)
                val dev = want.firstNotNullOfOrNull { t -> l.firstOrNull { it.type == t } }
                if (dev != null) am.setCommunicationDevice(dev)
                ear = dev?.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
            } else @Suppress("DEPRECATION") {
                am.isSpeakerphoneOn = sp
                ear = !sp && !am.isWiredHeadsetOn
            }
        } catch (e: Exception) { Log.w(Engine.TAG, "ses yönü", e) }
        try { if (ear) near?.acquire(4 * 3600_000L) else near?.release() } catch (e: Exception) { }
    }

    private fun leaveAudio() {
        if (!inAudio) return
        inAudio = false
        try { near?.release() } catch (e: Exception) { }; near = null
        try { if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice() else @Suppress("DEPRECATION") { am.isSpeakerphoneOn = false } } catch (e: Exception) { }
        am.mode = AudioManager.MODE_NORMAL
        focus?.let { am.abandonAudioFocusRequest(it) }; focus = null
    }

    private fun tone(on: Boolean) {
        try { tone?.stopTone(); tone?.release() } catch (e: Exception) { }
        tone = null
        if (on) try { tone = ToneGenerator(AudioManager.STREAM_VOICE_CALL, 70).apply { startTone(ToneGenerator.TONE_SUP_RINGTONE) } } catch (e: Exception) { }
    }
}

/** IMA ADPCM, 16 kHz: telefonun kodlayıcısına bağlı değildir, her cihazda aynı çalışır. */
object Adpcm {
    private val step = intArrayOf(7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45, 50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130, 143, 157, 173, 190, 209, 230, 253, 279, 307, 337, 371, 408, 449, 494, 544, 598, 658, 724, 796, 876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899, 15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767)
    private val next = intArrayOf(-1, -1, -1, -1, 2, 4, 6, 8)
    private fun diff(s: Int, c: Int): Int { var d = s shr 3; if (c and 4 != 0) d += s; if (c and 2 != 0) d += s shr 1; if (c and 1 != 0) d += s shr 2; return if (c and 8 != 0) -d else d }

    /** Her paket kendi başına çözülür: [tahmin 2][adım 1][örnek/2 bayt] */
    class Enc {
        private var p = 0; private var ix = 0
        fun pack(x: ShortArray, out: ByteBuffer) {
            out.putShort(p.toShort()); out.put(ix.toByte())
            var hold = 0
            for (i in x.indices) {
                val s = step[ix]; var e = x[i] - p; var c = 0
                if (e < 0) { c = 8; e = -e }
                if (e >= s) { c = c or 4; e -= s }
                if (e >= s shr 1) { c = c or 2; e -= s shr 1 }
                if (e >= s shr 2) c = c or 1
                p = (p + diff(s, c)).coerceIn(-32768, 32767); ix = (ix + next[c and 7]).coerceIn(0, 88)
                if (i and 1 == 0) hold = c else out.put((hold or (c shl 4)).toByte())
            }
        }
    }
    fun open(b: ByteBuffer): ShortArray {
        var p = b.short.toInt(); var ix = b.get().toInt().coerceIn(0, 88)
        val o = ShortArray(b.remaining() * 2); var i = 0
        while (b.hasRemaining()) { val v = b.get().toInt() and 0xFF
            for (c in intArrayOf(v and 15, v shr 4)) { p = (p + diff(step[ix], c)).coerceIn(-32768, 32767); ix = (ix + next[c and 7]).coerceIn(0, 88); o[i++] = p.toShort() } }
        return o
    }
}

/** Yedek hat: 120 ms'lik şifreli paketler (saniyede 8; sunucunun hız sınırının altında). */
class Relay(val room: Room, id: String, private val caller: Boolean, private val onFirst: () -> Unit) {
    private val key = Crypto.sha("borazan|call2|$id|${room.secret}")
    private val packs = LinkedBlockingDeque<ShortArray>()
    @Volatile private var run = true
    @Volatile var muted = false
    @Volatile var lastIn = System.currentTimeMillis()
    @Volatile private var got = 0
    private var lastSeq = -1

    fun start() { Net.audioOn(room); Thread({ safe("mikrofon") { mic() } }, "ses-gonder").start(); Thread({ safe("hoparlör") { play() } }, "ses-cal").start() }
    fun stop() { run = false; Net.audioOff(room) }
    private fun safe(n: String, b: () -> Unit) { try { b() } catch (e: Exception) { Calls.trace("yedek hat $n: $e") } }

    fun input(d: ByteArray) {
        val p = try { Crypto.openBytes(key, d) } catch (e: Exception) { return }
        if (p.size < 9) return
        val b = ByteBuffer.wrap(p)
        if (b.get().toInt() == (if (caller) 1 else 0)) return // kendi yankımız
        val seq = b.int; if (seq <= lastSeq) return
        lastSeq = seq; lastIn = System.currentTimeMillis()
        packs.add(Adpcm.open(b))
        if (packs.size > 10) while (packs.size > 3) packs.poll() // gecikme birikmesin
        if (++got == 1) onFirst()
        if (got % 25 == 0) Calls.trace("yedek paket: $got")
    }

    @android.annotation.SuppressLint("MissingPermission") private fun open(src: Int): AudioRecord? = try {
        val min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        AudioRecord(src, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 7680)).let { if (it.state == AudioRecord.STATE_INITIALIZED) { it.startRecording(); it } else { it.release(); null } }
    } catch (e: Exception) { null }

    private fun mic() {
        val rec = open(MediaRecorder.AudioSource.VOICE_COMMUNICATION) ?: open(MediaRecorder.AudioSource.MIC)
        if (rec == null) Calls.trace("mikrofon açılamadı")
        val aec = try { if (rec != null && AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true } else null } catch (e: Exception) { null }
        try {
            val pcm = ShortArray(1920); val enc = Adpcm.Enc(); var seq = 0
            while (run) {
                var n = 0
                while (n < pcm.size && run) { val k = rec?.read(pcm, n, pcm.size - n) ?: -1; if (k <= 0) break; n += k }
                if (n < pcm.size) { pcm.fill(0, n); Thread.sleep(120) } // mikrofon takılsa da hat canlı kalsın
                if (muted) pcm.fill(0)
                val b = ByteBuffer.allocate(5 + 3 + pcm.size / 2); b.put(if (caller) 1 else 0); b.putInt(seq++); enc.pack(pcm, b)
                Net.audio(room, Crypto.sealBytes(key, b.array()))
            }
        } finally { try { rec?.release() } catch (e: Exception) { }; try { aec?.release() } catch (e: Exception) { } }
    }

    private fun play() {
        val min = AudioTrack.getMinBufferSize(16000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val out = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(16000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(maxOf(min, 3840)).setTransferMode(AudioTrack.MODE_STREAM).build()
        try {
            out.play(); var fill = true
            while (run) {
                if (fill && packs.size < 2) { Thread.sleep(10); continue } // titreşim payı
                fill = false
                val f = packs.poll(150, TimeUnit.MILLISECONDS)
                if (f == null) fill = true else out.write(f, 0, f.size)
            }
        } finally { try { out.release() } catch (e: Exception) { } }
    }
}

/** Görüşme sürerken mikrofonun arka planda da çalışmasını sağlar. */
class CallService : Service() {
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, f: Int, s: Int): Int {
        val c0 = Calls.state.value
        try {
            val n = Notifier.ongoing(this, c0)
            if (Build.VERSION.SDK_INT >= 30) startForeground(3, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(3, n)
        } catch (e: Exception) { Log.w(Engine.TAG, "arama servisi", e) }
        me = this
        val c = Calls.state.value
        if (c == null || c.ph == Ph.ENDED) stopSelf()
        return START_NOT_STICKY
    }
    override fun onDestroy() { me = null }
    companion object {
        @Volatile private var me: CallService? = null
        fun start(c: Context) = try { ContextCompat.startForegroundService(c, Intent(c, CallService::class.java)); Unit } catch (e: Exception) { Log.w(Engine.TAG, "arama servisi", e); Unit }
        /** Servis henüz öne geçmediyse onStartCommand kendisi kapanır. */
        fun stop() { me?.stopSelf() }
        fun refresh() { val s = me ?: return; val c = Calls.state.value ?: return; if (c.ph != Ph.ENDED) Notifier.put(3, Notifier.ongoing(s, c)) }
    }
}
