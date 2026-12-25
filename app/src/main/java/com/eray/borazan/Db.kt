package com.eray.borazan

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject

data class Room(
    val id: String, val kind: String, val secret: String, val title: String, val emoji: String, val topic: String,
    val joined: Long, val muted: Boolean, val pinned: Boolean, val draft: String, val peer: String, val via: String,
    val pin: String, val invited: Long, val fresh: Boolean, val titleTs: Long,
) {
    val key: ByteArray by lazy { Crypto.roomKey(secret) }
}

data class React(val uid: String, val name: String, val emoji: String)
data class Vote(val uid: String, val name: String, val opt: Int)

data class Msg(
    val id: String, val room: String, val uid: String, val name: String, val avatar: String, val color: Int, val ts: Long,
    val kind: String, val text: String, val extra: JSONObject, val status: Int, val deleted: Boolean, val edited: Boolean,
    val starred: Boolean, val path: String, val seen: Boolean,
    val reacts: List<React> = emptyList(), val votes: List<Vote> = emptyList(),
) {
    val mine get() = uid == Engine.uid
    val file: JSONObject? get() = extra.optJSONObject("f")
    val summary: String get() = when {
        deleted -> "Bu mesaj silindi"
        kind == "img" -> "📷 " + text.ifBlank { "Fotoğraf" }
        kind == "voice" -> "🎤 Sesli mesaj"
        kind == "file" -> "📎 " + (file?.str("n") ?: "Dosya")
        kind == "poll" -> "📊 $text"
        kind == "call" -> "📞 $text"
        kind == "nudge" -> "🎺 Trompet çaldı!"
        else -> text
    }
}

data class User(val uid: String, val name: String, val avatar: String, val color: Int, val about: String, val pk: String, val last: Long, val blocked: Boolean)
data class Out(val seq: Long, val room: String, val data: String, val ref: String, val mq: Boolean, val nt: Boolean, val ts: Long)
data class RoomRow(val room: Room, val last: Msg?, val unread: Int, val color: Int)

object St { const val WAIT = 0; const val SENT = 1; const val UPLOAD = 2; const val FAILED = 3 }

class Db(c: Context) : SQLiteOpenHelper(c, "borazan.db", null, 1) {
    init { setWriteAheadLoggingEnabled(true) }

    override fun onCreate(d: SQLiteDatabase) {
        listOf(
            "CREATE TABLE rooms(id TEXT PRIMARY KEY,kind TEXT,secret TEXT,title TEXT,emoji TEXT,topic TEXT,joined INTEGER,muted INTEGER DEFAULT 0,pinned INTEGER DEFAULT 0,draft TEXT DEFAULT '',peer TEXT DEFAULT '',via TEXT DEFAULT '',pin TEXT DEFAULT '',invited INTEGER DEFAULT 0,fresh INTEGER DEFAULT 1,titleTs INTEGER DEFAULT 0)",
            "CREATE TABLE msgs(id TEXT PRIMARY KEY,room TEXT,uid TEXT,name TEXT,avatar TEXT,color INTEGER,ts INTEGER,kind TEXT,body TEXT,extra TEXT,status INTEGER,deleted INTEGER DEFAULT 0,edited INTEGER DEFAULT 0,starred INTEGER DEFAULT 0,path TEXT DEFAULT '',seen INTEGER DEFAULT 1,raw TEXT DEFAULT '')",
            "CREATE INDEX msgs_room ON msgs(room,ts)",
            "CREATE TABLE reacts(msg TEXT,uid TEXT,name TEXT,emoji TEXT,ts INTEGER,PRIMARY KEY(msg,uid))",
            "CREATE TABLE votes(msg TEXT,uid TEXT,name TEXT,opt INTEGER,ts INTEGER,PRIMARY KEY(msg,uid))",
            "CREATE TABLE users(uid TEXT PRIMARY KEY,name TEXT,avatar TEXT,color INTEGER,about TEXT DEFAULT '',pk TEXT,last INTEGER,blocked INTEGER DEFAULT 0)",
            "CREATE TABLE members(room TEXT,uid TEXT,PRIMARY KEY(room,uid))",
            "CREATE TABLE marks(room TEXT,uid TEXT,dlv INTEGER DEFAULT 0,rd INTEGER DEFAULT 0,PRIMARY KEY(room,uid))",
            "CREATE TABLE tomb(id TEXT,uid TEXT,PRIMARY KEY(id,uid))",
            "CREATE TABLE outbox(seq INTEGER PRIMARY KEY AUTOINCREMENT,room TEXT,data TEXT,ref TEXT,mq INTEGER DEFAULT 0,nt INTEGER DEFAULT 0,ts INTEGER)",
        ).forEach { d.execSQL(it) }
    }

    override fun onUpgrade(d: SQLiteDatabase, a: Int, b: Int) {}

