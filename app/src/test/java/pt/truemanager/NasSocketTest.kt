package pt.truemanager

import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Simula um TrueNAS com certificado auto-assinado e verifica o fluxo "confiar neste certificado". */
class NasSocketTest {
    private lateinit var server: MockWebServer
    private lateinit var cert: HeldCertificate

    private class Rec : SocketEvents {
        val q = LinkedBlockingQueue<String>()
        @Volatile var untrusted: CertInfo? = null
        override fun onOpen(id: String) { q.add("open") }
        override fun onMessage(id: String, text: String) { q.add("msg:$text") }
        override fun onClosed(id: String, code: Int, reason: String) { q.add("closed") }
        override fun onFailure(id: String, reason: String, untrusted: CertInfo?) { this.untrusted = untrusted; q.add("fail:$reason") }
        fun next(): String = q.poll(10, TimeUnit.SECONDS) ?: "timeout"
    }

    private fun start(host: String) {
        cert = HeldCertificate.Builder().commonName("truenas").addSubjectAlternativeName(host).build()
        server = MockWebServer()
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(cert).build().sslSocketFactory(), false)
        repeat(3) {
            server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) { webSocket.send("echo:$text") }
                override fun onOpen(webSocket: WebSocket, response: Response) {}
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
            }))
        }
        server.start()
    }
    private fun url() = "wss://localhost:${server.port}/api/current"

    @Before fun setUp() { I18n.lang = "pt" }
    @After fun tearDown() { server.shutdown() }

    @Test fun selfSignedIsRejectedAndReportsFingerprint() {
        start("localhost")
        val r = Rec()
        NasSocket("a", url(), null, r).connect()
        val ev = r.next()
        assertTrue(ev, ev.startsWith("fail:"))
        assertNotNull(r.untrusted)
        assertEquals(sha256Hex(cert.certificate), r.untrusted!!.sha256)
        assertTrue(r.untrusted!!.subject.contains("truenas"))
    }

    @Test fun pinnedCertificateConnectsAndEchoes() {
        start("localhost")
        val r = Rec()
        val s = NasSocket("b", url(), sha256Hex(cert.certificate).uppercase(), r)
        s.connect()
        assertEquals("open", r.next())
        s.send("""{"jsonrpc":"2.0","id":1,"method":"core.ping"}""")
        assertEquals("""msg:echo:{"jsonrpc":"2.0","id":1,"method":"core.ping"}""", r.next())
        s.close()
    }

    @Test fun wrongPinIsRejectedAgain() {
        start("localhost")
        val r = Rec()
        NasSocket("c", url(), "00".repeat(32), r).connect()
        assertTrue(r.next().startsWith("fail:"))
        assertEquals(sha256Hex(cert.certificate), r.untrusted?.sha256)
    }

    @Test fun pinOverridesHostnameMismatch() {
        // Certificado emitido para outro nome (ex.: acesso pelo IP) — com pin aceite, liga.
        start("truenas.lan")
        val r = Rec()
        NasSocket("d", url(), sha256Hex(cert.certificate), r).connect()
        assertEquals("open", r.next())
        assertNull(r.untrusted)
    }

    @Test fun invalidUrlFailsCleanly() {
        start("localhost")
        val r = Rec()
        NasSocket("e", "wss://exa mple", null, r).connect()
        assertTrue(r.next().startsWith("fail:"))
    }
}
