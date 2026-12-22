package uz.applock.premium.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import uz.applock.premium.domain.Pepper

/** All keys live in Android Keystore and cannot be exported. */
object Keystore {
    private const val PROVIDER = "AndroidKeyStore"
    private const val PEPPER = "applock_pepper"
    private const val VAULT = "applock_vault"
    private const val BIOMETRIC = "applock_biometric"

    private fun existing(alias: String): SecretKey? =
        KeyStore.getInstance(PROVIDER).apply { load(null) }.getKey(alias, null) as SecretKey?

    val pepper = Pepper { data ->
        val key = existing(PEPPER) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, PROVIDER)
            .apply { init(KeyGenParameterSpec.Builder(PEPPER, KeyProperties.PURPOSE_SIGN).build()) }
            .generateKey()
        Mac.getInstance("HmacSHA256").apply { init(key) }.doFinal(data)
    }

    fun vaultKey(): SecretKey = existing(VAULT) ?: aes(
        VAULT, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT, needsUser = false
    )

    /**
     * Cipher that only works after a real Class 3 biometric match.
     * The key is destroyed if a new fingerprint or face is enrolled.
     */
    fun biometricCipher(): Cipher {
        fun create(): Cipher {
            val key = existing(BIOMETRIC) ?: aes(BIOMETRIC, KeyProperties.PURPOSE_ENCRYPT, needsUser = true)
            return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
        }
        return try {
            create()
        } catch (e: KeyPermanentlyInvalidatedException) {
            deleteBiometricKey()
            throw e
        }
    }

    fun deleteBiometricKey() = KeyStore.getInstance(PROVIDER).apply { load(null) }.deleteEntry(BIOMETRIC)

    private fun aes(alias: String, purposes: Int, needsUser: Boolean): SecretKey {
        val spec = KeyGenParameterSpec.Builder(alias, purposes)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(needsUser)
            .setInvalidatedByBiometricEnrollment(needsUser)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
            .apply { init(spec) }
            .generateKey()
    }
}
