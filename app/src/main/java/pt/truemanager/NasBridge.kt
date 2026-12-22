package pt.truemanager

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Ponte entre a interface (JS) e o Android. Protocolo em JSON por postMessage:
 *  JS → nativo: {op:"open"|"send"|"close"|"secret.save"|"secret.load"|"secret.delete"|"open-url"|"exit"|"hello", ...}
 *  nativo → JS: {ev:"open"|"message"|"close"|"error"|"back"|"resume", id, ...}  ou  {rid, ok, value|error, code}
 */
class NasBridge(private val act: MainActivity) : WebViewCompat.WebMessageListener, SocketEvents {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var proxy: JavaScriptReplyProxy? = null
    private val sockets = ConcurrentHashMap<String, NasSocket>()
    private val store = SecureStore(act)
    private val bg = Executors.newSingleThreadExecutor()
    private val io = Executors.newFixedThreadPool(2)   // transferências (não bloqueiam as outras operações)
    private fun async(rid: Any?, block: () -> Any?) = bg.execute { reply(rid, runCatching(block)) }

    override fun onPostMessage(view: WebView, message: WebMessageCompat, sourceOrigin: Uri, isMainFrame: Boolean, replyProxy: JavaScriptReplyProxy) {
        if (!isMainFrame || sourceOrigin.host != MainActivity.ASSET_HOST) return
        proxy = replyProxy
        val m = try { JSONObject(message.data ?: return) } catch (_: Exception) { return }
        val rid = m.opt("rid")
        when (m.optString("op")) {
            "hello" -> closeAll()   // página (re)carregada: descarta ligações antigas
            "open" -> {
                val id = m.getString("id")
                AppLog.i("Net", "A ligar a ${hostOf(m.optString("url"))} (ligação $id, certificado fixado: ${m.optString("pin").isNotEmpty()})")
                NasSocket(id, m.getString("url"), m.optString("pin"), this).also { sockets[id] = it }.connect()
            }
            "send" -> sockets[m.optString("id")]?.send(m.getString("data"))
            "close" -> sockets.remove(m.optString("id"))?.close()
            "secret.save" -> store.save(m.getString("key"), m.getString("value"), m.optBoolean("bio")) { r -> reply(rid, r) }
            "secret.load" -> store.load(m.getString("key"), m.optString("title", "TrueManager")) { r -> reply(rid, r) }
            "secret.delete" -> store.delete(m.getString("key"))
            "open-url" -> act.openExternal(m.optString("url"))
            "exit" -> act.moveTaskToBack(true)
            "audit.add" -> bg.execute { runCatching { AuditLog.add(act, m.getString("entry")) }.onFailure { AppLog.e("Audit", "Falha ao gravar no histórico", it) } }
            "audit.list" -> async(rid) { JSONObject().put("events", AuditLog.read(act)).put("size", AuditLog.size(act)) }
            "audit.clear" -> async(rid) { AuditLog.clear(act); true }
            "audit.share" -> async(rid) {
                val f = AuditLog.exportFile(act, m.optString("text")) ?: throw StoreError(I18n.t("O histórico está vazio", "The history is empty"), "empty")
                main.post { act.shareFile(f, I18n.t("Histórico de ações TrueManager", "TrueManager action history")) }; true
            }
            "audit.save" -> async(rid) { AuditLog.saveToDownloads(act, m.optString("text")) ?: throw StoreError(I18n.t("Não foi possível guardar", "Could not save"), "save") }
            "file.download" -> io.execute { reply(rid, runCatching { NasHttp.download(act, m.getString("url"), m.optString("pin"), m.getString("name")) }) }
            "file.fetch" -> io.execute { reply(rid, runCatching { NasHttp.fetchBytes(m.getString("url"), m.optString("pin"), m.optInt("max", 2_000_000)).let { JSONObject().put("b64", it.first).put("type", it.second) } }) }
            "file.pick" -> main.post { act.pickFile { uri ->
                if (uri == null) reply(rid, Result.success(null))
                else io.execute { reply(rid, runCatching { NasHttp.describe(act, uri).let { JSONObject().put("uri", it.uri.toString()).put("name", it.name).put("size", it.size) } }) }
            } }
            "file.upload" -> io.execute { reply(rid, runCatching {
                NasHttp.upload(act, m.getString("base"), m.optString("pin"), m.getString("token"), m.getString("data"), Uri.parse(m.getString("uri")), m.getString("name"), m.optLong("size", -1))
            }) }
            "log" -> AppLog.fromWeb(m.optString("level", "I"), m.optString("tag", "ui"), m.optString("msg"))
            "log.get" -> async(rid) { logState(m.optBoolean("text")) }
            "log.set" -> async(rid) { AppLog.setEnabled(act, m.optBoolean("on", true)); logState(false) }
            "log.clear" -> AppLog.clear { reply(rid, Result.success(logState(false))) }
            "log.share" -> async(rid) {
                val f = AppLog.exportFile() ?: throw StoreError(I18n.t("Ainda não há nada guardado", "Nothing saved yet"), "empty")
                main.post { act.shareLog(f) }; true
            }
            "log.save" -> async(rid) {
                AppLog.saveToDownloads(act) ?: throw StoreError(I18n.t("Não foi possível guardar o registo", "Could not save the log"), "save")
            }
            "lang" -> { I18n.set(act, m.optString("lang")); bg.execute { runCatching { Monitor.ensureChannels(act) } } }
            "notif.permission" -> act.requestNotificationPermission { granted -> reply(rid, Result.success(granted)) }
            "monitor.get" -> async(rid) { Monitor.state(act) }
            "monitor.set" -> async(rid) {
                m.optJSONObject("settings")?.let { Monitor.saveSettings(act, it) }
                Monitor.upsert(act, m.getJSONObject("nas")); Monitor.state(act)
            }
            "monitor.settings" -> async(rid) { Monitor.saveSettings(act, m.getJSONObject("settings")); Monitor.schedule(act); Monitor.state(act) }
            "monitor.rename" -> async(rid) { Monitor.rename(act, m.getString("id"), m.getString("name")); Monitor.state(act) }
            "monitor.remove" -> async(rid) { Monitor.remove(act, m.getString("id")); Monitor.state(act) }
            "monitor.test" -> async(rid) { Monitor.check(act, m.getString("id"), test = true) }
            "monitor.seen" -> { val id = m.getString("id"); val a = m.getJSONArray("uuids"); val l = (0 until a.length()).map { a.getString(it) }
                bg.execute { runCatching { Monitor.markSeen(act, id, l) } } }
        }
    }

