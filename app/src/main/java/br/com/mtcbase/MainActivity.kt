package br.com.mtcbase

import android.app.Activity
import android.view.SurfaceHolder
import android.view.WindowManager
import com.pedro.common.ConnectChecker
import com.pedro.library.rtmp.RtmpCamera2
import com.pedro.library.view.OpenGlView
import com.pedro.encoder.input.gl.render.filters.`object`.ImageFilterRender
import com.pedro.encoder.input.gl.render.filters.`object`.GifFilterRender
import com.pedro.encoder.utils.gl.TranslateTo
import android.accounts.Account
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.common.api.Scope
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors
import android.os.Handler
import android.os.Looper
import android.content.pm.ActivityInfo
import android.content.Intent
import android.net.Uri
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.text.InputType
import android.util.Patterns
import android.app.AlertDialog
import android.os.Bundle
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Build
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import android.Manifest
import android.content.pm.PackageManager
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.VideoRecordEvent
import android.provider.MediaStore
import android.content.ContentValues
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.Camera
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.Lifecycle
import java.util.concurrent.Executor
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity(), LifecycleOwner, ConnectChecker {
    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    private val prefs by lazy { getSharedPreferences("mtc_base", MODE_PRIVATE) }
    private val blue = Color.rgb(20, 43, 83)
    private val avpGold = Color.rgb(255, 205, 40)
    private val cyan = Color.rgb(44, 180, 211)
    private val dark = Color.rgb(13, 18, 24)
    private var matches = mutableListOf<JSONObject>()
    private var selected = -1
    private var a = 0; private var b = 0; private var sa = 0; private var sb = 0; private var server = 0
    private var showScoreboard = false
    private var setHistory = JSONArray()
    private var currentScoreLabel: TextView? = null
    private var setHistoryLabel: TextView? = null
    private var youtubeServer = "rtmps://a.rtmps.youtube.com/live2"
    private var youtubeKey: String = "" // Session only; never stored in SharedPreferences
    private lateinit var root: LinearLayout
    private val youtubeScope = "https://www.googleapis.com/auth/youtube"
    private val network = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var signedInAccount: GoogleSignInAccount? = null
    private val signInClient: GoogleSignInClient by lazy {
        GoogleSignIn.getClient(this, GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
             .requestEmail().build())
    }
    private val youtubeConsentClient: GoogleSignInClient by lazy {
        GoogleSignIn.getClient(this, GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail().requestScopes(Scope(youtubeScope)).build())
    }
    private val signInRequest = 6102
    private val consentRequest = 6103
    private val youtubeScopeRequest = 6105
    private val opponentLogoRequest = 6104
    private var pendingOpponentLogoUri: String = ""
    private var opponentLogoPreview: ImageView? = null
    private var previousPointState: Pair<Int, Int>? = null
    private var previousServerState: Int? = null
    private var selectedBroadcastId: String? = null


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = dark; window.navigationBarColor = dark
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
        signedInAccount = GoogleSignIn.getLastSignedInAccount(this)
        load(); home()
        lifecycleRegistry.currentState = Lifecycle.State.STARTED
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }
    private fun bg(color: Int, radius: Float = 18f) = GradientDrawable().apply { setColor(color); cornerRadius = radius }
    private fun txt(value: String, size: Float = 17f) = TextView(this).apply {
        text = value; textSize = size; setTextColor(Color.WHITE); gravity = Gravity.CENTER_VERTICAL
        setPadding(10, 8, 10, 8)
    }
    private fun button(value: String, action: () -> Unit) = Button(this).apply {
        text = value; isAllCaps = false; setTextColor(Color.WHITE); background = bg(avpGold,dp(8).toFloat()); setTextColor(blue)
        setOnClickListener { action() }
    }
    private fun portrait() { if (requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_PORTRAIT) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
    private fun landscape() { if (requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation=LinearLayout.VERTICAL; background=bg(Color.rgb(25,36,53),dp(18).toFloat());setPadding(dp(16),dp(12),dp(16),dp(12))
    }
    private fun pill(label:String, color:Int=blue, action:()->Unit):TextView = txt(label,16f).apply {
        gravity=Gravity.CENTER;setTypeface(null,Typeface.BOLD);background=bg(avpGold,dp(8).toFloat());setTextColor(blue);setOnClickListener { action() }
    }
    private fun base(title: String) {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(dark); setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(txt(title, 21f).apply { setTypeface(null, Typeface.BOLD) }, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(pill("⌂ Início") { if (rtmpMode) Toast.makeText(this, "Encerre a live antes de sair", Toast.LENGTH_SHORT).show() else { showScoreboard = false; home() } })
        root.addView(head)
        setContentView(root)
    }
    private fun load() {
        matches.clear()
        val raw = prefs.getString("matches", "[]") ?: "[]"
        try { val arr = JSONArray(raw); for (i in 0 until arr.length()) matches.add(arr.getJSONObject(i)) } catch (_: Exception) { }
        selected = prefs.getInt("selected", -1)
        if (selected !in matches.indices) selected = -1
        restoreScore()
    }
    private fun save() {
        val arr = JSONArray(); matches.forEach { arr.put(it) }
        prefs.edit().putString("matches", arr.toString()).putInt("selected", selected).apply()
    }
    private fun restoreScore() {
        if (selected !in matches.indices) { a=0;b=0;sa=0;sb=0;server=0;setHistory=JSONArray();return }
        val m = matches[selected]
        a=m.optInt("a",0); b=m.optInt("b",0); sa=m.optInt("sa",0); sb=m.optInt("sb",0); server=m.optInt("server",0); setHistory=m.optJSONArray("setHistory") ?: JSONArray()
    }
    private fun saveScore() {
        if (selected !in matches.indices) return
        matches[selected].apply { put("a",a);put("b",b);put("sa",sa);put("sb",sb);put("server",server);put("setHistory",setHistory) }
        save()
    }
    private fun home() {
        studioOpen=false;portrait();base("AVP LIVE 1.1")
        root.addView(txt("Central de partidas",23f).apply {setTypeface(null,Typeface.BOLD)})
        root.addView(txt("Gerencie seus jogos e entre no estúdio de transmissão.",13f).apply {setTextColor(0xFFB8C8DC.toInt())})
        fun homeButton(label: String, color: Int, action: () -> Unit): TextView = pill(label,color,action).apply {
            background=bg(avpGold,dp(8).toFloat())
            setTextColor(blue)
            minHeight=dp(64)
            setPadding(dp(16),dp(8),dp(16),dp(8))
            textSize=17f
            elevation=dp(3).toFloat()
        }
        val newCard=card()
        newCard.addView(txt("＋  Nova partida",21f).apply {setTypeface(null,Typeface.BOLD)})
        newCard.addView(txt("Cadastre equipes, competição e categoria",13f))
        newCard.addView(homeButton("＋  CRIAR PARTIDA",0xFF086CA8.toInt()) {editMatch(-1)})
        root.addView(newCard,LinearLayout.LayoutParams(-1,-2).apply {setMargins(0,dp(12),0,dp(8))})
        val quick=LinearLayout(this)
        quick.addView(homeButton("▶  YouTube",0xFF16436A.toInt()) {youtubeSetup()},LinearLayout.LayoutParams(0,dp(58),1f).apply {setMargins(0,0,dp(5),0)})
        quick.addView(homeButton("⚙  Configurações",0xFF16436A.toInt()) {youtubeSetup()},LinearLayout.LayoutParams(0,dp(58),1f).apply {setMargins(dp(5),0,0,0)})
        root.addView(quick)
        root.addView(homeButton("MESA iPAD • ABRIR / COPIAR LINK",avpGold) { showMesaLink() },LinearLayout.LayoutParams(-1,dp(64)).apply {setMargins(0,dp(8),0,dp(4))})
        root.addView(txt("PARTIDAS CADASTRADAS  •  ${matches.size}",15f).apply {setTypeface(null,Typeface.BOLD)},LinearLayout.LayoutParams(-1,-2).apply {setMargins(0,dp(12),0,0)})
        val scroll=ScrollView(this)
        val list=LinearLayout(this).apply {orientation=LinearLayout.VERTICAL}
        if(matches.isEmpty()) list.addView(txt("Nenhuma partida ainda. Toque em CRIAR PARTIDA para começar.",15f))
        matches.forEachIndexed { index,m ->
            val box=card()
            val heading=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL }
            val savedLogo=m.optString("opponentLogoUri")
            if(savedLogo.isNotBlank()) {
                heading.addView(ImageView(this).apply {
                    scaleType=ImageView.ScaleType.FIT_CENTER
                    try { setImageURI(Uri.parse(savedLogo)) } catch (_: Exception) {}
                },LinearLayout.LayoutParams(dp(38),dp(38)))
            }
            heading.addView(txt("🏐  ${m.optString("teamA")}   ×   ${m.optString("teamB")}",19f).apply {setTypeface(null,Typeface.BOLD)})
            box.addView(heading)
            box.addView(txt("${m.optString("championship")}  •  ${m.optString("category")}  •  ${m.optString("date")}",12f).apply {setTextColor(0xFFB8C8DC.toInt())})
            val actions=LinearLayout(this)
            actions.addView(homeButton("▶  ESTÚDIO",0xFF096BA8.toInt()) {selected=index;save();restoreScore();openStudio()},LinearLayout.LayoutParams(0,dp(58),2f).apply {setMargins(0,0,dp(5),0)})
            actions.addView(homeButton("✎",0xFF34455B.toInt()) {editMatch(index)},LinearLayout.LayoutParams(0,dp(58),1f).apply {setMargins(dp(5),0,dp(5),0)})
            actions.addView(homeButton("✕",0xFF593343.toInt()) {confirmDelete(index)},LinearLayout.LayoutParams(0,dp(58),1f).apply {setMargins(dp(5),0,0,0)})
            box.addView(actions)
            list.addView(box,LinearLayout.LayoutParams(-1,-2).apply {setMargins(0,dp(5),0,dp(6))})
        }
        scroll.addView(list);root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
    }
    private fun editMatch(index: Int) {
        val old = if (index in matches.indices) matches[index] else JSONObject()
        val fields = listOf(
            "Campeonato" to "championship", "Categoria" to "category", "Data (dd/MM/aaaa)" to "date",
            "Dupla A — atleta 1" to "a1", "Dupla A — atleta 2" to "a2", "Dupla B — atleta 1" to "b1", "Dupla B — atleta 2" to "b2"
        )
        val wrap = ScrollView(this)
        val form = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(20,8,20,8) }
        val edits = mutableMapOf<String,EditText>()
        fields.forEach { (label,key) ->
            form.addView(txt(label,14f).apply { setTextColor(Color.DKGRAY) })
            val defaultValue = when(key) { "date" -> SimpleDateFormat("dd/MM/yyyy", Locale("pt","BR")).format(Date()); "teamA" -> "DUPLA A"; else -> "" }
            val input=EditText(this).apply { setSingleLine(true); setText(old.optString(key,defaultValue)); hint=label }
            edits[key]=input; form.addView(input)
        }
        pendingOpponentLogoUri = ""
        form.addView(txt("Formato da partida",14f).apply { setTextColor(Color.DKGRAY) })
        val format = Spinner(this)
        format.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,listOf("Set único","Melhor de 3 sets"))
        format.setSelection(if(old.optInt("bestOf",3)==3) 1 else 0)
        form.addView(format)
        wrap.addView(form)
        AlertDialog.Builder(this).setTitle(if(index<0) "Nova partida" else "Editar partida")
            .setView(wrap).setNegativeButton("Cancelar",null).setPositiveButton("Salvar") { _, _ ->
                val values=edits.mapValues { it.value.text.toString().trim() }.toMutableMap()
                values["teamA"]=listOf(values["a1"].orEmpty(),values["a2"].orEmpty()).joinToString(" / ")
                values["teamB"]=listOf(values["b1"].orEmpty(),values["b2"].orEmpty()).joinToString(" / ")
                if(listOf("a1","a2","b1","b2").any { values[it].isNullOrBlank() }) {
                    Toast.makeText(this,"Informe as duas equipes",Toast.LENGTH_LONG).show(); editMatch(index)
                } else {
                    val item=if(index>=0) matches[index] else JSONObject()
                    values.forEach { (key,value) -> item.put(key,value) }
                    item.put("bestOf",if(format.selectedItemPosition==1) 3 else 1)
                    item.put("opponentLogoUri",pendingOpponentLogoUri)
                    if(index<0) matches.add(item)
                    save(); home()
                }
            }.show()
    }
    private fun updateOpponentLogoPreview() {
        val preview=opponentLogoPreview ?: return
        if(pendingOpponentLogoUri.isBlank()) {
            preview.setImageDrawable(null)
            return
        }
        try { preview.setImageURI(Uri.parse(pendingOpponentLogoUri)) }
        catch (_: Exception) { preview.setImageDrawable(null) }
    }
    private fun confirmDelete(index: Int) {
        AlertDialog.Builder(this).setTitle("Excluir partida?").setMessage("A pontuação salva também será excluída.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Excluir") { _,_ ->
                matches.removeAt(index)
                selected=when { selected==index -> -1; selected>index -> selected-1; else -> selected }
                save(); restoreScore(); home()
            }.show()
    }
    private fun scoreboard() {
        landscape()
        if(selected !in matches.indices) { home();return }
        showScoreboard=true
        val m=matches[selected]
        base("AVP LIVE  •  PLACAR")
        root.addView(txt("${m.optString("championship")}  •  ${m.optString("category")}  •  ${m.optString("date")}",14f))
        val row=LinearLayout(this).apply { gravity=Gravity.CENTER }
        row.addView(teamPanel(m.optString("teamA"),true),LinearLayout.LayoutParams(0,-1,1f).apply { setMargins(3,4,6,4) })
        row.addView(teamPanel(m.optString("teamB"),false),LinearLayout.LayoutParams(0,-1,1f).apply { setMargins(6,4,3,4) })
        root.addView(row,LinearLayout.LayoutParams(-1,0,1f))
        val bottom=LinearLayout(this)
        bottom.addView(button("Zerar pontos") { confirmReset(false) },LinearLayout.LayoutParams(0,-2,1f))
        bottom.addView(button("Nova partida / zerar tudo") { confirmReset(true) },LinearLayout.LayoutParams(0,-2,1f))
        root.addView(bottom)
        root.addView(button("Abrir estúdio / câmera") { openStudio() })
        root.addView(txt("Placar salvo no aparelho • câmera e YouTube ainda não integrados",13f))
    }
    private fun teamPanel(name: String, first: Boolean): LinearLayout {
        val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; gravity=Gravity.CENTER; background=bg(Color.rgb(27,34,44)) }
        box.addView(txt(name,19f).apply { gravity=Gravity.CENTER;setTypeface(null,Typeface.BOLD) })
        box.addView(txt("${if(first) a else b}",55f).apply { gravity=Gravity.CENTER })
        val points=LinearLayout(this)
        points.addView(button("− Ponto") { if(first) a=(a-1).coerceAtLeast(0) else b=(b-1).coerceAtLeast(0);saveScore();scoreboard() },LinearLayout.LayoutParams(0,-2,1f))
        points.addView(button("+ Ponto") { if(first) a++ else b++;saveScore();scoreboard() },LinearLayout.LayoutParams(0,-2,1f))
        box.addView(points)
        box.addView(txt("SETS: ${if(first) sa else sb}  •  ${if(server==(if(first) 0 else 1)) "● SAQUE" else ""}",16f).apply { gravity=Gravity.CENTER })
        val sets=LinearLayout(this)
        sets.addView(button("Set −") { if(first) sa=(sa-1).coerceAtLeast(0) else sb=(sb-1).coerceAtLeast(0);saveScore();scoreboard() },LinearLayout.LayoutParams(0,-2,1f))
        sets.addView(button("Set +") {
            val limit=matches[selected].optInt("bestOf",3)/2+1
            if(first) sa=(sa+1).coerceAtMost(limit) else sb=(sb+1).coerceAtMost(limit)
            saveScore();scoreboard()
        },LinearLayout.LayoutParams(0,-2,1f))
        box.addView(sets)
        box.addView(button("Definir saque") { server=if(first) 0 else 1;saveScore();scoreboard() })
        return box
    }
    private fun confirmReset(all: Boolean) {
        AlertDialog.Builder(this).setTitle("Confirmar reinício?")
            .setMessage(if(all) "Zerar pontos, sets e saque desta partida?" else "Zerar apenas os pontos?")
            .setNegativeButton("Cancelar",null).setPositiveButton("Confirmar") { _,_ ->
                a=0;b=0; if(all) { sa=0;sb=0;server=0;setHistory=JSONArray() };saveScore();scoreboard()
            }.show()
    }
    private var camera: Camera? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var recordStatus: TextView? = null
    private var facing = CameraSelector.DEFAULT_BACK_CAMERA
    private var studioOpen = false
    private var zoom = 0f
    private var previewView: PreviewView? = null
    private var rtmpPreview: OpenGlView? = null
    private var rtmpCamera: RtmpCamera2? = null
    private var microphoneMuted = false
    private var muteButton: TextView? = null
    private fun updateMuteButton() {
        muteButton?.text = if (microphoneMuted) "🔇 ATIVAR MIC" else "🎙 MUTAR MIC"
        muteButton?.setTextColor(Color.WHITE)
    }
    private fun toggleMicrophone() {
        if (!rtmpMode || rtmpCamera == null) {
            Toast.makeText(this, "Inicie a live para controlar o microfone", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            if (microphoneMuted) rtmpCamera?.enableAudio() else rtmpCamera?.disableAudio()
            microphoneMuted = !microphoneMuted
            updateMuteButton()
            Toast.makeText(this, if (microphoneMuted) "Microfone mutado na live" else "Microfone reativado", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Falha ao alterar microfone: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
        }
    }
    private var broadcastScoreFilter: ImageFilterRender? = null
    private var broadcastGifFilter: GifFilterRender? = null
    private var activeBroadcastGif: String? = null
    private fun refreshBroadcastScore() {
        if (!rtmpMode || !overlayVisible) {
            broadcastScoreFilter?.alpha = 0f
            return
        }
        val filter = broadcastScoreFilter ?: return
        try {
            val bitmap = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
            val overlay = ScoreOverlay(this)
            overlay.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY))
            overlay.layout(0, 0, 1280, 720)
            overlay.draw(Canvas(bitmap))
            filter.setImage(bitmap)
            filter.alpha = 1f
        } catch (e: Exception) { android.util.Log.e("MTCBase", "Placar no RTMPS", e) }
    }
    private fun playBroadcastGif(asset: String) {
        if (!rtmpMode) return
        try {
            val gl = rtmpCamera?.glInterface ?: return
            broadcastGifFilter?.let { gl.removeFilter(it) }
            broadcastGifFilter = null
            val gif = GifFilterRender()
            assets.open("effects/$asset").use { gif.setGif(it) }
            // GIF centralizado acima do placar, sem distorção:
            // limita a metade da largura e da altura do vídeo 16:9.
            val drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(assets, "effects/$asset"))
            val gifW = drawable.intrinsicWidth.coerceAtLeast(1).toFloat()
            val gifH = drawable.intrinsicHeight.coerceAtLeast(1).toFloat()
            val widthPct = minOf(45f, 45f * 9f / 16f * gifW / gifH)
            val heightPct = widthPct * 16f / 9f * gifH / gifW
            gif.setScale(widthPct, heightPct)
            // Base do GIF alinhada ao topo do placar (112 px da base em 720p).
            gif.setPosition((100f - widthPct) / 2f, 100f * (608f / 720f) - heightPct)
            gl.addFilter(gif)
            broadcastGifFilter = gif
            activeBroadcastGif = asset
        } catch (e: Exception) { android.util.Log.e("MTCBase", "GIF no RTMPS", e) }
    }
    private fun clearBroadcastGif() {
        activeBroadcastGif = null
        try { broadcastGifFilter?.let { rtmpCamera?.glInterface?.removeFilter(it) } } catch (_: Exception) {}
        broadcastGifFilter = null
    }
    private fun installBroadcastOverlays() {
        val gl = rtmpCamera?.glInterface ?: return
        try {
            val score = ImageFilterRender()
            score.setScale(100f, 100f)
            score.setPosition(TranslateTo.CENTER)
            gl.addFilter(score)
            broadcastScoreFilter = score
            refreshBroadcastScore()
        } catch (e: Exception) { android.util.Log.e("MTCBase", "Filtros RTMPS", e) }
    }
    private var rtmpEndpoint: String? = null
    private var rtmpMode = false
    private var rtmpReady = false
    private var rtmpLive = false
    private var watchLink: String? = null
    private fun rtmpStatus(message: String) = runOnUiThread { recordStatus?.text = message }
    private fun stopRtmp() {
        microphoneMuted = false
        muteButton = null
        clearBroadcastGif()
        broadcastScoreFilter = null
        try { if (rtmpCamera?.isStreaming == true) rtmpCamera?.stopStream() } catch (_: Exception) {}
        try { rtmpCamera?.stopPreview() } catch (_: Exception) {}
        rtmpCamera = null
        rtmpPreview = null
        rtmpMode = false
        rtmpReady = false
        rtmpLive = false
        rtmpEndpoint = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    private fun startRtmpWhenReady() {
        val camera = rtmpCamera ?: return
        val endpoint = rtmpEndpoint ?: return
        if (!rtmpReady || rtmpLive) return
        try {
            val video = camera.prepareVideo(1280, 720, 30, 2500 * 1024, 2, 0)
            // Audio effects are provided by RootEncoder 2.8.1 through Android's recorder.
            // Set before startStream; changing modes requires a new stream.
            val audioMode = prefs.getString("audio_mode", "GINASIO") ?: "GINASIO"
            val audioSource = when (audioMode) {
                "BARULHENTO" -> android.media.MediaRecorder.AudioSource.VOICE_COMMUNICATION
                "GINASIO" -> android.media.MediaRecorder.AudioSource.CAMCORDER
                else -> android.media.MediaRecorder.AudioSource.DEFAULT
            }
            val audio = camera.prepareAudio(audioSource, 64 * 1024, 44100, true, false, audioMode != "NORMAL")
            if (!video || !audio) { rtmpStatus("Erro nos codificadores de vídeo/áudio"); return }
            camera.startStream(endpoint)
            if (microphoneMuted) camera.disableAudio()
            rtmpLive = true
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            rtmpStatus("Conectando ao YouTube...")
        } catch (e: Exception) { rtmpStatus("Falha ao iniciar RTMPS: ${e.localizedMessage}") }
    }
    private fun showAudioModeDialog() {
        val modes = arrayOf("NORMAL", "GINASIO", "BARULHENTO")
        val labels = arrayOf("Normal • sem filtro", "Ginásio • reduzir chuva e ruído contínuo", "Ambiente barulhento • redução mais forte")
        val current = prefs.getString("audio_mode", "GINASIO") ?: "GINASIO"
        AlertDialog.Builder(this)
            .setTitle("Microfone interno • AVP Live")
            .setSingleChoiceItems(labels, modes.indexOf(current).coerceAtLeast(0)) { dialog, which ->
                prefs.edit().putString("audio_mode", modes[which]).apply()
                dialog.dismiss()
                if (rtmpLive) {
                    Toast.makeText(this, "Modo salvo. Será aplicado na próxima transmissão.", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, "Áudio: ${labels[which]}", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("CANCELAR", null)
            .show()
    }

    private fun showMesaLink() {
        val field=EditText(this).apply { setSingleLine(true); hint="https://..."; setText(prefs.getString("mesa_url","")) }
        val dialog=AlertDialog.Builder(this).setTitle("Link da mesa iPad").setMessage("Informe o endereço da mesa AVP. O link precisa apontar para uma mesa publicada e conectada ao estúdio.").setView(field)
            .setNegativeButton("Cancelar",null)
            .setNeutralButton("Copiar",null)
            .setPositiveButton("Abrir",null).create()
        dialog.setOnShowListener {
            fun useLink(open:Boolean) {
                val url=field.text.toString().trim()
                val uri=Uri.parse(url)
                if(uri.scheme !in listOf("http","https") || uri.host.isNullOrBlank()) { field.error="Informe um endereço válido"; return }
                prefs.edit().putString("mesa_url",url).apply()
                if(open) {
                    try { startActivity(Intent(Intent.ACTION_VIEW,uri)) } catch(_:Exception) { Toast.makeText(this,"Não foi possível abrir o link",Toast.LENGTH_SHORT).show() }
                } else {
                    val clipboard=getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Mesa AVP",url))
                    Toast.makeText(this,"Link copiado",Toast.LENGTH_SHORT).show()
                }
                dialog.dismiss()
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { useLink(false) }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { useLink(true) }
        }
        dialog.show()
    }
    private fun showLiveLink() {
        val url = watchLink
        if (url.isNullOrBlank()) { Toast.makeText(this, "Crie uma live primeiro", Toast.LENGTH_SHORT).show(); return }
        AlertDialog.Builder(this).setTitle("Link da transmissão").setMessage(url)
            .setNeutralButton("COPIAR") { _, _ ->
                val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("AVP Live", url))
                Toast.makeText(this, "Link copiado", Toast.LENGTH_SHORT).show()
            }
            .setPositiveButton("COMPARTILHAR") { _, _ ->
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, liveYoutubeTitle() + "\n\n" + url)
                }
                startActivity(Intent.createChooser(share, "Compartilhar live"))
            }.setNegativeButton("FECHAR", null).show()
    }
    override fun onConnectionStarted(url: String) { rtmpStatus("Conectando RTMPS...") }
    override fun onConnectionSuccess() { rtmpStatus("● RTMPS conectado") }
    override fun onConnectionFailed(reason: String) {
        rtmpStatus("Falha RTMPS: $reason")
        runOnUiThread {
            try { if (rtmpCamera?.isStreaming == true) rtmpCamera?.stopStream() } catch (_: Exception) {}
            rtmpLive = false
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
    override fun onDisconnect() { rtmpLive = false; rtmpStatus("Transmissão encerrada") }
    override fun onAuthError() { rtmpStatus("Erro de autenticação RTMPS") }
    override fun onAuthSuccess() {}
    override fun onNewBitrate(bitrate: Long) { if (rtmpLive) rtmpStatus("● AO VIVO • ${bitrate / 1000L} kbps") }

    private var studioOverlay: ScoreOverlay? = null
    private var overlayBottom = false
    private var overlayVisible = true
    private var minasOnRight = false
    private var effectOverlay: TextView? = null
    private var gifOverlay: ImageView? = null
    private var boundedEffects: FrameLayout? = null
    private var cameraImageRatio = 3f / 4f
    private var activeGif: AnimatedImageDrawable? = null
    private var effectGeneration = 0
    /** Overlay visual da prévia. Não faz parte do stream da câmera nem do arquivo codificado. */
    private inner class ScoreOverlay(context: android.content.Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val hashtagArtwork: Bitmap? = BitmapFactory.decodeResource(resources, R.drawable.avp_logo)
        private val shield: Bitmap? = null
        // Remove apenas o branco conectado às bordas, preservando o branco interno dos escudos.
        private fun removeWhiteBackground(source: Bitmap): Bitmap {
            val w=source.width; val h=source.height
            if(w<=0 || h<=0) return source
            val pixels=IntArray(w*h)
            source.getPixels(pixels,0,w,0,0,w,h)
            fun isWhite(index:Int):Boolean {
                val c=pixels[index]
                return Color.alpha(c)>0 && Color.red(c)>=242 && Color.green(c)>=242 && Color.blue(c)>=242
            }
            val queue=IntArray(w*h)
            val seen=BooleanArray(w*h)
            var head=0;var tail=0
            fun add(i:Int) { if(!seen[i] && isWhite(i)) {seen[i]=true;queue[tail++]=i} }
            for(x in 0 until w) {add(x);add((h-1)*w+x)}
            for(y in 0 until h) {add(y*w);add(y*w+w-1)}
            while(head<tail) {
                val i=queue[head++];val x=i%w;val y=i/w
                if(x>0)add(i-1)
                if(x<w-1)add(i+1)
                if(y>0)add(i-w)
                if(y<h-1)add(i+w)
            }
            for(i in 0 until tail) pixels[queue[i]]=Color.TRANSPARENT
            return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
        }
        private var cachedOpponentUri = ""
        private var cachedOpponentLogo: Bitmap? = null
        private fun rect(c: Canvas, x: Float, y: Float, w: Float, h: Float, color: Int) {
            paint.color=color; paint.style=Paint.Style.FILL
            c.drawRoundRect(x,y,x+w,y+h,5f,5f,paint)
        }
        private fun label(c: Canvas, value: String, x: Float, baseline: Float, size: Float, color: Int, bold: Boolean = false) {
            paint.color=color; paint.textSize=size; paint.typeface=if(bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            paint.style=Paint.Style.FILL
            c.drawText(value,x,baseline,paint)
        }
        private fun opponentLogo(uri: String): Bitmap? {
            if (uri == cachedOpponentUri) return cachedOpponentLogo
            cachedOpponentUri=uri
            cachedOpponentLogo=null
            if(uri.isNotBlank()) {
                try {
                    contentResolver.openInputStream(Uri.parse(uri))?.use { stream ->
                        cachedOpponentLogo=BitmapFactory.decodeStream(stream)?.let { removeWhiteBackground(it) }
                    }
                } catch (_: Exception) { }
            }
            return cachedOpponentLogo
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            // A hashtag deve aparecer mesmo antes de selecionar uma partida.
            // Arte original #vaiMenINAS, integrada como imagem única (miniatura).
            canvas.save()
            val brandScale=minOf(width/1280f,height/720f)
            val markW=102f*brandScale
            val markH=102f*brandScale
            val markLeft=20f*brandScale
            val markTop=18f*brandScale
            paint.shader=null
            paint.style=Paint.Style.FILL
            paint.alpha=210
            paint.isFilterBitmap=true
            val artwork=hashtagArtwork
            if(artwork!=null && !artwork.isRecycled) {
                canvas.drawBitmap(artwork,null,android.graphics.RectF(markLeft,markTop,markLeft+markW,markTop+markH),paint)
            } else {
                // Marca de segurança: não deixa a identificação desaparecer caso o JPEG falhe.
                paint.shader=null
                paint.alpha=255
                paint.typeface=Typeface.create(Typeface.DEFAULT,Typeface.BOLD_ITALIC)
                paint.textAlign=Paint.Align.RIGHT
                paint.textSize=34f*brandScale
                paint.setShadowLayer(4f*brandScale,1f,2f,0xFF00122C.toInt())
                paint.color=0xFFFFFFFF.toInt()
                paint.textAlign=Paint.Align.LEFT
                canvas.drawText("AVP MINEIRO",markLeft,markTop+45f*brandScale,paint)
                paint.clearShadowLayer()
                paint.textAlign=Paint.Align.LEFT
            }
            paint.alpha=255
            canvas.restore()
            val m=matches.getOrNull(selected) ?: return
            // Barra horizontal, centralizada na base do vídeo, também enviada ao YouTube.
            val scale=minOf(width/1280f,height/720f)
            val barW=870f
            val barH=88f
            val scoreboardScale=0.85f
            canvas.save()
            val actualScale=scale*scoreboardScale
            canvas.translate((width-barW*actualScale)/2f,height-24f*scale-barH*actualScale)
            canvas.scale(actualScale,actualScale)
            val body=android.graphics.RectF(0f,0f,barW,barH)
            paint.style=Paint.Style.FILL
            // Azul acompanha sempre o Minas; magenta acompanha sempre o adversário.
            val minasBlue=0xFF064B91.toInt()
            val rivalPink=0xFF967000.toInt()
            paint.shader=android.graphics.LinearGradient(0f,0f,barW,0f,
                if(minasOnRight) intArrayOf(rivalPink,0xFF493700.toInt(),0xFF06244A.toInt(),minasBlue)
                else intArrayOf(minasBlue,0xFF06244A.toInt(),0xFF493700.toInt(),rivalPink),
                floatArrayOf(0f,0.43f,0.57f,1f),android.graphics.Shader.TileMode.CLAMP)
            canvas.drawRoundRect(body,36f,36f,paint)
            paint.shader=null
            paint.style=Paint.Style.STROKE
            paint.strokeWidth=3f
            paint.color=0xFFFFD344.toInt()
            canvas.drawRoundRect(body,36f,36f,paint)
            paint.style=Paint.Style.FILL
            // Mesmo eixo horizontal para o centro dos escudos e dos nomes.
            val teamRowCenterY=44f
            fun logo(bmp: Bitmap?, x: Float) {
                if(bmp==null) return
                val side=64f
                val ratio=minOf(side/bmp.width,side/bmp.height)
                val w=bmp.width*ratio;val h=bmp.height*ratio
                paint.color=Color.WHITE
                paint.alpha=255
                paint.isFilterBitmap=true
                canvas.drawBitmap(bmp,null,android.graphics.RectF(x+(side-w)/2,teamRowCenterY-h/2,x+(side+w)/2,teamRowCenterY+h/2),paint)
            }
            val leftLogo: Bitmap? = null
            val rightLogo: Bitmap? = null
            logo(leftLogo,20f)
            logo(rightLogo,barW-84f)
            fun centered(t:String,x:Float,y:Float,size:Float,color:Int) {
                paint.color=color;paint.typeface=Typeface.DEFAULT_BOLD;paint.textSize=size
                paint.textAlign=Paint.Align.CENTER
                canvas.drawText(t,x,y,paint)
                paint.textAlign=Paint.Align.LEFT
            }
            val teamA=m.optString("teamA","DUPLA A").ifBlank { "DUPLA A" }
            val teamB=m.optString("teamB","DUPLA B").ifBlank { "DUPLA B" }
            // Nomes próximos aos escudos, sem invadir a área dos sets e pontos.
            // Alinhamento à esquerda para Minas e à direita para o adversário.
            fun teamName(value: String, x: Float, align: Paint.Align) {
                val names=value.uppercase().split("/").map { it.trim() }.take(2)
                paint.typeface=Typeface.DEFAULT_BOLD
                paint.color=Color.WHITE
                paint.textAlign=align
                names.forEachIndexed { i,name ->
                    paint.textSize=23f
                    while(paint.measureText(name)>245f && paint.textSize>8f) paint.textSize-=1f
                    canvas.drawText(name,x,if(names.size==1) 52f else 35f+i*29f,paint)
                }
                paint.textAlign=Paint.Align.LEFT
            }
            teamName(if(minasOnRight) teamB else teamA,15f,Paint.Align.LEFT)
            teamName(if(minasOnRight) teamA else teamB,855f,Paint.Align.RIGHT)
            // Ordem: escudo | nome | sets | pontos | × | pontos | sets | nome | escudo.
            // Sets menores e em cor diferente dos pontos principais.
            val leftIsMinas=!minasOnRight
            centered((if(leftIsMinas) sa else sb).toString(),292f,59f,28f,if(leftIsMinas) 0xFF6DE6FF.toInt() else 0xFFFFD344.toInt())
            centered((if(leftIsMinas) a else b).toString(),355f,63f,48f,Color.WHITE)
            centered("×",435f,57f,30f,Color.WHITE)
            centered((if(leftIsMinas) b else a).toString(),515f,63f,48f,Color.WHITE)
            centered((if(leftIsMinas) sb else sa).toString(),578f,59f,28f,if(leftIsMinas) 0xFFFFD344.toInt() else 0xFF6DE6FF.toInt())
            centered("SETS",292f,78f,10f,if(leftIsMinas) 0xFF6DE6FF.toInt() else 0xFFFFD344.toInt())
            centered("SETS",578f,78f,10f,if(leftIsMinas) 0xFFFFD344.toInt() else 0xFF6DE6FF.toInt())
            if(server==(if(leftIsMinas) 0 else 1)) centered("●",322f,27f,16f,if(leftIsMinas) 0xFF65EFFF.toInt() else 0xFFFFD344.toInt())
            else centered("●",548f,27f,16f,if(leftIsMinas) 0xFFFFD344.toInt() else 0xFF65EFFF.toInt())
            canvas.restore()
        }
    }
    private fun refreshOverlay() { studioOverlay?.invalidate(); refreshBroadcastScore() }
    private fun roundAction(label: String, color: Int = blue, action: () -> Unit): TextView = txt(label, 13f).apply {
        gravity = Gravity.CENTER
        setTypeface(null, Typeface.BOLD)
        background = bg(avpGold, dp(8).toFloat())
        setTextColor(blue)
        minHeight = dp(56)
        setPadding(dp(7),dp(5),dp(7),dp(5))
        setOnClickListener { action() }
    }
    private fun studioCell(label: String, action: () -> Unit): TextView = roundAction(label, blue, action)
    private fun historyText(): String {
        val items = mutableListOf<String>()
        for (i in 0 until setHistory.length()) {
            val item = setHistory.optJSONObject(i) ?: continue
            items.add("${i+1}º  ${item.optInt("a")} × ${item.optInt("b")}")
        }
        return if(items.isEmpty()) "SETS ANTERIORES: —" else "SETS: " + items.joinToString("   |   ")
    }
    private fun refreshStudioScore() {
        currentScoreLabel?.text = "$a  ×  $b    •    SETS $sa × $sb"
        setHistoryLabel?.text = historyText()
        refreshOverlay()
    }
    private fun addPoint(first: Boolean, delta: Int) {
        val beforeA=a
        val beforeB=b
        val beforeServer=server
        if(first) a=(a+delta).coerceAtLeast(0) else b=(b+delta).coerceAtLeast(0)
        if(a==beforeA && b==beforeB) return
        previousPointState = Pair(beforeA,beforeB)
        previousServerState = beforeServer
        // O saque pertence à equipe que conquistou o último ponto.
        // Correções negativas não transferem o saque automaticamente.
        if(delta>0) server=if(first) 0 else 1
        saveScore();refreshStudioScore()
    }
    private fun undoPoint() {
        val previous = previousPointState ?: run { Toast.makeText(this,"Nenhuma pontuação para desfazer",Toast.LENGTH_SHORT).show();return }
        a=previous.first; b=previous.second; previousPointState=null
        previousServerState?.let { server=it }; previousServerState=null
        saveScore();refreshStudioScore()
    }
    private fun finishSet() {
        val target=if(matches[selected].optInt("bestOf",3)==3 && sa==1 && sb==1) 15 else 21
        if(maxOf(a,b)<target || kotlin.math.abs(a-b)<2) { Toast.makeText(this,"Pontuação insuficiente para encerrar o set",Toast.LENGTH_SHORT).show();return }
        val limit=matches[selected].optInt("bestOf",3)/2+1
        if(sa>=limit || sb>=limit) { Toast.makeText(this,"Partida encerrada",Toast.LENGTH_SHORT).show();return }
        AlertDialog.Builder(this).setTitle("Encerrar set?")
            .setMessage("Registrar resultado $a × $b e iniciar o próximo set?")
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Confirmar") { _,_ ->
                setHistory.put(JSONObject().put("a",a).put("b",b))
                if(a>b) sa++ else sb++
                a=0;b=0;previousPointState=null;previousServerState=null;saveScore();refreshStudioScore()
            }.show()
    }
    private fun openStudio() {
        if (selected !in matches.indices) { home(); return }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 201)
            return
        }
        studioOpen=true
        muteButton = null
        landscape()
        base("AVP LIVE  •  AO VIVO  •  v1.1")
        // Compactar o cabeçalho e respeitar as barras do Android.
        root.fitsSystemWindows = true
        (root.getChildAt(0) as LinearLayout).apply {
            (getChildAt(0) as TextView).textSize = 15f
            minimumHeight = 0
        }
        val m=matches[selected]
        // Estúdio sem rolagem: prévia 16:9 à esquerda, placar ao lado e controles abaixo.
        val surface = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        root.addView(surface, LinearLayout.LayoutParams(-1,0,1f))
        val topRow=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
        surface.addView(topRow,LinearLayout.LayoutParams(-1,0,5.5f))
        val panel=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;setPadding(dp(3),0,dp(3),0) }
        surface.addView(panel,LinearLayout.LayoutParams(-1,0,2.5f))
        fun panelRow(view: View, weight: Float) {
            panel.addView(view, LinearLayout.LayoutParams(-1,0,weight))
        }
        fun rowCell(weight: Float=1f): LinearLayout.LayoutParams =
            LinearLayout.LayoutParams(0,-1,weight).apply { setMargins(dp(3),dp(2),dp(3),dp(2)) }
        fun compact(view: TextView, size: Float=14f): TextView = view.apply {
            textSize=size; minHeight=0; minimumHeight=0; setPadding(dp(5),0,dp(5),0)
        }
        val scoreColumn=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;setPadding(dp(6),0,0,0) }
        topRow.addView(scoreColumn,LinearLayout.LayoutParams(0,-1,1f))
        scoreColumn.addView(txt("${m.optString("teamA")} × ${m.optString("teamB")} • AO VIVO",11f).apply {setPadding(0,0,0,0)},LinearLayout.LayoutParams(-1,0,0.4f))
        // Placar proporcional: cartão 80% da largura da coluna e menor altura,
        // sem alterar a tipografia nem reduzir as áreas de toque dos controles.
        val scoreCardRow=LinearLayout(this).apply { gravity=Gravity.CENTER }
        currentScoreLabel=txt("",11.5f).apply {
            gravity=Gravity.CENTER
            setTypeface(null,Typeface.BOLD)
            background=bg(Color.rgb(24,43,65))
            setPadding(0,0,0,0)
        }
        scoreCardRow.addView(currentScoreLabel,LinearLayout.LayoutParams(0,-1,0.8f))
        scoreColumn.addView(scoreCardRow,LinearLayout.LayoutParams(-1,0,0.55f))
        setHistoryLabel=txt("",11f).apply {
            background=bg(0xFF192A41.toInt(),dp(10).toFloat())
            setPadding(dp(3),0,0,0)
        }
        scoreColumn.addView(setHistoryLabel,LinearLayout.LayoutParams(-1,0,0.36f))
        refreshStudioScore()
        val previewColumn=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;setPadding(0,0,dp(4),0) }
        topRow.addView(previewColumn,LinearLayout.LayoutParams(dp(295),-1))
        
        val frame=FrameLayout(this).apply { background=bg(Color.BLACK) }
        previewColumn.addView(frame,LinearLayout.LayoutParams(-1,0,1f))
        if (rtmpMode) {
            val gl = OpenGlView(this)
            rtmpPreview = gl
            frame.addView(gl, FrameLayout.LayoutParams(-1,-1))
        } else {
            val pv = PreviewView(this).apply { scaleType=PreviewView.ScaleType.FILL_CENTER }
            previewView = pv
            frame.addView(pv, FrameLayout.LayoutParams(-1,-1))
        }
        overlayBottom=prefs.getBoolean("overlay_bottom",false)
        overlayVisible=prefs.getBoolean("overlay_visible",true)
        minasOnRight=prefs.getBoolean("minas_on_right",false)
        studioOverlay=ScoreOverlay(this).also { it.visibility=if(overlayVisible) View.VISIBLE else View.GONE;frame.addView(it,FrameLayout.LayoutParams(-1,-1)) }
        effectOverlay=txt("",17f).apply { gravity=Gravity.CENTER;setTypeface(null,Typeface.BOLD) }
        // Camada exclusiva da imagem: GIFs não invadem as faixas pretas da prévia FIT_CENTER.
        val imageBounds=FrameLayout(this).apply { clipChildren=true;clipToPadding=true }
        boundedEffects=imageBounds
        frame.addView(imageBounds,FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
        imageBounds.addView(effectOverlay,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER))
        gifOverlay=ImageView(this).apply { visibility=View.GONE;scaleType=ImageView.ScaleType.FIT_CENTER }
        imageBounds.addView(gifOverlay,FrameLayout.LayoutParams(-1,-1,Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        frame.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> updateEffectBounds() }
        frame.post { updateEffectBounds() }
        
        if (rtmpMode) {
            val gl = rtmpPreview!!
            rtmpCamera = RtmpCamera2(gl, this)
            gl.holder.addCallback(object : SurfaceHolder.Callback {
                override fun surfaceCreated(holder: SurfaceHolder) {
                    try {
                        rtmpCamera?.startPreview()
                        installBroadcastOverlays()
                        rtmpReady = true
                        startRtmpWhenReady()
                    } catch (e: Exception) { rtmpStatus("Prévia RTMPS indisponível: ${e.localizedMessage}") }
                }
                override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
                override fun surfaceDestroyed(holder: SurfaceHolder) { rtmpReady = false }
            })
        } else bindCamera()
        // Controles agrupados: botões circulares, maiores e próximos aos dedos.
        fun circle(symbol: String, color: Int, action: () -> Unit): TextView =
            txt(symbol,24f).apply {
                gravity=Gravity.CENTER
                setTypeface(null,Typeface.BOLD)
                background=bg(avpGold,dp(8).toFloat())
                setTextColor(blue)
                setPadding(0,0,0,0)
                setOnClickListener { action() }
            }
        fun counterGroup(name: String, getValue: () -> String, minus: () -> Unit, plus: () -> Unit): LinearLayout {
            val group=LinearLayout(this).apply {
                orientation=LinearLayout.HORIZONTAL
                gravity=Gravity.CENTER_VERTICAL
                background=bg(blue,dp(8).toFloat())
                setPadding(dp(4),dp(2),dp(4),dp(2))
            }
            val left=circle("−",0xFF304A6A.toInt(),minus)
            val value=txt("$name\n${getValue()}",14f).apply { gravity=Gravity.CENTER;setTypeface(null,Typeface.BOLD) }
            val right=circle("+",avpGold,plus).apply { setTextColor(blue) }
            group.addView(left,LinearLayout.LayoutParams(dp(54),-1))
            group.addView(value,LinearLayout.LayoutParams(0,-1,1f))
            group.addView(right,LinearLayout.LayoutParams(dp(54),-1))
            left.setOnClickListener { minus(); value.text="$name\n${getValue()}" }
            right.setOnClickListener { plus(); value.text="$name\n${getValue()}" }
            return group
        }
        val scoreActions=LinearLayout(this)
        scoreActions.addView(counterGroup("DUPLA A • PONTOS",{a.toString()},{addPoint(true,-1)},{addPoint(true,1)}),rowCell())
        scoreActions.addView(counterGroup("DUPLA B • PONTOS",{b.toString()},{addPoint(false,-1)},{addPoint(false,1)}),rowCell())
        scoreColumn.addView(scoreActions,LinearLayout.LayoutParams(-1,0,1.3f))
        val setActions=LinearLayout(this)
        setActions.addView(compact(roundAction("✓ FIM SET",blue) { finishSet() }),rowCell(0.9f))
        setActions.addView(counterGroup("SETS A",{sa.toString()},{sa=(sa-1).coerceAtLeast(0);saveScore();refreshStudioScore()},{sa++;saveScore();refreshStudioScore()}),rowCell(1.2f))
        setActions.addView(counterGroup("SETS B",{sb.toString()},{sb=(sb-1).coerceAtLeast(0);saveScore();refreshStudioScore()},{sb++;saveScore();refreshStudioScore()}),rowCell(1.2f))
        scoreColumn.addView(setActions,LinearLayout.LayoutParams(-1,0,1.3f))
        val serveRow=LinearLayout(this)
        serveRow.addView(compact(roundAction("● SAQUE A",avpGold) { server=0;saveScore();refreshStudioScore() }).apply { setTextColor(blue) },rowCell())
        serveRow.addView(compact(roundAction("● SAQUE B",avpGold) { server=1;saveScore();refreshStudioScore() }).apply { setTextColor(blue) },rowCell())
        scoreColumn.addView(serveRow,LinearLayout.LayoutParams(-1,0,1.4f))
        val tools=LinearLayout(this)
        fun tool(label: String, action: () -> Unit) {
            tools.addView(compact(roundAction(label,blue,action)),rowCell())
        }
        tool("ZOOM −") { if (!rtmpMode) { zoom=(zoom-0.1f).coerceAtLeast(0f);camera?.cameraControl?.setLinearZoom(zoom) } }
        tool("ZOOM +") { if (!rtmpMode) { zoom=(zoom+0.1f).coerceAtMost(1f);camera?.cameraControl?.setLinearZoom(zoom) } }
        tool("⇄ LADOS") {
            minasOnRight=!minasOnRight
            prefs.edit().putBoolean("minas_on_right",minasOnRight).apply()
            refreshOverlay()
        }
        tool("🎙 ÁUDIO") { showAudioModeDialog() }
        muteButton = compact(roundAction("🎙 MUTAR MIC", Color.rgb(130, 48, 55)) { toggleMicrophone() }, 10f)
        tools.addView(muteButton, rowCell(1.2f))
        updateMuteButton()
        panelRow(tools,1.05f)
        
val recRow = LinearLayout(this)

recRow.addView(
    compact(
        roundAction("● GRAVAR", Color.rgb(149, 35, 44)) {
            if (rtmpMode) Toast.makeText(this, "Gravação local indisponível durante RTMPS", Toast.LENGTH_SHORT).show() else startLocalRecording()
        }
    ),
    rowCell()
)

recRow.addView(
    compact(
        roundAction("■ PARAR") {
            stopLocalRecording()
        }
    ),
    rowCell()
)

recRow.addView(
    compact(
        roundAction("YOUTUBE") {
            if (rtmpMode) {
                AlertDialog.Builder(this).setTitle("Encerrar live?")
                    .setPositiveButton("ENCERRAR") { _, _ -> stopRtmp(); openStudio() }
                    .setNegativeButton("Cancelar", null).show()
            } else createAndStartYoutubeLive()
        }
    ),
    rowCell()
)

recRow.addView(compact(roundAction("LINK LIVE", blue) { showLiveLink() }, 13f), rowCell())
recRow.addView(compact(roundAction("MESA iPAD", avpGold) { showMesaLink() }, 14f).apply { setTextColor(blue) }, rowCell())
panelRow(recRow, 1.05f)

        recordStatus=txt(if (rtmpMode) "Preparando RTMPS..." else "Gravação local inativa • RTMPS pendente",11f)
        recordStatus?.let { status ->
    status.textSize = 10f
    status.setPadding(dp(3), 0, 0, 0)
    panelRow(status, 0.45f)
}

    }
    /** Ajusta a camada de efeitos ao retângulo visível do vídeo (FIT_CENTER). */
    private fun updateEffectBounds() {
        val bounds=boundedEffects ?: return
        val container=bounds.parent as? FrameLayout ?: return
        val w=container.width; val h=container.height
        if(w<=0 || h<=0) return
        val ratio=16f/9f
        val imageW= w
        val imageH= h
        val lp=FrameLayout.LayoutParams(imageW,imageH,Gravity.CENTER)
        bounds.layoutParams=lp
        // Região acima do placar: GIF com FIT_CENTER mantém proporções originais.
        val scoreTopMargin=(imageH * 112f / 720f).toInt()
        val maxGifW=(imageW*0.45f).toInt()
        val maxGifH=(imageH*0.45f).toInt()
        val drawable=gifOverlay?.drawable
        val sourceW=drawable?.intrinsicWidth?.coerceAtLeast(1) ?: maxGifW
        val sourceH=drawable?.intrinsicHeight?.coerceAtLeast(1) ?: maxGifH
        val factor=minOf(maxGifW.toFloat()/sourceW,maxGifH.toFloat()/sourceH)
        val gifW=(sourceW*factor).toInt().coerceAtLeast(1)
        val gifH=(sourceH*factor).toInt().coerceAtLeast(1)
        gifOverlay?.layoutParams=FrameLayout.LayoutParams(gifW,gifH,Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin=scoreTopMargin }
        effectOverlay?.layoutParams=FrameLayout.LayoutParams(maxGifW,maxGifH,Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin=scoreTopMargin }
    }
    /** Reproduz GIF na interface da prévia. Não compõe frames para gravação ou RTMPS. */
    private fun playEffect(asset: String, fallback: String) {
        clearEffect()
        val generation = ++effectGeneration
        try {
            val source = ImageDecoder.createSource(assets, "effects/$asset")
            val drawable = ImageDecoder.decodeDrawable(source)
            gifOverlay?.setImageDrawable(drawable)
            updateEffectBounds()
            gifOverlay?.visibility = View.VISIBLE
            effectOverlay?.text = ""
            activeGif = drawable as? AnimatedImageDrawable
            activeGif?.repeatCount = 0
            activeGif?.start()
            playBroadcastGif(asset)
        } catch (_: Exception) {
            playBroadcastGif(asset)
            gifOverlay?.visibility = View.GONE
            effectOverlay?.text = fallback
        }
        mainHandler.postDelayed({ if (generation == effectGeneration) clearEffect() }, 3500L)
    }
    private fun clearEffect() {
        clearBroadcastGif()
        effectGeneration++
        activeGif?.stop()
        activeGif = null
        gifOverlay?.setImageDrawable(null)
        gifOverlay?.visibility = View.GONE
        effectOverlay?.text = ""
    }
    private fun startLocalRecording() {
        if (activeRecording != null) return
        val capture = videoCapture ?: run { recordStatus?.text="Câmera indisponível"; return }
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "MTCBase_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/MTCBase")
        }
        val options = MediaStoreOutputOptions.Builder(contentResolver,MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(values).build()
        try {
            var pending = capture.output.prepareRecording(this,options)
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) {
                pending = pending.withAudioEnabled()
            } else {
                Toast.makeText(this,"Sem permissão de microfone: gravação sem áudio",Toast.LENGTH_LONG).show()
            }
            activeRecording = pending.start(ContextCompat.getMainExecutor(this)) { event ->
                when(event) {
                    is VideoRecordEvent.Start -> recordStatus?.text="● Gravando MP4 local"
                    is VideoRecordEvent.Finalize -> {
                        activeRecording=null
                        recordStatus?.text=if(event.hasError()) "Falha na gravação: ${event.error}" else "Vídeo salvo em Movies/MTCBase"
                    }
                }
            }
        } catch(e: Exception) { recordStatus?.text="Erro: ${e.localizedMessage}" }
    }
    private fun stopLocalRecording() { activeRecording?.stop() }

    private var creatingYoutubeLive = false
    private val officialLiveTitle = "Transmissão Oficial dos Pais das Atletas"

    private fun liveMatchDetails(): String {
        if (selected !in matches.indices) return ""
        val m = matches[selected]
        val teams = listOf(m.optString("teamA").trim(), m.optString("teamB").trim())
            .filter { it.isNotEmpty() }.joinToString(" x ")
        return listOf(m.optString("championship").trim(), m.optString("category").trim(),
            teams, m.optString("date").trim()).filter { it.isNotEmpty() }.joinToString(" | ")
    }
    private fun liveYoutubeTitle(): String {
        val details = liveMatchDetails()
        return if (details.isEmpty()) officialLiveTitle
            else (officialLiveTitle + " | " + details).take(100).trimEnd()
    }

    /** Creates a fresh PUBLIC broadcast and a fresh RTMPS stream on every tap. */
    private fun createAndStartYoutubeLive() {
        if (creatingYoutubeLive) return
        if (selected !in matches.indices) {
            showYoutubeError("Cadastre e selecione uma partida antes de iniciar.")
            return
        }
        if (signedInAccount == null) {
            showYoutubeError("Conecte e autorize a conta Google/YouTube primeiro na tela YouTube.")
            return
        }
        val visibilityLabels = arrayOf("Privada", "Não listada", "Pública")
        val visibilityValues = arrayOf("private", "unlisted", "public")
        var selectedVisibility = 0
        AlertDialog.Builder(this)
            .setTitle("Quem poderá assistir à live?")
            .setSingleChoiceItems(visibilityLabels, selectedVisibility) { _, choice ->
                selectedVisibility = choice
            }
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("CONTINUAR") { _, _ ->
                val privacy = visibilityValues[selectedVisibility]
                val privacyLabel = visibilityLabels[selectedVisibility]
                val audience = when (privacy) {
                    "public" -> "Qualquer pessoa poderá encontrar e assistir à live."
                    "unlisted" -> "Somente quem tiver o link poderá assistir."
                    else -> "Somente contas autorizadas poderão assistir."
                }
                AlertDialog.Builder(this)
                    .setTitle("Criar live $privacyLabel?")
                    .setMessage("Será criada uma NOVA live com o título '$officialLiveTitle'.\n\n$audience\n\nO placar e os GIFs ainda não aparecem no vídeo transmitido.")
                    .setNegativeButton("Voltar", null)
                    .setPositiveButton("CRIAR E INICIAR") { _, _ ->
                creatingYoutubeLive = true
                Toast.makeText(this, "Criando live $privacyLabel no YouTube...", Toast.LENGTH_LONG).show()
                network.execute {
                    try {
                        val now = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
                            timeZone = java.util.TimeZone.getTimeZone("UTC")
                        }.format(java.util.Date(System.currentTimeMillis() + 60000L))
                        val streamBody = JSONObject()
                            .put("snippet", JSONObject().put("title", "$officialLiveTitle - RTMPS"))
                            .put("cdn", JSONObject()
                                .put("frameRate", "30fps")
                                .put("ingestionType", "rtmp")
                                .put("resolution", "720p"))
                        val stream = youtubePost("liveStreams?part=snippet,cdn", streamBody)
                        val streamId = stream.getString("id")
                        val ingestion = stream.getJSONObject("cdn").getJSONObject("ingestionInfo")
                        val address = ingestion.optString("rtmpsIngestionAddress")
                        val key = ingestion.optString("streamName")
                        if (!address.startsWith("rtmps://") || key.isBlank()) {
                            throw IllegalStateException("O YouTube não forneceu servidor RTMPS e chave válidos.")
                        }
                        val broadcastBody = JSONObject()
                            .put("snippet", JSONObject()
                                .put("title", liveYoutubeTitle())
                                .put("description", officialLiveTitle + "\n\n" + liveMatchDetails().replace(" | ", "\n") + "\n\nTransmissão AVP Live")
                                .put("scheduledStartTime", now))
                            .put("status", JSONObject()
                                .put("privacyStatus", privacy)
                                .put("selfDeclaredMadeForKids", false))
                            .put("contentDetails", JSONObject()
                                .put("enableAutoStart", true)
                                .put("enableAutoStop", true))
                        val broadcast = youtubePost("liveBroadcasts?part=snippet,status,contentDetails", broadcastBody)
                        val broadcastId = broadcast.getString("id")
                        youtubePost("liveBroadcasts/bind?id=" +
                            URLEncoder.encode(broadcastId, "UTF-8") + "&part=id,contentDetails&streamId=" +
                            URLEncoder.encode(streamId, "UTF-8"), JSONObject())
                        runOnUiThread {
                            youtubeServer = address
                            youtubeKey = key
                            selectedBroadcastId = broadcastId
                            creatingYoutubeLive = false
                            rtmpEndpoint = "$address/$key"
                            watchLink = "https://www.youtube.com/watch?v=$broadcastId"
                            rtmpMode = true
                            val providerFuture = ProcessCameraProvider.getInstance(this)
                            providerFuture.addListener({
                                try {
                                    providerFuture.get().unbindAll()
                                    camera = null
                                    videoCapture = null
                                    previewView = null
                                    openStudio()
                                    AlertDialog.Builder(this)
                                        .setTitle("Live criada • compartilhar link")
                                        .setMessage("A transmissão será iniciada no Estúdio. Envie o link para os espectadores.")
                                        .setPositiveButton("COPIAR / COMPARTILHAR") { _, _ -> showLiveLink() }
                                        .setNegativeButton("CONTINUAR NO ESTÚDIO", null)
                                        .show()
                                } catch (e: Exception) {
                                    rtmpMode = false
                                    showYoutubeError("Falha ao transferir câmera ao Estúdio: ${e.localizedMessage}")
                                }
                            }, ContextCompat.getMainExecutor(this))
                        }
                    } catch (_: ConsentRequiredException) {
                        runOnUiThread { creatingYoutubeLive = false }
                    } catch (e: Exception) {
                        runOnUiThread { creatingYoutubeLive = false }
                        showYoutubeError("Não foi possível criar/iniciar a live: ${e.localizedMessage}")
                    }
                }
                    }.show()
            }.show()
    }

    private fun youtubePost(path: String, payload: JSONObject): JSONObject {
        val account = signedInAccount?.account ?: throw IllegalStateException("Conecte uma conta Google")
        val token = try {
            GoogleAuthUtil.getToken(this, account, "oauth2:$youtubeScope")
        } catch (e: UserRecoverableAuthException) {
            e.intent?.let { recovery -> runOnUiThread { startActivityForResult(recovery, consentRequest) } }
            throw ConsentRequiredException()
        }
        val conn = URL("https://www.googleapis.com/youtube/v3/$path").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Authorization", "Bearer $token")
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            conn.connectTimeout = 20000
            conn.readTimeout = 20000
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val response = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val message = try { JSONObject(response).optJSONObject("error")?.optString("message", "Erro de API") }
                    catch (_: Exception) { "Erro de API" }
                throw IllegalStateException("YouTube HTTP $code: $message")
            }
            return JSONObject(response)
        } finally { conn.disconnect() }
    }

    private fun youtubeSetup() {
        portrait()
        studioOpen = false
        base("AVP LIVE  •  YOUTUBE")
        root.addView(txt("Integração automática com YouTube Live", 20f))
        root.addView(txt("Entre com sua conta Google e escolha uma live. O aplicativo consulta os dados oficiais da transmissão, sem solicitar a chave manualmente.", 14f))
        root.addView(button("Conectar conta Google") { startActivityForResult(signInClient.signInIntent, signInRequest) })
        root.addView(button("Autorizar acesso ao YouTube") {
            if (signedInAccount == null) showYoutubeError("Primeiro conecte sua conta Google.")
            else startActivityForResult(youtubeConsentClient.signInIntent, youtubeScopeRequest)
        })
        root.addView(button("Buscar transmissões do canal") { fetchBroadcasts() })
        root.addView(button("Privacidade da transmissão") { chooseBroadcastPrivacy() })
        root.addView(button("Verificar prontidão da transmissão") { showPreflight() })
        root.addView(button("TESTE LIVE RTMPS • CÂMERA + ÁUDIO") {
            if (selectedBroadcastId.isNullOrBlank() || !youtubeServer.startsWith("rtmps://") || youtubeKey.isBlank()) {
                showYoutubeError("Selecione uma live e recupere o servidor RTMPS antes do teste.")
            } else {
                AlertDialog.Builder(this)
                    .setTitle("Teste de transmissão")
                    .setMessage("Será aberta uma tela experimental separada do estúdio. Use uma live PRIVADA. O placar e os GIFs ainda não serão enviados.")
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Continuar") { _, _ ->
                        val streamIntent = Intent(this, LiveStreamActivity::class.java)
                        streamIntent.putExtra("server", youtubeServer)
                        streamIntent.putExtra("key", youtubeKey)
                        startActivity(streamIntent)
                    }.show()
            }
        })
        root.addView(button("Desconectar conta") {
            signInClient.signOut().addOnCompleteListener { signedInAccount=null; youtubeKey=""; selectedBroadcastId=null; youtubeSetup() }
        })
        root.addView(button("Abrir YouTube Studio") { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://studio.youtube.com/"))) })
        root.addView(txt("Canal: " + (signedInAccount?.email ?: "não conectado"), 13f))
        root.addView(txt("A chave RTMPS só é mantida em memória nesta sessão. O envio RTMPS está em teste experimental na tela separada. Placar e GIFs ainda não são enviados no vídeo.", 13f))
        root.addView(button("Voltar às partidas") { home() })
    }

    /** Verificação local de pré-requisitos. Não executa transmissão nem revela credenciais. */
    private fun showPreflight() {
        val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val connected = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val cameraGranted = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val micGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val accountReady = signedInAccount != null
        val liveReady = !selectedBroadcastId.isNullOrBlank() && youtubeServer.startsWith("rtmps://") && youtubeKey.isNotBlank()
        val report = listOf(
            "Internet disponível: " + if (connected) "SIM" else "NÃO",
            "Permissão de câmera: " + if (cameraGranted) "SIM" else "NÃO",
            "Permissão de microfone: " + if (micGranted) "SIM" else "NÃO",
            "Conta Google selecionada: " + if (accountReady) "SIM" else "NÃO",
            "Live e ingestão RTMPS obtidas: " + if (liveReady) "SIM" else "NÃO",
            "Motor de transmissão RTMPS: TESTE EXPERIMENTAL EM TELA SEPARADA",
            "Placar/GIFs codificados no vídeo: NÃO IMPLEMENTADO"
        ).joinToString("\n")
        AlertDialog.Builder(this).setTitle("Diagnóstico AVP Live")
            .setMessage(report + "\n\nEste diagnóstico não mede velocidade de upload nem garante a capacidade de transmitir.")
            .setPositiveButton("OK", null).show()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == opponentLogoRequest) {
            if(resultCode == RESULT_OK && data?.data != null) {
                val uri=data.data!!
                try {
                    contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    pendingOpponentLogoUri=uri.toString()
                    updateOpponentLogoPreview()
                } catch (e: Exception) {
                    Toast.makeText(this,"Não foi possível acessar a imagem: ${e.localizedMessage}",Toast.LENGTH_LONG).show()
                }
            }
            return
        }
        if (requestCode == consentRequest) {
            if (resultCode == RESULT_OK) fetchBroadcasts()
            else showYoutubeError("Permissão do YouTube não concedida. Conecte a conta e autorize o acesso.")
            return
        }
        if (requestCode == signInRequest || requestCode == youtubeScopeRequest) {
            val stage = if (requestCode == signInRequest) "login básico Google" else "autorização YouTube"
            try {
                signedInAccount = GoogleSignIn.getSignedInAccountFromIntent(data)
                    .getResult(com.google.android.gms.common.api.ApiException::class.java)
                youtubeSetup()
                if (requestCode == youtubeScopeRequest) fetchBroadcasts()
                else Toast.makeText(this, "Login Google concluído. Agora autorize o YouTube.", Toast.LENGTH_LONG).show()
            } catch (e: com.google.android.gms.common.api.ApiException) {
                showYoutubeError("Falha em $stage. Código Google: ${e.statusCode}. Detalhes: ${e.status.statusMessage ?: "não informados"}")
            } catch (e: Exception) {
                showYoutubeError("Falha em $stage: ${e.javaClass.simpleName}: ${e.localizedMessage}")
            }
        }
    }

    private fun showYoutubeError(message: String) = runOnUiThread {
        AlertDialog.Builder(this).setTitle("YouTube Live").setMessage(message).setPositiveButton("OK",null).show()
    }

    private class ConsentRequiredException: Exception("Autorização adicional solicitada ao Google")

    // Runs only off the UI thread. Never log tokens or ingest credentials.
    private fun youtubeGet(path: String): JSONObject {
        val account = signedInAccount?.account ?: throw IllegalStateException("Conecte uma conta Google")
        val token = try {
            GoogleAuthUtil.getToken(this, account, "oauth2:$youtubeScope")
        } catch (e: UserRecoverableAuthException) {
            val recovery = e.intent
            if (recovery != null) runOnUiThread { startActivityForResult(recovery, consentRequest) }
            throw ConsentRequiredException()
        }
        val conn = URL("https://www.googleapis.com/youtube/v3/$path").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "GET"
            conn.setRequestProperty("Authorization", "Bearer $token")
            conn.connectTimeout = 15000; conn.readTimeout = 15000
            val status = conn.responseCode
            val response = (if(status in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if(status !in 200..299) throw IllegalStateException("YouTube HTTP $status: " + JSONObject(response).optJSONObject("error")?.optString("message", "Erro de API"))
            return JSONObject(response)
        } finally { conn.disconnect() }
    }

    /** Consulta o status atual antes de oferecer alterações de visibilidade. */
    private fun chooseBroadcastPrivacy() {
        val broadcastId = selectedBroadcastId
        if (broadcastId.isNullOrBlank()) {
            showYoutubeError("Primeiro selecione uma transmissão em Buscar transmissões do canal.")
            return
        }
        network.execute {
            try {
                val item = youtubeGet("liveBroadcasts?part=id,status&id=" + URLEncoder.encode(broadcastId, "UTF-8"))
                    .optJSONArray("items")?.optJSONObject(0)
                    ?: throw IllegalStateException("Transmissão não encontrada.")
                val current = item.optJSONObject("status")?.optString("privacyStatus", "unknown") ?: "unknown"
                val labels = arrayOf("Privada", "Não listada", "Pública")
                val values = arrayOf("private", "unlisted", "public")
                val currentLabel = labels.getOrNull(values.indexOf(current)) ?: "Desconhecida"
                runOnUiThread {
                    AlertDialog.Builder(this)
                        .setTitle("Privacidade da transmissão • atual: $currentLabel")
                        .setItems(labels) { _, which ->
                            val requested = values[which]
                            if (requested == current) {
                                Toast.makeText(this, "A live já está como ${labels[which]}.", Toast.LENGTH_SHORT).show()
                            } else {
                                AlertDialog.Builder(this)
                                    .setTitle("Confirmar alteração no YouTube")
                                    .setMessage("Alterar esta transmissão de $currentLabel para ${labels[which]}?\n\nA opção Pública permitirá que outras pessoas encontrem a live.")
                                    .setNegativeButton("Cancelar", null)
                                    .setPositiveButton("CONFIRMAR") { _, _ ->
                                        updateBroadcastPrivacy(broadcastId, requested, labels[which])
                                    }.show()
                            }
                        }.show()
                }
            } catch (_: ConsentRequiredException) {
                // Aguarda o consentimento do Google.
            } catch (e: Exception) {
                showYoutubeError("Não foi possível consultar a privacidade: ${e.localizedMessage}")
            }
        }
    }

    /** Altera apenas status.privacyStatus; não expõe tokens ou chave de transmissão. */
    private fun updateBroadcastPrivacy(broadcastId: String, privacy: String, label: String) {
        if (privacy !in setOf("private", "unlisted", "public")) return
        network.execute {
            try {
                val payload = JSONObject()
                    .put("id", broadcastId)
                    .put("status", JSONObject().put("privacyStatus", privacy))
                youtubePut("liveBroadcasts?part=status", payload)
                val updated = youtubeGet("liveBroadcasts?part=id,status&id=" + URLEncoder.encode(broadcastId, "UTF-8"))
                    .optJSONArray("items")?.optJSONObject(0)
                    ?.optJSONObject("status")?.optString("privacyStatus")
                if (updated != privacy) throw IllegalStateException("O YouTube não confirmou a nova visibilidade. Verifique no YouTube Studio.")
                runOnUiThread {
                    AlertDialog.Builder(this)
                        .setTitle("Privacidade atualizada")
                        .setMessage("Transmissão configurada como $label no YouTube.")
                        .setPositiveButton("OK", null).show()
                }
            } catch (_: ConsentRequiredException) {
                // Aguarda o consentimento do Google.
            } catch (e: Exception) {
                showYoutubeError("Não foi possível alterar a privacidade: ${e.localizedMessage}")
            }
        }
    }

    /** Reutiliza a autorização OAuth já concedida para a API do YouTube. */
    private fun youtubePut(path: String, payload: JSONObject): JSONObject {
        val account = signedInAccount?.account ?: throw IllegalStateException("Conecte uma conta Google")
        val token = try {
            GoogleAuthUtil.getToken(this, account, "oauth2:$youtubeScope")
        } catch (e: UserRecoverableAuthException) {
            val recovery = e.intent
            if (recovery != null) runOnUiThread { startActivityForResult(recovery, consentRequest) }
            throw ConsentRequiredException()
        }
        val conn = URL("https://www.googleapis.com/youtube/v3/$path").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "PUT"
            conn.doOutput = true
            conn.setRequestProperty("Authorization", "Bearer $token")
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            conn.connectTimeout = 15000
            conn.readTimeout = 15000
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val status = conn.responseCode
            val response = (if (status in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: ""
            if (status !in 200..299) {
                val message = try { JSONObject(response).optJSONObject("error")?.optString("message", "Erro de API") }
                              catch (_: Exception) { "Erro de API" }
                throw IllegalStateException("YouTube HTTP $status: $message")
            }
            return JSONObject(response)
        } finally { conn.disconnect() }
    }

    private fun fetchBroadcasts() {
        if (signedInAccount == null) { showYoutubeError("Conecte sua conta primeiro."); return }
        network.execute {
            try {
                val response = youtubeGet("liveBroadcasts?part=id,snippet,status,contentDetails&mine=true&maxResults=50&broadcastType=all")
                val items = response.optJSONArray("items") ?: JSONArray()
                val names = mutableListOf<String>(); val ids = mutableListOf<String>(); val streamIds = mutableListOf<String>()
                for (i in 0 until items.length()) {
                    val obj=items.getJSONObject(i)
                    val status=obj.optJSONObject("status")?.optString("lifeCycleStatus") ?: "?"
                    if (status == "complete" || status == "revoked") continue
                    names.add(obj.optJSONObject("snippet")?.optString("title", "Sem título") + " ($status)")
                    ids.add(obj.optString("id"))
                    streamIds.add(obj.optJSONObject("contentDetails")?.optString("boundStreamId") ?: "")
                }
                runOnUiThread {
                    if(names.isEmpty()) showYoutubeError("Não há lives ativas ou agendadas acessíveis. Crie uma transmissão no YouTube Studio.")
                    else AlertDialog.Builder(this).setTitle("Selecionar transmissão")
                        .setItems(names.toTypedArray()) { _, which ->
                            selectedBroadcastId=ids[which]
                            val streamId=streamIds[which]
                            if(streamId.isBlank()) showYoutubeError("Esta live não tem fluxo vinculado. Configure um fluxo no YouTube Studio.")
                            else fetchStream(streamId, names[which])
                        }.show()
                }
            } catch (_: ConsentRequiredException) { /* A tela de consentimento foi aberta; aguardar retorno. */
            } catch (e: Exception) { showYoutubeError("Não foi possível consultar as lives: ${e.localizedMessage}") }
        }
    }

    private fun fetchStream(streamId: String, title: String) {
        network.execute {
            try {
                val response = youtubeGet("liveStreams?part=id,snippet,cdn,status&id=" + URLEncoder.encode(streamId,"UTF-8"))
                val stream=response.optJSONArray("items")?.optJSONObject(0) ?: throw IllegalStateException("Fluxo não encontrado")
                val ingestion=stream.optJSONObject("cdn")?.optJSONObject("ingestionInfo") ?: throw IllegalStateException("Dados de ingestão indisponíveis")
                val secure=ingestion.optString("rtmpsIngestionAddress")
                val key=ingestion.optString("streamName")
                if (!secure.startsWith("rtmps://") || key.isBlank()) throw IllegalStateException("Fluxo RTMPS não disponível para esta live")
                youtubeServer=secure; youtubeKey=key
                runOnUiThread { AlertDialog.Builder(this).setTitle("Live configurada")
                    .setMessage("$title\n\nServidor RTMPS e chave recuperados automaticamente. Nenhuma chave foi exibida ou salva.\n\nA transmissão de vídeo ainda não está implementada nesta versão.")
                    .setPositiveButton("OK", null).show() }
            } catch (e: Exception) { showYoutubeError("Não foi possível obter o fluxo: ${e.localizedMessage}") }
        }
    }

    private fun bindCamera() {
        val pv=previewView ?: return
        val future=ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider=future.get()
                provider.unbindAll()
                val preview=Preview.Builder().build().also { it.surfaceProvider=pv.surfaceProvider }
                val recorder=Recorder.Builder().setQualitySelector(androidx.camera.video.QualitySelector.from(androidx.camera.video.Quality.HD)).build()
                val capture=VideoCapture.withOutput(recorder)
                videoCapture=capture
                camera=provider.bindToLifecycle(this,facing,preview,capture)
                // CameraX informa a resolução real e sua rotação para a tela.
                preview.resolutionInfo?.let { info ->
                    val size=info.resolution
                    val rotated=info.rotationDegrees % 180 != 0
                    val displayW=if(rotated) size.height else size.width
                    val displayH=if(rotated) size.width else size.height
                    if(displayH>0) cameraImageRatio=displayW.toFloat()/displayH
                }
                pv.post { updateEffectBounds() }
                camera?.cameraControl?.setLinearZoom(zoom)
            } catch (e: Exception) {
                Toast.makeText(this,"Câmera indisponível: ${e.message}",Toast.LENGTH_LONG).show()
            }
        },ContextCompat.getMainExecutor(this))
    }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if(requestCode==201 && grantResults.firstOrNull()==PackageManager.PERMISSION_GRANTED) openStudio()
    }
    override fun onDestroy() {
        activeRecording?.stop()
        activeRecording = null
        clearEffect()
        stopRtmp()
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        network.shutdown()
        super.onDestroy()
    }
    override fun onBackPressed() {
        if (studioOpen && rtmpMode) {
            AlertDialog.Builder(this).setTitle("Encerrar live e sair do Estúdio?")
                .setPositiveButton("ENCERRAR") { _, _ -> stopRtmp(); studioOpen=false; previewView=null; scoreboard() }
                .setNegativeButton("Cancelar", null).show()
        } else if (studioOpen) { studioOpen=false; previewView=null; scoreboard() }
        else if (showScoreboard) { showScoreboard=false; home() }
        else super.onBackPressed()
    }
}
