package br.com.mtcbase

import android.app.Activity
import android.Manifest
import android.content.pm.PackageManager
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.view.WindowManager
import android.view.SurfaceHolder
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.app.AlertDialog
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import com.pedro.common.ConnectChecker
import com.pedro.library.rtmp.RtmpCamera2
import com.pedro.library.view.OpenGlView

/** RTMPS HD camera/microphone test. No score/GIF compositing in this phase. */
class LiveStreamActivity : Activity(), ConnectChecker {
    private var camera: RtmpCamera2? = null
    private lateinit var status: TextView
    private lateinit var startButton: Button
    private lateinit var preview: OpenGlView
    private var endpoint: String? = null
    private var live = false
    private var previewReady = false
    private var autoStartPending = false
    private var watchUrl: String? = null

    private fun keepScreenAwake(enabled: Boolean) {
        if (enabled) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        autoStartPending = intent.getBooleanExtra("autoStart", false)
        watchUrl = intent.getStringExtra("watchUrl")?.takeIf { it.startsWith("https://www.youtube.com/watch?v=") }
        intent.removeExtra("watchUrl")
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        val server = intent.getStringExtra("server").orEmpty().trimEnd('/')
        val key = intent.getStringExtra("key").orEmpty()
        // The key is never written to preferences, logs or the interface.
        endpoint = if (server.startsWith("rtmps://") && key.isNotBlank()) "$server/$key" else null
        intent.removeExtra("key")
        intent.removeExtra("server")
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(12, 19, 30))
            setPadding(12, 8, 12, 8)
        }
        preview = OpenGlView(this)
        layout.addView(preview, LinearLayout.LayoutParams(-1, 0, 1f))
        status = TextView(this).apply { text = "Pronto para iniciar teste RTMPS • 720p / 30 fps"; setTextColor(Color.WHITE); textSize = 15f; gravity = Gravity.CENTER }
        layout.addView(status, LinearLayout.LayoutParams(-1, 44))
        val buttons = LinearLayout(this)
        startButton = Button(this).apply { text = "INICIAR LIVE"; setOnClickListener { confirmStart() } }
        buttons.addView(startButton, LinearLayout.LayoutParams(0, -2, 1f))
        buttons.addView(Button(this).apply { text = "PARAR / VOLTAR"; setOnClickListener { stopAndExit() } }, LinearLayout.LayoutParams(0, -2, 1f))
        layout.addView(buttons)

        val sharing = LinearLayout(this)
        sharing.addView(Button(this).apply {
            text = "COPIAR LINK"
            isEnabled = watchUrl != null
            setOnClickListener {
                val url = watchUrl ?: return@setOnClickListener
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Live AVP Live", url))
                Toast.makeText(this@LiveStreamActivity, "Link copiado", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        sharing.addView(Button(this).apply {
            text = "COMPARTILHAR"
            isEnabled = watchUrl != null
            setOnClickListener {
                val url = watchUrl ?: return@setOnClickListener
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "Transmissão Oficial dos Pais das Atletas\n" + url)
                }
                startActivity(Intent.createChooser(share, "Compartilhar transmissão"))
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        layout.addView(sharing)
        setContentView(layout)
        startButton.isEnabled = false
        if (endpoint == null) { status.text = "Selecione e valide uma live antes de iniciar."; startButton.isEnabled = false }
        else if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED ||
                 checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            status.text = "Permissões de câmera e microfone necessárias"
            startButton.isEnabled = false
        } else {
            camera = RtmpCamera2(preview, this)
            status.text = "Aguardando superfície da câmera..."
            preview.holder.addCallback(object : SurfaceHolder.Callback {
                override fun surfaceCreated(holder: SurfaceHolder) {
                    if (isFinishing || isDestroyed) return
                    try {
                        camera?.startPreview()
                        previewReady = true
                        startButton.isEnabled = true
                        status.text = "Prévia ativa • pronto para iniciar teste RTMPS"
                        if (autoStartPending) {
                            autoStartPending = false
                            start()
                        }
                    } catch (e: Exception) {
                        previewReady = false
                        startButton.isEnabled = false
                        status.text = "Prévia indisponível: ${e.localizedMessage}"
                    }
                }
                override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
                override fun surfaceDestroyed(holder: SurfaceHolder) {
                    previewReady = false
                    startButton.isEnabled = false
                    if (camera?.isStreaming != true) {
                        try { camera?.stopPreview() } catch (_: Exception) {}
                    }
                }
            })
        }
    }

    private fun confirmStart() {
        if (live || endpoint == null || !previewReady) return
        AlertDialog.Builder(this)
            .setTitle("Iniciar transmissão real?")
            .setMessage("O vídeo e o áudio do celular serão enviados para a live selecionada no YouTube. Use uma live privada para o primeiro teste.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("INICIAR") { _, _ -> start() }
            .show()
    }

    private fun start() {
        val stream = camera ?: return
        try {
            // Preserve camera preview while preparing video and audio encoders.
            val videoReady = stream.prepareVideo(1280, 720, 30, 2500 * 1024, 2, 0)
            val audioReady = stream.prepareAudio(64 * 1024, 44100, true)
            if (!videoReady || !audioReady) {
                status.text = "Não foi possível preparar os codificadores H.264/AAC"
                return
            }
            stream.startStream(endpoint!!)
            keepScreenAwake(true)
            live = true
            startButton.isEnabled = false
            status.text = "Conectando ao YouTube..."
        } catch (e: Exception) {
            keepScreenAwake(false)
            live = false
            status.text = "Falha ao iniciar: ${e.localizedMessage}"
        }
    }

    private fun stopAndExit() {
        keepScreenAwake(false)
        try { if (camera?.isStreaming == true) camera?.stopStream() } catch (_: Exception) {}
        live = false
        finish()
    }

    override fun onConnectionStarted(url: String) { runOnUiThread { status.text = "Conectando ao servidor RTMPS..." } }
    override fun onConnectionSuccess() { runOnUiThread { status.text = "● RTMPS conectado — aguardando taxa de envio" } }
    override fun onConnectionFailed(reason: String) {
        runOnUiThread {
            keepScreenAwake(false)
            status.text = "Falha RTMPS: $reason"
            try { camera?.stopStream() } catch (_: Exception) {}
            live = false
            startButton.isEnabled = true
        }
    }
    override fun onDisconnect() { runOnUiThread { keepScreenAwake(false); status.text = "Transmissão encerrada"; live = false; startButton.isEnabled = true } }
    override fun onAuthError() { runOnUiThread { keepScreenAwake(false); status.text = "Erro de autenticação RTMPS"; try { camera?.stopStream() } catch (_: Exception) {} } }
    override fun onAuthSuccess() {}
    override fun onNewBitrate(bitrate: Long) {
        runOnUiThread {
            if (!live || camera?.isStreaming != true) return@runOnUiThread
            val kbps = bitrate / 1000L
            status.text = if (kbps > 0L) "● RTMPS conectado • envio: ${kbps} kbps" else "● RTMPS conectado • sem dados enviados (0 kbps)"
        }
    }

    override fun onDestroy() {
        keepScreenAwake(false)
        try { if (camera?.isStreaming == true) camera?.stopStream() else camera?.stopPreview() } catch (_: Exception) {}
        camera = null
        endpoint = null
        super.onDestroy()
    }
}