    private fun logState(withText: Boolean): JSONObject = JSONObject()
        .put("enabled", AppLog.enabled).put("size", AppLog.sizeBytes())
        .apply { if (withText) put("text", AppLog.tail()) }

    private fun reply(rid: Any?, r: Result<Any?>) {
        val o = JSONObject().put("rid", rid)
        r.onSuccess { o.put("ok", true).put("value", it ?: JSONObject.NULL) }
        r.onFailure { o.put("ok", false).put("error", it.message ?: "Erro").put("code", (it as? StoreError)?.code ?: "error") }
        emit(o.toString())
    }

    /** Envia para o JS. Devolve false se a página ainda não se ligou à ponte. */
    fun emit(json: String): Boolean {
        val p = proxy ?: return false
        main.post { try { p.postMessage(json) } catch (_: Exception) {} }
        return true
    }

    private fun hostOf(url: String) = runCatching { Uri.parse(url).let { (it.host ?: "?") + (if (it.port > 0) ":${it.port}" else "") } }.getOrDefault("?")

    override fun onOpen(id: String) { AppLog.i("Net", "Ligação $id aberta"); emit(JSONObject().put("ev", "open").put("id", id).toString()) }
    override fun onMessage(id: String, text: String) { emit(JSONObject().put("ev", "message").put("id", id).put("data", text).toString()) }
    override fun onClosed(id: String, code: Int, reason: String) {
        AppLog.i("Net", "Ligação $id fechada (código $code${if (reason.isNotBlank()) ", $reason" else ""})")
        sockets.remove(id); emit(JSONObject().put("ev", "close").put("id", id).put("code", code).put("reason", reason).toString())
    }
    override fun onFailure(id: String, reason: String, untrusted: CertInfo?) {
        AppLog.w("Net", "Ligação $id falhou: $reason" + (untrusted?.let { " (certificado não confiável, SHA-256 ${it.sha256.take(23)}…)" } ?: ""))
        sockets.remove(id)
        val o = JSONObject().put("ev", "error").put("id", id).put("reason", reason)
        if (untrusted != null) o.put("untrusted", JSONObject().put("sha256", untrusted.sha256).put("subject", untrusted.subject)
            .put("issuer", untrusted.issuer).put("notAfter", untrusted.notAfter))
        emit(o.toString())
    }

    fun closeAll() { if (sockets.isNotEmpty()) AppLog.i("Net", "A fechar ${sockets.size} ligação(ões)"); sockets.values.forEach { it.close() }; sockets.clear() }
}
