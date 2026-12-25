package com.eray.borazan

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay

/** Kilit ekranının üstünde yalnızca aramayı gösterir; sohbetlere buradan geçilmez. */
class CallActivity : ComponentActivity() {
    private val answer = mutableStateOf(false)
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Engine.init(this)
        volumeControlStream = AudioManager.STREAM_VOICE_CALL
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        if (b == null) answer.value = intent.getBooleanExtra("answer", false)
        setContent { BorazanTheme { CallScreen(answer) { finish() } } }
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); if (i.getBooleanExtra("answer", false)) answer.value = true }
    override fun onKeyDown(k: Int, e: KeyEvent?): Boolean {
        if ((k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_VOLUME_UP) && Calls.state.value?.ph == Ph.INCOMING) { Horn.stopRing(); return true }
        return super.onKeyDown(k, e)
    }
    companion object {
        fun intent(c: Context, answer: Boolean = false): Intent = Intent(c, CallActivity::class.java).putExtra("answer", answer).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        fun open(c: Context) = try { c.startActivity(intent(c)) } catch (e: Exception) { }
    }
}

fun micOk(c: Context) = ContextCompat.checkSelfPermission(c, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/** Mikrofon iznini isteyip arar. */
@Composable fun rememberCaller(): (String) -> Unit {
    val c = LocalContext.current; var room by remember { mutableStateOf("") }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) Calls.dial(room) else toast(c, "Aramak için mikrofon izni gerekli") }
    return { r -> room = r
        if (Net.state.value == 0) toast(c, "İnternet bağlantısı yok") else if (micOk(c)) Calls.dial(r) else ask.launch(Manifest.permission.RECORD_AUDIO) }
}

@Composable fun callStatus(s: CallUi): String {
    var n by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(s.since, s.ph) { while (s.ph == Ph.ACTIVE) { n = System.currentTimeMillis(); delay(500) } }
    return when (s.ph) {
        Ph.INCOMING -> "Seni arıyor"; Ph.DIALING -> "Aranıyor…"; Ph.RINGING -> "Çalıyor…"; Ph.CONNECTING -> "Bağlanıyor…"
        Ph.ACTIVE -> Calls.clock(((n - s.since) / 1000).coerceAtLeast(0)); Ph.ENDED -> s.note
    }
}

@Composable private fun CallScreen(answer: MutableState<Boolean>, close: () -> Unit) {
    val c = LocalContext.current; val live by Calls.state.collectAsState(); var last by remember { mutableStateOf(live) }
    LaunchedEffect(live) { if (live != null) last = live else { delay(50); if (Calls.state.value == null) close() } }
    val s = live ?: last ?: return
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) Calls.accept() else { toast(c, "Konuşmak için mikrofon izni gerekli") } }
    fun take() { if (micOk(c)) Calls.accept() else ask.launch(Manifest.permission.RECORD_AUDIO) }
    LaunchedEffect(answer.value) { if (answer.value) { answer.value = false; if (s.ph == Ph.INCOMING) take() } }
    val ac = LocalLook.current.accent
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF3A2466), Color(0xFF1B1233), Color(0xFF120C20)))).systemBarsPadding().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().height(48.dp)) {
            val locked = remember(s.ph) { c.getSystemService(KeyguardManager::class.java).isKeyguardLocked }
            if (!locked && s.ph != Ph.ENDED) IconButton(close) { Icon(Icons.Rounded.KeyboardArrowDown, "Küçült", tint = Color.White) }
        }
        Spacer(Modifier.weight(.7f))
        val waiting = s.ph in setOf(Ph.INCOMING, Ph.DIALING, Ph.RINGING, Ph.CONNECTING)
        Box(Modifier.size(260.dp), Alignment.Center) {
            if (waiting) {
                val t by rememberInfiniteTransition(label = "dalga").animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "dalga")
                Canvas(Modifier.fillMaxSize()) { for (i in 0..2) { val k = (t + i / 3f) % 1f; drawCircle(ac.a.copy(alpha = (1 - k) * .55f), 72.dp.toPx() + k * 56.dp.toPx(), style = Stroke(3.dp.toPx())) } }
            }
            Face(s.avatar, s.color, 144.dp)
        }
        Text(s.name, Modifier.padding(top = 14.dp), color = Color.White, style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(callStatus(s), Modifier.padding(top = 6.dp), color = Color(0xFFD9CDEB), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(if (s.relay && s.ph == Ph.ACTIVE) "Yedek hat · ses biraz gecikebilir" else if (s.muted && s.ph == Ph.ACTIVE) "Mikrofonun kapalı" else "", Modifier.padding(top = 6.dp), color = Color(0xFFB7ACCB), style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.weight(1f))
        if (s.ph == Ph.INCOMING) Row(Modifier.fillMaxWidth().padding(bottom = 36.dp), Arrangement.SpaceEvenly) {
            Round(Icons.Rounded.CallEnd, "Reddet", Color(0xFFE5484D), Color.White, 76) { Calls.hangup() }
            Round(Icons.Rounded.Call, "Cevapla", Color(0xFF2FAE6E), Color.White, 76) { take() }
        } else if (s.ph != Ph.ENDED) Row(Modifier.fillMaxWidth().padding(bottom = 36.dp), Arrangement.SpaceEvenly) {
            val off = Color.White.copy(alpha = .14f)
            Round(if (s.muted) Icons.Rounded.MicOff else Icons.Rounded.Mic, if (s.muted) "Sesimi aç" else "Sessiz", if (s.muted) Color.White else off, if (s.muted) Color(0xFF241A38) else Color.White) { Calls.mute() }
            Round(Icons.Rounded.CallEnd, "Kapat", Color(0xFFE5484D), Color.White) { Calls.hangup() }
            Round(Icons.Rounded.VolumeUp, "Hoparlör", if (s.speaker) Color.White else off, if (s.speaker) Color(0xFF241A38) else Color.White) { Calls.speaker() }
        } else Spacer(Modifier.height(140.dp))
    }
}

@Composable private fun Round(icon: ImageVector, text: String, bg: Color, fg: Color, size: Int = 68, onClick: () -> Unit) = Column(Modifier.width(96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(bg).clickable(onClickLabel = text, onClick = onClick), Alignment.Center) { Icon(icon, text, Modifier.size(30.dp), tint = fg) }
    Text(text, Modifier.padding(top = 8.dp), color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1)
}

/** Görüşme küçültülünce ana ekranlarda görünen dönüş şeridi. */
@Composable fun CallBar() {
    val c = LocalContext.current; val s = Calls.state.collectAsState().value ?: return
    if (s.ph == Ph.ENDED) return
    Row(Modifier.fillMaxWidth().background(Color(0xFF1E7A4C)).clickable { CallActivity.open(c) }.statusBarsPadding().padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Call, null, Modifier.size(18.dp), tint = Color.White)
        Text("${s.name} · ${callStatus(s)}", Modifier.weight(1f).padding(start = 10.dp), color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("Aramaya dön", color = Color.White, style = MaterialTheme.typography.labelMedium)
    }
}
