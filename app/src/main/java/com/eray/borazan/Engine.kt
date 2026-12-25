package com.eray.borazan

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/** Mesajlaşma kuralları: zarf üretme/çözme, odalar, okundu bilgisi, eşitleme. */
object Engine {
    const val TAG = "Borazan"
    const val PUBLIC = "GENEL-MEYDAN-2026-BORAZAN"
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var app: Context
    lateinit var db: Db
    lateinit var identity: Identity
    val uid get() = identity.uid

    val tick = MutableStateFlow(0L)
    val typing = MutableStateFlow<Map<String, Map<String, Long>>>(emptyMap())
    val online = MutableStateFlow<Map<String, Long>>(emptyMap())
    val loads = MutableStateFlow<Map<String, Int>>(emptyMap()) // 1: iniyor, 2: süresi doldu/istendi
    @Volatile var foreground = false
    @Volatile var openRoom: String? = null

    private val syncJobs = ConcurrentHashMap<String, Long>()
    private val dlvJobs = ConcurrentHashMap<String, Long>()
    private val reup = ConcurrentHashMap<String, Long>()
    private var lastPres = 0L
    private var ready = false

    val publicRoom by lazy { Crypto.roomId(PUBLIC) }
    val registered get() = Prefs.name.isNotBlank() && Prefs.setupDone

    @Synchronized fun init(c: Context) {
        if (ready) return
        app = c.applicationContext
        Prefs.init(app)
        db = Db(app)
        identity = Identity.load(Prefs.sp)
        db.addRoom("public", PUBLIC, "Meydan", "📣", System.currentTimeMillis())
        File(app.filesDir, "media").mkdirs()
        File(app.cacheDir, "cam").mkdirs()
        ready = true
    }

    fun bump() = tick.update { it + 1 }
    fun now() = System.currentTimeMillis()
    fun mediaFile(name: String) = File(File(app.filesDir, "media"), name)
    fun io(b: suspend CoroutineScope.() -> Unit) = scope.launch {
        try { b() } catch (e: Exception) { Log.w(TAG, "iş hatası", e) }
    }

    // ---------------------------------------------------------------- zarf

    private fun seal(room: Room, type: String, p: JSONObject, id: String, ts: Long): String {
        val body = jo("i" to id, "t" to type, "n" to Prefs.name, "a" to Prefs.avatar, "c" to Prefs.color, "s" to ts,
            "k" to Crypto.b64(identity.pub), "p" to p).toString()
        val sig = Crypto.b64(identity.sign("${room.topic}\n$body".toByteArray()))
        return Crypto.b64(Crypto.sealBytes(room.key, "$sig.$body".toByteArray()))
    }

    /** Kalıcı olay: iki yoldan da gider, internet yoksa sırada bekler. */
    private fun post(room: Room, type: String, p: JSONObject, id: String = Crypto.newId(), ts: Long = now(), ref: String = id): String {
        val data = seal(room, type, p, id, ts)
        db.enqueue(room.id, data, ref)
        Net.kick()
        return data
    }

    /** Anlık olay: yalnızca canlı bağlantıdan, saklanmaz. */
    private fun live(room: Room, type: String, p: JSONObject, sure: Boolean) {
        Net.live(room, seal(room, type, p, Crypto.newId(), now()), sure)
    }

    // ---------------------------------------------------------------- gönderme

    fun sendText(roomId: String, text: String, reply: Msg? = null, forwarded: Boolean = false) {
        splitText(text.trim()).filter { it.isNotBlank() }.forEachIndexed { i, part ->
            val ex = JSONObject()
            if (i == 0 && reply != null) ex.put("r", replyJson(reply))
            if (forwarded) ex.put("fw", 1)
            sendMsg(roomId, "text", part, ex)
        }
    }

    private fun replyJson(m: Msg) = jo("id" to m.id, "n" to m.name, "x" to m.summary.take(90))

