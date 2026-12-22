package pt.truemanager

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.internal.tls.OkHostnameVerifier
import okio.BufferedSink
import okio.source
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext

/**
 * Transferências de ficheiros com o NAS (endpoints /_download e /_upload do TrueNAS),
 * com a mesma confiança no certificado (sistema ou impressão digital aceite) que a ligação principal.
 */
object NasHttp {
    class HttpError(msg: String, val code: Int = 0) : Exception(msg)

    private fun client(pin: String?): OkHttpClient {
        val tm = PinningTrustManager(pin?.takeIf { it.isNotBlank() }?.lowercase())
        val ctx = SSLContext.getInstance("TLS").apply { init(null, arrayOf(tm), null) }
        return OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .sslSocketFactory(ctx.socketFactory, tm)
            .hostnameVerifier { host, session -> tm.pinnedSession(session) || OkHostnameVerifier.verify(host, session) }
            .build()
    }

    /** Descarrega para Transferências/TrueManager. Devolve o caminho mostrado ao utilizador. */
    fun download(ctx: Context, url: String, pin: String?, filename: String): String {
        val safe = filename.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").ifBlank { "ficheiro" }
        client(pin).newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw HttpError("HTTP ${r.code}", r.code)
            val body = r.body ?: throw HttpError("Resposta vazia")
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safe)
                put(MediaStore.Downloads.MIME_TYPE, body.contentType()?.toString() ?: "application/octet-stream")
                put(MediaStore.Downloads.RELATIVE_PATH, "Download/TrueManager")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw HttpError("Sem acesso a Transferências")
            ctx.contentResolver.openOutputStream(uri)!!.use { o -> body.byteStream().use { it.copyTo(o) } }
        }
        return "Download/TrueManager/$safe"
    }

    /** Lê um ficheiro pequeno (pré-visualização). Recusa se passar de [max] bytes. */
    fun fetchBytes(url: String, pin: String?, max: Int): Pair<String, String> {
        client(pin).newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw HttpError("HTTP ${r.code}", r.code)
            val body = r.body ?: throw HttpError("Resposta vazia")
            val bytes = body.byteStream().use { s ->
                val buf = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(16 * 1024); var total = 0
                while (true) { val n = s.read(chunk); if (n < 0) break; total += n; if (total > max) throw HttpError("too_big"); buf.write(chunk, 0, n) }
                buf.toByteArray()
            }
            return Pair(Base64.encodeToString(bytes, Base64.NO_WRAP), body.contentType()?.toString() ?: "")
        }
    }

    data class Picked(val uri: Uri, val name: String, val size: Long)

    fun describe(ctx: Context, uri: Uri): Picked {
        var name = uri.lastPathSegment ?: "ficheiro"; var size = -1L
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) { name = c.getString(0) ?: name; if (!c.isNull(1)) size = c.getLong(1) }
        }
        return Picked(uri, name, size)
    }

    /**
     * Envia para /_upload: parte "data" (JSON {method:"filesystem.put", params:[...]}) e depois a parte "file".
     * Autentica com um token de uso único gerado pela sessão (Authorization: Token …). Devolve o corpo da resposta.
     */
    fun upload(ctx: Context, baseUrl: String, pin: String?, token: String, dataJson: String, uri: Uri, name: String, size: Long): String {
        val fileBody = object : RequestBody() {
            override fun contentType() = "application/octet-stream".toMediaType()
            override fun contentLength() = size
            override fun writeTo(sink: BufferedSink) {
                ctx.contentResolver.openInputStream(uri)!!.source().use { sink.writeAll(it) }
            }
        }
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("data", null, dataJson.toRequestBody("application/json".toMediaType()))
            .addFormDataPart("file", name, fileBody)
            .build()
        val req = Request.Builder().url(baseUrl.trimEnd('/') + "/_upload/").header("Authorization", "Token $token").post(body).build()
        client(pin).newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw HttpError("HTTP ${r.code}${if (text.isNotBlank()) ": " + text.take(300) else ""}", r.code)
            return text
        }
    }
}
