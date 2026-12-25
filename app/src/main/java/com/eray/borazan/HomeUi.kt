package com.eray.borazan

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

val TR = Locale("tr", "TR")
fun hhmm(t: Long): String = SimpleDateFormat("HH:mm", TR).format(Date(t))
fun dayKey(t: Long) = Calendar.getInstance().run { timeInMillis = t; get(Calendar.YEAR) * 1000 + get(Calendar.DAY_OF_YEAR) }
fun dayName(t: Long): String {
    val n = System.currentTimeMillis()
    return when (dayKey(t)) { dayKey(n) -> "Bugün"; dayKey(n - 86400_000L) -> "Dün"
        else -> SimpleDateFormat(if (n - t < 6 * 86400_000L) "EEEE" else "d MMMM yyyy", TR).format(Date(t)) }
}
fun shortTime(t: Long) = if (dayKey(t) == dayKey(System.currentTimeMillis())) hhmm(t) else if (System.currentTimeMillis() - t < 6 * 86400_000L) dayName(t) else SimpleDateFormat("d.MM.yy", TR).format(Date(t))
fun lastSeen(t: Long): String { val m = (System.currentTimeMillis() - t) / 60_000; return when { m < 1 -> "az önce görüldü"; m < 60 -> "$m dk önce görüldü"; m < 1440 -> "${m / 60} saat önce görüldü"; else -> "${dayName(t)} görüldü" } }
fun toast(c: Context, s: String) = Toast.makeText(c, s, Toast.LENGTH_SHORT).show()
fun shareText(c: Context, t: String) = try { c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), "Paylaş")) } catch (e: Exception) { }

/** Veritabanı değiştikçe arka planda yeniden okur. */
@Composable fun <T> live(initial: T, vararg keys: Any?, load: () -> T): State<T> {
    val tick by Engine.tick.collectAsState()
    return produceState(initial, tick, *keys) { value = withContext(Dispatchers.IO) { load() } }
}

/** Çevrimiçi kişiler; 75 saniye haber alınamayan düşer. */
@Composable fun onlineSet(): Set<String> {
    val m by Engine.online.collectAsState()
    var n by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(m) { n = System.currentTimeMillis(); while (true) { delay(10_000); n = System.currentTimeMillis() } }
    return m.filterValues { n - it < 75_000 }.keys
}

