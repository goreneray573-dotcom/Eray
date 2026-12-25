package com.eray.borazan

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable private fun Page(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Geri") }
            Text(title, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.headlineSmall)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 28.dp), content = content)
    }
}

@Composable private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, Modifier.padding(24.dp, 18.dp, 24.dp, 8.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Surface(Modifier.fillMaxWidth().padding(horizontal = 14.dp), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer) { Column(Modifier.padding(vertical = 6.dp), content = content) }
}

@Composable private fun Toggle(icon: ImageVector, t: String, sub: String?, v: Boolean, on: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().clickable { on(!v) }.padding(18.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
    Column(Modifier.weight(1f).padding(horizontal = 16.dp)) { Text(t, style = MaterialTheme.typography.bodyLarge); if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = LocalLook.current.dim) }
    Switch(v, on)
}

@Composable private fun Choice(title: String, items: List<String>, sel: Int, on: (Int) -> Unit) = Column(Modifier.padding(18.dp, 8.dp)) {
    Text(title, Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.bodyLarge)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) { items.forEachIndexed { i, t -> SegmentedButton(i == sel, { on(i) }, SegmentedButtonDefaults.itemShape(i, items.size), icon = {}) { Text(t, maxLines = 1, style = MaterialTheme.typography.labelMedium) } } }
}