    fun sendPoll(roomId: String, question: String, options: List<String>) =
        sendMsg(roomId, "poll", question.take(300), jo("o" to JSONArray(options.map { it.take(80) }.take(10))))

    /** Karşı tarafta en uzun trompeti çaldırır; oda başına 20 sn'de bir. */
    fun sendNudge(roomId: String): Boolean {
        val k = "nudge_$roomId"
        if (now() - Prefs.sp.getLong(k, 0) < 20_000) return false
        Prefs.sp.edit().putLong(k, now()).apply()
        sendMsg(roomId, "nudge", "", JSONObject()); return true
    }

    @Synchronized private fun sendMsg(roomId: String, kind: String, text: String, extra: JSONObject, path: String = "") {
        val room = db.room(roomId) ?: return
        val id = Crypto.newId(); val ts = now()
        val upload = path.isNotEmpty()
        var raw = ""
        val m = Msg(id, roomId, uid, Prefs.name, Prefs.avatar, Prefs.color, ts, kind, text, extra, if (upload) St.UPLOAD else St.WAIT,
            deleted = false, edited = false, starred = false, path = path, seen = true)
        if (!upload) { invitePeer(room); raw = seal(room, "msg", msgBody(room, m), id, ts) }
        db.addMsg(m, raw)
        if (!upload) db.enqueue(roomId, raw, id)
        Net.kick(); bump()
    }

    private fun msgBody(room: Room, m: Msg) = jo("k" to m.kind, "x" to m.text, "e" to m.extra).apply {
        if (room.kind == "group") { put("rt", room.title); put("re", room.emoji) }
    }

    fun sendFile(roomId: String, kind: String, path: File, meta: JSONObject, caption: String = "", reply: Msg? = null) {
        meta.put("z", path.length())
        val ex = jo("f" to meta)
        if (reply != null) ex.put("r", replyJson(reply))
        sendMsg(roomId, kind, caption.take(900), ex, path.absolutePath)
    }

    /** Yükleme bitince mesaj yola çıkar. */
    @Synchronized fun uploaded(m: Msg, url: String, key: String) {
        val room = db.room(m.room) ?: return
        m.file?.put("u", url)?.put("q", key)
        invitePeer(room)
        val raw = seal(room, "msg", msgBody(room, m), m.id, m.ts)
        db.exec("UPDATE msgs SET extra=?,raw=?,status=0 WHERE id=?", m.extra.toString(), raw, m.id)
        db.enqueue(room.id, raw, m.id)
        bump()
    }

    fun forward(m: Msg, toRoom: String) = io {
        val f = m.file
        if (f == null) sendText(toRoom, m.text, null, true)
        else if (m.path.isNotEmpty()) {
            val src = File(m.path); val dst = mediaFile(Crypto.newId() + "." + src.extension)
            src.copyTo(dst, true)
            val meta = JSONObject(f.toString()); meta.remove("u"); meta.remove("q")
            sendFile(toRoom, m.kind, dst, meta, m.text)
        }
    }

    fun retry(m: Msg) = io { db.exec("UPDATE msgs SET status=2 WHERE id=? AND status=3", m.id); Net.kick(); bump() }

    fun edit(m: Msg, text: String) = io {
        val room = db.room(m.room) ?: return@io
        val t = splitText(text.trim()).firstOrNull() ?: return@io
        db.exec("UPDATE msgs SET body=?,edited=1 WHERE id=?", t, m.id)
        post(room, "edit", jo("r" to m.id, "x" to t), ref = "")
        bump()
    }

    fun deleteForAll(m: Msg) = io {
        val room = db.room(m.room) ?: return@io
        wipe(m.id)
        post(room, "del", jo("r" to m.id), ref = "")
        bump()
    }

