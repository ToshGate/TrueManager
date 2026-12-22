package pt.truemanager

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Trabalho periódico do WorkManager: verifica os alertas de cada NAS monitorizado. */
class MonitorWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result { Monitor.runAll(applicationContext); return Result.success() }
}

object Monitor {
    private const val PREFS = "truemanager.monitor"
    private const val WORK = "truemanager-monitor"
    private const val ALIAS = "truemanager.monitor"           // chave Keystore sem biometria (uso em segundo plano)
    private const val OFFLINE_AFTER = 3
    private val lock = Any()

    // ---------- configuração ----------
    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun settings(ctx: Context): JSONObject = prefs(ctx).getString("settings", null)?.let { JSONObject(it) }
        ?: JSONObject().put("intervalMin", 15).put("wifiOnly", true).put("minLevel", "CRITICAL").put("offline", false)

    fun saveSettings(ctx: Context, s: JSONObject) {
        val cur = settings(ctx)
        listOf("intervalMin", "wifiOnly", "minLevel", "offline").forEach { k -> if (s.has(k)) cur.put(k, s.get(k)) }
        cur.put("intervalMin", cur.optInt("intervalMin", 15).coerceIn(15, 24 * 60))
        prefs(ctx).edit().putString("settings", cur.toString()).apply()
    }

    private fun list(ctx: Context): MutableList<JSONObject> {
        val arr = JSONArray(prefs(ctx).getString("nas", "[]"))
        return (0 until arr.length()).map { arr.getJSONObject(it) }.toMutableList()
    }
    private fun saveList(ctx: Context, l: List<JSONObject>) =
        prefs(ctx).edit().putString("nas", JSONArray().apply { l.forEach { put(it) } }.toString()).commit()

    /** Estado para a interface (sem chaves). */
    fun state(ctx: Context): JSONObject {
        val nas = JSONArray()
        synchronized(lock) {
            list(ctx).forEach { o ->
                nas.put(JSONObject().put("id", o.optString("id")).put("name", o.optString("name")).put("host", o.optString("host"))
                    .put("lastCheck", o.optLong("lastCheck")).put("lastError", o.optString("lastError").ifEmpty { JSONObject.NULL })
                    .put("lastCount", o.optInt("lastCount")).put("fails", o.optInt("fails")))
            }
        }
        val s = settings(ctx)
        return JSONObject().put("settings", s).put("nas", nas)
            .put("permission", hasPermission(ctx))
    }

    fun upsert(ctx: Context, nas: JSONObject) {
        require(nas.optBoolean("secure", true)) { I18n.t("As notificações exigem ligação segura (WSS)", "Notifications require a secure connection (WSS)") }
        val key = nas.getString("apiKey")
        synchronized(lock) {
            val l = list(ctx)
            val old = l.firstOrNull { it.optString("id") == nas.getString("id") }
            l.removeAll { it.optString("id") == nas.getString("id") }
            val o = JSONObject()
            listOf("id", "name", "host", "username", "pin").forEach { o.put(it, nas.optString(it)) }
            o.put("secure", true).put("key", encrypt(key))
            // mantém o histórico se for o mesmo NAS
            if (old != null && old.optString("host") == o.optString("host")) {
                o.put("seen", old.optJSONArray("seen") ?: JSONArray()).put("initialized", old.optBoolean("initialized"))
            }
            l.add(o); saveList(ctx, l)
        }
        schedule(ctx)
    }

    /** Muda o nome mostrado nas notificações (o NAS foi renomeado na app). */
    fun rename(ctx: Context, id: String, name: String) {
        synchronized(lock) {
            val l = list(ctx)
            l.firstOrNull { it.optString("id") == id }?.let { it.put("name", name.take(60)); saveList(ctx, l) }
        }
    }

    fun remove(ctx: Context, id: String) {
        synchronized(lock) {
            val l = list(ctx); val o = l.firstOrNull { it.optString("id") == id }
            l.removeAll { it.optString("id") == id }; saveList(ctx, l)
            if (o != null) NotificationManagerCompat.from(ctx).apply {
                cancel(offlineId(id))
                o.optJSONArray("seen")?.let { s -> for (i in 0 until s.length()) cancel(alertId(id, s.getString(i))) }
            }
        }
        schedule(ctx)
    }

