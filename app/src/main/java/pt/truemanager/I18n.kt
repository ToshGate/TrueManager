package pt.truemanager

import android.content.Context
import java.util.Locale

/**
 * Língua dos textos nativos (notificações, prompt biométrico, erros).
 * A interface envia a língua resolvida ("pt" ou "en"); fica guardada para o trabalho em segundo plano.
 * Sem escolha guardada, segue a língua do sistema: português se for pt-*, inglês nos restantes casos.
 */
object I18n {
    private const val PREFS = "truemanager.lang"
    @Volatile var lang: String? = null

    private fun systemLang() = if (Locale.getDefault().language.equals("pt", ignoreCase = true)) "pt" else "en"

    val isEn: Boolean get() = (lang ?: systemLang()) == "en"

    /** Texto na língua atual: português ou inglês. */
    fun t(pt: String, en: String) = if (isEn) en else pt

    fun load(ctx: Context) {
        if (lang == null) lang = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("lang", null)
    }

    fun set(ctx: Context, value: String) {
        val v = if (value == "en") "en" else "pt"
        lang = v
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("lang", v).apply()
    }
}