@Composable fun HomeScreen() {
    val c = LocalContext.current; val look = LocalLook.current
    val rows by live<List<RoomRow>?>(null) { Engine.db.roomRows() }
    val people by live(emptyList<User>()) { Engine.db.people().filter { !it.blocked } }
    val typing by Engine.typing.collectAsState(); val on = onlineSet()
    val conn by Net.state.collectAsState()
    var query by remember { mutableStateOf<String?>(null) }
    val hits by live(emptyList<Msg>(), query) { val q = query; if (q == null || q.trim().length < 2) emptyList() else Engine.db.msgs("m.body LIKE ? ESCAPE '\\' AND m.kind<>'sys' ORDER BY m.ts DESC LIMIT 60", Engine.db.like(q.trim())) }
    var add by remember { mutableStateOf(false) }; var menu by remember { mutableStateOf<RoomRow?>(null) }; var person by remember { mutableStateOf<User?>(null) }
    val res = resumeTick(); val ok = remember(res) { canNotify(c) && batteryFree(c) }
    var hideWarn by remember { mutableStateOf(false) }

    Scaffold(containerColor = Color.Transparent, contentWindowInsets = WindowInsets.systemBars, floatingActionButton = {
        ExtendedFloatingActionButton(onClick = { add = true }, shape = RoundedCornerShape(20.dp), containerColor = look.accent.b, contentColor = look.accent.on,
            icon = { Icon(Icons.Rounded.Add, "Yeni oda") }, text = { Text("Yeni oda", style = MaterialTheme.typography.titleMedium) })
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 96.dp)) {
            item("bas") {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (query == null) {
                        Column(Modifier.weight(1f)) {
                            Text("Borazan", style = MaterialTheme.typography.headlineLarge)
                            if (conn == 0) Text("Bağlanıyor…", style = MaterialTheme.typography.bodySmall, color = look.dim)
                        }
                        IconButton({ query = "" }) { Icon(Icons.Rounded.Search, "Ara") }
                        IconButton({ Nav.go(Screen.Settings) }) { Face(Prefs.avatar, Prefs.color, 34.dp) }
                    } else {
                        OutlinedTextField(query ?: "", { query = it }, Modifier.weight(1f), placeholder = { Text("Sohbet veya mesaj ara") }, singleLine = true, shape = RoundedCornerShape(18.dp),
                            trailingIcon = { IconButton({ query = null }) { Icon(Icons.Rounded.Close, "Aramayı kapat") } })
                        Spacer(Modifier.width(12.dp))
                    }
                }
            }
            Nav.share.value?.let { item("paylas") { Banner(Icons.Rounded.Share, "Kime göndereceksin? Bir sohbete dokun.", "Vazgeç") { Nav.share.value = null } } }
            if (!ok && !hideWarn && Nav.share.value == null) item("izin") {
                Banner(Icons.Rounded.NotificationsOff, "Ekran kapalıyken trompet çalması için izinler eksik.", "Düzelt") { if (!canNotify(c)) openAppSettings(c) else askBattery(c); hideWarn = true }
            }
            if (query == null && people.isNotEmpty()) item("kisiler") {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(people.sortedByDescending { it.uid in on }.take(30), key = { it.uid }) { u ->
                        Column(Modifier.width(62.dp).clip(RoundedCornerShape(16.dp)).clickable { person = u }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Face(u.avatar, u.color, 50.dp, online = u.uid in on)
                            Text(u.name, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            val q = query?.trim()?.lowercase(TR).orEmpty()
            items((rows ?: emptyList()).filter { q.isEmpty() || it.room.title.lowercase(TR).contains(q) }, key = { it.room.id }) { r ->
                RoomLine(r, typing[r.room.id]?.keys?.firstOrNull(), r.room.kind == "dm" && r.room.peer in on, Modifier.animateItem(), {
                    val s = Nav.share.value
                    if (s != null) { Nav.share.value = null; s.second?.let { u -> Engine.shareImage(r.room.id, listOf(u), s.first ?: "") } ?: s.first?.let { t -> Engine.io { Engine.sendText(r.room.id, t) } } }
                    Nav.chat(r.room.id)
                }) { menu = r }
            }
            if (q.length >= 2) {
                item("mb") { Text("Mesajlar", Modifier.padding(20.dp, 18.dp, 20.dp, 6.dp), style = MaterialTheme.typography.titleSmall, color = look.dim) }
                if (hits.isEmpty()) item("yok") { Text("“$q” geçen mesaj yok.", Modifier.padding(20.dp, 8.dp), color = look.dim) }
                items(hits, key = { "h" + it.id }) { m -> HitLine(m, rows?.firstOrNull { it.room.id == m.room }?.room?.title ?: "") }
            }
        }
    }
    if (add) AddRoomSheet { add = false }
    menu?.let { RoomMenu(it) { menu = null } }
    person?.let { u -> PersonSheet(u, u.uid in on, null) { person = null } }
}

@Composable fun HitLine(m: Msg, room: String) {
    Row(Modifier.fillMaxWidth().clickable { Nav.chat(m.room) }.padding(20.dp, 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Face(m.avatar, m.color, 38.dp)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text("${m.name} · $room", style = MaterialTheme.typography.labelMedium, color = LocalLook.current.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(m.summary, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        }
        Text(shortTime(m.ts), style = MaterialTheme.typography.labelSmall, color = LocalLook.current.dim)
    }
}

@Composable fun Banner(icon: ImageVector, text: String, action: String, onClick: () -> Unit) {
    Surface(Modifier.fillMaxWidth().padding(16.dp, 6.dp), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primaryContainer) {
        Row(Modifier.padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Text(text, Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick) { Text(action) }
        }
    }
}

@Composable private fun RoomLine(r: RoomRow, typer: String?, online: Boolean, modifier: Modifier, onClick: () -> Unit, onLong: () -> Unit) {
    val look = LocalLook.current; val room = r.room
    Row(modifier.fillMaxWidth().combinedClickable(onLongClick = onLong, onClick = onClick).padding(20.dp, 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Face(room.emoji, r.color, 54.dp, online = online)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(room.title, Modifier.weight(1f, false), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (room.muted) Icon(Icons.Rounded.VolumeOff, "Sessiz", Modifier.padding(start = 6.dp).size(15.dp), tint = look.dim)
                if (room.pinned) Icon(Icons.Rounded.PushPin, "Sabit", Modifier.padding(start = 6.dp).size(15.dp), tint = look.dim)
            }
            Spacer(Modifier.height(2.dp))
            val l = r.last
            val (t, col) = when {
                typer != null -> "$typer yazıyor…" to MaterialTheme.colorScheme.primary
                room.draft.isNotBlank() -> "Taslak: ${room.draft}" to MaterialTheme.colorScheme.error
                l == null -> (if (room.kind == "public") "Herkese açık sohbet. İlk mesajı sen at!" else "Henüz mesaj yok") to look.dim
                l.kind == "sys" -> l.text to look.dim
                l.mine -> "Sen: ${l.summary}" to look.dim
                room.kind == "dm" -> l.summary to (if (r.unread > 0) MaterialTheme.colorScheme.onSurface else look.dim)
                else -> "${l.name}: ${l.summary}" to (if (r.unread > 0) MaterialTheme.colorScheme.onSurface else look.dim)
            }
            Text(t.replace('\n', ' '), color = col, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = if (r.unread > 0) FontWeight.Medium else FontWeight.Normal)
        }
        Column(Modifier.padding(start = 10.dp), horizontalAlignment = Alignment.End) {
            Text(r.last?.let { shortTime(it.ts) } ?: "", style = MaterialTheme.typography.labelSmall, color = if (r.unread > 0) MaterialTheme.colorScheme.primary else look.dim)
            Spacer(Modifier.height(5.dp))
            if (r.unread > 0) Box(Modifier.defaultMinSize(22.dp, 22.dp).clip(CircleShape).background(look.mine).padding(horizontal = 7.dp), Alignment.Center) {
                Text(if (r.unread > 99) "99+" else "${r.unread}", fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, color = look.accent.on)
            } else Spacer(Modifier.height(22.dp))
        }
    }
}

@Composable fun MenuLine(icon: ImageVector, text: String, danger: Boolean = false, sub: String? = null, onClick: () -> Unit) {
    val col = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(24.dp, 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (danger) col else MaterialTheme.colorScheme.primary)
        Column(Modifier.padding(start = 18.dp)) {
            Text(text, color = col, style = MaterialTheme.typography.bodyLarge)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = LocalLook.current.dim)
        }
    }
}

@Composable fun Sheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 18.dp), content = content)
    }
}

