package com.eray.borazan

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

private val rich = Regex("(https?://[^\\s<>\"]+)|(?<![\\p{L}\\d*])\\*([^*\\n]+)\\*(?![\\p{L}\\d*])|(?<![\\p{L}\\d_/])_([^_\\n]+)_(?![\\p{L}\\d_])|(?<![\\p{L}\\d~])~([^~\\n]+)~(?![\\p{L}\\d~])")

/** *kalın*, _eğik_, ~üstü çizili~ ve bağlantılar */
fun richText(s: String, onLink: (String) -> Unit): AnnotatedString = buildAnnotatedString {
    var i = 0
    rich.findAll(s).forEach { m ->
        append(s.substring(i, m.range.first)); i = m.range.last + 1
        val (url, b, it, st) = m.destructured
        when {
            url.isNotEmpty() -> {
                val u = url.trimEnd('.', ',', ')', '!', '?', ';', ':')
                withLink(LinkAnnotation.Url(u, TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))) { onLink(u) }) { append(u) }; append(url.drop(u.length))
            }
            b.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(b) }
            it.isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(it) }
            else -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(st) }
        }
    }
    append(s.substring(i))
}

/** Yalnızca emojiden oluşan kısa mesajlar büyük gösterilir. */
fun bigEmoji(s: String): Boolean {
    val t = s.trim(); if (t.isEmpty() || t.length > 24) return false
    var i = 0; var n = 0
    while (i < t.length) {
        val cp = t.codePointAt(i); i += Character.charCount(cp)
        if (cp == 0x200D || cp == 0xFE0F || cp in 0x1F3FB..0x1F3FF || cp == 0x20) continue
        if (!(cp in 0x1F000..0x1FAFF || cp in 0x2600..0x27BF || cp in 0x2B00..0x2BFF || cp == 0x2764)) return false
        n++
    }
    return n in 1..6
}

@Composable fun Wall(modifier: Modifier = Modifier) {
    val look = LocalLook.current
    when (Prefs.wallpaper) {
        0 -> Canvas(modifier.background(look.wall)) {
            val ink = if (look.dark) Color.White.copy(alpha = .035f) else Color(0xFF5B35B3).copy(alpha = .055f)
            val g = 74.dp.toPx(); var y = -g / 2; var r = 0
            while (y < size.height + g) {
                var x = if (r % 2 == 0) 0f else g / 2; var k = r
                while (x < size.width + g) {
                    val u = g / 74
                    when (k % 3) {
                        0 -> { drawCircle(ink, 5 * u, Offset(x, y + 12 * u)); drawLine(ink, Offset(x + 4 * u, y + 12 * u), Offset(x + 4 * u, y - 8 * u), 2.4f * u); drawLine(ink, Offset(x + 4 * u, y - 8 * u), Offset(x + 12 * u, y - 3 * u), 3.4f * u) }
                        1 -> drawCircle(ink, 3 * u, Offset(x, y))
                        else -> for (a in 0..2) drawArc(ink, -40f, 80f, false, Offset(x - (6 + a * 6) * u, y - (6 + a * 6) * u), Size((12 + a * 12) * u, (12 + a * 12) * u), style = androidx.compose.ui.graphics.drawscope.Stroke(2.2f * u))
                    }
                    x += g; k++
                }
                y += g * .8f; r++
            }
        }
        1 -> Box(modifier.background(look.wall).background(Brush.verticalGradient(listOf(look.accent.b.copy(alpha = if (look.dark) .16f else .22f), Color.Transparent, Color(0xFF6D45C9).copy(alpha = .14f)))))
        else -> Box(modifier.background(look.wall))
    }
}

private val quick = listOf("❤️", "😂", "👍", "😮", "😢", "🔥", "🎺")