@Composable fun SettingsScreen() {
    val c = LocalContext.current; val look = LocalLook.current; val tick = resumeTick()
    var rec by remember { mutableStateOf<String?>(null) }; var face by remember { mutableStateOf(false) }; var about by remember { mutableStateOf(Prefs.about) }
    val notif = remember(tick) { canNotify(c) }; val bat = remember(tick) { batteryFree(c) }
    val blocked by live(emptyList<User>()) { Engine.db.people().filter { it.blocked } }
    DisposableEffect(Unit) { onDispose { Prefs.about = about.trim(); Horn.stop(); Engine.presence(true) } }
    Page("Ayarlar") {
        Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.clip(CircleShape).clickable { face = true }) { Face(Prefs.avatar, Prefs.color, 96.dp) }
            Text(Prefs.name, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.headlineSmall)
            TextButton({ face = true }) { Text("Resmini değiştir") }
            OutlinedTextField(about, { about = it.replace("\n", " ").take(100) }, Modifier.fillMaxWidth().padding(horizontal = 20.dp), label = { Text("Durumun") }, singleLine = true, shape = RoundedCornerShape(18.dp))
        }
        Group("Trompet") {
            Toggle(Icons.Rounded.Campaign, "Yeni mesajda trompet", "Ekran kapalıyken de çalar", Prefs.horn) { Prefs.horn = it }
            Toggle(Icons.Rounded.VolumeUp, "Son ses", "Telefon sessizde olsa bile. Kulaklıkta yarı ses.", Prefs.hornMax) { Prefs.hornMax = it }
            Column(Modifier.padding(18.dp, 6.dp)) {
                Text("Melodi", style = MaterialTheme.typography.bodyLarge)
                FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Horn.names.forEachIndexed { i, n -> FilterChip(Prefs.tune == i, { Prefs.tune = i; Horn.test(i) }, { Text(n) }, leadingIcon = { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp)) }) }
                }
            }
            Toggle(Icons.Rounded.Vibration, "Titreşim", null, Prefs.vibrate) { Prefs.vibrate = it }
            Toggle(Icons.Rounded.Bedtime, "Sessiz saatler", if (Prefs.quiet) "%02d:00 – %02d:00 arası trompet susar".format(Prefs.quietFrom, Prefs.quietTo) else "Kapalı", Prefs.quiet) { Prefs.quiet = it }
            if (Prefs.quiet) Row(Modifier.fillMaxWidth().padding(18.dp, 2.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                Hour("Başla", Prefs.quietFrom) { Prefs.quietFrom = it }; Hour("Bitir", Prefs.quietTo) { Prefs.quietTo = it }
            }
        }
        Group("Görünüm") {
            Choice("Tema", listOf("Sistem", "Açık", "Koyu"), Prefs.theme) { Prefs.theme = it }
            Column(Modifier.padding(18.dp, 8.dp)) {
                Text("Renk", style = MaterialTheme.typography.bodyLarge)
                Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(12.dp)) {
                    Accents.forEachIndexed { i, a -> Box(Modifier.size(46.dp).clip(CircleShape).border(3.dp, if (i == Prefs.accent) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape).padding(5.dp).clip(CircleShape).background(Brush.linearGradient(listOf(a.a, a.b))).clickable(onClickLabel = a.name) { Prefs.accent = i }) }
                }
            }
            Choice("Sohbet zemini", listOf("Notalar", "Gün batımı", "Düz"), Prefs.wallpaper) { Prefs.wallpaper = it }
            Choice("Yazı boyu", listOf("Küçük", "Orta", "Büyük", "Dev"), Prefs.textSize) { Prefs.textSize = it }
        }
        Group("Sohbet ve gizlilik") {
            Toggle(Icons.Rounded.DoneAll, "Okundu bilgisi", "Kapalıysa okuduğun kimseye bildirilmez", Prefs.receipts) { Prefs.receipts = it }
            Toggle(Icons.Rounded.Visibility, "Bildirimde mesajı göster", null, Prefs.preview) { Prefs.preview = it }
            Toggle(Icons.Rounded.MusicNote, "Sohbet içi sesler", null, Prefs.chatSounds) { Prefs.chatSounds = it }
            Toggle(Icons.Rounded.Download, "Fotoğrafları kendiliğinden indir", null, Prefs.autoLoad) { Prefs.autoLoad = it }
            MenuLine(Icons.Rounded.Star, "Yıldızlı mesajlar") { Nav.go(Screen.Starred) }
        }
        Group("Arka planda çalışma") {
            MenuLine(if (notif) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline, "Bildirim izni", !notif, if (notif) "Açık" else "Kapalı. Dokun ve aç") { openAppSettings(c) }
            MenuLine(if (bat) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline, "Pil kısıtlaması", !bat, if (bat) "Kaldırıldı, hazır" else "Mesajlar gecikebilir. Dokun ve kaldır") { askBattery(c) }
            if (android.os.Build.VERSION.SDK_INT >= 34 && remember(tick) { !c.getSystemService(android.app.NotificationManager::class.java).canUseFullScreenIntent() })
                MenuLine(Icons.Rounded.ErrorOutline, "Tam ekran arama", true, "Kapalı. Kilitliyken arama ekranı açılmaz. Dokun ve aç") { try { c.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + c.packageName))) } catch (e: Exception) { openAppSettings(c) } }
            MenuLine(Icons.Rounded.RocketLaunch, "Otomatik başlatma", sub = "Xiaomi, Oppo, Vivo, Huawei, Samsung") { openAutoStart(c) }
        }
        if (blocked.isNotEmpty()) Group("Engellenenler") { blocked.forEach { u -> Row(Modifier.fillMaxWidth().padding(18.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { Face(u.avatar, u.color, 38.dp); Text(u.name, Modifier.weight(1f).padding(start = 14.dp)); TextButton({ Engine.block(u, false) }) { Text("Engeli kaldır") } } } }
        Group("Uygulama") {
            MenuLine(Icons.Rounded.Call, "Son aramanın kaydı", sub = "Arama sorununda kopyalayıp gönderebilirsin") { rec = Calls.record().ifEmpty { "Bu açılışta arama yapılmadı." } }
            MenuLine(Icons.Rounded.Share, "Uygulamayı arkadaşına gönder") { shareText(c, "Borazan'ı indir, trompetli sohbete gel! 🎺\n${BuildInfo.DOWNLOAD}") }
            MenuLine(Icons.Rounded.SystemUpdate, "Son sürümü indir", sub = "Yüklü sürüm: ${BuildConfig.VERSION_NAME}") { try { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BuildInfo.PAGE))) } catch (e: Exception) { } }
        }
        Text("Mesajlar telefonunda şifrelenir. Meydan herkese açıktır; özel konular için oda kur.", Modifier.padding(28.dp, 18.dp), style = MaterialTheme.typography.bodySmall, color = look.dim)
    }
    rec?.let { t -> AlertDialog({ rec = null }, title = { Text("Son arama") }, text = { Text(t, Modifier.verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodySmall) },
        confirmButton = { TextButton({ c.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("arama", t)); toast(c, "Kopyalandı"); rec = null }) { Text("Kopyala") } }, dismissButton = { TextButton({ rec = null }) { Text("Kapat") } }) }
    if (face) Sheet({ face = false }) { Column(Modifier.padding(horizontal = 18.dp)) { FacePicker(Prefs.avatar, Prefs.color, { Prefs.avatar = it }, { Prefs.color = it }) } }
}