    fun deleteForMe(m: Msg) = io {
        db.exec("INSERT OR IGNORE INTO tomb(id,uid) VALUES(?,?)", m.id, m.uid)
        if (m.path.isNotEmpty()) File(m.path).delete()
        db.exec("DELETE FROM msgs WHERE id=?", m.id); bump()
    }

    private fun wipe(id: String) {
        db.msg(id)?.let { if (it.path.isNotEmpty()) File(it.path).delete() }
        db.exec("UPDATE msgs SET deleted=1,body='',extra='{}',path='',raw='',seen=1 WHERE id=?", id)
        db.exec("DELETE FROM reacts WHERE msg=?", id)
        db.exec("UPDATE rooms SET pin='' WHERE pin=?", id)
    }

    fun react(m: Msg, emoji: String) = io {
        val room = db.room(m.room) ?: return@io
        val e = if (m.reacts.any { it.uid == uid && it.emoji == emoji }) "" else emoji
        val ts = now()
        db.react(m.id, uid, Prefs.name, e, ts)
        post(room, "react", jo("r" to m.id, "e" to e), ts = ts, ref = ""); bump()
    }

    fun vote(m: Msg, opt: Int) = io {
        val room = db.room(m.room) ?: return@io
        val o = if (m.votes.any { it.uid == uid && it.opt == opt }) -1 else opt
        val ts = now()
        db.vote(m.id, uid, Prefs.name, o, ts)
        post(room, "vote", jo("r" to m.id, "o" to o), ts = ts, ref = ""); bump()
    }

    fun pin(room: Room, id: String) = io {
        db.exec("UPDATE rooms SET pin=? WHERE id=?", id, room.id)
        post(room, "pin", jo("r" to id), ref = ""); bump()
    }

    fun star(m: Msg) = io { db.exec("UPDATE msgs SET starred=? WHERE id=?", if (m.starred) 0 else 1, m.id); bump() }

    fun typing(roomId: String) = io { db.room(roomId)?.let { live(it, "typ", JSONObject(), false) } }

    fun presence(on: Boolean) = io {
        if (!registered) return@io
        lastPres = now()
        db.rooms().take(20).forEach { live(it, "pres", jo("on" to if (on) 1 else 0, "ab" to Prefs.about), false) }
    }

    fun markRead(roomId: String) = io {
        val room = db.room(roomId) ?: return@io
        val last = db.msgs("m.room=? AND m.uid<>? ORDER BY m.ts DESC LIMIT 1", roomId, uid).firstOrNull()
        if (db.unreadCount(roomId) == 0) return@io
        db.exec("UPDATE msgs SET seen=1 WHERE room=? AND seen=0", roomId)
        Notifier.clear(roomId)
        if (last != null && Prefs.receipts && db.memberCount(roomId) <= 50) live(room, "rcpt", jo("rd" to last.ts), true)
        bump()
    }

    // ---------------------------------------------------------------- odalar

    fun createRoom(title: String, emoji: String): String {
        val code = Crypto.newCode()
        db.addRoom("group", code, title.trim().take(40), emoji, now())
        val r = db.room(Crypto.roomId(code))!!
        db.exec("UPDATE rooms SET titleTs=?,fresh=0 WHERE id=?", now(), r.id)
        sys(r, "Odayı kurdun. Arkadaşlarını davet et!")
        Net.roomsChanged(); bump()
        return r.id
    }

    /** null: kod geçersiz */
    fun joinRoom(text: String): String? {
        val code = Crypto.findCode(text) ?: return null
        val id = Crypto.roomId(code)
        if (db.room(id) != null) return id
        val name = Regex("[“\"]([^”\"]{1,40})[”\"]").find(text)?.groupValues?.get(1)
        db.addRoom("group", code, name ?: "Oda ${code.take(4)}", "🎉", now())
        val r = db.room(id)!!
        sys(r, "Odaya katıldın.")
        post(r, "hi", JSONObject(), ref = "")
        Net.roomsChanged(); Net.poll(r); bump()
        return id
    }

