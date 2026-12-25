package com.eray.borazan

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

sealed class Screen {
    data object Home : Screen()
    data class Chat(val room: String) : Screen()
    data class Info(val room: String) : Screen()
    data object Settings : Screen()
    data class Photo(val msg: String) : Screen()
    data object Starred : Screen()
}

object Nav {
    val stack = mutableStateListOf<Screen>(Screen.Home)
    val share = mutableStateOf<Pair<String?, Uri?>?>(null)
    fun go(s: Screen) { if (stack.last() != s) stack.add(s) }
    fun back() { if (stack.size > 1) stack.removeAt(stack.size - 1) }
    fun chat(room: String) { while (stack.size > 1) stack.removeAt(stack.size - 1); stack.add(Screen.Chat(room)) }
    fun home() { while (stack.size > 1) stack.removeAt(stack.size - 1) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Engine.init(this)
        if (b == null) take(intent)
        setContent {
            val dark = isDark()
            val onCall = Calls.state.collectAsState().value.let { it != null && it.ph != Ph.ENDED }
            LaunchedEffect(dark, onCall) {
                val s = if (dark || onCall) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
                enableEdgeToEdge(s, if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0))
            }
            BorazanTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if (!Prefs.setupDone || Prefs.name.isBlank()) Welcome() else Column {
                        val call = Calls.state.collectAsState().value
                        CallBar()
                        Box(Modifier.weight(1f).then(if (call != null && call.ph != Ph.ENDED) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier)) { Root() }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); take(intent) }

    private fun take(i: Intent?) {
        i ?: return
        i.getStringExtra("room")?.let { r -> Horn.stop(); if (Engine.db.room(r) != null) Nav.chat(r) }
        if (i.action == Intent.ACTION_SEND) {
            @Suppress("DEPRECATION") val u = i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM); val t = i.getStringExtra(Intent.EXTRA_TEXT)
            if (u != null || t != null) { Nav.home(); Nav.share.value = t to u }
        }
    }

    override fun onStart() {
        super.onStart(); Engine.foreground = true
        ListenService.start(this); Net.kick(); Engine.presence(true)
        Engine.openRoom?.let { Engine.markRead(it) }
    }
    override fun onStop() { super.onStop(); Engine.foreground = false; Engine.presence(false) }
}

@Composable fun Root() {
    BackHandler(Nav.stack.size > 1) { Nav.back() }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(50_000); if (Engine.foreground) Engine.presence(true) } }
    val top = Nav.stack.last(); val depth = Nav.stack.size
    AnimatedContent(top to depth, transitionSpec = {
        if (targetState.second >= initialState.second) (slideInHorizontally { it / 5 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 8 } + fadeOut())
        else (slideInHorizontally { -it / 8 } + fadeIn()) togetherWith (slideOutHorizontally { it / 5 } + fadeOut())
    }, label = "ekran") { (s, _) ->
        when (s) {
            is Screen.Home -> HomeScreen()
            is Screen.Chat -> ChatScreen(s.room)
            is Screen.Info -> InfoScreen(s.room)
            is Screen.Settings -> SettingsScreen()
            is Screen.Photo -> PhotoScreen(s.msg)
            is Screen.Starred -> StarredScreen()
        }
    }
}

val Faces = listOf("🎺", "🦊", "🐼", "🦁", "🐯", "🦄", "🐸", "🐙", "🦉", "🐧", "🐝", "🦋", "🐬", "🌵", "🍉", "🍕", "⚽", "🎸", "🎧", "🎮", "🚀", "🌙", "⚡", "🔥", "👑", "🤠", "😎", "🤖", "👻", "🧿")

@Composable fun FacePicker(avatar: String, color: Int, onAvatar: (String) -> Unit, onColor: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Faces.forEach { e ->
                Box(Modifier.size(44.dp).clip(CircleShape).background(if (e == avatar) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .border(2.dp, if (e == avatar) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape).clickable { onAvatar(e) }, Alignment.Center) { Text(e, fontSize = 23.sp) }
            }
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AvatarColors.indices.forEach { i ->
                Box(Modifier.size(34.dp).clip(CircleShape).border(2.dp, if (i == color) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape).clickable { onColor(i) }.padding(4.dp)) { Face("", i, 26.dp) }
            }
        }
    }
}

@Composable private fun Welcome() {
    var step by remember { mutableIntStateOf(if (Prefs.name.isBlank()) 0 else 1) }
    AnimatedContent(step, transitionSpec = { (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 } + fadeOut()) }, label = "adim") { s ->
        if (s == 0) NameStep { step = 1 } else PermissionStep()
    }
}