@Composable private fun Hour(t: String, v: Int, on: (Int) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    IconButton({ on((v + 23) % 24) }) { Icon(Icons.Rounded.Remove, "$t: geri") }
    Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(t, style = MaterialTheme.typography.labelSmall, color = LocalLook.current.dim); Text("%02d:00".format(v), style = MaterialTheme.typography.titleMedium) }
    IconButton({ on((v + 1) % 24) }) { Icon(Icons.Rounded.Add, "$t: ileri") }
}

@Composable fun StarredScreen() {
    val l by live<List<Msg>?>(null) { Engine.db.msgs("m.starred=1 ORDER BY m.ts DESC LIMIT 200") }
    val rooms by live(emptyMap<String, String>()) { Engine.db.rooms().associate { it.id to it.title } }
    Page("Yıldızlı mesajlar") {
        if (l?.isEmpty() == true) Text("Henüz yok. Bir mesaja uzun bas, “Yıldızla”yı seç.", Modifier.padding(24.dp), color = LocalLook.current.dim)
        l?.forEach { HitLine(it, rooms[it.room] ?: "") }
    }
}

@Composable fun InfoScreen(id: String) {
    val c = LocalContext.current; val look = LocalLook.current
    val room by live<Room?>(null, id) { Engine.db.room(id) }
    val members by live(emptyList<User>(), id) { Engine.db.members(id) }
    val pics by live(emptyList<Msg>(), id) { Engine.db.msgs("m.room=? AND m.kind='img' AND m.path<>'' ORDER BY m.ts DESC LIMIT 60", id) }
    val on = onlineSet(); var person by remember { mutableStateOf<User?>(null) }; var edit by remember { mutableStateOf(false) }; var sure by remember { mutableStateOf(false) }
    val r = room ?: return
    Page(if (r.kind == "dm") "Kişi" else "Oda") {
        Column(Modifier.fillMaxWidth().padding(20.dp, 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Face(r.emoji, (if (r.kind == "dm") members.firstOrNull()?.color else null) ?: r.id.hashCode(), 96.dp)
            Text(r.title, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.headlineSmall)
            Text(when (r.kind) { "public" -> "Borazan'ı kuran herkes burada"; "dm" -> members.firstOrNull()?.about ?: ""; else -> "Yalnızca kodu bilenler girebilir" }, color = look.dim)
        }
        if (r.kind == "group") Surface(Modifier.fillMaxWidth().padding(14.dp, 8.dp), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.primaryContainer) {
            Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Davet kodu", style = MaterialTheme.typography.labelMedium)
                Text(r.secret, Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.titleLarge, fontSize = 21.sp, maxLines = 1)
                Button({ shareText(c, Engine.inviteText(r)) }) { Icon(Icons.Rounded.PersonAdd, null); Spacer(Modifier.width(8.dp)); Text("Davet gönder") }
            }
        }
        Group("Seçenekler") {
            Toggle(if (r.muted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp, "Trompet ve bildirim", if (r.muted) "Bu sohbet sessizde" else "Açık", !r.muted) { Engine.setFlag(r, "muted", !it) }
            if (r.kind == "group") MenuLine(Icons.Rounded.Edit, "Adını ve simgesini değiştir") { edit = true }
            if (r.kind != "public") MenuLine(Icons.Rounded.Logout, if (r.kind == "dm") "Sohbeti sil" else "Odadan çık", danger = true) { sure = true }
        }
        if (pics.isNotEmpty()) {
            Text("Fotoğraflar", Modifier.padding(24.dp, 18.dp, 24.dp, 8.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp)) { pics.forEach { m -> Pic(m.path, 300, Modifier.size(104.dp).clip(RoundedCornerShape(16.dp)).clickable { Nav.go(Screen.Photo(m.id)) }, ContentScale.Crop) } }
        }
        if (r.kind != "dm") Group("Kişiler (${members.size + 1})") {
            Row(Modifier.fillMaxWidth().padding(18.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { Face(Prefs.avatar, Prefs.color, 42.dp, online = true); Text("${Prefs.name} (sen)", Modifier.padding(start = 14.dp), style = MaterialTheme.typography.titleMedium) }
            members.take(200).forEach { u -> Row(Modifier.fillMaxWidth().clickable { person = u }.padding(18.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Face(u.avatar, u.color, 42.dp, online = u.uid in on)
                Column(Modifier.padding(start = 14.dp)) { Text(u.name + if (u.blocked) " (engelli)" else "", style = MaterialTheme.typography.titleMedium); Text(if (u.uid in on) "çevrimiçi" else u.about.ifBlank { lastSeen(u.last) }, style = MaterialTheme.typography.bodySmall, color = look.dim, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            } }
        }
    }
    person?.let { PersonSheet(it, it.uid in on, id) { person = null } }
    if (sure) Confirm("Emin misin?", "Bu telefondaki tüm mesajları silinir.", "Sil ve çık", { sure = false }) { Nav.home(); Engine.leave(r) }
    if (edit) {
        var n by remember { mutableStateOf(r.title) }; var e by remember { mutableStateOf(r.emoji) }
        AlertDialog({ edit = false }, title = { Text("Odayı düzenle") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(n, { n = it.take(40) }, label = { Text("Odanın adı") }, singleLine = true, shape = RoundedCornerShape(16.dp))
                FlowRow { RoomFaces.forEach { x -> Box(Modifier.size(42.dp).clip(CircleShape).background(if (x == e) MaterialTheme.colorScheme.primaryContainer else Color.Transparent).clickable { e = x }, Alignment.Center) { Text(x, fontSize = 21.sp) } } }
            }
        }, confirmButton = { Button({ Engine.rename(r, n.trim(), e); edit = false }, enabled = n.isNotBlank()) { Text("Kaydet") } }, dismissButton = { TextButton({ edit = false }) { Text("Vazgeç") } })
    }
}

@Composable fun PhotoScreen(id: String) {
    val c = LocalContext.current; val m by live<Msg?>(null, id) { Engine.db.msg(id) }
    var z by remember { mutableFloatStateOf(1f) }; var x by remember { mutableFloatStateOf(0f) }; var y by remember { mutableFloatStateOf(0f) }
    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures(onDoubleTap = { if (z > 1f) { z = 1f; x = 0f; y = 0f } else z = 2.5f }) }
        .pointerInput(Unit) { detectTransformGestures { _, pan, zoom, _ -> z = (z * zoom).coerceIn(1f, 6f); if (z > 1f) { x += pan.x; y += pan.y } else { x = 0f; y = 0f } } }) {
        val p = m
        if (p != null && p.path.isNotEmpty()) Pic(p.path, 1600, Modifier.fillMaxSize().graphicsLayer { scaleX = z; scaleY = z; translationX = x; translationY = y }, ContentScale.Fit)
        Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .7f), Color.Transparent))).statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Geri", tint = Color.White) }
            Column(Modifier.weight(1f)) { Text(p?.name ?: "", color = Color.White, style = MaterialTheme.typography.titleMedium); Text(p?.let { dayName(it.ts) + " " + hhmm(it.ts) } ?: "", color = Color.White.copy(alpha = .75f), style = MaterialTheme.typography.bodySmall) }
            if (p != null && p.path.isNotEmpty()) {
                IconButton({ if (Media.saveImage(c, p.path)) toast(c, "Galeriye kaydedildi") else Media.shareFile(c, p) }) { Icon(Icons.Rounded.Download, "Kaydet", tint = Color.White) }
                IconButton({ Media.shareFile(c, p) }) { Icon(Icons.Rounded.Share, "Paylaş", tint = Color.White) }
            }
        }
        if (!p?.text.isNullOrBlank()) Text(p!!.text, Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = .6f)).navigationBarsPadding().padding(18.dp), color = Color.White)
    }
}
