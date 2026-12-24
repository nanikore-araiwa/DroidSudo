package id.droidsudo

import android.util.Base64
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties

class TransportKeyManager {

companion object {
private const val KEY_ALIAS = "DroidSudoTransportKey"
}

private fun loadKeyStore(): KeyStore {
return KeyStore.getInstance("AndroidKeyStore").apply {
load(null)
}
}

fun hasKey(): Boolean {
return loadKeyStore().containsAlias(KEY_ALIAS)
}

fun createKeyForPairing() {
val keyStore = loadKeyStore()

check(!keyStore.containsAlias(KEY_ALIAS)) {
"Kunci transport sudah tersedia. Tidak membuat kunci baru."
}

val builder = KeyGenParameterSpec.Builder(
KEY_ALIAS,
KeyProperties.PURPOSE_SIGN
)
.setAlgorithmParameterSpec(
ECGenParameterSpec("secp256r1")
)
.setDigests(KeyProperties.DIGEST_SHA256)
.setUserAuthenticationRequired(false)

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
"Kunci transport belum dibuat."
}

return keyStore
}

fun getPublicKeyBase64(): String {
val certificate = requireExistingKey()
.getCertificate(KEY_ALIAS)
?: throw IllegalStateException(
"Sertifikat kunci transport tidak ditemukan."
)

return Base64.encodeToString(
certificate.publicKey.encoded,
Base64.NO_WRAP
)
}

fun getPublicKeyFingerprint(): String {
val certificate = requireExistingKey()
.getCertificate(KEY_ALIAS)
?: throw IllegalStateException(
"Sertifikat kunci transport tidak ditemukan."
)

val digest = MessageDigest.getInstance("SHA-256")
.digest(certificate.publicKey.encoded)

return digest.joinToString(":") {
"%02X".format(it)
}
}

fun sign(data: ByteArray): String {
val keyStore = requireExistingKey()
val privateKey = keyStore.getKey(KEY_ALIAS, null)
as java.security.PrivateKey

val signature = Signature.getInstance("SHA256withECDSA")
signature.initSign(privateKey)
signature.update(data)

return Base64.encodeToString(
signature.sign(),
Base64.NO_WRAP
)
}
}
