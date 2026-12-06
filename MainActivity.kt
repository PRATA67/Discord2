package com.discord2.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.text.InputType
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.Base64
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import io.livekit.android.AudioOptions
import io.livekit.android.AudioType
import io.livekit.android.LiveKit
import io.livekit.android.LiveKitOverrides
import io.livekit.android.RoomOptions
import io.livekit.android.audio.AudioBufferCallback
import io.livekit.android.audio.ScreenAudioCapturer
import io.livekit.android.events.RoomEvent
import io.livekit.android.renderer.SurfaceViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.participant.AudioTrackPublishDefaults
import io.livekit.android.room.track.LocalAudioTrack
import io.livekit.android.room.track.LocalAudioTrackOptions
import io.livekit.android.room.track.LocalVideoTrack
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

const val ACTION_MUTE = "com.discord2.app.MUTE"
const val ACTION_LEAVE = "com.discord2.app.LEAVE"

private val BG = Color.parseColor("#313338")
private val SIDE = Color.parseColor("#2B2D31")
private val DARK = Color.parseColor("#1E1F22")
private val BLURPLE = Color.parseColor("#5865F2")
private val GREEN = Color.parseColor("#23A55A")
private val RED = Color.parseColor("#F23F42")
private val GRAY = Color.parseColor("#4E5058")
private val TXT = Color.parseColor("#F2F3F5")
private val MUTED = Color.parseColor("#949BA4")

class Perfil {
    var nome = ""
    var avatar: Bitmap? = null
    var mudo = false
}

class Tile(val root: LinearLayout, val av: AvatarView, val nome: TextView, val mic: TextView)

// Silencia so a voz (microfone) e deixa o som da tela passar
class MuteWrapper(private val inner: AudioBufferCallback) : AudioBufferCallback {
    @Volatile
    var mudo = false

    override fun onBuffer(
        buffer: ByteBuffer,
        audioFormat: Int,
        channelCount: Int,
        sampleRate: Int,
        bytesRead: Int,
        captureTimeNs: Long
    ) = run {
        if (mudo) {
            val n = minOf(bytesRead, buffer.capacity())
            for (i in 0 until n) buffer.put(i, 0.toByte())
        }
        inner.onBuffer(buffer, audioFormat, channelCount, sampleRate, bytesRead, captureTimeNs)
    }
}

class AvatarView(ctx: Context, sizeDp: Int) : FrameLayout(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val img = ImageView(ctx)
    private val ini = TextView(ctx)
    private val inner = FrameLayout(ctx)
    private val ringBg = GradientDrawable()
    private var lastBm: Bitmap? = null

    init {
        val pad = (3 * d).toInt()
        ringBg.shape = GradientDrawable.OVAL
        ringBg.setColor(Color.TRANSPARENT)
        background = ringBg
        setPadding(pad, pad, pad, pad)
        inner.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) {
                o.setOval(0, 0, v.width, v.height)
            }
        }
        inner.clipToOutline = true
        img.scaleType = ImageView.ScaleType.CENTER_CROP
        inner.addView(img, LayoutParams(-1, -1))
        ini.gravity = Gravity.CENTER
        ini.setTextColor(Color.WHITE)
        ini.typeface = Typeface.DEFAULT_BOLD
        ini.textSize = sizeDp * 0.36f
        inner.addView(ini, LayoutParams(-1, -1))
        addView(inner, LayoutParams(-1, -1))
    }

    fun set(bm: Bitmap?, nome: String, cor: Int) {
        if (bm != null) {
            if (bm !== lastBm) {
                img.setImageBitmap(bm)
                lastBm = bm
            }
            img.visibility = View.VISIBLE
            ini.visibility = View.GONE
        } else {
            lastBm = null
            img.visibility = View.GONE
            ini.visibility = View.VISIBLE
            ini.text = nome.take(1).uppercase()
            inner.setBackgroundColor(cor)
        }
    }

    fun ring(color: Int, widthDp: Int) {
        ringBg.setStroke((widthDp * d).toInt(), color)
    }
}

class CallService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val canal = intent?.getStringExtra("canal") ?: ""
        val muted = intent?.getBooleanExtra("muted", false) ?: false
        val share = intent?.getBooleanExtra("share", false) ?: false
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel("call", "Chamada", NotificationManager.IMPORTANCE_LOW)
            )
            fun pi(a: String): PendingIntent = PendingIntent.getBroadcast(
                this, a.hashCode(), Intent(a).setPackage(packageName),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val abrir = PendingIntent.getActivity(
                this, 0,
                Intent(this, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                ),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val ic = Icon.createWithResource(this, R.drawable.ic_notif)
            val n = Notification.Builder(this, "call")
                .setContentTitle("Discord2 - " + canal)
                .setContentText(
                    (if (share) "Transmitindo a tela - " else "") +
                        (if (muted) "Microfone mutado" else "Microfone ligado")
                )
                .setSmallIcon(R.drawable.ic_notif)
                .setContentIntent(abrir)
                .setOngoing(true)
                .addAction(
                    Notification.Action.Builder(ic, if (muted) "Desmutar" else "Mutar", pi(ACTION_MUTE)).build()
                )
                .addAction(Notification.Action.Builder(ic, "Sair", pi(ACTION_LEAVE)).build())
                .build()
            if (Build.VERSION.SDK_INT >= 29) {
                val tipo = if (share)
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                else ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                startForeground(1, n, tipo)
            } else {
                startForeground(1, n)
            }
        } catch (e: Throwable) {
            getSharedPreferences("cfg", MODE_PRIVATE).edit()
                .putString("crash", "Servico: " + e.toString()).commit()
            stopSelf()
        }
        return START_NOT_STICKY
    }
}

class MainActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("cfg", MODE_PRIVATE) }

    private var room: Room? = null
    private var capturer: ScreenAudioCapturer? = null
    private var wrapper: MuteWrapper? = null
    private var currentTrack: VideoTrack? = null
    private var sharing = false
    private var micOn = true
    private var fullscreen = false
    private var callJob: Job? = null
    private var homeJob: Job? = null
    private var screen = "home"
    private var canal = ""

    private var url = ""
    private var apiKey = ""
    private var secret = ""
    private var pNome = ""
    private var pAvatar = ""
    private var meuAvatar: Bitmap? = null
    private var tmpAvatar = ""
    private var editNome = ""
    private var hq = true
    private var canais = mutableListOf<String>()

    private val perfis = HashMap<String, Perfil>()
    private val tiles = HashMap<String, Tile>()
    private val canalSubs = HashMap<String, TextView>()

    private lateinit var renderer: SurfaceViewRenderer
    private lateinit var tvSub: TextView
    private lateinit var strip: LinearLayout
    private lateinit var stripScroll: View
    private lateinit var chatBox: LinearLayout
    private lateinit var chatScroll: ScrollView
    private lateinit var etChat: EditText
    private lateinit var chatRow: View
    private lateinit var videoBox: FrameLayout
    private lateinit var hint: TextView
    private lateinit var topBar: View
    private lateinit var controls: View
    private lateinit var btnMic: TextView
    private lateinit var btnShare: TextView
    private lateinit var etNome: EditText

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            if (screen != "call") return
            when (i?.action) {
                ACTION_MUTE -> toggleMic()
                ACTION_LEAVE -> leaveCall()
            }
        }
    }

    private val captureLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val data = r.data
            if (r.resultCode == Activity.RESULT_OK && data != null) {
                lifecycleScope.launch { startShare(data) }
            }
        }

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            joinRoom()
        }

    private val pickAvatar =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                carregarImagem(uri, 96, 96, 60)?.let { tmpAvatar = it }
            }
            renderEdit()
        }

    // ---------- utilidades ----------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    private fun lp(w: Int, h: Int, wt: Float = 0f) = LinearLayout.LayoutParams(w, h, wt)

    private fun nomeCanal(c: String): String =
        c.replace("-", " ").replaceFirstChar { it.uppercase() }

    private fun rr(color: Int, r: Int = 12): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(r).toFloat()
        return g
    }

    private fun txt(s: String, size: Float = 15f, color: Int = TXT, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = s
        t.textSize = size
        t.setTextColor(color)
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
        return t
    }

    private fun btn(label: String, bg: Int, onClick: () -> Unit): TextView {
        val t = txt(label, 15f, Color.WHITE, true)
        t.gravity = Gravity.CENTER
        t.setPadding(dp(16), dp(12), dp(16), dp(12))
        t.background = rr(bg, 10)
        t.setOnClickListener { onClick() }
        return t
    }

    private fun circleBtn(label: String, color: Int, onClick: () -> Unit): TextView {
        val t = txt(label, 22f, Color.WHITE)
        t.gravity = Gravity.CENTER
        val g = GradientDrawable()
        g.shape = GradientDrawable.OVAL
        g.setColor(color)
        t.background = g
        t.setOnClickListener { onClick() }
        return t
    }

    private fun pagina(pad: Int = 16): LinearLayout {
        val sv = ScrollView(this)
        sv.setBackgroundColor(BG)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(pad), dp(if (pad == 0) 0 else 24), dp(pad), dp(24))
        sv.addView(col)
        setContentView(sv)
        return col
    }

    private fun campo(col: LinearLayout, hintTxt: String, value: String, secretField: Boolean): EditText {
        val e = EditText(this)
        e.hint = hintTxt
        e.setText(value)
        e.setTextColor(TXT)
        e.setHintTextColor(MUTED)
        e.background = rr(DARK, 10)
        e.setPadding(dp(14), dp(12), dp(14), dp(12))
        e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
            (if (secretField) InputType.TYPE_TEXT_VARIATION_PASSWORD else 0)
        col.addView(e, lp(-1, -2).apply { bottomMargin = dp(10) })
        return e
    }

    private fun corDe(n: String): Int {
        val cs = intArrayOf(
            BLURPLE, GREEN, RED,
            Color.parseColor("#F0B232"), Color.parseColor("#EB459E"), Color.parseColor("#3BA5C3")
        )
        return cs[(n.hashCode() and 0x7fffffff) % cs.size]
    }

    // ---------- ciclo de vida ----------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val old = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val lines = Log.getStackTraceString(e).lines()
                val keep = lines.filterIndexed { i, l -> i < 6 || l.startsWith("Caused by") }
                getSharedPreferences("cfg", MODE_PRIVATE).edit()
                    .putString("crash", keep.joinToString("\n").take(1800)).commit()
            } catch (_: Throwable) {}
            old?.uncaughtException(t, e)
        }
        window.statusBarColor = DARK
        window.navigationBarColor = DARK
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        url = prefs.getString("url", "") ?: ""
        apiKey = prefs.getString("key", "") ?: ""
        secret = prefs.getString("secret", "") ?: ""
        pNome = prefs.getString("p_nome", "") ?: ""
        pAvatar = prefs.getString("p_avatar", "") ?: ""
        meuAvatar = decodeB64(pAvatar)
        hq = prefs.getBoolean("hq", true)
        canais = (prefs.getString("canais2", "call-1,call-2,call-3,call-4,call-5,call-6") ?: "")
            .split(",").filter { it.isNotBlank() }.toMutableList()

        ContextCompat.registerReceiver(
            this, receiver,
            IntentFilter().apply {
                addAction(ACTION_MUTE)
                addAction(ACTION_LEAVE)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    fullscreen -> toggleFullscreen()
                    screen == "call" -> moveTaskToBack(true)
                    screen == "home" -> finish()
                    else -> showHome()
                }
            }
        })

        if (cfgOk()) showHome() else showConfig()
    }

    override fun onDestroy() {
        super.onDestroy()
        try { unregisterReceiver(receiver) } catch (_: Throwable) {}
        cleanupCall()
    }

    private fun cfgOk() = url.startsWith("ws") && apiKey.isNotEmpty() && secret.isNotEmpty()

    private fun stopHome() {
        homeJob?.cancel()
        homeJob = null
    }

    // ---------- imagens ----------

    private fun carregarImagem(uri: Uri, w: Int, h: Int, q: Int): String? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var s = 1
            while (bounds.outWidth / (s * 2) >= w * 2 && bounds.outHeight / (s * 2) >= h * 2) s *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = s }
            val bm = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return null
            val scale = maxOf(w.toFloat() / bm.width, h.toFloat() / bm.height)
            val sw = maxOf((bm.width * scale).toInt(), w)
            val sh = maxOf((bm.height * scale).toInt(), h)
            val scaled = Bitmap.createScaledBitmap(bm, sw, sh, true)
            val out = Bitmap.createBitmap(scaled, (sw - w) / 2, (sh - h) / 2, w, h)
            val bos = ByteArrayOutputStream()
            out.compress(Bitmap.CompressFormat.JPEG, q, bos)
            Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
        } catch (e: Throwable) {
            null
        }
    }

    private fun decodeB64(s: String?): Bitmap? {
        return try {
            if (s.isNullOrEmpty()) null
            else {
                val b = Base64.decode(s, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(b, 0, b.size)
            }
        } catch (e: Throwable) {
            null
        }
    }

    // ---------- tela: conexao ----------

    private fun showConfig() {
        stopHome()
        screen = "config"
        val col = pagina()
        col.addView(txt("Conexão", 24f, TXT, true))
        col.addView(txt("Dados do seu projeto LiveKit", 13f, MUTED).apply { setPadding(0, 0, 0, dp(14)) })
        val eUrl = campo(col, "URL (wss://...)", url, false)
        val eKey = campo(col, "API Key", apiKey, false)
        val eSec = campo(col, "API Secret", secret, true)
        col.addView(btn("Salvar", BLURPLE) {
            url = eUrl.text.toString().trim()
            apiKey = eKey.text.toString().trim()
            secret = eSec.text.toString().trim()
            if (!cfgOk()) {
                toast("Preencha a URL (wss://...), a API Key e o API Secret")
                return@btn
            }
            prefs.edit().putString("url", url).putString("key", apiKey).putString("secret", secret).apply()
            if (pNome.isEmpty()) showEdit() else showHome()
        }, lp(-1, -2))
        if (cfgOk()) {
            col.addView(btn("Voltar", GRAY) { showHome() }, lp(-1, -2).apply { topMargin = dp(10) })
        }
    }

    // ---------- tela: inicio ----------

    private fun showHome() {
        stopHome()
        screen = "home"
        canalSubs.clear()
        val col = pagina(0)

        val crash = prefs.getString("crash", null)
        if (crash != null) {
            col.addView(TextView(this).apply {
                text = "ERRO DA ULTIMA VEZ (mande um print):\n\n" + crash
                setTextColor(Color.rgb(255, 120, 120))
                textSize = 11f
                setPadding(dp(16), dp(30), dp(16), dp(8))
             
