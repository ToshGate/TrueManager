package pt.truemanager

import org.json.JSONArray

data class NasAlert(val uuid: String, val level: String, val text: String, val klass: String, val dismissed: Boolean, val time: Long)

/** Lógica pura (testável): que alertas notificar e quais continuam ativos. */
object AlertLogic {
    private val CRITICAL = setOf("CRITICAL", "ALERT", "EMERGENCY", "ERROR")

    fun isRelevant(a: NasAlert, minLevel: String) =
        !a.dismissed && (a.level in CRITICAL || (minLevel == "WARNING" && a.level == "WARNING"))

    data class Diff(val toNotify: List<NasAlert>, val active: Set<String>, val cleared: Set<String>)

    /**
     * @param seen alertas ativos já conhecidos na verificação anterior
     * @param initialized false na primeira verificação: regista o estado atual sem notificar
     */
    fun diff(alerts: List<NasAlert>, seen: Set<String>, minLevel: String, initialized: Boolean): Diff {
        val relevant = alerts.filter { isRelevant(it, minLevel) }
        val active = relevant.map { it.uuid }.toSet()
        val fresh = if (initialized) relevant.filter { it.uuid !in seen }.sortedByDescending { it.time } else emptyList()
        return Diff(fresh, active, seen - active)
    }

    fun parse(arr: JSONArray): List<NasAlert> = (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        val dt = o.opt("datetime")
        val time = when (dt) { is org.json.JSONObject -> dt.optLong("\$date"); is Number -> dt.toLong(); else -> 0L }
        NasAlert(
            uuid = o.optString("uuid").ifEmpty { o.optString("id") },
            level = o.optString("level", "INFO").uppercase(),
            text = plain(o.optString("formatted").ifEmpty { o.optString("text") }),
            klass = o.optString("klass"),
            dismissed = o.optBoolean("dismissed"),
            time = time,
        )
    }.filter { it.uuid.isNotEmpty() }

    fun plain(html: String): String = html
        .replace(Regex("(?i)<br\\s*/?>"), "\n").replace(Regex("<[^>]+>"), "")
        .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
        .replace(Regex("[ \\t]+"), " ").trim()

    fun levelName(level: String) = when (level) {
        "EMERGENCY" -> I18n.t("Emergência", "Emergency"); "ALERT" -> I18n.t("Alerta", "Alert"); "CRITICAL" -> I18n.t("Crítico", "Critical")
        "ERROR" -> I18n.t("Erro", "Error"); "WARNING" -> I18n.t("Aviso", "Warning"); "NOTICE" -> I18n.t("Nota", "Notice"); else -> I18n.t("Informação", "Info")
    }
}
