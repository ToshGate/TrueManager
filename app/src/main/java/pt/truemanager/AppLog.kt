package pt.truemanager

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Registo de diagnóstico guardado no telemóvel (guia "AppLog" do projeto).
 * Máx. ~2 MB (2 ficheiros de ~1 MB), segredos trocados por ***, só sai do telemóvel se o utilizador o partilhar.
 */
object AppLog {
    /** Nome usado nos ficheiros ("truemanager.log") e na pasta de Transferências. */
    private const val APP = "truemanager"
    private const val PREFS = "applog"
    private const val KEY_ENABLED = "logging_enabled"
    private const val KEY_LAST_EXIT = "last_exit_ts"

    /** Só escreve em ficheiro enquanto for true (o logcat recebe sempre). */
    @Volatile var enabled: Boolean = true

    private const val MAX_BYTES = 1_000_000L
    private const val MAX_LINE = 4_000
    private const val SELF = "AppLog"

    private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "AppLog").apply { isDaemon = true } }
    private val timeFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue() = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    }

    // Esconde valores de chaves/tokens/palavras-passe em URLs, cabeçalhos e JSON ("password": "x", token=x, Authorization: Bearer x).
    private val secrets = Regex(
        "(?i)(api_?key|apikey|otp_?token|token|authorization|password|passwd|passphrase|secret|pin_?code|\\bpw)" +
            "(\"?\\s*[:=]\\s*\"?(?:Bearer\\s+|Basic\\s+)?)([^&\\s\",}\\]]+)"
    )
    // Chaves de API do TrueNAS ("<id>-<64 caracteres>") e JWT soltos, mesmo sem nome.
    private val bareKeys = Regex("\\b\\d+-[A-Za-z0-9]{40,}\\b|\\beyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}")

    private var dir: File? = null
    private val current: File? get() = dir?.let { File(it, "$APP.log") }
    private val previous: File? get() = dir?.let { File(it, "$APP.old.log") }

    fun isEnabledSetting(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

    fun setEnabled(ctx: Context, on: Boolean) {
        if (!on) i(SELF, "Registo desligado pelo utilizador")
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, on).apply()
        enabled = on
        if (on) i(SELF, "Registo ligado pelo utilizador")
    }

    fun init(context: Context) {
        enabled = isEnabledSetting(context)
        dir = File(context.filesDir, "logs").apply { mkdirs() }

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { if (enabled) writeNow(format("E", "Crash", "Falha não tratada em '${thread.name}'", error)) }
            previousHandler?.uncaughtException(thread, error)
        }

        val version = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).let { "${it.versionName} (${it.longVersionCode})" }
        }.getOrDefault("?")
        i(SELF, "Processo iniciado: $APP $version, ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        logExitReasons(context)
    }

    /** Motivos das últimas saídas do processo (memória, ANR, crash nativo…), só os ainda não registados. */
    private fun logExitReasons(ctx: Context) = runCatching {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val seen = prefs.getLong(KEY_LAST_EXIT, 0L)
        val am = ctx.getSystemService(ActivityManager::class.java) ?: return@runCatching
        val list = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 5).filter { it.timestamp > seen }
        list.sortedBy { it.timestamp }.forEach { x ->
            val lvl = when (x.reason) {
                ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_ANR,
                ApplicationExitInfo.REASON_LOW_MEMORY, ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "W"
                else -> "I"
            }
            val msg = "Saída anterior em ${timeFormat.get()!!.format(Date(x.timestamp))}: ${reasonName(x.reason)}" +
                (x.description?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "") + ", importância ${x.importance}"
            if (lvl == "W") w("App", msg) else i("App", msg)
        }
        list.maxOfOrNull { it.timestamp }?.let { prefs.edit().putLong(KEY_LAST_EXIT, it).apply() }
    }

    private fun reasonName(r: Int) = when (r) {
        ApplicationExitInfo.REASON_EXIT_SELF -> "fechou-se"
        ApplicationExitInfo.REASON_SIGNALED -> "sinal do sistema"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "pouca memória"
        ApplicationExitInfo.REASON_CRASH -> "crash"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "crash nativo"
        ApplicationExitInfo.REASON_ANR -> "ANR (não responde)"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "falha ao iniciar"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "permissão alterada"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "uso excessivo de recursos"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "pedido pelo utilizador"
        ApplicationExitInfo.REASON_USER_STOPPED -> "parada pelo utilizador"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "dependência terminou"
        ApplicationExitInfo.REASON_OTHER -> "outro"
        else -> "motivo $r"
    }

    fun d(tag: String, msg: String, error: Throwable? = null) { Log.d(tag, msg, error); write("D", tag, msg, error) }
    fun i(tag: String, msg: String, error: Throwable? = null) { Log.i(tag, msg, error); write("I", tag, msg, error) }
    fun w(tag: String, msg: String, error: Throwable? = null) { Log.w(tag, msg, error); write("W", tag, msg, error) }
    fun e(tag: String, msg: String, error: Throwable? = null) { Log.e(tag, msg, error); write("E", tag, msg, error) }

    /** Entradas vindas da interface (JS). O nível é validado e a tag limitada. */
    fun fromWeb(level: String, tag: String, msg: String) {
        val t = "Web/" + tag.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(24).ifEmpty { "ui" }
        val m = msg.take(MAX_LINE)
        when (level.uppercase()) { "E" -> e(t, m); "W" -> w(t, m); "D" -> d(t, m); else -> i(t, m) }
    }

    /** Público para testes: aplica a mesma limpeza de segredos usada no ficheiro. */
    fun redact(text: String): String =
        bareKeys.replace(secrets.replace(text) { it.groupValues[1] + it.groupValues[2] + "***" }, "***")

    private fun format(level: String, tag: String, msg: String, error: Throwable?): String {
        val text = buildString {
            append(timeFormat.get()!!.format(Date())).append(' ')
            append(level).append('/').append(tag).append(": ").append(msg.take(MAX_LINE))
            if (error != null) append('\n').append((Log.getStackTraceString(error) ?: error.toString()).trimEnd())
            append('\n')
        }
        return redact(text)
    }

    private fun write(level: String, tag: String, msg: String, error: Throwable?) {
        if (!enabled || dir == null) return
        val line = format(level, tag, msg, error)
        executor.execute { runCatching { writeNow(line) } }
    }

    @Synchronized
    private fun writeNow(line: String) {
        val file = current ?: return
        if (file.length() > MAX_BYTES) { previous?.delete(); file.renameTo(previous!!) }
        file.appendText(line)
    }

    fun sizeBytes(): Long = (current?.length() ?: 0L) + (previous?.length() ?: 0L)

    /** Limpa e só responde depois de a fila ter corrido (para o tamanho mostrado ficar certo). */
    fun clear(done: (() -> Unit)? = null) {
        executor.execute {
            runCatching { synchronized(this) { current?.delete(); previous?.delete(); dir?.let { File(it, "$APP-registo.txt").delete() } } }
            done?.invoke()
        }
    }

    /** Espera que as escritas pendentes terminem (antes de exportar). */
    private fun flush() = runCatching { executor.submit {}.get() }

    /** Junta o antigo e o atual num só ficheiro pronto a partilhar; null se não há nada. */
    fun exportFile(): File? {
        flush()
        synchronized(this) {
            val folder = dir ?: return null
            if (sizeBytes() == 0L) return null
            val out = File(folder, "$APP-registo.txt")
            out.delete()
            out.outputStream().use { o ->
                previous?.takeIf { it.exists() }?.inputStream()?.use { it.copyTo(o) }
                current?.takeIf { it.exists() }?.inputStream()?.use { it.copyTo(o) }
            }
            return out
        }
    }

    /** Texto do registo (últimos [maxBytes]) para mostrar na app. */
    fun tail(maxBytes: Int = 64_000): String {
        val f = exportFile() ?: return ""
        val bytes = f.readBytes()
        val from = (bytes.size - maxBytes).coerceAtLeast(0)
        val s = String(bytes, from, bytes.size - from, Charsets.UTF_8)
        return if (from > 0) s.substringAfter('\n') else s
    }

    /** Copia para Transferências/TrueManager. Devolve o caminho mostrado ao utilizador ou null. */
    fun saveToDownloads(context: Context): String? {
        val source = exportFile() ?: return null
        val name = "$APP-registo-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt"
        return runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, "Download/TrueManager")
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
            resolver.openOutputStream(uri)!!.use { out -> source.inputStream().use { it.copyTo(out) } }
            "Download/TrueManager/$name"
        }.onFailure { e(SELF, "Falha ao guardar em Transferências", it) }.getOrNull()
    }
}