    fun openDm(other: String, via: String): String? {
        val u = db.user(other) ?: return null
        val secret = identity.dmSecret(Crypto.unb64(u.pk))
        val id = Crypto.roomId(secret)
        if (db.addRoom("dm", secret, u.name, u.avatar, now(), other, via)) {
            db.exec("INSERT OR IGNORE INTO members(room,uid) VALUES(?,?)", id, other)
            Net.roomsChanged(); bump()
        }
        return id
    }

    // Arama
    fun callSignal(r: Room, p: JSONObject, sure: Boolean) {
        if (sure) {
            if (p.str("a") == "ring") invitePeer(r)
            db.enqueue(r.id, seal(r, "call", p, Crypto.newId(), now()), "", true); Net.kick()
        } else Net.urgent(r, seal(r, "call", p, Crypto.newId(), now()))
    }
    /** Meydan'dan hiç yazışılmamış biri telefonu çaldıramaz. */
    fun callAllowed(r: Room) = db.room(r.via)?.kind == "group" || db.msgs("m.room=? AND m.uid=? LIMIT 1", r.id, uid).isNotEmpty()
    fun callRow(r: Room, id: String, from: String, text: String, seen: Boolean) {
        val u = if (from == uid) null else db.user(from)
        db.addMsg(Msg(id, r.id, from, u?.name ?: Prefs.name, u?.avatar ?: Prefs.avatar, u?.color ?: Prefs.color, now(), "call", text, JSONObject(), St.SENT, false, false, false, "", seen), "")
        bump()
    }
    fun callText(id: String, t: String) { db.exec("UPDATE msgs SET body=? WHERE id=?", t, id); bump() }
    fun callUnseen(id: String) { db.exec("UPDATE msgs SET seen=0 WHERE id=?", id); bump() }

    private fun invitePeer(r: Room) {
        if (r.kind != "dm" || r.via.isEmpty()) return
        val heard = db.msgs("m.room=? AND m.uid=? LIMIT 1", r.id, r.peer).isNotEmpty()
        if (heard || now() - r.invited < 3600_000L) return
        val via = db.room(r.via) ?: return
        db.exec("UPDATE rooms SET invited=? WHERE id=?", now(), r.id)
        post(via, "dm", jo("to" to r.peer), ref = "")
    }

    fun rename(room: Room, title: String, emoji: String) = io {
        val ts = now()
        db.exec("UPDATE rooms SET title=?,emoji=?,titleTs=? WHERE id=?", title, emoji, ts, room.id)
        post(room, "room", jo("rt" to title, "re" to emoji, "ch" to 1), ts = ts, ref = ""); bump()
    }

    fun leave(room: Room) = io {
        db.msgs("m.room=? AND m.path<>''", room.id).forEach { File(it.path).delete() }
        db.dropRoom(room.id); Notifier.clear(room.id); Net.left(room); bump()
    }

    fun setFlag(room: Room, col: String, v: Boolean) = io { db.exec("UPDATE rooms SET $col=? WHERE id=?", if (v) 1 else 0, room.id); bump() }
    fun draft(roomId: String, t: String) = io { db.exec("UPDATE rooms SET draft=? WHERE id=?", t, roomId); bump() }
    fun block(u: User, v: Boolean) = io { db.exec("UPDATE users SET blocked=? WHERE uid=?", if (v) 1 else 0, u.uid); bump() }

    fun inviteText(r: Room) = "Borazan'da “${r.title}” odama katıl! 🎺\n\nKod: ${r.secret}\n\nUygulama: ${BuildInfo.DOWNLOAD}\nUygulamada + düğmesine basıp “Koda katıl”ı seç, bu mesajı yapıştır."

    private fun sys(r: Room, text: String, ts: Long = now(), id: String = Crypto.newId()) =
        db.addMsg(Msg(id, r.id, "sys", "", "", 0, ts, "sys", text, JSONObject(), St.SENT, false, false, false, "", true), "")

