package pt.truemanager

import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class RpcException(message: String, val untrusted: Boolean = false) : Exception(message)

/**
 * Cliente JSON-RPC síncrono (para trabalho em segundo plano, nunca na thread principal).
 * Usa o mesmo NasSocket da app, por isso respeita o certificado que o utilizador aceitou.
 */
class RpcClient(url: String, pin: String?, private val timeoutMs: Long = 20_000) : SocketEvents, Closeable {
    private val ctl = LinkedBlockingQueue<String>()
    private val msgs = LinkedBlockingQueue<String>()
    private val sock = NasSocket("bg", url, pin, this)
    @Volatile private var failReason: String? = null
    @Volatile private var failUntrusted = false
    private var seq = 0

    fun open(): RpcClient {
        sock.connect()
        when (ctl.poll(timeoutMs, TimeUnit.MILLISECONDS)) {
            OPEN -> return this
            null -> { sock.close(); throw RpcException(I18n.t("Tempo esgotado ao ligar ao NAS", "Timed out connecting to the NAS")) }
            else -> throw RpcException(failReason ?: I18n.t("Não foi possível ligar", "Could not connect"), failUntrusted)
        }
    }

    fun call(method: String, params: JSONArray = JSONArray()): Any? {
        val id = ++seq
        sock.send(JSONObject().put("jsonrpc", "2.0").put("id", id).put("method", method).put("params", params).toString())
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            val left = deadline - System.currentTimeMillis()
            if (left <= 0) throw RpcException(I18n.t("Tempo esgotado: $method", "Timed out: $method"))
            val m = msgs.poll(left, TimeUnit.MILLISECONDS) ?: continue
            if (m === CLOSED) throw RpcException(failReason ?: I18n.t("Ligação fechada pelo NAS", "Connection closed by the NAS"))
            val o = try { JSONObject(m) } catch (_: Exception) { continue }
            if (o.optInt("id", -1) != id) continue   // notificações/eventos: ignorar
            val err = o.optJSONObject("error")
            if (err != null) throw RpcException(err.optJSONObject("data")?.optString("reason")?.takeIf { it.isNotBlank() } ?: err.optString("message", "Erro"))
            return o.opt("result")
        }
    }

    /** Autentica com chave API (login_ex na 25.04+; login_with_api_key como alternativa). */
    fun loginApiKey(key: String, username: String?) {
        if (!username.isNullOrBlank()) {
            try {
                val r = call("auth.login_ex", JSONArray().put(JSONObject().put("mechanism", "API_KEY_PLAIN").put("username", username).put("api_key", key)))
                if ((r as? JSONObject)?.optString("response_type") == "SUCCESS") return
            } catch (_: RpcException) { }
        }
        if (call("auth.login_with_api_key", JSONArray().put(key)) != true) throw RpcException(I18n.t("Chave API rejeitada ou revogada", "API key rejected or revoked"))
    }

    override fun close() = sock.close()

    override fun onOpen(id: String) { ctl.add(OPEN) }
    override fun onMessage(id: String, text: String) { msgs.add(text) }
    override fun onClosed(id: String, code: Int, reason: String) { msgs.add(CLOSED); ctl.add(CLOSED) }
    override fun onFailure(id: String, reason: String, untrusted: CertInfo?) {
        failReason = if (untrusted != null) I18n.t("O certificado do NAS mudou — abre a app para o aceitar", "The NAS certificate changed — open the app to accept it") else reason
        failUntrusted = untrusted != null
        ctl.add(FAIL); msgs.add(CLOSED)
    }

    private companion object {
        const val OPEN = "\u0000open"; const val FAIL = "\u0000fail"
        val CLOSED = String(charArrayOf('\u0000', 'c'))   // identidade única
    }
}