@Composable private fun RoomMenu(r: RoomRow, close: () -> Unit) {
    var sure by remember { mutableStateOf(false) }
    Sheet(close) {
        Text("${r.room.emoji}  ${r.room.title}", Modifier.padding(24.dp, 4.dp, 24.dp, 10.dp), style = MaterialTheme.typography.titleLarge)
        MenuLine(Icons.Rounded.PushPin, if (r.room.pinned) "Sabitlemeyi kaldır" else "Başa sabitle") { Engine.setFlag(r.room, "pinned", !r.room.pinned); close() }
        MenuLine(if (r.room.muted) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff, if (r.room.muted) "Sesi aç" else "Sessize al", sub = if (r.room.muted) null else "Trompet ve bildirim gelmez") { Engine.setFlag(r.room, "muted", !r.room.muted); close() }
        if (r.unread > 0) MenuLine(Icons.Rounded.DoneAll, "Okundu say") { Engine.markRead(r.room.id); close() }
        if (r.room.kind != "public") MenuLine(Icons.Rounded.Logout, if (r.room.kind == "dm") "Sohbeti sil" else "Odadan çık", danger = true) { sure = true }
    }
    if (sure) Confirm("Emin misin?", "Bu telefondaki tüm mesajları silinir.", "Sil ve çık", { sure = false }) { Engine.leave(r.room); close() }
}

@Composable fun Confirm(title: String, text: String, yes: String, close: () -> Unit, onYes: () -> Unit) = AlertDialog(close, title = { Text(title) }, text = { Text(text) },
    confirmButton = { TextButton({ close(); onYes() }) { Text(yes, color = MaterialTheme.colorScheme.error) } }, dismissButton = { TextButton(close) { Text("Vazgeç") } })

