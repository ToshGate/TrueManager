package pt.truemanager

import android.content.ContentValues
import android.content.Context
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Histórico das ações destrutivas (apagar, mover, reverter, reiniciar…), guardado SÓ no telemóvel.
 * Um evento JSON por linha (start/step/end com o mesmo "id"), para reconstruir tudo o que aconteceu.
 * Nunca é apagado automaticamente (nem por tamanho): só pelo utilizador, em Sistema → Histórico.
 * Segredos (chaves, tokens, palavras-passe) passam pela mesma limpeza do registo de diagnóstico.
 */
object AuditLog {
    private const val DIR = "audit"
    private const val FILE = "historico.jsonl"

    private fun file(ctx: Context) = File(File(ctx.filesDir, DIR).apply { mkdirs() }, FILE)

    @Synchronized
    fun add(ctx: Context, json: String) {
        val o = JSONObject(json)
        if (!o.has("ts")) o.put("ts", System.currentTimeMillis())
        o.put("tsDevice", System.currentTimeMillis())
        val line = AppLog.redact(o.toString()).replace("\n", "\\n")
        file(ctx).appendText(line + "\n")
    }

    /** Todos os eventos (os mais antigos primeiro). Linhas estragadas são ignoradas. */
    @Synchronized
    fun read(ctx: Context): JSONArray {
        val out = JSONArray()
        val f = file(ctx)
        if (!f.exists()) return out
        f.forEachLine { l -> if (l.isNotBlank()) runCatching { out.put(JSONObject(l)) } }
        return out
    }

    fun size(ctx: Context): Long = file(ctx).let { if (it.exists()) it.length() else 0L }

    @Synchronized
    fun clear(ctx: Context) { file(ctx).delete() }

    /** Cópia legível para partilhar (texto, uma ação por bloco) + o JSON original no fim. */
    @Synchronized
    fun exportFile(ctx: Context, text: String): File? {
        if (size(ctx) == 0L) return null
        val out = File(File(ctx.filesDir, DIR), "truemanager-historico.txt")
        out.writeText(text + "\n\n---- JSON (um evento por linha) ----\n" + file(ctx).readText())
        return out
    }

    fun saveToDownloads(ctx: Context, text: String): String? {
        val src = exportFile(ctx, text) ?: return null
        val name = "truemanager-historico-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt"
        return runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, "Download/TrueManager")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
            ctx.contentResolver.openOutputStream(uri)!!.use { o -> src.inputStream().use { it.copyTo(o) } }
            "Download/TrueManager/$name"
        }.onFailure { AppLog.e("Audit", "Falha ao guardar o histórico em Transferências", it) }.getOrNull()
    }
}