    // ---------------------------------------------------------------- alma

    fun incoming(topic: String, data: String) {
        if (!registered) return
        val room = db.roomByTopic(topic) ?: return
        data.split('\n').forEach { line ->
            if (line.length > 40) try { open(room, line.trim()) } catch (e: Exception) { Log.d(TAG, "çözülemeyen zarf: ${e.javaClass.simpleName}") }
        }
    }

    @Synchronized private fun open(room: Room, sealed: String) {
        val plain = String(Crypto.openBytes(room.key, Crypto.unb64(sealed)))
        val dot = plain.indexOf('.')
        val body = plain.substring(dot + 1)
        val j = JSONObject(body)
        val pk = Crypto.unb64(j.getString("k"))
        val from = Crypto.uidOf(pk)
        if (from == uid) return
        val id = j.getString("i"); val type = j.getString("t")
        if (type == "msg" && db.msg(id) != null) return
        if (!Crypto.verify(pk, "${room.topic}\n$body".toByteArray(), Crypto.unb64(plain.substring(0, dot)))) return
        val known = db.user(from)
        if (known?.blocked == true) return
        if (room.kind == "dm" && from != room.peer) return
        val p = j.optJSONObject("p") ?: JSONObject()
        val ts = minOf(j.getLong("s"), now())
        val name = j.str("n").replace('\n', ' ').trim().take(24).ifBlank { "İsimsiz" }
        val avatar = j.str("a").take(16); val color = j.optInt("c")
        db.seenUser(from, name, avatar, color, if (type == "pres") p.str("ab").take(120) else null, j.getString("k"), ts)
        db.exec("INSERT OR IGNORE INTO members(room,uid) VALUES(?,?)", room.id, from)
        if (room.kind == "dm" && (room.title != name || room.emoji != avatar)) db.exec("UPDATE rooms SET title=?,emoji=? WHERE id=?", name, avatar, room.id)
        val ref = p.str("r")
        val target = if (ref.isNotEmpty()) db.msg(ref)?.takeIf { it.room == room.id } else null

        when (type) {
            "msg" -> onMsg(room, id, from, name, avatar, color, ts, p, sealed)
            "edit" -> if (target != null && target.uid == from && !target.deleted) db.exec("UPDATE msgs SET body=?,edited=1 WHERE id=?", p.str("x"), ref)
            "del" -> if (target == null) db.exec("INSERT OR IGNORE INTO tomb(id,uid) VALUES(?,?)", ref, from) else if (target.uid == from) wipe(ref)
            "react" -> if (ref.isNotEmpty()) {
                db.react(ref, from, name, p.str("e").take(16), ts)
                if (target != null && target.mine && p.str("e").isNotEmpty() && ts > now() - 60_000) Horn.tap()
            }
            "vote" -> if (ref.isNotEmpty()) db.vote(ref, from, name, p.optInt("o", -1), ts)
            "pin" -> if (ref.isEmpty() || target != null) db.exec("UPDATE rooms SET pin=? WHERE id=?", ref, room.id)
            "room" -> if (room.kind == "group" && ts > room.titleTs && p.str("rt").isNotBlank()) {
                db.exec("UPDATE rooms SET title=?,emoji=?,titleTs=? WHERE id=?", p.str("rt").take(40), p.str("re").take(16), ts, room.id)
                if (p.optInt("ch") == 1) sys(room, "$name odanın adını “${p.str("rt").take(40)}” yaptı", ts, id)
            }
            "hi" -> {
                sys(room, "$name katıldı 👋", ts, id)
                if (room.kind == "group" && ts > now() - 120_000 && db.memberCount(room.id) < 30) io {
                    delay(Random.nextLong(200, 1500)); live(room, "room", jo("rt" to room.title, "re" to room.emoji), true)
                }
            }
            "dm" -> if (p.str("to") == uid) {
                val secret = identity.dmSecret(pk)
                if (db.addRoom("dm", secret, name, avatar, ts - 60_000, from, room.id)) {
                    val r = db.room(Crypto.roomId(secret))!!
                    db.exec("INSERT OR IGNORE INTO members(room,uid) VALUES(?,?)", r.id, from)
                    Net.roomsChanged(); Net.poll(r)
                }
            }
            "rcpt" -> db.mark(room.id, from, p.optLong("dl"), p.optLong("rd"))
            "call" -> if (room.kind == "dm") { Calls.signal(room, id, ts, p); if (p.str("a") != "ring") return }
            "typ" -> {
                val until = now() + 5000
                typing.update { it + (room.id to ((it[room.id] ?: emptyMap()) + (name to until))) }
                online.update { it + (from to now()) }
                scope.launch { delay(5200); typing.update { m -> m + (room.id to (m[room.id] ?: emptyMap()).filterValues { v -> v > now() }) } }
            }
            "pres" -> if (now() - j.getLong("s") < 60_000) {
                val on = p.optInt("on") == 1
                val fresh = !online.value.containsKey(from)
                online.update { if (on) it + (from to now()) else it - from }
                if (on && fresh && foreground && now() - lastPres > 8000) presence(true)
            }
            "sync" -> {
                val req = id; val since = maxOf(p.optLong("since"), now() - 3 * 86400_000L)
                if (ts < now() - 60_000 || db.raws(room.id, since).isEmpty()) return
                syncJobs[req] = now()
                io {
                    delay(Random.nextLong(300, 4000))
                    if (syncJobs.remove(req) == null) return@io
                    live(room, "synced", jo("q" to req), true)
                    var buf = StringBuilder()
                    db.raws(room.id, since).forEach {
                        if (buf.length + it.length > 60_000) { Net.live(room, buf.toString(), true); buf = StringBuilder() }
                        buf.append(it).append('\n')
                    }
                    if (buf.isNotEmpty()) Net.live(room, buf.toString(), true)
                }
            }
            "synced" -> syncJobs.remove(p.str("q"))
            "freq" -> if (target != null && target.mine && target.path.isNotEmpty() && now() - (reup[ref] ?: 0) > 120_000) {
                reup[ref] = now()
                io {
                    val (url, key) = Net.upload(room, File(target.path))
                    val f = JSONObject(target.file.toString()).put("u", url).put("q", key)
                    post(room, "fupd", jo("r" to ref, "f" to f), ref = "")
                }
            }
            "fupd" -> if (target != null && target.uid == from && target.path.isEmpty()) {
                val ex = target.extra.put("f", p.getJSONObject("f"))
                db.exec("UPDATE msgs SET extra=? WHERE id=?", ex.toString(), ref)
                load(target.copy(extra = ex))
            }
        }
        bump()
    }

