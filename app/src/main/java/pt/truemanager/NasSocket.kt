package pt.truemanager

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.internal.tls.OkHostnameVerifier
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSession
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** Informação do certificado apresentado pelo servidor, para o utilizador decidir se confia. */
data class CertInfo(val sha256: String, val subject: String, val issuer: String, val notAfter: Long)

interface SocketEvents {
    fun onOpen(id: String)
    fun onMessage(id: String, text: String)
    fun onClosed(id: String, code: Int, reason: String)
    fun onFailure(id: String, reason: String, untrusted: CertInfo?)
}

fun sha256Hex(cert: X509Certificate): String =
    MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString("") { "%02x".format(it) }

/**
 * Confia nos certificados do sistema (e CAs do utilizador) OU num certificado cuja
 * impressão digital SHA-256 foi aceite explicitamente ("trust on first use").
 */
class PinningTrustManager(private val pin: String?) : X509TrustManager {
    private val system: X509TrustManager = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        .apply { init(null as KeyStore?) }
        .trustManagers.filterIsInstance<X509TrustManager>().first()

    @Volatile var lastChain: Array<X509Certificate>? = null
    @Volatile var accepted = false

    fun matchesPin(cert: X509Certificate?): Boolean =
        pin != null && cert != null && sha256Hex(cert).equals(pin, ignoreCase = true)

    fun pinnedSession(session: SSLSession): Boolean =
        try { matchesPin(session.peerCertificates.firstOrNull() as? X509Certificate) } catch (_: Exception) { false }

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
        lastChain = chain
        if (matchesPin(chain.firstOrNull())) { accepted = true; return }
        system.checkServerTrusted(chain, authType)
        accepted = true
    }
    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = throw CertificateException("client auth not supported")
    override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers
}

class NasSocket(
    val id: String,
    private val url: String,
    pin: String?,
    private val events: SocketEvents,
    base: OkHttpClient = BASE,
) {
    private val tm = PinningTrustManager(pin?.takeIf { it.isNotBlank() }?.lowercase())
    private val client: OkHttpClient = run {
        val ctx = SSLContext.getInstance("TLS").apply { init(null, arrayOf(tm), null) }
        base.newBuilder()
            .sslSocketFactory(ctx.socketFactory, tm)
            .hostnameVerifier { host, session -> tm.pinnedSession(session) || OkHostnameVerifier.verify(host, session) }
            .build()
    }
    @Volatile private var ws: WebSocket? = null
    @Volatile private var done = false

    fun connect() {
        val req = try { Request.Builder().url(url).build() } catch (e: IllegalArgumentException) {
            finish { events.onFailure(id, I18n.t("Endereço inválido", "Invalid address"), null) }; return
        }
        ws = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) = events.onOpen(id)
            override fun onMessage(webSocket: WebSocket, text: String) = events.onMessage(id, text)
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = finish { events.onClosed(id, code, reason) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = finish {
                val tlsProblem = t is SSLPeerUnverifiedException || (t is SSLException && !tm.accepted)
                val cert = tm.lastChain?.firstOrNull()
                val info = if (tlsProblem && cert != null) CertInfo(
                    sha256Hex(cert), cert.subjectX500Principal.name, cert.issuerX500Principal.name, cert.notAfter.time
                ) else null
                val reason = when {
                    info != null -> I18n.t("certificado não confiável", "untrusted certificate")
                    response != null -> "HTTP ${response.code}"
                    else -> t.message ?: t.javaClass.simpleName
                }
                events.onFailure(id, reason, info)
            }
        })
    }

    fun send(text: String) { ws?.send(text) }
    fun close() { ws?.close(1000, null); ws = null }

    private inline fun finish(block: () -> Unit) { if (!done) { done = true; block() } }

    companion object {
        val BASE: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .pingInterval(20, TimeUnit.SECONDS)
                .retryOnConnectionFailure(false)
                .build()
        }
    }
}