    fun schedule(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        if (synchronized(lock) { list(ctx).isEmpty() }) { wm.cancelUniqueWork(WORK); return }
        val s = settings(ctx)
        val req = PeriodicWorkRequestBuilder<MonitorWorker>(s.optInt("intervalMin", 15).toLong(), TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder()
                .setRequiredNetworkType(if (s.optBoolean("wifiOnly", true)) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .build())
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    /** A app (aberta) já mostrou estes alertas: regista-os para não serem notificados depois. Sem pedidos ao NAS. */
    fun markSeen(ctx: Context, id: String, uuids: List<String>) = synchronized(lock) {
        val l = list(ctx); val o = l.firstOrNull { it.optString("id") == id } ?: return@synchronized
        val prev = o.optJSONArray("seen")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet()
        val now = uuids.toSet()
        NotificationManagerCompat.from(ctx).apply { (prev - now).forEach { cancel(alertId(id, it)) } }
        o.put("seen", JSONArray(now.toList())).put("initialized", true)
        saveList(ctx, l)
    }

    // ---------- verificação ----------
    fun runAll(ctx: Context) {
        I18n.load(ctx)
        // Sem permissão de notificações não vale a pena contactar o NAS.
        if (!hasPermission(ctx)) { AppLog.d("Monitor", "Verificação ignorada: sem permissão de notificações"); return }
        // Com a app aberta no ecrã, os alertas já aparecem no sino: não duplicar pedidos ao NAS.
        if (MainActivity.foreground) { AppLog.d("Monitor", "Verificação ignorada: app aberta no ecrã"); return }
        val ids = synchronized(lock) { list(ctx).map { it.optString("id") } }
        AppLog.i("Monitor", "Verificação em segundo plano de ${ids.size} NAS")
        ids.forEach { check(ctx, it, test = false) }
    }

    /** Verifica um NAS. Devolve {ok, count, error}. Com test=true, envia uma notificação de confirmação. */
    fun check(ctx: Context, id: String, test: Boolean): JSONObject = synchronized(lock) {
        val l = list(ctx)
        val o = l.firstOrNull { it.optString("id") == id } ?: return JSONObject().put("ok", false).put("error", I18n.t("NAS não configurado", "NAS not configured"))
        val s = settings(ctx)
        val name = o.optString("name").ifEmpty { o.optString("host") }
        val result = JSONObject()
        val t0 = android.os.SystemClock.elapsedRealtime()
        try {
            val url = "wss://${o.getString("host")}/api/current"
            RpcClient(url, o.optString("pin").ifEmpty { null }).open().use { rpc ->
                rpc.loginApiKey(decrypt(o.getJSONObject("key")), o.optString("username"))
                val alerts = AlertLogic.parse(rpc.call("alert.list") as? JSONArray ?: JSONArray())
                val seen = o.optJSONArray("seen")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet()
                val d = AlertLogic.diff(alerts, seen, s.optString("minLevel", "CRITICAL"), o.optBoolean("initialized"))
                val nm = NotificationManagerCompat.from(ctx)
                d.cleared.forEach { nm.cancel(alertId(id, it)) }
                d.toNotify.take(10).forEach { notifyAlert(ctx, id, name, it) }
                if (d.toNotify.size > 1) notifySummary(ctx, id, name, d.toNotify.size)
                if (o.optBoolean("offlineNotified")) nm.cancel(offlineId(id))
                o.put("seen", JSONArray(d.active.toList())).put("initialized", true).put("fails", 0).put("offlineNotified", false)
                    .put("lastCount", d.active.size).remove("lastError")
                result.put("ok", true).put("count", d.active.size).put("new", d.toNotify.size)
                AppLog.i("Monitor", "$name: ${d.active.size} alerta(s) ativo(s), ${d.toNotify.size} novo(s), ${d.cleared.size} resolvido(s) em ${android.os.SystemClock.elapsedRealtime() - t0} ms${if (test) " (teste)" else ""}")
                if (test) notifyPlain(ctx, testId(id), CH_INFO, I18n.t("Notificações ativas · $name", "Notifications on · $name"),
                    if (d.active.isEmpty()) I18n.t("Ligação OK. Sem alertas ativos neste momento.", "Connection OK. No active alerts right now.")
                    else I18n.t("Ligação OK. ${d.active.size} alerta(s) ativo(s) — vê-os na app.", "Connection OK. ${d.active.size} active alert(s) — see them in the app."))
            }
        } catch (e: Exception) {
            val msg = e.message ?: e.javaClass.simpleName
            val fails = o.optInt("fails") + 1
            o.put("fails", fails).put("lastError", msg)
            AppLog.w("Monitor", "$name: verificação falhou ($fails seguida(s)): $msg", e)
            if (!test && s.optBoolean("offline") && fails >= OFFLINE_AFTER && !o.optBoolean("offlineNotified")) {
                notifyPlain(ctx, offlineId(id), CH_OFFLINE, I18n.t("$name inacessível", "$name unreachable"), I18n.t("Sem resposta nas últimas $fails verificações: $msg", "No response in the last $fails checks: $msg"))
                o.put("offlineNotified", true)
            }
            result.put("ok", false).put("error", msg)
        }
        o.put("lastCheck", System.currentTimeMillis())
        saveList(ctx, l)
        result
    }

    // ---------- notificações ----------
    private const val CH_CRIT = "alerts_critical"; private const val CH_WARN = "alerts_warning"
    private const val CH_OFFLINE = "nas_offline"; private const val CH_INFO = "monitor_info"

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(listOf(
            NotificationChannel(CH_CRIT, I18n.t("Alertas críticos", "Critical alerts"), NotificationManager.IMPORTANCE_HIGH).apply { description = I18n.t("Discos a falhar, pools degradadas, erros graves", "Failing disks, degraded pools, serious errors") },
            NotificationChannel(CH_WARN, I18n.t("Avisos", "Warnings"), NotificationManager.IMPORTANCE_DEFAULT).apply { description = I18n.t("Avisos do TrueNAS", "TrueNAS warnings") },
            NotificationChannel(CH_OFFLINE, I18n.t("NAS inacessível", "NAS unreachable"), NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CH_INFO, I18n.t("Estado das notificações", "Notification status"), NotificationManager.IMPORTANCE_LOW),
        ))
    }

    fun hasPermission(ctx: Context) = NotificationManagerCompat.from(ctx).areNotificationsEnabled() &&
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(ctx, 0,
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("fromNotification", true),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun base(ctx: Context, ch: String) = NotificationCompat.Builder(ctx, ch)
        .setSmallIcon(R.drawable.ic_stat_nas).setColor(0xFF0A84FF.toInt()).setContentIntent(openApp(ctx)).setAutoCancel(true)

    @SuppressLint("MissingPermission")
    private fun post(ctx: Context, nid: Int, b: NotificationCompat.Builder) {
        if (!hasPermission(ctx)) return
        ensureChannels(ctx)
        try { NotificationManagerCompat.from(ctx).notify(nid, b.build()) } catch (_: SecurityException) { }
    }

    private fun notifyAlert(ctx: Context, id: String, name: String, a: NasAlert) {
        val crit = a.level != "WARNING"
        post(ctx, alertId(id, a.uuid), base(ctx, if (crit) CH_CRIT else CH_WARN)
            .setContentTitle("$name · ${AlertLogic.levelName(a.level)}")
            .setContentText(a.text).setStyle(NotificationCompat.BigTextStyle().bigText(a.text))
            .setPriority(if (crit) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .apply { if (a.time > 0) setWhen(a.time).setShowWhen(true) }
            .setGroup("nas-$id"))
    }
    private fun notifySummary(ctx: Context, id: String, name: String, n: Int) =
        post(ctx, ("sum$id").hashCode(), base(ctx, CH_CRIT).setContentTitle(name).setContentText(I18n.t("$n novos alertas", "$n new alerts")).setGroup("nas-$id").setGroupSummary(true))
    private fun notifyPlain(ctx: Context, nid: Int, ch: String, title: String, text: String) =
        post(ctx, nid, base(ctx, ch).setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)))

    private fun alertId(id: String, uuid: String) = ("$id/$uuid").hashCode()
    private fun offlineId(id: String) = ("off$id").hashCode()
    private fun testId(id: String) = ("test$id").hashCode()

    // ---------- cifra da chave (Keystore, sem autenticação do utilizador) ----------
    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
            generateKey()
        }
    }
    private fun encrypt(v: String): JSONObject {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, secretKey()) }
        val ct = c.doFinal(v.toByteArray(Charsets.UTF_8))
        return JSONObject().put("iv", Base64.encodeToString(c.iv, Base64.NO_WRAP)).put("ct", Base64.encodeToString(ct, Base64.NO_WRAP))
    }
    private fun decrypt(o: JSONObject): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, Base64.decode(o.getString("iv"), Base64.NO_WRAP)))
        return String(c.doFinal(Base64.decode(o.getString("ct"), Base64.NO_WRAP)), Charsets.UTF_8)
    }
}