@Composable private fun NameStep(next: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var avatar by remember { mutableStateOf(Faces.random()) }
    var color by remember { mutableIntStateOf((0..9).random()) }
    val focus = LocalFocusManager.current
    val ok = name.trim().length >= 2
    fun done() { if (ok) { focus.clearFocus(); Prefs.name = name.trim(); Prefs.avatar = avatar; Prefs.color = color; next() } }
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(12.dp))
        Box(contentAlignment = Alignment.BottomEnd) {
            Face(avatar, color, 116.dp)
            Image(painterResource(R.drawable.ic_logo), null, Modifier.size(52.dp).offset(14.dp, 8.dp).clip(CircleShape).background(Color(0xFF2A1A4D)))
        }
        Spacer(Modifier.height(20.dp))
        Text("Borazan", style = MaterialTheme.typography.displaySmall)
        Text("Adını yaz, sohbete gir. Bir daha sorulmaz.", style = MaterialTheme.typography.bodyLarge, color = LocalLook.current.dim, textAlign = TextAlign.Center)
        Spacer(Modifier.height(22.dp))
        OutlinedTextField(name, { name = it.replace("\n", "").take(24) }, Modifier.fillMaxWidth(), label = { Text("Adın") }, singleLine = true, shape = RoundedCornerShape(18.dp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { done() }),
            supportingText = { Text("Mesajlarının hemen üstünde küçük yazıyla görünür.") })
        Spacer(Modifier.height(14.dp))
        FacePicker(avatar, color, { avatar = it }, { color = it })
        Spacer(Modifier.height(24.dp))
        Button({ done() }, Modifier.fillMaxWidth().height(56.dp), enabled = ok, shape = RoundedCornerShape(18.dp)) { Text("Devam et", style = MaterialTheme.typography.titleMedium) }
    }
}

fun batteryFree(c: Context) = c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)
fun canNotify(c: Context) = androidx.core.app.NotificationManagerCompat.from(c).areNotificationsEnabled()
@Suppress("BatteryLife") fun askBattery(c: Context) {
    try { c.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + c.packageName))) }
    catch (e: Exception) { try { c.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (x: Exception) { } }
}
fun openAppSettings(c: Context) = try { c.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.packageName))) } catch (e: Exception) { }

/** Üretici telefonlarında gizli "otomatik başlatma" ekranını açmayı dener. */
fun openAutoStart(c: Context) {
    val list = listOf("com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity", "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
        "com.oplus.safecenter" to "com.oplus.safecenter.permission.startup.StartupAppListActivity", "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
        "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity", "com.samsung.android.lool" to "com.samsung.android.sm.battery.ui.BatteryActivity")
    for ((p, a) in list) try { c.startActivity(Intent().setClassName(p, a)); return } catch (e: Exception) { }
    openAppSettings(c)
}

/** Ayar ekranından dönünce izinleri yeniden okur. */
@Composable fun resumeTick(): Int {
    var n by remember { mutableIntStateOf(0) }
    val c = LocalContext.current as ComponentActivity
    DisposableEffect(c) {
        val o = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) n++ }
        c.lifecycle.addObserver(o); onDispose { c.lifecycle.removeObserver(o) }
    }
    return n
}

@Composable private fun PermissionStep() {
    val c = LocalContext.current
    val tick = resumeTick(); var again by remember { mutableIntStateOf(0) }
    val notif = remember(tick, again) { canNotify(c) }; val bat = remember(tick, again) { batteryFree(c) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { again++; if (!it && !canNotify(c)) openAppSettings(c) }
    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Spacer(Modifier.height(8.dp))
        Text("Trompet hiç susmasın", style = MaterialTheme.typography.headlineLarge)
        Text("Ekran kapalıyken bile yeni mesajda trompet son sesle çalar. Bunun için iki izin gerekiyor.", style = MaterialTheme.typography.bodyLarge, color = LocalLook.current.dim)
        Spacer(Modifier.height(4.dp))
        StepCard(Icons.Rounded.NotificationsActive, "Bildirimler", "Mesajı kilit ekranında gösterir.", notif) {
            if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else openAppSettings(c)
        }
        StepCard(Icons.Rounded.BatteryChargingFull, "Arka planda çalışma", "Telefon uykudayken bağlantı kopmaz.", bat) { askBattery(c) }
        OutlinedButton({ Horn.test(Prefs.tune) }, Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(18.dp)) {
            Icon(Icons.Rounded.VolumeUp, null); Spacer(Modifier.width(8.dp)); Text("Trompeti dene (yüksek ses!)")
        }
        Text("Sesi, melodiyi ve sessiz saatleri Ayarlar'dan değiştirebilirsin. Xiaomi, Oppo, Vivo ve Huawei'de ayrıca “otomatik başlatma” iznini aç.", style = MaterialTheme.typography.bodySmall, color = LocalLook.current.dim)
        Spacer(Modifier.height(8.dp))
        Button({ Horn.stop(); Prefs.setupDone = true; ListenService.start(c); Engine.bump() }, Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(18.dp)) { Text("Sohbete başla", style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable private fun StepCard(icon: ImageVector, title: String, sub: String, done: Boolean, onClick: () -> Unit) {
    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = LocalLook.current.dim)
            }
            if (done) Icon(Icons.Rounded.CheckCircle, "Tamam", tint = Color(0xFF2FAE6E)) else FilledTonalButton(onClick) { Text("İzin ver") }
        }
    }
}
