package uz.applock.premium.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/** Fingerprint, and face on devices whose face sensor is rated Class 3 (strong). */
object Biometrics {
    fun available(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    fun prompt(activity: FragmentActivity, onSuccess: () -> Unit) {
        val cipher = try {
            Keystore.biometricCipher()
        } catch (e: Exception) {
            return // fall back to PIN
        }
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                // Using the key proves that the Keystore accepted the biometric.
                val proven = runCatching { result.cryptoObject?.cipher?.doFinal(ByteArray(16)) }.getOrNull()
                if (proven != null) onSuccess()
            }
        }
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Seyfni ochish")
            .setNegativeButtonText("PIN kiritish")
            .setAllowedAuthenticators(BIOMETRIC_STRONG)
            .build()
        BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback)
            .authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }
}