    private fun onMsg(room: Room, id: String, from: String, name: String, avatar: String, color: Int, ts: Long, p: JSONObject, raw: String) {
        val gone = db.readableDatabase.rawQuery("SELECT 1 FROM tomb WHERE id=? AND uid=?", arrayOf(id, from)).use { it.moveToFirst() }
        if (gone) return
        val old = ts <= room.joined
        val watching = foreground && openRoom == room.id
        val kind = p.str("k").let { if (it in setOf("text", "img", "voice", "file", "poll", "nudge")) it else "text" }
        val m = Msg(id, room.id, from, name, avatar, color, ts, kind, p.str("x").take(6000), p.optJSONObject("e") ?: JSONObject(), St.SENT,
            deleted = false, edited = false, starred = false, path = "", seen = old || watching)
        if (!db.addMsg(m, raw)) return
        typing.update { it + (room.id to ((it[room.id] ?: emptyMap()) - name)) }
        if (room.kind == "group" && room.titleTs == 0L && p.str("rt").isNotBlank())
            db.exec("UPDATE rooms SET title=?,emoji=? WHERE id=?", p.str("rt").take(40), p.str("re").take(16), room.id)
        if (m.file != null && (Prefs.autoLoad || kind == "voice")) load(m)
        receipt(room, watching)
        if (old) return
        if (watching) { if (kind == "nudge") Horn.play(room, true) else Horn.pop() }
        else if (!room.muted) { Notifier.show(room); Horn.play(room, kind == "nudge") }
    }