@Composable fun ChatScreen(roomId: String) {
    val c = LocalContext.current; val look = LocalLook.current; val scope = rememberCoroutineScope(); val kb = LocalSoftwareKeyboardController.current
    var limit by remember { mutableIntStateOf(60) }
    val room by live<Room?>(null, roomId) { Engine.db.room(roomId) }
    val msgs by live<List<Msg>?>(null, roomId, limit) { Engine.db.chat(roomId, limit) }
    val marks by live(0L to 0L, roomId) { Engine.db.marks(roomId) }
    val members by live(0, roomId) { Engine.db.memberCount(roomId) }
    val pinned by live<Msg?>(null, room?.pin) { room?.pin?.takeIf { it.isNotEmpty() }?.let { Engine.db.msg(it) } }
    val typing by Engine.typing.collectAsState(); val on = onlineSet()
    val list = rememberLazyListState()
    var field by remember { mutableStateOf(TextFieldValue("")) }
    var reply by remember { mutableStateOf<Msg?>(null) }; var editing by remember { mutableStateOf<Msg?>(null) }
    var actions by remember { mutableStateOf<Msg?>(null) }; var person by remember { mutableStateOf<User?>(null) }
    var forward by remember { mutableStateOf<Msg?>(null) }; var info by remember { mutableStateOf<Msg?>(null) }
    var emoji by remember { mutableStateOf(false) }; var attach by remember { mutableStateOf(false) }; var poll by remember { mutableStateOf(false) }
    var reactMore by remember { mutableStateOf<Msg?>(null) }; var flash by remember { mutableStateOf<String?>(null) }
    val firstUnread = remember { mutableStateOf<String?>(null) }

    DisposableEffect(roomId) {
        Engine.openRoom = roomId; Notifier.clear(roomId); Horn.stop()
        onDispose { if (Engine.openRoom == roomId) Engine.openRoom = null; if (editing == null) Engine.draft(roomId, field.text); Recorder.cancel(); Player.stop() }
    }
    LaunchedEffect(roomId) {
        withContext(Dispatchers.IO) { Engine.db.unreadMsgs(roomId).firstOrNull()?.let { firstUnread.value = it.id }; Engine.db.room(roomId)?.draft }?.takeIf { it.isNotBlank() }?.let { field = TextFieldValue(it, TextRange(it.length)) }
        Engine.markRead(roomId)
    }
    val newest = msgs?.firstOrNull()?.id
    LaunchedEffect(newest) { if (newest != null && (list.firstVisibleItemIndex <= 2 || msgs?.firstOrNull()?.mine == true)) list.animateScrollToItem(0) }
    LaunchedEffect(list) { snapshotFlow { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { if (it >= limit - 12 && (msgs?.size ?: 0) >= limit) limit += 60 } }
    LaunchedEffect(field.text) { if (field.text.isNotBlank() && editing == null) { Engine.typing(roomId); delay(3500) } }
    BackHandler(emoji) { emoji = false }

    fun jump(id: String) {
        val i = msgs?.indexOfFirst { it.id == id } ?: -1
        if (i >= 0) scope.launch { list.animateScrollToItem(i); flash = id; delay(900); flash = null } else toast(c, "Mesaj çok eskide kaldı")
    }
    fun submit() {
        val t = field.text; if (t.isBlank()) return
        val e = editing; val r = reply
        if (e != null) { Engine.edit(e, t); editing = null } else { Engine.io { Engine.sendText(roomId, t, r) }; Horn.sent() }
        field = TextFieldValue(""); reply = null; Engine.draft(roomId, "")
    }

    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { u ->
        if (u.isNotEmpty()) { Engine.shareImage(roomId, u, field.text, reply) { e -> scope.launch { toast(c, e) } }; field = TextFieldValue(""); reply = null }
    }
    val camUri = remember { Media.uri(c, File(File(c.cacheDir, "cam").apply { mkdirs() }, "foto.jpg")) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) Engine.shareImage(roomId, listOf(camUri), "", reply) { e -> scope.launch { toast(c, e) } } }
    val doc = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u -> if (u != null) sendDoc(c, roomId, u) { e -> scope.launch { toast(c, e) } } }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) { if (!Recorder.start(c)) toast(c, "Mikrofon açılamadı") } else toast(c, "Sesli mesaj için mikrofon izni gerekli") }

    val call = rememberCaller()
    val r = room
    Box(Modifier.fillMaxSize()) {
        Wall(Modifier.matchParentSize())
        Column(Modifier.fillMaxSize()) {
            // Üst çubuk
            Surface(color = MaterialTheme.colorScheme.background) {
                Row(Modifier.fillMaxWidth().statusBarsPadding().height(62.dp).padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ Nav.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Geri") }
                    val peer by live<User?>(null, r?.peer) { r?.peer?.takeIf { it.isNotEmpty() }?.let { Engine.db.user(it) } }
                    if (r != null) Row(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable { Nav.go(Screen.Info(roomId)) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Face(r.emoji, peer?.color ?: r.id.hashCode(), 42.dp, online = r.kind == "dm" && r.peer in on)
                        Column(Modifier.padding(start = 11.dp)) {
                            Text(r.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val ty = typing[roomId]?.keys.orEmpty()
                            val here by live(0, roomId, on) { if (on.isEmpty()) 0 else Engine.db.members(roomId).count { it.uid in on } }
                            val sub = when {
                                ty.size == 1 -> if (r.kind == "dm") "yazıyor…" else "${ty.first()} yazıyor…"
                                ty.size > 1 -> "${ty.size} kişi yazıyor…"
                                r.kind == "dm" -> if (r.peer in on) "çevrimiçi" else peer?.let { lastSeen(it.last) } ?: ""
                                else -> "${members + 1} kişi" + if (here > 0) " · $here çevrimiçi" else ""
                            }
                            Text(sub, style = MaterialTheme.typography.bodySmall, color = if (ty.isNotEmpty()) MaterialTheme.colorScheme.primary else look.dim, maxLines = 1)
                        }
                    }
                    if (r != null) IconButton({ if (!Engine.sendNudge(roomId)) toast(c, "Biraz bekle, trompetçi nefesleniyor") else { Horn.sent() } }) { Text("🎺", fontSize = 22.sp, modifier = Modifier.semantics { contentDescription = "Trompet çal" }) }
                    if (r?.kind == "dm") IconButton({ call(roomId) }) { Icon(Icons.Rounded.Call, "Sesli ara") }
                    if (r?.kind == "group") IconButton({ shareText(c, Engine.inviteText(r)) }) { Icon(Icons.Rounded.PersonAdd, "Davet et") }
                }
            }
            pinned?.takeIf { !it.deleted }?.let { p ->
                Surface(Modifier.fillMaxWidth().clickable { jump(p.id) }, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.PushPin, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        Text("${p.name}: ${p.summary}".replace('\n', ' '), Modifier.weight(1f).padding(horizontal = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        IconButton({ r?.let { Engine.pin(it, "") } }) { Icon(Icons.Rounded.Close, "Sabitlemeyi kaldır", Modifier.size(18.dp)) }
                    }
                }
            }
            // Mesajlar
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val l = msgs
                if (l != null && l.none { it.kind != "sys" }) Column(Modifier.align(Alignment.Center).padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("🎺", fontSize = 54.sp)
                    Text(if (r?.kind == "group") "Oda hazır. Arkadaşlarını çağır!" else "İlk mesajı sen at!", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleLarge)
                    if (r?.kind == "group") Button({ shareText(c, Engine.inviteText(r)) }, Modifier.padding(top = 14.dp)) { Text("Davet gönder") }
                }
                LazyColumn(Modifier.fillMaxSize(), state = list, reverseLayout = true, contentPadding = PaddingValues(10.dp, 10.dp)) {
                    itemsIndexed(l ?: emptyList(), key = { _, m -> m.id }, contentType = { _, m -> m.kind }) { i, m ->
                        val prev = l?.getOrNull(i + 1)
                        Column(Modifier.animateItem()) {
                            if (prev == null || dayKey(prev.ts) != dayKey(m.ts)) Chip(dayName(m.ts))
                            if (m.id == firstUnread.value) Chip("Okunmamış mesajlar", true)
                            if (m.kind == "sys") Chip(m.text)
                            else MessageRow(m, r?.kind ?: "", marks, flash == m.id, onLong = { kb?.hide(); actions = m }, onReply = { reply = m; editing = null },
                                onFace = { scope.launch { person = withContext(Dispatchers.IO) { Engine.db.user(m.uid) } } }, onJump = { jump(it) }, onCall = { call(roomId) })
                        }
                    }
                }
                val far by remember { derivedStateOf { list.firstVisibleItemIndex > 4 } }
                androidx.compose.animation.AnimatedVisibility(far, Modifier.align(Alignment.BottomEnd).padding(14.dp), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                    SmallFloatingActionButton({ scope.launch { list.scrollToItem(0) } }, shape = CircleShape, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) { Icon(Icons.Rounded.KeyboardArrowDown, "En alta in") }
                }
            }
            // Yazma alanı
            Composer(field, { field = it }, reply, editing, { reply = null; if (editing != null) { editing = null; field = TextFieldValue("") } }, emoji, { emoji = it }, { attach = true }, { submit() },
                onMic = { if (ContextCompat.checkSelfPermission(c, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) { if (!Recorder.start(c)) toast(c, "Mikrofon açılamadı") } else mic.launch(Manifest.permission.RECORD_AUDIO) },
                onVoice = { if (!Recorder.send(roomId, reply)) toast(c, "Kayıt çok kısa") else { reply = null; Horn.sent() } })
        }
    }

    if (attach) Sheet({ attach = false }) {
        FlowRow(Modifier.fillMaxWidth().padding(20.dp, 6.dp), horizontalArrangement = Arrangement.SpaceEvenly, maxItemsInEachRow = 4) {
            Tile(Icons.Rounded.Image, "Fotoğraf", 1) { attach = false; photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            Tile(Icons.Rounded.PhotoCamera, "Kamera", 2) { attach = false; try { camera.launch(camUri) } catch (e: Exception) { toast(c, "Kamera uygulaması yok") } }
            Tile(Icons.AutoMirrored.Rounded.InsertDriveFile, "Dosya", 4) { attach = false; try { doc.launch("*/*") } catch (e: Exception) { toast(c, "Dosya seçici yok") } }
            Tile(Icons.Rounded.BarChart, "Anket", 3) { attach = false; poll = true }
        }
        Text("Dosyalar en fazla 2 MB olabilir. Fotoğraflar kendiliğinden küçültülür.", Modifier.padding(24.dp, 10.dp), style = MaterialTheme.typography.bodySmall, color = look.dim)
    }
    if (poll) PollDialog({ poll = false }) { q, o -> Engine.io { Engine.sendPoll(roomId, q, o) } }
    actions?.let { m ->
        Sheet({ actions = null }) {
            if (!m.deleted) Row(Modifier.fillMaxWidth().padding(12.dp, 0.dp, 12.dp, 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                quick.forEach { e ->
                    val sel = m.reacts.any { it.uid == Engine.uid && it.emoji == e }
                    Box(Modifier.size(43.dp).clip(CircleShape).background(if (sel) MaterialTheme.colorScheme.primaryContainer else Color.Transparent).clickable { Engine.react(m, e); actions = null }, Alignment.Center) { Text(e, fontSize = 25.sp) }
                }
                IconButton({ reactMore = m; actions = null }) { Icon(Icons.Rounded.Add, "Başka tepki") }
            }
            if (!m.deleted) {
                MenuLine(Icons.AutoMirrored.Rounded.Reply, "Yanıtla") { reply = m; editing = null; actions = null }
                if (m.text.isNotBlank() && m.kind != "call") MenuLine(Icons.Rounded.ContentCopy, "Kopyala") { c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("mesaj", m.text)); actions = null }
                if (m.kind == "text" || m.path.isNotEmpty()) MenuLine(Icons.Rounded.Shortcut, "İlet") { forward = m; actions = null }
                if (m.kind == "img" && m.path.isNotEmpty()) MenuLine(Icons.Rounded.Download, "Galeriye kaydet") { val ok = Media.saveImage(c, m.path); if (ok) toast(c, "Galeriye kaydedildi") else Media.shareFile(c, m); actions = null }
                if (m.kind == "file" && m.path.isNotEmpty()) MenuLine(Icons.Rounded.Share, "Başka uygulamayla paylaş") { Media.shareFile(c, m); actions = null }
                MenuLine(if (m.starred) Icons.Rounded.StarOutline else Icons.Rounded.Star, if (m.starred) "Yıldızı kaldır" else "Yıldızla") { Engine.star(m); actions = null }
                r?.let { rr -> MenuLine(Icons.Rounded.PushPin, if (rr.pin == m.id) "Sabitlemeyi kaldır" else "Üste sabitle") { Engine.pin(rr, if (rr.pin == m.id) "" else m.id); actions = null } }
                if (m.mine && m.kind == "text") MenuLine(Icons.Rounded.Edit, "Düzenle") { editing = m; reply = null; field = TextFieldValue(m.text, TextRange(m.text.length)); actions = null }
                if (m.mine && m.kind != "call") MenuLine(Icons.Rounded.Info, "Kimler gördü?") { info = m; actions = null }
                if (m.mine) MenuLine(Icons.Rounded.DeleteForever, "Herkesten sil", danger = true) { Engine.deleteForAll(m); actions = null }
            }
            MenuLine(Icons.Rounded.Delete, "Benden sil", danger = true) { Engine.deleteForMe(m); actions = null }
        }
    }
    reactMore?.let { m -> Sheet({ reactMore = null }) { EmojiGrid(Modifier.height(360.dp)) { Engine.react(m, it); reactMore = null } } }
    forward?.let { m ->
        val rooms by live(emptyList<RoomRow>()) { Engine.db.roomRows() }
        Sheet({ forward = null }) {
            Text("Kime iletilsin?", Modifier.padding(24.dp, 4.dp, 24.dp, 10.dp), style = MaterialTheme.typography.titleLarge)
            rooms.forEach { rr -> Row(Modifier.fillMaxWidth().clickable { Engine.forward(m, rr.room.id); forward = null; toast(c, "İletildi") }.padding(24.dp, 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Face(rr.room.emoji, rr.color, 42.dp); Text(rr.room.title, Modifier.padding(start = 14.dp), style = MaterialTheme.typography.titleMedium) } }
        }
    }
    info?.let { m ->
        val who by live(emptyList<MarkRow>(), m.id) { Engine.db.markList(roomId).filter { it.dlv >= m.ts }.sortedByDescending { it.rd >= m.ts } }
        Sheet({ info = null }) {
            Text("Kimler gördü?", Modifier.padding(24.dp, 4.dp, 24.dp, 10.dp), style = MaterialTheme.typography.titleLarge)
            if (who.isEmpty()) Text("Henüz kimseye ulaşmadı.", Modifier.padding(24.dp, 8.dp), color = look.dim)
            who.forEach { w -> Row(Modifier.fillMaxWidth().padding(24.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Face(w.avatar, w.color, 38.dp); Text(w.name, Modifier.weight(1f).padding(start = 14.dp), style = MaterialTheme.typography.titleMedium)
                Text(if (w.rd >= m.ts) "Okudu" else "Ulaştı", color = look.dim, style = MaterialTheme.typography.bodySmall) } }
        }
    }
    person?.let { PersonSheet(it, it.uid in on, roomId) { person = null } }
}

private fun sendDoc(c: Context, room: String, u: Uri, err: (String) -> Unit) = Engine.io {
    try {
        val (n, s) = Media.nameSize(c, u)
        if (s > 1_990_000) { err("Dosya 2 MB'tan büyük"); return@io }
        val f = Engine.mediaFile(Crypto.newId() + "." + n.substringAfterLast('.', "bin").filter { it.isLetterOrDigit() }.take(8).ifEmpty { "bin" })
        var total = 0L; var big = false
        c.contentResolver.openInputStream(u)!!.use { i -> f.outputStream().use { o -> val b = ByteArray(65536); while (true) { val k = i.read(b); if (k < 0) break; total += k; if (total > 1_990_000) { big = true; break }; o.write(b, 0, k) } } }
        if (big) { f.delete(); err("Dosya 2 MB'tan büyük"); return@io }
        Engine.sendFile(room, "file", f, jo("n" to n.take(120), "m" to (c.contentResolver.getType(u) ?: "application/octet-stream")))
    } catch (e: Exception) { err("Dosya açılamadı") }
}

@Composable private fun Tile(icon: ImageVector, text: String, color: Int, onClick: () -> Unit) {
    val (a, b) = AvatarColors[color]
    Column(Modifier.clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(60.dp).clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(listOf(Color(a), Color(b)))), Alignment.Center) { Icon(icon, null, tint = Color(0xFF1C1230), modifier = Modifier.size(28.dp)) }
        Text(text, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable private fun Chip(t: String, strong: Boolean = false) = Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), Alignment.Center) {
    Text(t, Modifier.clip(RoundedCornerShape(12.dp)).background(if (strong) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = .92f)).padding(12.dp, 5.dp),
        style = MaterialTheme.typography.labelMedium, color = if (strong) MaterialTheme.colorScheme.primary else LocalLook.current.dim)
}

@Composable private fun MessageRow(m: Msg, roomKind: String, marks: Pair<Long, Long>, flash: Boolean, onLong: () -> Unit, onReply: () -> Unit, onFace: () -> Unit, onJump: (String) -> Unit, onCall: () -> Unit) {
    val look = LocalLook.current; val c = LocalContext.current; val hap = LocalHapticFeedback.current; val scope = rememberCoroutineScope()
    val links = LocalUriHandler.current; val down = remember { longArrayOf(0L) }; val long by rememberUpdatedState(onLong)
    val dx = remember { Animatable(0f) }; val lim = with(LocalDensity.current) { 64.dp.toPx() }
    val fg = if (m.mine) look.accent.on else MaterialTheme.colorScheme.onSurface
    val dim = if (m.mine) look.accent.on.copy(alpha = .78f) else look.dim
    val hl by animateFloatAsState(if (flash) .22f else 0f, label = "vurgu")
    val drag = rememberDraggableState { d -> scope.launch { val o = dx.value; val n = (o + d * .6f).coerceIn(0f, lim); if (o < lim * .8f && n >= lim * .8f) hap.performHapticFeedback(HapticFeedbackType.LongPress); dx.snapTo(n) } }
    val dragMod = if (m.deleted) Modifier else Modifier.draggable(drag, Orientation.Horizontal, onDragStopped = { if (dx.value >= lim * .8f) onReply(); dx.animateTo(0f) })
    Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary.copy(alpha = hl), RoundedCornerShape(16.dp)).then(dragMod)) {
        if (dx.value > 4f) Icon(Icons.AutoMirrored.Rounded.Reply, null, Modifier.align(Alignment.CenterStart).padding(start = 6.dp).scale((dx.value / lim).coerceIn(0f, 1f)), tint = MaterialTheme.colorScheme.primary)
        Row(Modifier.fillMaxWidth().offset { androidx.compose.ui.unit.IntOffset(dx.value.roundToInt(), 0) }.padding(vertical = 3.dp), horizontalArrangement = if (m.mine) Arrangement.End else Arrangement.Start, verticalAlignment = Alignment.Bottom) {
            if (!m.mine) Face(m.avatar, m.color, 32.dp, Modifier.clip(CircleShape).clickable(onClick = onFace))
            Column(Modifier.padding(start = if (m.mine) 52.dp else 7.dp, end = if (m.mine) 2.dp else 44.dp), horizontalAlignment = if (m.mine) Alignment.End else Alignment.Start) {
                Text(m.name, Modifier.padding(10.dp, 1.dp), style = MaterialTheme.typography.labelSmall, color = look.nameColor(m.color), maxLines = 1)
                val big = m.kind == "text" && !m.deleted && !m.extra.has("r") && bigEmoji(m.text)
                val shape = RoundedCornerShape(20.dp, 20.dp, if (m.mine) 6.dp else 20.dp, if (m.mine) 20.dp else 6.dp)
                val bg = when { big -> Modifier; m.mine && !m.deleted -> Modifier.background(look.mine); m.deleted -> Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh); else -> Modifier.background(look.other) }
                Column(Modifier.clip(shape).then(bg).pointerInput(Unit) { awaitPointerEventScope { while (true) if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) down[0] = android.os.SystemClock.uptimeMillis() } }.combinedClickable(onLongClick = { hap.performHapticFeedback(HapticFeedbackType.LongPress); onLong() }, onDoubleClick = { if (!m.deleted) Engine.react(m, "❤️") }) {
                    when (m.kind) { "img" -> if (m.path.isNotEmpty()) Nav.go(Screen.Photo(m.id)) else Engine.load(m)
                        "call" -> onCall()
                        "file" -> if (m.path.isEmpty()) Engine.load(m) else if (!Media.openFile(c, m)) toast(c, "Bu dosyayı açacak uygulama yok")
                        else -> if (m.status == St.FAILED) Engine.retry(m) }
                }.width(IntrinsicSize.Max).widthIn(min = 76.dp)) {
                    if (m.extra.has("fw")) Row(Modifier.padding(12.dp, 7.dp, 12.dp, 0.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.Shortcut, null, Modifier.size(14.dp), tint = dim); Text(" İletildi", style = MaterialTheme.typography.labelSmall, color = dim) }
                    m.extra.optJSONObject("r")?.let { q ->
                        Row(Modifier.padding(6.dp, 6.dp, 6.dp, 0.dp).fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(14.dp)).background(if (m.mine) Color.Black.copy(alpha = .1f) else MaterialTheme.colorScheme.primary.copy(alpha = .1f)).clickable { onJump(q.str("id")) }) {
                            Box(Modifier.width(4.dp).fillMaxHeight().background(if (m.mine) look.accent.on.copy(alpha = .6f) else MaterialTheme.colorScheme.primary))
                            Column(Modifier.padding(9.dp, 6.dp)) {
                                Text(q.str("n"), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = fg, maxLines = 1)
                                Text(q.str("x").replace('\n', ' '), style = MaterialTheme.typography.bodySmall, color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    val size = listOf(14, 16, 18, 21)[Prefs.textSize.coerceIn(0, 3)]
                    when {
                        m.deleted -> Text("🚫 Bu mesaj silindi", Modifier.padding(13.dp, 9.dp, 13.dp, 0.dp), color = look.dim, fontStyle = FontStyle.Italic, style = MaterialTheme.typography.bodyMedium)
                        m.kind == "img" -> ImageBody(m)
                        m.kind == "voice" -> VoiceBody(m, fg)
                        m.kind == "file" -> FileBody(m, fg, dim)
                        m.kind == "poll" -> PollBody(m, fg, dim)
                        m.kind == "nudge" -> Row(Modifier.padding(14.dp, 10.dp, 14.dp, 0.dp), verticalAlignment = Alignment.CenterVertically) { Text("🎺", fontSize = 30.sp); Text("Trompet çaldı!", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium, color = fg) }
                        m.kind == "call" -> Row(Modifier.padding(10.dp, 10.dp, 16.dp, 0.dp), verticalAlignment = Alignment.CenterVertically) {
                            val lost = !m.mine && m.text.startsWith("Cevapsız")
                            Box(Modifier.size(42.dp).clip(CircleShape).background(fg.copy(alpha = .12f)), Alignment.Center) { Icon(if (lost) Icons.Rounded.PhoneMissed else Icons.Rounded.Call, null, tint = if (lost) MaterialTheme.colorScheme.error else fg) }
                            Column(Modifier.padding(start = 11.dp)) { Text(m.text, style = MaterialTheme.typography.titleSmall, color = fg); Text("Aramak için dokun", style = MaterialTheme.typography.bodySmall, color = dim) }
                        }
                        big -> Text(m.text.trim(), Modifier.padding(6.dp, 2.dp), fontSize = 46.sp, lineHeight = 56.sp)
                    }
                    if (!m.deleted && !big && m.text.isNotBlank() && m.kind != "poll" && m.kind != "call") Text(remember(m.text) { richText(m.text) { u -> if (android.os.SystemClock.uptimeMillis() - down[0] < 400) try { links.openUri(u) } catch (e: Exception) { } else long() } }, Modifier.padding(13.dp, 8.dp, 13.dp, 0.dp), color = fg, fontSize = size.sp, lineHeight = (size * 1.35f).sp)
                    Row(Modifier.align(Alignment.End).padding(12.dp, 1.dp, 11.dp, 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        val d2 = if (big) look.dim else dim
                        if (m.starred) Icon(Icons.Rounded.Star, "Yıldızlı", Modifier.padding(end = 3.dp).size(12.dp), tint = d2)
                        Text((if (m.edited && !m.deleted) "düzenlendi " else "") + hhmm(m.ts), fontSize = 11.sp, lineHeight = 13.sp, color = d2)
                        if (m.mine && !m.deleted && m.kind != "call") {
                            val (ic, desc) = when { m.status == St.FAILED -> Icons.Rounded.ErrorOutline to "Gönderilemedi"; m.status != St.SENT -> Icons.Rounded.Schedule to "Bekliyor"
                                marks.first >= m.ts -> Icons.Rounded.DoneAll to (if (marks.second >= m.ts) "Okundu" else "Ulaştı"); else -> Icons.Rounded.Done to "Gönderildi" }
                            Icon(ic, desc, Modifier.padding(start = 4.dp).size(16.dp), tint = if (m.status == St.SENT && marks.second >= m.ts) (if (big) Color(0xFF3B7DE0) else Color(0xFF0B4FBF)) else d2)
                        }
                    }
                }
                if (m.reacts.isNotEmpty()) FlowRow(Modifier.padding(6.dp, 3.dp, 6.dp, 2.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    m.reacts.groupBy { it.emoji }.forEach { (e, who) ->
                        val me = who.any { it.uid == Engine.uid }
                        Row(Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).border(1.dp, if (me) MaterialTheme.colorScheme.primary else look.line, CircleShape).clickable { Engine.react(m, e) }.padding(8.dp, 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(e, fontSize = 14.sp, lineHeight = 18.sp); Text(if (who.size == 1) " " + who[0].name.take(10) else " ${who.size}", fontSize = 11.sp, lineHeight = 14.sp, color = look.dim, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun loadState(m: Msg): Int { val l by Engine.loads.collectAsState(); return l[m.id] ?: 0 }

@Composable fun Pic(path: String, side: Int, modifier: Modifier, scale: ContentScale) {
    val b by produceState(null as android.graphics.Bitmap?, path) { value = withContext(Dispatchers.IO) { try { Media.bitmap(path, side) } catch (e: Throwable) { null } } }
    b?.let { Image(it.asImageBitmap(), "Fotoğraf", modifier, contentScale = scale) } ?: Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant))
}

@Composable private fun ImageBody(m: Msg) {
    val f = m.file; val w = (f?.optInt("w") ?: 1).coerceAtLeast(1); val h = (f?.optInt("h") ?: 1).coerceAtLeast(1)
    val ratio = (w.toFloat() / h).coerceIn(.62f, 1.9f)
    Box(Modifier.padding(4.dp).width(if (ratio < .9f) 210.dp else 250.dp).aspectRatio(ratio).clip(RoundedCornerShape(17.dp)), Alignment.Center) {
        if (m.path.isNotEmpty()) Pic(m.path, 700, Modifier.fillMaxSize(), ContentScale.Crop)
        else Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant), Arrangement.Center, Alignment.CenterHorizontally) {
            when (loadState(m)) { 1 -> CircularProgressIndicator(Modifier.size(30.dp))
                2 -> Text("Süresi doldu.\nGönderenden yeniden istendi.", Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                else -> { Icon(Icons.Rounded.Download, "İndir"); Text("Dokun, indir", style = MaterialTheme.typography.bodySmall) } }
        }
        if (m.status == St.UPLOAD) CircularProgressIndicator(Modifier.size(38.dp), color = Color.White)
    }
}

@Composable private fun VoiceBody(m: Msg, fg: Color) {
    val s by Player.state.collectAsState(); val cur = s.id == m.id; val f = m.file
    val wf = remember(m.id) { f?.optJSONArray("wf")?.let { a -> (0 until minOf(a.length(), 60)).map { a.optInt(it, 5).coerceIn(5, 100) } } ?: List(36) { 20 } }
    val total = ((f?.optLong("d") ?: 0) / 1000).toInt()
    Row(Modifier.padding(8.dp, 8.dp, 12.dp, 0.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ Player.toggle(m) }, Modifier.size(44.dp).clip(CircleShape).background(fg.copy(alpha = .14f))) {
            if (m.path.isEmpty() && loadState(m) == 1) CircularProgressIndicator(Modifier.size(22.dp), color = fg) else Icon(if (cur && s.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (cur && s.playing) "Duraklat" else "Oynat", tint = fg)
        }
        Column(Modifier.padding(start = 10.dp)) {
            Canvas(Modifier.width(150.dp).height(30.dp).pointerInput(m.id, cur) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (cur && e.changes.any { it.pressed }) Player.seek((e.changes[0].position.x / size.width).coerceIn(0f, 1f)) } } }) {
                val step = size.width / wf.size
                wf.forEachIndexed { i, v -> val hh = size.height * v / 100f
                    drawRoundRect(if (cur && i / wf.size.toFloat() <= s.pos) fg else fg.copy(alpha = .38f), Offset(i * step, (size.height - hh) / 2), Size(step * .62f, hh), CornerRadius(step)) }
            }
            val sec = if (cur) (total * s.pos).roundToInt() else total
            Text("%d:%02d".format(sec / 60, sec % 60), fontSize = 11.sp, lineHeight = 14.sp, color = fg.copy(alpha = .8f))
        }
        if (cur) TextButton({ Player.nextSpeed() }, contentPadding = PaddingValues(4.dp)) { Text((if (s.speed == 1.5f) "1,5" else "${s.speed.toInt()}") + "×", color = fg) }
    }
}

@Composable private fun FileBody(m: Msg, fg: Color, dim: Color) {
    val f = m.file
    Row(Modifier.padding(10.dp, 10.dp, 14.dp, 0.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(fg.copy(alpha = .14f)), Alignment.Center) {
            if (m.status == St.UPLOAD || loadState(m) == 1) CircularProgressIndicator(Modifier.size(22.dp), color = fg) else Icon(if (m.path.isEmpty()) Icons.Rounded.Download else Icons.AutoMirrored.Rounded.InsertDriveFile, null, tint = fg)
        }
        Column(Modifier.padding(start = 10.dp).widthIn(max = 190.dp)) {
            Text(f?.str("n") ?: "Dosya", color = fg, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val kbs = (f?.optLong("z") ?: 0) / 1024
            Text(if (loadState(m) == 2) "Süresi doldu, yeniden istendi" else if (kbs > 1024) "%.1f MB".format(TR, kbs / 1024f) else "${kbs.coerceAtLeast(1)} KB", color = dim, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable private fun PollBody(m: Msg, fg: Color, dim: Color) {
    val o = m.extra.optJSONArray("o") ?: return; val total = m.votes.size
    Column(Modifier.padding(12.dp, 10.dp, 12.dp, 0.dp).width(250.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(m.text, color = fg, style = MaterialTheme.typography.titleMedium)
        for (i in 0 until minOf(o.length(), 10)) {
            val v = m.votes.count { it.opt == i }; val me = m.votes.any { it.opt == i && it.uid == Engine.uid }
            val part by animateFloatAsState(if (total == 0) 0f else v / total.toFloat(), label = "oy")
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(fg.copy(alpha = .08f)).clickable { Engine.vote(m, i) }) {
                Box(Modifier.matchParentSize()) { Box(Modifier.fillMaxHeight().fillMaxWidth(part).background(fg.copy(alpha = .17f))) }
                Row(Modifier.padding(11.dp, 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (me) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, if (me) "Oyun bu" else null, Modifier.size(18.dp), tint = fg)
                    Text(o.optString(i), Modifier.weight(1f).padding(horizontal = 8.dp), color = fg, style = MaterialTheme.typography.bodyMedium)
                    Text("$v", color = fg, style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        Text(if (total == 0) "Henüz oy yok" else "$total oy · " + m.votes.take(4).joinToString(", ") { it.name }, color = dim, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable private fun PollDialog(close: () -> Unit, send: (String, List<String>) -> Unit) {
    var q by remember { mutableStateOf("") }; val o = remember { mutableStateListOf("", "") }
    val ok = q.isNotBlank() && o.count { it.isNotBlank() } >= 2
    AlertDialog(close, title = { Text("Anket") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(q, { q = it.take(200) }, label = { Text("Sorun") }, shape = RoundedCornerShape(16.dp))
            o.forEachIndexed { i, v -> OutlinedTextField(v, { t -> o[i] = t.take(80); if (i == o.size - 1 && t.isNotBlank() && o.size < 8) o.add("") }, label = { Text("${i + 1}. seçenek") }, singleLine = true, shape = RoundedCornerShape(16.dp)) }
        }
    }, confirmButton = { Button({ send(q.trim(), o.map { it.trim() }.filter { it.isNotEmpty() }); close() }, enabled = ok) { Text("Anketi gönder") } }, dismissButton = { TextButton(close) { Text("Vazgeç") } })
}

@Composable private fun Composer(field: TextFieldValue, onField: (TextFieldValue) -> Unit, reply: Msg?, editing: Msg?, onClear: () -> Unit, emoji: Boolean, onEmoji: (Boolean) -> Unit, onAttach: () -> Unit, onSend: () -> Unit, onMic: () -> Unit, onVoice: () -> Unit) {
    val look = LocalLook.current; val rec by Recorder.state.collectAsState(); val kb = LocalSoftwareKeyboardController.current; val fr = remember { FocusRequester() }; val scope = rememberCoroutineScope()
    LaunchedEffect(reply?.id, editing?.id) { if (reply != null || editing != null) { delay(250); try { fr.requestFocus(); kb?.show() } catch (e: Exception) { } } }
    LaunchedEffect(rec.ms > 180_000) { if (rec.ms > 180_000) onVoice() }
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxWidth().then(if (emoji) Modifier.navigationBarsPadding() else Modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)))) {
            val q = editing ?: reply
            if (q != null) Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (editing != null) Icons.Rounded.Edit else Icons.AutoMirrored.Rounded.Reply, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(if (editing != null) "Mesajı düzenle" else q.name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text(q.summary.replace('\n', ' '), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = look.dim)
                }
                IconButton(onClear) { Icon(Icons.Rounded.Close, "Vazgeç") }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp, 8.dp), verticalAlignment = Alignment.Bottom) {
                if (rec.on) Row(Modifier.weight(1f).height(50.dp).clip(RoundedCornerShape(25.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ Recorder.cancel() }) { Icon(Icons.Rounded.Delete, "Kaydı sil", tint = MaterialTheme.colorScheme.error) }
                    val pulse by rememberInfiniteTransition(label = "kayıt").animateFloat(1f, .25f, infiniteRepeatable(tween(600, easing = LinearEasing), RepeatMode.Reverse), label = "nokta")
                    Box(Modifier.size(10.dp).graphicsLayer { alpha = pulse }.clip(CircleShape).background(Color(0xFFE5484D)))
                    Text("%d:%02d".format(rec.ms / 60000, rec.ms / 1000 % 60), Modifier.padding(horizontal = 10.dp), style = MaterialTheme.typography.titleSmall)
                    val bar = MaterialTheme.colorScheme.primary
                    Canvas(Modifier.weight(1f).height(28.dp)) { val w = 5.dp.toPx(); val n = (size.width / w).toInt(); rec.amps.takeLast(n).forEachIndexed { i, a -> val h = size.height * (a.coerceIn(6, 100)) / 100f; drawRoundRect(bar, Offset(i * w, (size.height - h) / 2), Size(w * .6f, h), CornerRadius(w)) } }
                } else Row(Modifier.weight(1f).heightIn(min = 50.dp).clip(RoundedCornerShape(25.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), verticalAlignment = Alignment.Bottom) {
                    IconButton({ if (emoji) { onEmoji(false); scope.launch { delay(60); fr.requestFocus(); kb?.show() } } else { kb?.hide(); onEmoji(true) } }, Modifier.size(50.dp)) { Icon(if (emoji) Icons.Rounded.Keyboard else Icons.Rounded.EmojiEmotions, if (emoji) "Klavye" else "Emoji", tint = look.dim) }
                    Box(Modifier.weight(1f).padding(vertical = 13.dp)) {
                        if (field.text.isEmpty()) Text("Mesaj yaz", color = look.dim, style = MaterialTheme.typography.bodyLarge)
                        BasicTextField(field, { if (it.text.length <= 6000) onField(it) }, Modifier.fillMaxWidth().focusRequester(fr).semantics { contentDescription = "Mesaj yaz" }, textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), maxLines = 6, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                    }
                    IconButton(onAttach, Modifier.size(50.dp)) { Icon(Icons.Rounded.AttachFile, "Ekle", tint = look.dim) }
                }
                Spacer(Modifier.width(8.dp))
                val send = field.text.isNotBlank() || rec.on
                Box(Modifier.size(50.dp).clip(CircleShape).background(look.mine).clickable { if (rec.on) onVoice() else if (send) onSend() else onMic() }, Alignment.Center) {
                    AnimatedContent(send, label = "dugme", transitionSpec = { (scaleIn() + fadeIn()) togetherWith (scaleOut() + fadeOut()) }) { s -> Icon(if (s) (if (editing != null) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.Send) else Icons.Rounded.Mic, if (s) "Gönder" else "Ses kaydet", tint = look.accent.on) }
                }
            }
            if (emoji) EmojiGrid(Modifier.height(290.dp)) { e ->
                val s = field.selection; val t = field.text.replaceRange(s.min, s.max, e); onField(TextFieldValue(t, TextRange(s.min + e.length)))
            }
        }
    }
}

private val emojiSets = listOf(
    "😀" to "😀 😃 😄 😁 😆 😅 😂 🤣 🥲 😊 😇 🙂 🙃 😉 😌 😍 🥰 😘 😗 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🤫 🤔 🤐 🤨 😐 😑 😶 😏 😒 🙄 😬 😮‍💨 🤥 😔 😪 🤤 😴 😷 🤒 🤕 🤢 🤮 🤧 🥵 🥶 🥴 😵 🤯 🤠 🥳 😎 🤓 🧐 😕 😟 🙁 😮 😯 😲 😳 🥺 😦 😨 😰 😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 🥱 😤 😡 😠 🤬 😈 👿 💀 💩 🤡 👹 👻 👽 🤖",
    "👍" to "👋 🤚 ✋ 🖖 👌 🤏 ✌️ 🤞 🤟 🤘 🤙 👈 👉 👆 👇 ☝️ 👍 👎 ✊ 👊 🤛 🤜 👏 🙌 👐 🤲 🤝 🙏 ✍️ 💅 🤳 💪 👀 👂 🧠 👄 👶 👦 👧 👨 👩 👴 👵 🙅 🙆 🙋 🙇 🤦 🤷 💃 🕺 🚶 🏃 👫 👪",
    "❤️" to "❤️ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 ❣️ 💕 💞 💓 💗 💖 💘 💝 💯 💢 💥 💫 💦 💨 💬 💤 ✨ 🔥 ⭐ 🌟 ✅ ❌ ❓ ❗ ⚠️ 🎵 🎶 ♻️ 🔔 🔕",
    "🐶" to "🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🙈 🙉 🙊 🐔 🐧 🐦 🐤 🦆 🦅 🦉 🐺 🐴 🦄 🐝 🦋 🐌 🐞 🐢 🐍 🐙 🐠 🐬 🐳 🦈 🐪 🐘 🐈 🐕 🌵 🌲 🌴 🍀 🌷 🌹 🌻 🌞 🌙 ⛅ 🌧️ ❄️ 🌈 🌊",
    "🍕" to "🍏 🍎 🍐 🍊 🍋 🍌 🍉 🍇 🍓 🍒 🍑 🥭 🍍 🥝 🍅 🥑 🌶️ 🌽 🥕 🥔 🍞 🥐 🧀 🥚 🍳 🥞 🥓 🍗 🍖 🌭 🍔 🍟 🍕 🥙 🌮 🥗 🍝 🍜 🍲 🍣 🍤 🍚 🍦 🍩 🍪 🎂 🍰 🍫 🍬 🍿 ☕ 🫖 🍵 🥤 🧃 🥛",
    "⚽" to "⚽ 🏀 🏈 ⚾ 🎾 🏐 🎱 🏓 🏸 🥊 🎯 🎳 🎮 🎲 🧩 ♟️ 🎨 🎬 🎤 🎧 🎼 🎹 🥁 🎷 🎺 🎸 🎻 🏆 🥇 🥈 🥉 🏅 🚗 🚕 🚌 🏎️ 🚓 🚑 🚒 🏍️ 🚲 ✈️ 🚀 🛸 ⛵ 🏠 🏫 🏥 🕌 🏖️ 🏕️ 🗺️ 🎉 🎊 🎈 🎁 🧿 📱 💻 ⌚ 📷 💡 🔑 💰 📚 ✏️ 📌 🇹🇷",
)

@Composable fun EmojiGrid(modifier: Modifier, onPick: (String) -> Unit) {
    var t by remember { mutableIntStateOf(0) }
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.SpaceEvenly) {
            emojiSets.forEachIndexed { i, (e, _) -> Box(Modifier.size(42.dp).clip(CircleShape).background(if (i == t) MaterialTheme.colorScheme.primaryContainer else Color.Transparent).clickable { t = i }, Alignment.Center) { Text(e, fontSize = 20.sp) } }
        }
        LazyVerticalGrid(GridCells.Adaptive(44.dp), Modifier.weight(1f).padding(horizontal = 8.dp)) {
            items(emojiSets[t].second.split(" ")) { e -> Box(Modifier.size(44.dp).clip(CircleShape).clickable { onPick(e) }, Alignment.Center) { Text(e, fontSize = 26.sp) } }
        }
    }
}
