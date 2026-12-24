
package id.droidsudo

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Signature
import java.security.spec.ECGenParameterSpec

class CryptoManager {

    companion object {
        private const val KEY_ALIAS = "DroidSudoDeviceKey"
    }

    private fun loadKeyStore(): KeyStore {
        return KeyStore.getInstance("AndroidKeyStore").apply {
            load(null)
        }
    }

    /**
     * Memeriksa apakah alias kunci sudah tersedia.
     */
    fun hasKey(): Boolean {
        return loadKeyStore().containsAlias(KEY_ALIAS)
    }

    /**
     * Membuat kunci hanya melalui tindakan eksplisit.
     * Tidak mengganti kunci yang sudah ada.
     */
    fun createKeyForPairing() {
        val keyStore = loadKeyStore()

        check(!keyStore.containsAlias(KEY_ALIAS)) {
            "Kunci sudah tersedia. Tidak membuat kunci baru."
        }

        val builder = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_SIGN
        )
            .setAlgorithmParameterSpec(
                ECGenParameterSpec("secp256r1")
            )
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(
                0,
                KeyProperties.AUTH_BIOMETRIC_STRONG
            )
        } else {
            builder.setUserAuthenticationValidityDurationSeconds(-1)
        }

        val generator = KeyPairGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_EC,
            "AndroidKeyStore"
        )

        generator.initialize(builder.build())
        generator.generateKeyPair()
    }

    private fun requireExistingKey(): KeyStore {
        val keyStore = loadKeyStore()

        check(keyStore.containsAlias(KEY_ALIAS)) {
            "Kunci perangkat tidak ditemukan. Pairing diperlukan."
        }

        return keyStore
    }

    /**
     * Menyiapkan Signature untuk digunakan oleh BiometricPrompt.
     * Kunci yang invalid tidak dihapus atau dibuat ulang.
     */
    fun getSignatureForSigning(): Signature {
        val keyStore = requireExistingKey()
        val privateKey = keyStore.getKey(KEY_ALIAS, null)
            as java.security.PrivateKey

        return Signature.getInstance("SHA256withECDSA").apply {
            initSign(privateKey)
        }
    }

    /**
     * Mengambil public key dalam format Base64 DER.
     */
    fun getPublicKeyBase64(): String {
        val certificate = requireExistingKey()
            .getCertificate(KEY_ALIAS)
            ?: throw IllegalStateException(
                "Sertifikat perangkat tidak ditemukan."
            )

        return Base64.encodeToString(
            certificate.publicKey.encoded,
            Base64.NO_WRAP
        )
    }

    /**
     * Menghitung fingerprint SHA-256 public key.
     */
    fun getPublicKeyFingerprint(): String {
        val certificate = requireExistingKey()
            .getCertificate(KEY_ALIAS)
            ?: throw IllegalStateException(
                "Sertifikat perangkat tidak ditemukan."
            )

        val digest = java.security.MessageDigest
            .getInstance("SHA-256")
            .digest(certificate.publicKey.encoded)

        return digest.joinToString(":") {
            "%02X".format(it)
        }
    }
}