    /** Yoğun akışta tek bir okundu/iletildi bilgisi yollar. */
    private fun receipt(room: Room, read: Boolean) {
        if (dlvJobs.putIfAbsent(room.id, 1L) != null) return
        io {
            delay(700); dlvJobs.remove(room.id)
            if (db.memberCount(room.id) > 50) return@io
            val last = db.msgs("m.room=? AND m.uid NOT IN (?,'sys') ORDER BY m.ts DESC LIMIT 1", room.id, uid).firstOrNull() ?: return@io
            val rd = read && Prefs.receipts && foreground && openRoom == room.id
            live(room, "rcpt", if (rd) jo("rd" to last.ts) else jo("dl" to last.ts), true)
        }
    }

    fun load(m: Msg) {
        val f = m.file ?: return
        if (m.path.isNotEmpty() || loads.value[m.id] == 1) return
        loads.update { it + (m.id to 1) }
        scope.launch {
            try {
                val url = f.str("u")
                require(url.startsWith("https://ntfy.sh/file/"))
                val ext = f.str("n").substringAfterLast('.', "").filter { it.isLetterOrDigit() }.take(8).ifEmpty { if (m.kind == "img") "jpg" else "bin" }
                val out = mediaFile("${m.id}.$ext")
                out.writeBytes(Crypto.openBytes(Crypto.unb64(f.getString("q")), Net.download(url)))
                db.exec("UPDATE msgs SET path=? WHERE id=?", out.absolutePath, m.id)
                loads.update { it - m.id }
            } catch (e: Net.Gone) {
                loads.update { it + (m.id to 2) }
                db.room(m.room)?.let { post(it, "freq", jo("r" to m.id), ref = "") }
            } catch (e: Exception) {
                Log.w(TAG, "dosya inmedi", e); loads.update { it - m.id }
            }
            bump()
        }
    }

    /** Uzun süre kapalı kaldıysa diğer telefonlardan eksikleri ister. */
    fun onLive() {
        if (!registered) return
        val last = Prefs.sp.getLong("alive", 0L); val n = now()
        Prefs.sp.edit().putLong("alive", n).apply()
        db.rooms().forEach { r ->
            if (r.fresh || (last > 0 && n - last > 11 * 3600_000L)) {
                db.exec("UPDATE rooms SET fresh=0 WHERE id=?", r.id)
                live(r, "sync", jo("since" to if (r.fresh) n - 3 * 86400_000L else last - 60_000), true)
            }
        }
        if (foreground) presence(true)
    }

    fun shareImage(roomId: String, uris: List<Uri>, caption: String = "", reply: Msg? = null, onError: (String) -> Unit = {}) = io {
        uris.take(10).forEachIndexed { i, u ->
            try {
                val (file, w, h) = Media.compress(app, u)
                sendFile(roomId, "img", file, jo("n" to file.name, "m" to "image/jpeg", "w" to w, "h" to h), if (i == 0) caption else "", if (i == 0) reply else null)
            } catch (e: Exception) { Log.w(TAG, "foto", e); onError("Fotoğraf açılamadı") }
        }
    }
}

object BuildInfo {
    const val PAGE = "https://github.com/goreneray573-dotcom/Eray/releases/tag/borazan-son"
    const val DOWNLOAD = "https://github.com/goreneray573-dotcom/Eray/releases/download/borazan-son/Borazan.apk"
}
