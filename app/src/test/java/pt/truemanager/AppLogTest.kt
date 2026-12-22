package pt.truemanager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLogTest {
    private val key = "3-" + "Ab9".repeat(22)

    @Test fun hidesJsonSecrets() {
        val out = AppLog.redact("""{"mechanism":"PASSWORD_PLAIN","username":"admin","password":"s3cr3t!","otp_token":"123456","api_key":"$key"}""")
        assertFalse(out.contains("s3cr3t")); assertFalse(out.contains("123456")); assertFalse(out.contains(key))
        assertTrue(out.contains("\"username\":\"admin\""))
    }

    @Test fun hidesUrlAndHeaderSecrets() {
        assertEquals("GET /x?token=***&a=1", AppLog.redact("GET /x?token=abc.def&a=1"))
        assertEquals("Authorization: Bearer ***", AppLog.redact("Authorization: Bearer xyz123"))
        assertEquals("apiKey=***", AppLog.redact("apiKey=zzz"))
        assertEquals("passphrase: ***", AppLog.redact("passphrase: hunter2"))
    }

    @Test fun hidesBareTrueNasKeysAndJwt() {
        assertEquals("chave *** usada", AppLog.redact("chave $key usada"))
        assertEquals("t=***", AppLog.redact("t=eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.dBjftJeZ4CVPmB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }

    @Test fun keepsNormalText() {
        val s = "W/Web/rpc: disk.smart_test: [EINVAL] disks: must not be empty (ligação s3, 120 ms)"
        assertEquals(s, AppLog.redact(s))
    }
}
