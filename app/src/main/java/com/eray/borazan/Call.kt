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
import android.media.MediaCodec
import android.media.MediaFormat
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

    val busy: Boolean get() = state.value.let { it != null && it.ph != Ph.ENDED }

    private fun upd(f: (CallUi) -> CallUi) { state.value = state.value?.let(f); CallService.refresh() }
    private fun later(ms: Long, b: () -> Unit) { val g = gen; h.postDelayed({ if (g == gen) b() }, ms) }
    private fun guard(b: () -> Unit) { val g = gen; h.post { if (g == gen) try { b() } catch (e: Exception) { Log.w(Engine.TAG, "arama", e) } } }
    private fun say(c: CallUi, a: String, sure: Boolean = false, more: JSONObject = JSONObject()) =
        Engine.callSignal(c.room, more.put("c", c.id).put("a", a), sure)

    // ------------------------------------------------------------ kullanıcı

    fun dial(roomId: String) = h.post {
        if (busy) { CallActivity.open(app); return@post }
        val r = Engine.db.room(roomId) ?: return@post
        if (r.kind != "dm") return@post
        gen++
        val id = Crypto.newId(); seen.add(id)
        state.value = CallUi(id, r, r.title, r.emoji, Engine.db.user(r.peer)?.color ?: 0, true, Ph.DIALING)
        Horn.stop(); Player.stop()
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
        later(13_000) { toRelay(true) }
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

    fun signal(room: Room, ts: Long, p: JSONObject) {
        val id = p.str("c"); val a = p.str("a")
        if (id.isEmpty()) return
        h.post {
            try {
                if (a == "ring") ring(room, id, ts) else {
                    if (a == "end") seen.add(id)
                    val c = state.value
                    if (c != null && c.id == id && c.room.id == room.id && c.ph != Ph.ENDED) on(c, a, p)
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
            say(state.value!!, "acc", true); later(13_000) { toRelay(true) }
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
        state.value = ghost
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
                later(11_000) { toRelay(true) }
            }
            "dec" -> if (c.out) finish("Reddedildi", "Reddedildi", false)
            "busy" -> if (c.out) finish("Meşgul", "Meşgul", false)
            "ask" -> if (c.out) finish("Aramadan önce mesajlaşmanız gerekiyor", "Ulaşılamadı", false)
            "end" -> if (c.ph == Ph.INCOMING) finish("Cevapsız arama", "Cevapsız sesli arama", false) else finish("Görüşme bitti", null, false)
            "offer" -> if (!c.out && c.ph == Ph.CONNECTING && relay == null) {
                if (remoteSet) { sentSdp?.let { say(c, "answer", more = JSONObject(it.toString())) }; return }
                peer(); remoteSet = true
                pc?.setRemoteDescription(Sdp({ guard {
                    pc?.createAnswer(Sdp({}, { d -> guard { local(d, "answer") } }), MediaConstraints())
                } }), SessionDescription(SessionDescription.Type.OFFER, p.str("sdp")))
            }
            "answer" -> if (c.out && !remoteSet && relay == null && pc != null) {
                remoteSet = true
                pc?.setRemoteDescription(Sdp({}), SessionDescription(SessionDescription.Type.ANSWER, p.str("sdp")))
            }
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
        remoteSet = false; sentSdp = null
        pc = f.createPeerConnection(cfg, object : PeerConnection.Observer {
            override fun onIceConnectionChange(s: PeerConnection.IceConnectionState) { ice(s) }
            override fun onSignalingChange(s: PeerConnection.SignalingState?) {}
            override fun onIceConnectionReceivingChange(b: Boolean) {}
            override fun onIceGatheringChange(s: PeerConnection.IceGatheringState?) { if (s == PeerConnection.IceGatheringState.COMPLETE) guard { ship() } }
            override fun onIceCandidate(c: IceCandidate?) {}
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

    private var shipKind = ""
    private fun offer() { pc?.createOffer(Sdp({}, { d -> guard { local(d, "offer") } }), MediaConstraints()) }

    /** Adresler toplanınca (en çok 1,5 sn) tek mesajla yollar; cevap gelmezse yineler. */
    private fun local(d: SessionDescription, kind: String) {
        shipKind = kind
        pc?.setLocalDescription(Sdp({}), d)
        later(1500) { ship() }
    }
    private fun ship() {
        val c = state.value ?: return; val d = pc?.localDescription ?: return
        if (sentSdp != null || shipKind.isEmpty()) return
        val kind = shipKind
        sentSdp = jo("sdp" to d.description); say(c, kind, more = JSONObject(sentSdp.toString()))
        if (kind == "offer") later(3500) { if (!remoteSet && relay == null) say(c, kind, more = JSONObject(sentSdp.toString())) }
    }

    private fun ice(s: PeerConnection.IceConnectionState) = guard {
        Log.i(Engine.TAG, "ARAMA hattı: $s")
        when (s) {
            PeerConnection.IceConnectionState.CONNECTED, PeerConnection.IceConnectionState.COMPLETED -> { weak = false; active() }
            PeerConnection.IceConnectionState.DISCONNECTED -> { weak = true; later(4000) { if (weak) toRelay(true) } }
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
        Log.i(Engine.TAG, "ARAMA bağlandı, yedek=${relay != null}")
        if (relay == null) stats()
    }
    private fun stats() { later(3000) { pc?.getStats { r -> val n = r.statsMap.values.filter { it.type == "inbound-rtp" }.sumOf { (it.members["packetsReceived"] as? Number)?.toLong() ?: 0L }; Log.i(Engine.TAG, "ARAMA alınan paket: $n") } } }

    private fun closePc() {
        try { pc?.dispose() } catch (e: Exception) { }; pc = null
        try { track?.dispose() } catch (e: Exception) { }; track = null
        try { src?.dispose() } catch (e: Exception) { }; src = null
        try { factory?.dispose() } catch (e: Exception) { }; factory = null
        remoteSet = false; sentSdp = null; shipKind = ""; weak = false
    }

    // ------------------------------------------------------------ yedek hat

    private fun toRelay(tell: Boolean) {
        val c = state.value ?: return
        if (relay != null || c.ph !in setOf(Ph.CONNECTING, Ph.ACTIVE)) return
        Log.i(Engine.TAG, "ARAMA yedek hatta geçiyor")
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
                if (System.currentTimeMillis() - r.lastIn > 18_000) finish("Bağlantı koptu", null, true) else h.postDelayed(this, 2000)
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
        Log.i(Engine.TAG, "ARAMA bitti: $text")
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

/** AMR-WB ses paketleri: 60 ms'lik parçalar, AES-GCM ile şifreli. */
class Relay(val room: Room, id: String, private val caller: Boolean, private val onFirst: () -> Unit) {
    private val key = Crypto.sha("borazan|call|$id|${room.secret}")
    private val frames = LinkedBlockingDeque<ByteArray>()
    @Volatile private var run = true
    @Volatile var muted = false
    @Volatile var lastIn = System.currentTimeMillis()
    @Volatile private var got = 0
    private var lastSeq = -1

    fun start() { Net.audioOn(room); Thread({ safe("mikrofon") { mic() } }, "ses-gonder").start(); Thread({ safe("hoparlör") { play() } }, "ses-cal").start() }
    fun stop() { run = false; Net.audioOff(room) }
    private fun safe(n: String, b: () -> Unit) = try { b() } catch (e: Exception) { Log.w(Engine.TAG, "yedek hat $n", e); Unit }

    fun input(d: ByteArray) {
        val p = try { Crypto.openBytes(key, d) } catch (e: Exception) { return }
        val b = ByteBuffer.wrap(p)
        if (b.get().toInt() == (if (caller) 1 else 0)) return // kendi yankımız
        val seq = b.int; if (seq <= lastSeq) return
        lastSeq = seq; lastIn = System.currentTimeMillis()
        while (b.hasRemaining()) { val n = b.get().toInt() and 0xFF; if (n == 0 || n > b.remaining()) break; frames.add(ByteArray(n).also { b.get(it) }) }
        while (frames.size > 45) repeat(30) { frames.poll() } // gecikme birikmesin
        if (++got == 1) onFirst()
        if (got % 50 == 0) Log.i(Engine.TAG, "ARAMA yedek paket: $got")
    }

    private fun format() = MediaFormat.createAudioFormat("audio/amr-wb", 16000, 1)

    @android.annotation.SuppressLint("MissingPermission") private fun mic() {
        val min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 6400))
        val aec = if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true } else null
        val enc = MediaCodec.createEncoderByType("audio/amr-wb")
        try {
            enc.configure(format().apply { setInteger(MediaFormat.KEY_BIT_RATE, 15850) }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); enc.start(); rec.startRecording()
            val pcm = ByteArray(640); val info = MediaCodec.BufferInfo(); var pts = 0L; var seq = 0; val pack = ArrayList<ByteArray>()
            while (run) {
                var n = 0
                while (n < 640 && run) { val k = rec.read(pcm, n, 640 - n); if (k <= 0) { Thread.sleep(10); break }; n += k }
                if (n < 640) continue
                if (muted) pcm.fill(0)
                val i = enc.dequeueInputBuffer(20_000)
                if (i >= 0) { enc.getInputBuffer(i)!!.apply { clear(); put(pcm) }; enc.queueInputBuffer(i, 0, 640, pts, 0); pts += 20_000 }
                while (true) {
                    val o = enc.dequeueOutputBuffer(info, 0); if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) continue; if (o < 0) break
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) split(ByteArray(info.size).also { enc.getOutputBuffer(o)!!.apply { position(info.offset); get(it) } }, pack)
                    enc.releaseOutputBuffer(o, false)
                }
                if (pack.size >= 3) {
                    val b = ByteBuffer.allocate(5 + pack.sumOf { it.size + 1 }); b.put(if (caller) 1 else 0); b.putInt(seq++)
                    pack.forEach { b.put(it.size.toByte()); b.put(it) }; pack.clear()
                    Net.audio(room, Crypto.sealBytes(key, b.array()))
                }
            }
        } finally { try { rec.release() } catch (e: Exception) { }; aec?.release(); enc.release() }
    }

    /** Kodlayıcı bir seferde birden çok kare verebilir; başlık baytından boyu bulunur. */
    private val sizes = intArrayOf(18, 24, 33, 37, 41, 47, 51, 59, 61, 6)
    private fun split(d: ByteArray, out: ArrayList<ByteArray>) {
        var p = 0
        while (p < d.size) { val s = sizes.getOrElse((d[p].toInt() shr 3) and 15) { 1 }; val e = minOf(p + s, d.size); out.add(d.copyOfRange(p, e)); p = e }
    }

    private fun play() {
        val min = AudioTrack.getMinBufferSize(16000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val out = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(16000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(maxOf(min, 2560)).setTransferMode(AudioTrack.MODE_STREAM).build()
        val dec = MediaCodec.createDecoderByType("audio/amr-wb")
        try {
            dec.configure(format(), null, null, 0); dec.start(); out.play()
            val info = MediaCodec.BufferInfo(); var pts = 0L; var fill = true
            while (run) {
                if (fill && frames.size < 7) { Thread.sleep(10); continue } // titreşim payı ~140 ms
                fill = false
                val f = frames.poll(120, TimeUnit.MILLISECONDS)
                if (f == null) { fill = true; continue }
                val i = dec.dequeueInputBuffer(20_000)
                if (i >= 0) { dec.getInputBuffer(i)!!.apply { clear(); put(f) }; dec.queueInputBuffer(i, 0, f.size, pts, 0); pts += 20_000 }
                while (true) {
                    val o = dec.dequeueOutputBuffer(info, 5000); if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) continue; if (o < 0) break
                    val pcm = ByteArray(info.size); dec.getOutputBuffer(o)!!.apply { position(info.offset); get(pcm) }; dec.releaseOutputBuffer(o, false)
                    out.write(pcm, 0, pcm.size)
                    if (info.size > 0) break
                }
            }
        } finally { try { out.release() } catch (e: Exception) { }; dec.release() }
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
