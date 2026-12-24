package com.eray.borazan

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import org.json.JSONObject
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Şifreleme: oda anahtarı AES-256-GCM, kimlik ve imza EC P-256. */
object Crypto {
    private val rnd = SecureRandom()
    private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

    fun sha(s: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(s)
    fun sha(s: String) = sha(s.toByteArray())
    fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(Locale.ROOT, it) }
    fun b64(b: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(b)
    fun unb64(s: String): ByteArray = Base64.getUrlDecoder().decode(s)
    fun random(n: Int) = ByteArray(n).also { rnd.nextBytes(it) }
    fun newId() = hex(random(8))

    fun newCode(): String = (1..16).map { ALPHABET[rnd.nextInt(ALPHABET.length)] }.joinToString("").chunked(4).joinToString("-")

    /** Yapıştırılan davet metninin içinden oda kodunu bulur. */
    fun findCode(text: String): String? {
        val up = text.uppercase(Locale.ROOT)
        Regex("[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}").find(up)?.let { return it.value }
        val raw = up.filter { it in ALPHABET }
        return if (raw.length == 16 && up.trim().none { it.isLetterOrDigit() && it !in ALPHABET }) raw.chunked(4).joinToString("-") else null
    }

    fun roomKey(secret: String) = sha("borazan|key|$secret")
    fun roomTopic(secret: String) = "brz" + hex(sha("borazan|topic|$secret")).take(32)
    fun roomId(secret: String) = hex(sha("borazan|id|$secret")).take(16)

    fun sealBytes(key: ByteArray, plain: ByteArray): ByteArray {
        val iv = random(12)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        return iv + c.doFinal(plain)
    }

    fun openBytes(key: ByteArray, data: ByteArray): ByteArray {
        require(data.size > 28)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, data, 0, 12))
        return c.doFinal(data, 12, data.size - 12)
    }

    fun newKeys(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    fun pub(b: ByteArray): PublicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(b))
    fun uidOf(pub: ByteArray) = hex(sha(pub)).take(16)

    fun verify(pub: ByteArray, data: ByteArray, sig: ByteArray): Boolean = try {
        Signature.getInstance("SHA256withECDSA").run { initVerify(pub(pub)); update(data); verify(sig) }
    } catch (e: Exception) { false }
}

/** Bu cihazın kimliği. */
class Identity(val pub: ByteArray, private val priv: ByteArray) {
    val uid = Crypto.uidOf(pub)
    private val key by lazy { KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(priv)) }

    fun sign(data: ByteArray): ByteArray = Signature.getInstance("SHA256withECDSA").run { initSign(key); update(data); sign() }

    /** İki kişiye özel sohbet anahtarı: yalnızca iki taraf hesaplayabilir. */
    fun dmSecret(otherPub: ByteArray): String {
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(key); ka.doPhase(Crypto.pub(otherPub), true)
        val ids = listOf(uid, Crypto.uidOf(otherPub)).sorted().joinToString("|")
        return Crypto.hex(Crypto.sha("borazan|dm|" + Crypto.hex(ka.generateSecret()) + "|" + ids))
    }

    companion object {
        fun load(sp: SharedPreferences): Identity {
            val a = sp.getString("pub", null); val b = sp.getString("priv", null)
            if (a != null && b != null) return Identity(Crypto.unb64(a), Crypto.unb64(b))
            val k = Crypto.newKeys()
            sp.edit().putString("pub", Crypto.b64(k.public.encoded)).putString("priv", Crypto.b64(k.private.encoded)).commit()
            return Identity(k.public.encoded, k.private.encoded)
        }
    }
}

/** Compose tarafından izlenebilen kalıcı ayarlar. */
object Prefs {
    lateinit var sp: SharedPreferences
    fun init(c: Context) { sp = c.getSharedPreferences("borazan", Context.MODE_PRIVATE) }

    private abstract class P<T> : ReadWriteProperty<Any?, T> {
        private var st: MutableState<T>? = null
        abstract fun read(): T
        abstract fun write(v: T)
        private fun state(): MutableState<T> = synchronized(this) { st ?: mutableStateOf(read()).also { st = it } }
        override fun getValue(thisRef: Any?, property: KProperty<*>): T = state().value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) { state().value = value; write(value) }
    }
    private fun int(k: String, d: Int): ReadWriteProperty<Any?, Int> = object : P<Int>() {
        override fun read() = sp.getInt(k, d)
        override fun write(v: Int) { sp.edit().putInt(k, v).apply() }
    }
    private fun bool(k: String, d: Boolean): ReadWriteProperty<Any?, Boolean> = object : P<Boolean>() {
        override fun read() = sp.getBoolean(k, d)
        override fun write(v: Boolean) { sp.edit().putBoolean(k, v).apply() }
    }
    private fun str(k: String, d: String): ReadWriteProperty<Any?, String> = object : P<String>() {
        override fun read() = sp.getString(k, d) ?: d
        override fun write(v: String) { sp.edit().putString(k, v).apply() }
    }

    var name by str("name", "")
    var avatar by str("avatar", "🎺")
    var color by int("color", 0)
    var about by str("about", "Merhaba, Borazan'dayım!")

    var theme by int("theme", 0)
    var accent by int("accent", 0)
    var wallpaper by int("wallpaper", 0)
    var textSize by int("textSize", 1)

    var horn by bool("horn", true)
    var hornMax by bool("hornMax", true)
    var tune by int("tune", 0)
    var vibrate by bool("vibrate", true)
    var quiet by bool("quiet", false)
    var quietFrom by int("quietFrom", 23)
    var quietTo by int("quietTo", 7)
    var preview by bool("preview", true)
    var chatSounds by bool("chatSounds", true)
    var receipts by bool("receipts", true)
    var autoLoad by bool("autoLoad", true)
    var setupDone by bool("setupDone", false)
}

fun JSONObject.str(k: String): String = if (isNull(k)) "" else optString(k, "")
fun jo(vararg p: Pair<String, Any?>) = JSONObject().apply { p.forEach { (k, v) -> if (v != null) put(k, v) } }
/** UTF-8 bayt sınırına göre, harfi/emojiyi bölmeden parçalar. */
fun splitText(s: String, maxBytes: Int = 1900): List<String> {
    if (s.toByteArray().size <= maxBytes) return listOf(s)
    val out = ArrayList<String>(); var start = 0; var bytes = 0; var i = 0; var lastSpace = -1
    while (i < s.length) {
        val cp = s.codePointAt(i); val n = Character.charCount(cp)
        val b = when { cp < 0x80 -> 1; cp < 0x800 -> 2; cp < 0x10000 -> 3; else -> 4 }
        if (bytes + b > maxBytes) {
            val cut = if (lastSpace > start + (i - start) / 2) lastSpace else i
            out.add(s.substring(start, cut)); start = cut; i = cut; bytes = 0; lastSpace = -1; continue
        }
        bytes += b; i += n
        if (Character.isWhitespace(cp)) lastSpace = i
    }
    if (start < s.length) out.add(s.substring(start))
    return out.filter { it.isNotBlank() }
}
