package pt.truemanager

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.ConsoleMessage
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewClientCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlin.math.max

class MainActivity : AppCompatActivity() {
    private lateinit var web: WebView
    private lateinit var root: FrameLayout
    private lateinit var bridge: NasBridge
    private var permCallback: ((Boolean) -> Unit)? = null
    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permCallback?.invoke(granted && NotificationManagerCompat.from(this).areNotificationsEnabled()); permCallback = null
    }

    private var pickCallback: ((Uri?) -> Unit)? = null
    private val pickLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pickCallback?.invoke(uri); pickCallback = null
    }
    /** Escolher um ficheiro do telemóvel para enviar para o NAS. */
    fun pickFile(cb: (Uri?) -> Unit) {
        pickCallback = cb
        try { pickLauncher.launch(arrayOf("*/*")) } catch (e: Exception) { AppLog.e("App", "Falha ao abrir o seletor de ficheiros", e); pickCallback = null; cb(null) }
    }

    fun requestNotificationPermission(cb: (Boolean) -> Unit) {
        Monitor.ensureChannels(this)
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (granted) { cb(NotificationManagerCompat.from(this).areNotificationsEnabled()); return }
        permCallback = cb; permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        I18n.load(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        root = FrameLayout(this)
        web = WebView(this)
        root.addView(web, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        setContentView(root)
        applyTheme()

        // Barras do sistema + teclado: a interface fica sempre na área visível
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, max(bars.bottom, ime.bottom))
            WindowInsetsCompat.CONSUMED
        }

        val assets = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setSupportMultipleWindows(false)
            textZoom = 100
            // Página sempre à largura do ecrã, sem zoom (a interface é responsiva)
            useWideViewPort = true
            loadWithOverviewMode = false
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
        }
        web.setBackgroundColor(ContextCompat.getColor(this, R.color.bg))
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)

        web.webViewClient = object : WebViewClientCompat() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                assets.shouldInterceptRequest(request.url)
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (request.url.host == ASSET_HOST) return false
                openExternal(request.url.toString()); return true
            }
            // O motor do WebView morreu (pouca memória ou falha): regista e recria o ecrã em vez de deixar a app fechar.
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                AppLog.e("Web", "Processo do WebView terminou (falha: ${detail.didCrash()}, prioridade ${detail.rendererPriorityAtExit()})")
                if (::bridge.isInitialized) bridge.closeAll()
                root.removeView(view)
                recreate(); return true
            }
        }
        // Só erros e avisos da consola JS vão para o registo (sem mensagens normais, que podem ser muitas).
        web.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(c: ConsoleMessage): Boolean {
                when (c.messageLevel()) {
                    ConsoleMessage.MessageLevel.ERROR -> AppLog.e("Web/console", "${c.message()} (${c.sourceId().substringAfterLast('/')}:${c.lineNumber()})")
                    ConsoleMessage.MessageLevel.WARNING -> AppLog.w("Web/console", "${c.message()} (${c.sourceId().substringAfterLast('/')}:${c.lineNumber()})")
                    else -> {}
                }
                return true
            }
        }

        bridge = NasBridge(this)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(web, "NasNative", setOf("https://$ASSET_HOST"), bridge)
        } else {
            AppLog.e("Web", "WebView sem suporte para WEB_MESSAGE_LISTENER: a interface não consegue falar com a app")
            Toast.makeText(this, I18n.t("Atualiza o \"Android System WebView\" na Play Store", "Update \"Android System WebView\" from the Play Store"), Toast.LENGTH_LONG).show()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // O JS decide (fecha modal, volta ao Painel…) e responde com "exit" se não houver nada a fazer
                if (!bridge.emit("""{"ev":"back"}""")) moveTaskToBack(true)
            }
        })

        web.loadUrl("https://$ASSET_HOST/assets/www/index.html")
        Monitor.ensureChannels(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("fromNotification", false) && ::bridge.isInitialized) bridge.emit("""{"ev":"notification"}""")
    }

    private fun applyTheme() {
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        root.setBackgroundColor(ContextCompat.getColor(this, R.color.bg))
        WindowCompat.getInsetsController(window, root).apply {
            isAppearanceLightStatusBars = !night
            isAppearanceLightNavigationBars = !night
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyTheme()
    }

    // Rede de segurança: se a app ficar fora do ecrã, fecha todas as ligações ao NAS
    // (a interface já o faz ao fim de 3 s; isto cobre o caso de o JS estar suspenso).
    private val closeWhenHidden = Runnable { if (::bridge.isInitialized) { AppLog.i("App", "15 s fora do ecrã: a fechar ligações ao NAS"); bridge.closeAll() } }

    override fun onStart() { super.onStart(); web.removeCallbacks(closeWhenHidden) }
    override fun onStop() { web.postDelayed(closeWhenHidden, 15_000); super.onStop() }

    override fun onResume() {
        super.onResume()
        foreground = true
        web.onResume()
        if (::bridge.isInitialized) bridge.emit("""{"ev":"resume"}""")
    }

    override fun onPause() {
        foreground = false
        if (::bridge.isInitialized) bridge.emit("""{"ev":"pause"}""")
        web.onPause(); super.onPause()
    }

    override fun onDestroy() {
        bridge.closeAll()
        web.destroy()
        super.onDestroy()
    }

    fun shareFile(file: File, subject: String) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.logs", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"; putExtra(Intent.EXTRA_STREAM, uri); putExtra(Intent.EXTRA_SUBJECT, subject)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, subject))
        } catch (e: Exception) {
            AppLog.e("App", "Falha ao partilhar ficheiro", e)
            Toast.makeText(this, I18n.t("Não foi possível partilhar", "Could not share"), Toast.LENGTH_SHORT).show()
        }
    }

    fun shareLog(file: File) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.logs", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, I18n.t("Registo de diagnóstico TrueManager", "TrueManager diagnostic log"))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, I18n.t("Partilhar registo", "Share log")))
        } catch (e: Exception) {
            AppLog.e("App", "Falha ao partilhar o registo", e)
            Toast.makeText(this, I18n.t("Não foi possível partilhar o registo", "Could not share the log"), Toast.LENGTH_SHORT).show()
        }
    }

    fun openExternal(url: String) {
        val uri = Uri.parse(url)
        if (uri.scheme != "http" && uri.scheme != "https") return
        try { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        catch (_: Exception) { Toast.makeText(this, I18n.t("Nenhuma app para abrir $url", "No app to open $url"), Toast.LENGTH_SHORT).show() }
    }

    companion object {
        const val ASSET_HOST = "appassets.androidplatform.net"
        /** true enquanto a app está visível; a verificação em segundo plano não corre nessa altura. */
        @Volatile var foreground = false
    }
}