val RoomFaces = listOf("🎉", "🏠", "👨‍👩‍👧", "🎓", "⚽", "🎮", "🎵", "💼", "🍕", "✈️", "📚", "❤️", "🌙", "🚗", "🐾", "🎬")

@Composable private fun AddRoomSheet(close: () -> Unit) {
    val c = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }; var name by remember { mutableStateOf("") }; var emoji by remember { mutableStateOf(RoomFaces.first()) }
    var code by remember { mutableStateOf("") }; var bad by remember { mutableStateOf(false) }
    Sheet(close) {
        Column(Modifier.padding(horizontal = 24.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("Oda kur", "Koda katıl").forEachIndexed { i, t -> SegmentedButton(tab == i, { tab = i }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(t) } }
            }
            if (tab == 0) {
                OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Odanın adı") }, singleLine = true, shape = RoundedCornerShape(18.dp), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    RoomFaces.forEach { e -> Box(Modifier.size(42.dp).clip(CircleShape).background(if (e == emoji) MaterialTheme.colorScheme.primaryContainer else Color.Transparent).clickable { emoji = e }, Alignment.Center) { Text(e, fontSize = 21.sp) } }
                }
                Text("Odaya yalnızca kodu verdiğin kişiler girebilir.", style = MaterialTheme.typography.bodySmall, color = LocalLook.current.dim)
                Button({ Engine.io { val id = Engine.createRoom(name, emoji); withContext(Dispatchers.Main) { close(); Nav.chat(id) } } }, Modifier.fillMaxWidth().height(54.dp), enabled = name.isNotBlank(), shape = RoundedCornerShape(18.dp)) { Text("Odayı kur") }
            } else {
                OutlinedTextField(code, { code = it; bad = false }, Modifier.fillMaxWidth(), label = { Text("Kod veya davet mesajı") }, minLines = 2, maxLines = 4, isError = bad, shape = RoundedCornerShape(18.dp),
                    supportingText = { Text(if (bad) "Kod bulunamadı. Örnek: ABCD-EFGH-JKMN-PQRS" else "Sana gelen davet mesajını olduğu gibi yapıştırabilirsin.") })
                Button({ Engine.io { val id = Engine.joinRoom(code); withContext(Dispatchers.Main) { if (id == null) bad = true else { close(); Nav.chat(id); toast(c, "Odaya katıldın") } } } },
                    Modifier.fillMaxWidth().height(54.dp), enabled = code.isNotBlank(), shape = RoundedCornerShape(18.dp)) { Text("Odaya gir") }
            }
        }
    }
}

@Composable fun PersonSheet(u: User, online: Boolean, room: String?, close: () -> Unit) {
    val via by live<String?>(null, u.uid) { room ?: Engine.db.rooms().filter { it.kind != "dm" }.sortedBy { it.kind == "public" }.firstOrNull { r -> Engine.db.members(r.id).any { it.uid == u.uid } }?.id }
    val call = rememberCaller()
    Sheet(close) {
        Column(Modifier.fillMaxWidth().padding(24.dp, 4.dp, 24.dp, 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Face(u.avatar, u.color, 92.dp, online = online)
            Text(u.name, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.headlineSmall)
            Text(if (online) "çevrimiçi" else lastSeen(u.last), color = LocalLook.current.dim)
            if (u.about.isNotBlank()) Text(u.about, Modifier.padding(top = 8.dp), textAlign = TextAlign.Center)
        }
        if (!u.blocked) MenuLine(Icons.Rounded.ChatBubble, "Özel mesaj gönder", sub = "Yalnızca ikiniz okuyabilirsiniz") {
            Engine.io { val id = Engine.openDm(u.uid, via ?: Engine.publicRoom); if (id != null) withContext(Dispatchers.Main) { close(); Nav.chat(id) } }
        }
        if (!u.blocked) MenuLine(Icons.Rounded.Call, "Sesli ara", sub = "İnternet üzerinden, ücretsiz") {
            Engine.io { val id = Engine.openDm(u.uid, via ?: Engine.publicRoom); if (id != null) withContext(Dispatchers.Main) { Nav.chat(id); call(id) } }
        }
        MenuLine(Icons.Rounded.Block, if (u.blocked) "Engeli kaldır" else "Engelle", danger = !u.blocked, sub = if (u.blocked) null else "Mesajları sana hiç ulaşmaz") { Engine.block(u, !u.blocked); close() }
    }
}
