package pt.truemanager

import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AlertLogicTest {
    @Test fun levelNamesInBothLanguages() {
        I18n.lang = "pt"; assertEquals("Crítico", AlertLogic.levelName("CRITICAL"))
        I18n.lang = "en"; assertEquals("Critical", AlertLogic.levelName("CRITICAL")); I18n.lang = null
    }

    private fun a(id: String, level: String, dismissed: Boolean = false, t: Long = 0) = NasAlert(id, level, "txt $id", "K", dismissed, t)

    @Test fun firstRunRegistersWithoutNotifying() {
        val d = AlertLogic.diff(listOf(a("1", "CRITICAL"), a("2", "WARNING")), emptySet(), "CRITICAL", initialized = false)
        assertTrue(d.toNotify.isEmpty()); assertEquals(setOf("1"), d.active)
    }

    @Test fun notifiesOnlyNewRelevantAlerts() {
        val alerts = listOf(a("1", "CRITICAL"), a("2", "CRITICAL", t = 5), a("3", "WARNING"), a("4", "INFO"), a("5", "ERROR", dismissed = true))
        val d = AlertLogic.diff(alerts, setOf("1"), "CRITICAL", initialized = true)
        assertEquals(listOf("2"), d.toNotify.map { it.uuid })
        assertEquals(setOf("1", "2"), d.active)
    }

    @Test fun warningLevelIncludesWarnings() {
        val d = AlertLogic.diff(listOf(a("3", "WARNING"), a("4", "INFO")), emptySet(), "WARNING", initialized = true)
        assertEquals(listOf("3"), d.toNotify.map { it.uuid })
    }

    @Test fun clearedAlertsAreReportedAndCanRenotify() {
        val d1 = AlertLogic.diff(emptyList(), setOf("1"), "CRITICAL", true)
        assertEquals(setOf("1"), d1.cleared)
        val d2 = AlertLogic.diff(listOf(a("1", "CRITICAL")), d1.active, "CRITICAL", true)
        assertEquals(listOf("1"), d2.toNotify.map { it.uuid })
    }

    @Test fun parsesTrueNasAlertList() {
        val arr = JSONArray("""[{"uuid":"u1","level":"CRITICAL","formatted":"Pool <b>tank</b> state is DEGRADED &amp; needs attention","dismissed":false,"datetime":{"${'$'}date":1700000000000},"klass":"VolumeStatus"}]""")
        val p = AlertLogic.parse(arr).single()
        assertEquals("Pool tank state is DEGRADED & needs attention", p.text)
        assertEquals(1700000000000, p.time); assertEquals("CRITICAL", p.level)
    }
}

/** Simula um TrueNAS com certificado auto-assinado para o cliente de segundo plano. */
class RpcClientTest {
    private val cert = HeldCertificate.Builder().commonName("truenas").addSubjectAlternativeName("localhost").build()
    private val server = MockWebServer()
    private var loginExSucceeds = true

    private fun start() {
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(cert).build().sslSocketFactory(), false)
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            var authed = false
            override fun onOpen(webSocket: WebSocket, response: Response) {}
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
            override fun onMessage(webSocket: WebSocket, text: String) {
                val m = JSONObject(text); val id = m.getInt("id")
                // evento não solicitado pelo meio: o cliente tem de o ignorar
                webSocket.send("""{"jsonrpc":"2.0","method":"collection_update","params":{"collection":"x"}}""")
                val result: Any = when (m.getString("method")) {
                    "auth.login_ex" -> { authed = loginExSucceeds; JSONObject().put("response_type", if (loginExSucceeds) "SUCCESS" else "AUTH_ERR") }
                    "auth.login_with_api_key" -> { authed = m.getJSONArray("params").getString(0) == "1-ok"; authed }
                    "alert.list" -> if (!authed) {
                        webSocket.send(JSONObject().put("jsonrpc", "2.0").put("id", id).put("error", JSONObject().put("code", -32001).put("message", "x").put("data", JSONObject().put("reason", "Not authenticated"))).toString()); return
                    } else JSONArray("""[{"uuid":"a","level":"CRITICAL","formatted":"Disk sda failing","dismissed":false}]""")
                    else -> JSONObject.NULL
                }
                webSocket.send(JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result).toString())
            }
        }))
        server.start()
    }
    private fun url() = "wss://localhost:${server.port}/api/current"
    @org.junit.Before fun lang() { I18n.lang = "pt" }
    @After fun stop() { server.shutdown(); I18n.lang = null }

    @Test fun errorsFollowChosenLanguage() {
        loginExSucceeds = false; start(); I18n.lang = "en"
        RpcClient(url(), sha256Hex(cert.certificate), 5000).open().use { c ->
            try { c.loginApiKey("bad", null); fail("devia falhar") } catch (e: RpcException) { assertEquals("API key rejected or revoked", e.message) }
        }
    }

    @Test fun logsInAndListsAlertsWithPinnedCert() {
        start()
        RpcClient(url(), sha256Hex(cert.certificate), 5000).open().use { c ->
            c.loginApiKey("1-ok", "truenas_admin")
            val alerts = AlertLogic.parse(c.call("alert.list") as JSONArray)
            assertEquals("Disk sda failing", alerts.single().text)
        }
    }

    @Test fun fallsBackToLoginWithApiKey() {
        loginExSucceeds = false; start()
        RpcClient(url(), sha256Hex(cert.certificate), 5000).open().use { c ->
            c.loginApiKey("1-ok", "truenas_admin")
            assertEquals(1, (c.call("alert.list") as JSONArray).length())
        }
    }

    @Test fun rejectedKeyRaises() {
        loginExSucceeds = false; start()
        RpcClient(url(), sha256Hex(cert.certificate), 5000).open().use { c ->
            try { c.loginApiKey("bad", null); fail("devia falhar") } catch (e: RpcException) { assertTrue(e.message!!.contains("rejeitada")) }
        }
    }

    @Test fun changedCertificateIsReportedClearly() {
        start()
        try { RpcClient(url(), "00".repeat(32), 5000).open(); fail("devia falhar") }
        catch (e: RpcException) { assertTrue(e.untrusted); assertTrue(e.message!!.contains("certificado")) }
    }
}
