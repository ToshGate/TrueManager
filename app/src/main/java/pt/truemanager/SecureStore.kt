package pt.truemanager

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class StoreError(message: String, val code: String = "error") : Exception(message)

/**
 * Guarda chaves API cifradas com AES-256-GCM no Android Keystore (chave não exportável).
 * Com "bio", a chave do Keystore só pode ser usada depois de impressão digital/rosto/PIN do ecrã.
 */
class SecureStore(private val act: FragmentActivity) {
    private val prefs = act.getSharedPreferences("truemanager.secrets", Context.MODE_PRIVATE)
    private val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun bioAvailable() = BiometricManager.from(act).canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS

    fun save(id: String, value: String, bio: Boolean, cb: (Result<String?>) -> Unit) {
        if (!bio) return cb(runCatching { encrypt(id, value, false); null }.onFailure { AppLog.e("Store", "Falha ao cifrar a chave", it) })
        if (!bioAvailable()) return cb(Result.failure(StoreError(I18n.t("Define um bloqueio de ecrã (PIN, padrão ou biometria) no Android", "Set up a screen lock (PIN, pattern or biometrics) in Android"), "nolock")))
        authenticate(I18n.t("Proteger a chave", "Protect the key"), I18n.t("Confirma para guardar a chave API", "Confirm to save the API key")) { err ->
            if (err != null) { AppLog.w("Store", "Proteção biométrica da chave não concluída (${err.code})"); cb(Result.failure(err)) }
            else cb(runCatching { encrypt(id, value, true); null }.onFailure { AppLog.e("Store", "Falha ao cifrar a chave (biometria)", it) })
        }
    }

    fun load(id: String, title: String, cb: (Result<String>) -> Unit) {
        val raw = prefs.getString(id, null) ?: return AppLog.w("Store", "Chave guardada não encontrada").let { cb(Result.failure(StoreError(I18n.t("A chave já não existe neste dispositivo", "The key no longer exists on this device"), "missing"))) }
        val o = JSONObject(raw)
        val bio = o.optBoolean("b")
        val doIt = { cb(runCatching { decrypt(id, o, bio) }.onFailure { AppLog.w("Store", "Falha ao decifrar a chave guardada", it) }) }
        // Todas as chaves guardadas pedem impressão digital (ou bloqueio do ecrã) antes de entrar.
        // As "bio" estão presas à autenticação no próprio Keystore; as outras (sem bloqueio no momento em que
        // foram guardadas) pedem-na também, se entretanto existir um bloqueio do ecrã.
        if (bio || bioAvailable()) authenticate(title, I18n.t("Usa a impressão digital para entrar no NAS", "Use your fingerprint to sign in to the NAS")) { err ->
            if (err != null) { if (err.code != "cancel") AppLog.w("Store", "Autenticação para entrar falhou (${err.code})"); cb(Result.failure(err)) } else doIt()
        }
        else { AppLog.w("Store", "Sem bloqueio do ecrã: login rápido sem impressão digital"); doIt() }
    }

    fun delete(id: String) = prefs.edit().remove(id).apply()

    private fun key(bio: Boolean): SecretKey {
        val alias = if (bio) "truemanager.bio" else "truemanager.plain"
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .apply {
                if (bio) {
                    setUserAuthenticationRequired(true)
                    setUserAuthenticationParameters(20, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
                    setInvalidatedByBiometricEnrollment(true)
                }
            }.build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run { init(spec); generateKey() }
    }

    private fun encrypt(id: String, value: String, bio: Boolean) {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        try { c.init(Cipher.ENCRYPT_MODE, key(bio)) } catch (e: KeyPermanentlyInvalidatedException) {
            AppLog.w("Store", "Chave biométrica invalidada; a criar uma nova")
            ks.deleteEntry("truemanager.bio"); c.init(Cipher.ENCRYPT_MODE, key(bio))
        }
        val ct = c.doFinal(value.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(id, JSONObject().put("b", bio).put("iv", b64(c.iv)).put("ct", b64(ct)).toString()).apply()
    }

    private fun decrypt(id: String, o: JSONObject, bio: Boolean): String {
        try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(bio), GCMParameterSpec(128, unb64(o.getString("iv"))))
            return String(c.doFinal(unb64(o.getString("ct"))), Charsets.UTF_8)
        } catch (e: KeyPermanentlyInvalidatedException) {
            AppLog.w("Store", "Chave biométrica invalidada (biometria alterada): chave guardada removida")
            ks.deleteEntry("truemanager.bio"); delete(id)
            throw StoreError(I18n.t("A biometria do telemóvel mudou, por isso a chave foi invalidada. Entra de novo com credenciais.", "The phone biometrics changed, so the key was invalidated. Sign in again with your credentials."), "invalidated")
        }
    }

    private fun authenticate(title: String, subtitle: String, done: (StoreError?) -> Unit) {
        val prompt = BiometricPrompt(act, ContextCompat.getMainExecutor(act), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = done(null)
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                val cancel = errorCode in setOf(BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_NEGATIVE_BUTTON, BiometricPrompt.ERROR_CANCELED)
                done(StoreError(errString.toString(), if (cancel) "cancel" else "auth"))
            }
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder().setTitle(title).setSubtitle(subtitle).setAllowedAuthenticators(AUTH).build()
        )
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)

    companion object { const val AUTH = BIOMETRIC_STRONG or DEVICE_CREDENTIAL }
}