    private inline fun <T> q(sql: String, vararg a: Any, map: (Cursor) -> T): List<T> {
        val out = ArrayList<T>()
        readableDatabase.rawQuery(sql, a.map { it.toString() }.toTypedArray()).use { while (it.moveToNext()) out.add(map(it)) }
        return out
    }
    fun exec(sql: String, vararg a: Any) = writableDatabase.execSQL(sql, a)
    private fun long(sql: String, vararg a: Any): Long = q(sql, *a) { if (it.isNull(0)) 0L else it.getLong(0) }.firstOrNull() ?: 0L

    // Odalar
    private val rc = "id,kind,secret,title,emoji,topic,joined,muted,pinned,draft,peer,via,pin,invited,fresh,titleTs"
    private fun room(c: Cursor) = Room(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5), c.getLong(6),
        c.getInt(7) == 1, c.getInt(8) == 1, c.getString(9), c.getString(10), c.getString(11), c.getString(12), c.getLong(13), c.getInt(14) == 1, c.getLong(15))
    fun rooms() = q("SELECT $rc FROM rooms") { room(it) }
    fun room(id: String) = q("SELECT $rc FROM rooms WHERE id=?", id) { room(it) }.firstOrNull()
    fun roomByTopic(t: String) = q("SELECT $rc FROM rooms WHERE topic=?", t) { room(it) }.firstOrNull()
    fun addRoom(kind: String, secret: String, title: String, emoji: String, joined: Long, peer: String = "", via: String = ""): Boolean =
        writableDatabase.insertWithOnConflict("rooms", null, ContentValues().apply {
            put("id", Crypto.roomId(secret)); put("kind", kind); put("secret", secret); put("title", title); put("emoji", emoji)
            put("topic", Crypto.roomTopic(secret)); put("joined", joined); put("peer", peer); put("via", via)
        }, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    fun dropRoom(id: String) {
        exec("DELETE FROM reacts WHERE msg IN (SELECT id FROM msgs WHERE room=?)", id)
        exec("DELETE FROM votes WHERE msg IN (SELECT id FROM msgs WHERE room=?)", id)
        listOf("msgs", "members", "marks", "outbox").forEach { exec("DELETE FROM $it WHERE room=?", id) }
        exec("DELETE FROM rooms WHERE id=?", id)
    }
    fun roomRows(): List<RoomRow> = rooms().map { r ->
        RoomRow(r, msgs("m.room=? ORDER BY m.ts DESC,m.rowid DESC LIMIT 1", r.id).firstOrNull(),
            long("SELECT COUNT(*) FROM msgs WHERE room=? AND seen=0", r.id).toInt(),
            (if (r.kind == "dm") user(r.peer)?.color else null) ?: r.id.hashCode())
    }.sortedWith(compareByDescending<RoomRow> { it.room.pinned }.thenByDescending { it.last?.ts ?: it.room.joined })

    // Mesajlar
    private val mc = "m.id,m.room,m.uid,m.name,m.avatar,m.color,m.ts,m.kind,m.body,m.extra,m.status,m.deleted,m.edited,m.starred,m.path,m.seen"
    private fun msg(c: Cursor) = Msg(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getInt(5), c.getLong(6),
        c.getString(7), c.getString(8), try { JSONObject(c.getString(9)) } catch (e: Exception) { JSONObject() }, c.getInt(10),
        c.getInt(11) == 1, c.getInt(12) == 1, c.getInt(13) == 1, c.getString(14), c.getInt(15) == 1)
    fun msgs(where: String, vararg a: Any) = q("SELECT $mc FROM msgs m WHERE $where", *a) { msg(it) }
    fun msg(id: String) = msgs("m.id=?", id).firstOrNull()
    fun chat(room: String, limit: Int): List<Msg> {
        val list = msgs("m.room=? ORDER BY m.ts DESC,m.rowid DESC LIMIT ?", room, limit)
        val re = q("SELECT r.msg,r.uid,r.name,r.emoji FROM reacts r JOIN msgs m ON m.id=r.msg WHERE m.room=? AND r.emoji<>'' ORDER BY r.ts", room) {
            it.getString(0) to React(it.getString(1), it.getString(2), it.getString(3)) }.groupBy({ it.first }, { it.second })
        val vo = q("SELECT v.msg,v.uid,v.name,v.opt FROM votes v JOIN msgs m ON m.id=v.msg WHERE m.room=? AND v.opt>=0", room) {
            it.getString(0) to Vote(it.getString(1), it.getString(2), it.getInt(3)) }.groupBy({ it.first }, { it.second })
        return if (re.isEmpty() && vo.isEmpty()) list else list.map { m -> m.copy(reacts = re[m.id] ?: emptyList(), votes = vo[m.id] ?: emptyList()) }
    }
    fun addMsg(m: Msg, raw: String): Boolean = writableDatabase.insertWithOnConflict("msgs", null, ContentValues().apply {
        put("id", m.id); put("room", m.room); put("uid", m.uid); put("name", m.name); put("avatar", m.avatar); put("color", m.color)
        put("ts", m.ts); put("kind", m.kind); put("body", m.text); put("extra", m.extra.toString()); put("status", m.status)
        put("path", m.path); put("seen", if (m.seen) 1 else 0); put("raw", raw)
    }, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    fun raws(room: String, since: Long): List<String> =
        q("SELECT raw FROM (SELECT raw,ts FROM msgs WHERE room=? AND ts>? AND deleted=0 AND raw<>'' ORDER BY ts DESC LIMIT 150) ORDER BY ts", room, since) { it.getString(0) }
    fun unreadMsgs(room: String) = msgs("m.room=? AND m.seen=0 ORDER BY m.ts DESC LIMIT 7", room).reversed()
    fun unreadCount(room: String) = long("SELECT COUNT(*) FROM msgs WHERE room=? AND seen=0", room).toInt()
    fun like(s: String) = "%" + s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"

    fun react(msg: String, uid: String, name: String, emoji: String, ts: Long) {
        if (long("SELECT ts FROM reacts WHERE msg=? AND uid=?", msg, uid) <= ts)
            exec("INSERT OR REPLACE INTO reacts(msg,uid,name,emoji,ts) VALUES(?,?,?,?,?)", msg, uid, name, emoji, ts)
    }
    fun vote(msg: String, uid: String, name: String, opt: Int, ts: Long) {
        if (long("SELECT ts FROM votes WHERE msg=? AND uid=?", msg, uid) <= ts)
            exec("INSERT OR REPLACE INTO votes(msg,uid,name,opt,ts) VALUES(?,?,?,?,?)", msg, uid, name, opt, ts)
    }

    // Kişiler
    private val uc = "u.uid,u.name,u.avatar,u.color,u.about,u.pk,u.last,u.blocked"
    private fun user(c: Cursor) = User(c.getString(0), c.getString(1), c.getString(2), c.getInt(3), c.getString(4), c.getString(5), c.getLong(6), c.getInt(7) == 1)
    fun user(uid: String) = q("SELECT $uc FROM users u WHERE uid=?", uid) { user(it) }.firstOrNull()
    fun members(room: String) = q("SELECT $uc FROM users u JOIN members m ON m.uid=u.uid WHERE m.room=? ORDER BY u.last DESC", room) { user(it) }
    fun people() = q("SELECT $uc FROM users u ORDER BY u.last DESC LIMIT 200") { user(it) }
    fun memberCount(room: String) = long("SELECT COUNT(*) FROM members WHERE room=?", room).toInt()
    fun seenUser(uid: String, name: String, avatar: String, color: Int, about: String?, pk: String, ts: Long) {
        val u = user(uid)
        if (u == null) exec("INSERT OR IGNORE INTO users(uid,name,avatar,color,about,pk,last) VALUES(?,?,?,?,?,?,?)", uid, name, avatar, color, about ?: "", pk, ts)
        else if (ts >= u.last) exec("UPDATE users SET name=?,avatar=?,color=?,about=?,last=? WHERE uid=?", name, avatar, color, about ?: u.about, ts, uid)
    }
    fun mark(room: String, uid: String, dlv: Long, rd: Long) {
        exec("INSERT OR IGNORE INTO marks(room,uid) VALUES(?,?)", room, uid)
        exec("UPDATE marks SET dlv=MAX(dlv,?),rd=MAX(rd,?) WHERE room=? AND uid=?", maxOf(dlv, rd), rd, room, uid)
    }
    /** (iletilen, okunan) en ileri zaman */
    fun marks(room: String): Pair<Long, Long> =
        q("SELECT MAX(dlv),MAX(rd) FROM marks WHERE room=?", room) { (if (it.isNull(0)) 0L else it.getLong(0)) to (if (it.isNull(1)) 0L else it.getLong(1)) }.first()
    fun markList(room: String) = q("SELECT u.name,u.avatar,u.color,k.dlv,k.rd FROM marks k JOIN users u ON u.uid=k.uid WHERE k.room=?", room) {
        MarkRow(it.getString(0), it.getString(1), it.getInt(2), it.getLong(3), it.getLong(4)) }

    // Giden kutusu
    fun enqueue(room: String, data: String, ref: String, now: Boolean = false) =
        exec("INSERT INTO outbox(room,data,ref,ts) VALUES(?,?,?,?)", room, data, ref, System.currentTimeMillis() - (if (now) 1000 else 0))
    fun outbox() = q("SELECT seq,room,data,ref,mq,nt,ts FROM outbox ORDER BY seq LIMIT 300") {
        Out(it.getLong(0), it.getString(1), it.getString(2), it.getString(3), it.getInt(4) == 1, it.getInt(5) == 1, it.getLong(6)) }
    fun sent(seqs: List<Long>, col: String) {
        if (seqs.isEmpty()) return
        val l = seqs.joinToString(",")
        exec("UPDATE outbox SET $col=1 WHERE seq IN ($l)")
        exec("UPDATE msgs SET status=1 WHERE status=0 AND id IN (SELECT ref FROM outbox WHERE seq IN ($l))")
        exec("DELETE FROM outbox WHERE mq=1 AND nt=1")
        exec("DELETE FROM outbox WHERE (mq=1 OR nt=1) AND ts<?", System.currentTimeMillis() - 12 * 3600_000L)
    }
}

data class MarkRow(val name: String, val avatar: String, val color: Int, val dlv: Long, val rd: Long)
