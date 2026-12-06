package com.discord2.app

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.text.InputType
import android.util.Base64
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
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
import io.livekit.android.LiveKit
import io.livekit.android.audio.ScreenAudioCapturer
import io.livekit.android.renderer.SurfaceViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.track.LocalAudioTrack
import io.livekit.android.room.track.LocalVideoTrack
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class CallService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel("call", "Chamada", NotificationManager.IMPORTANCE_LOW)
            )
            val n = Notification.Builder(this, "call")
                .setContentTitle("Compartilhando tela")
                .setContentText("Sua tela está sendo transmitida")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .build()
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(
                    1, n,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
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
    private var room: Room? = null
    private var capturer: ScreenAudioCapturer? = null
    private var currentTrack: VideoTrack? = null
    private var sharing = false
    private var micOn = true
    private var fullscreen = false
    private var cfg: Map<String, String> = emptyMap()

    private lateinit var renderer: SurfaceViewRenderer
    private lateinit var status: TextView
    private lateinit var names: TextView
    private lateinit var hint: TextView
    private lateinit var placeholder: TextView
    private lateinit var controls: LinearLayout
    private lateinit var btnMic: Button
    private lateinit var btnShare: Button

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

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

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
        showSetup()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (fullscreen) toggleFullscreen() else finish()
            }
        })
    }

    private fun showSetup() {
        val prefs = getSharedPreferences("cfg", MODE_PRIVATE)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(40), dp(16), dp(16))
        }
        col.addView(TextView(this).apply { text = "Discord2"; textSize = 26f })

        val crash = prefs.getString("crash", null)
        if (crash != null) {
            col.addView(TextView(this).apply {
                text = "ERRO DA ULTIMA VEZ (mande um print disto):\n\n" + crash
                setTextColor(Color.rgb(255, 120, 120))
                textSize = 11f
                setTextIsSelectable(true)
            })
            col.addView(Button(this).apply {
                text = "Limpar erro"
                setOnClickListener {
                    prefs.edit().remove("crash").apply()
                    showSetup()
                }
            })
        }

        val fields = LinkedHashMap<String, EditText>()
        fun add(key: String, label: String, secret: Boolean, def: String) {
            val e = EditText(this).apply {
                hint = label
                setText(prefs.getString(key, def))
                inputType = InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                    (if (secret) InputType.TYPE_TEXT_VARIATION_PASSWORD else 0)
            }
            fields[key] = e
            col.addView(e)
        }
        add("url", "URL (wss://...)", false, "")
        add("key", "API Key", false, "")
        add("secret", "API Secret", true, "")
        add("nome", "Seu nome", false, "")
        add("sala", "Nome da sala", false, "sala1")
        col.addView(Button(this).apply {
            text = "Entrar na sala"
            setOnClickListener {
                val m = HashMap<String, String>()
                val ed = prefs.edit()
                for ((k, v) in fields) {
                    m[k] = v.text.toString().trim()
                    ed.putString(k, m[k])
                }
                ed.apply()
                if (m.values.any { it.isEmpty() }) {
                    toast("Preencha todos os campos")
                    return@setOnClickListener
                }
                cfg = m
                permLauncher.launch(
                    arrayOf(
                        Manifest.permission.RECORD_AUDIO,
                        Manifest.permission.POST_NOTIFICATIONS
                    )
                )
            }
        })
        setContentView(ScrollView(this).apply { addView(col) })
    }

    private fun showRoom() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        status = TextView(this).apply {
            text = "Conectando..."
            setPadding(dp(12), dp(12), dp(12), dp(8))
        }
        root.addView(status)

        val box = FrameLayout(this)
        placeholder = TextView(this).apply {
            text = "Ninguém está compartilhando a tela"
            gravity = Gravity.CENTER
        }
        box.addView(placeholder, FrameLayout.LayoutParams(-1, -1))
        renderer = SurfaceViewRenderer(this).apply {
            visibility = View.GONE
            setOnClickListener { toggleFullscreen() }
        }
        box.addView(renderer, FrameLayout.LayoutParams(-1, -1))
        root.addView(box, LinearLayout.LayoutParams(-1, 0, 1f))

        hint = TextView(this).apply {
            text = "Toque no vídeo para tela cheia"
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        root.addView(hint)
        names = TextView(this).apply { setPadding(dp(12), dp(8), dp(12), dp(8)) }
        root.addView(names)

        controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(4), dp(8), dp(16))
        }
        btnMic = Button(this).apply {
            text = "Mic: ligado"
            setOnClickListener { toggleMic() }
        }
        btnShare = Button(this).apply {
            text = "Compartilhar tela"
            setOnClickListener { toggleShare() }
        }
        val btnLeave = Button(this).apply {
            text = "Sair"
            setOnClickListener { finish() }
        }
        controls.addView(btnMic, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(btnShare, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(btnLeave, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(controls)
        setContentView(root)
    }

    private fun makeToken(identity: String): String {
        fun clean(s: String) = s.replace("\"", "").replace("\\", "")
        fun b64(b: ByteArray) =
            Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val now = System.currentTimeMillis() / 1000
        val header = """{"alg":"HS256","typ":"JWT"}"""
        val payload = """{"iss":"${clean(cfg["key"]!!)}","sub":"${clean(identity)}","name":"${clean(cfg["nome"]!!)}","nbf":$now,"exp":${now + 21600},"video":{"room":"${clean(cfg["sala"]!!)}","roomJoin":true,"canPublish":true,"canSubscribe":true}}"""
        val data = b64(header.toByteArray()) + "." + b64(payload.toByteArray())
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(cfg["secret"]!!.toByteArray(), "HmacSHA256"))
        return data + "." + b64(mac.doFinal(data.toByteArray()))
    }

    private fun joinRoom() {
        showRoom()
        lifecycleScope.launch {
            try {
                val r = LiveKit.create(applicationContext)
                room = r
                r.initVideoRenderer(renderer)
                val identity = cfg["nome"] + "-" + (1000..9999).random()
                r.connect(cfg["url"]!!, makeToken(identity))
                r.localParticipant.setMicrophoneEnabled(true)
                status.text = "Conectado na sala: " + cfg["sala"]
                while (isActive) {
                    refresh()
                    delay(700)
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                status.text = "Erro: " + e.message
            }
        }
    }

    private fun refresh() {
        val r = room ?: return
        var track: VideoTrack? = null
        val list = mutableListOf((cfg["nome"] ?: "") + " (você)")
        for (p in r.remoteParticipants.values) {
            val nm = p.name
            list.add(if (!nm.isNullOrEmpty()) nm else (p.identity?.value ?: "?"))
            if (track == null) {
                track = p.getTrackPublication(Track.Source.SCREEN_SHARE)?.track as? VideoTrack
            }
        }
        names.text = "Na sala: " + list.joinToString(", ")
        if (track !== currentTrack) {
            try { currentTrack?.removeRenderer(renderer) } catch (_: Throwable) {}
            try { track?.addRenderer(renderer) } catch (_: Throwable) {}
            currentTrack = track
            val has = track != null
            renderer.visibility = if (has) View.VISIBLE else View.GONE
            placeholder.visibility = if (has) View.GONE else View.VISIBLE
            hint.visibility = if (has && !fullscreen) View.VISIBLE else View.GONE
            if (!has && fullscreen) toggleFullscreen()
        }
    }

    private fun toggleFullscreen() {
        fullscreen = !fullscreen
        val c = WindowCompat.getInsetsController(window, window.decorView)
        val vis = if (fullscreen) View.GONE else View.VISIBLE
        status.visibility = vis
        names.visibility = vis
        controls.visibility = vis
        hint.visibility = if (!fullscreen && currentTrack != null) View.VISIBLE else View.GONE
        if (fullscreen) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            c.hide(WindowInsetsCompat.Type.systemBars())
            c.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            c.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun toggleMic() {
        val r = room ?: return
        if (sharing) {
            toast("Durante o compartilhamento o microfone precisa ficar ligado")
            return
        }
        micOn = !micOn
        btnMic.text = if (micOn) "Mic: ligado" else "Mic: desligado"
        lifecycleScope.launch {
            try { r.localParticipant.setMicrophoneEnabled(micOn) } catch (_: Throwable) {}
        }
    }

    private fun toggleShare() {
        if (room == null) return
        if (!sharing) {
            val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            captureLauncher.launch(mpm.createScreenCaptureIntent())
        } else {
            stopShare()
        }
    }

    private suspend fun startShare(data: Intent) {
        val r = room ?: return
        var etapa = "iniciar servico"
        try {
            ContextCompat.startForegroundService(this, Intent(this, CallService::class.java))
            delay(800)
            etapa = "ligar microfone"
            r.localParticipant.setMicrophoneEnabled(true)
            micOn = true
            btnMic.text = "Mic: ligado"
            etapa = "publicar tela"
            r.localParticipant.setScreenShareEnabled(true, data)
            etapa = "capturar som da tela"
            val screenTrack =
                r.localParticipant.getTrackPublication(Track.Source.SCREEN_SHARE)?.track as? LocalVideoTrack
            val micTrack =
                r.localParticipant.getTrackPublication(Track.Source.MICROPHONE)?.track as? LocalAudioTrack
            if (screenTrack == null || micTrack == null) {
                toast("Tela iniciou, mas não foi possível ligar o som da tela")
            } else {
                val cap = ScreenAudioCapturer.createFromScreenShareTrack(screenTrack)
                capturer = cap
                micTrack.setAudioBufferCallback(cap)
            }
            sharing = true
            btnShare.text = "Parar tela"
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            status.text = "Falhou em: " + etapa + " -> " + e.toString()
            getSharedPreferences("cfg", MODE_PRIVATE).edit()
                .putString("crash", "Falhou em: " + etapa + "\n" + e.toString()).commit()
        }
    }

    private fun stopShare() {
        val r = room ?: return
        lifecycleScope.launch {
            try {
                (r.localParticipant.getTrackPublication(Track.Source.MICROPHONE)?.track as? LocalAudioTrack)
                    ?.setAudioBufferCallback(null)
                r.localParticipant.setScreenShareEnabled(false)
                capturer?.releaseAudioResources()
                capturer = null
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
            }
            stopService(Intent(this@MainActivity, CallService::class.java))
            sharing = false
            btnShare.text = "Compartilhar tela"
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try { capturer?.releaseAudioResources() } catch (_: Throwable) {}
        try { currentTrack?.removeRenderer(renderer) } catch (_: Throwable) {}
        try { room?.disconnect() } catch (_: Throwable) {}
        try { room?.release() } catch (_: Throwable) {}
        stopService(Intent(this, CallService::class.java))
    }
}
