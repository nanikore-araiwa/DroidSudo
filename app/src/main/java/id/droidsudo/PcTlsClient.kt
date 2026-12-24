
package id.droidsudo

import android.content.Context
import android.util.Base64
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.util.UUID
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket

object PcTlsClient {

    private const val STAGING_PC_IP = "10.86.58.183"
    private const val STAGING_PORT = 47832

    private const val TRANSPORT_PORT = 47833

    private const val TLS_HOSTNAME = "CachyOS.local"
    private const val TIMEOUT_MS = 8000

    private const val TRANSPORT_AUTH_PROTOCOL =
        "DroidSudo-Transport-Auth-v1"

    private const val TRANSPORT_AUTH_PURPOSE =
        "transport_session_authentication"

    private fun createSslSocketFactory(
        context: Context
    ): javax.net.ssl.SSLSocketFactory {

        val certificate = context.resources
            .openRawResource(R.raw.server_cert)
            .use {
                CertificateFactory.getInstance("X.509")
                    .generateCertificate(it)
            }

        val keyStore = KeyStore.getInstance(
            KeyStore.getDefaultType()
        ).apply {
            load(null)
            setCertificateEntry("droidsudo-server", certificate)
        }

        val trustManagerFactory =
            javax.net.ssl.TrustManagerFactory.getInstance(
                javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm()
            ).apply {
                init(keyStore)
            }

        val sslContext = SSLContext.getInstance("TLS").apply {
            init(
                null,
                trustManagerFactory.trustManagers,
                SecureRandom()
            )
        }

        return sslContext.socketFactory
    }

    private fun sendRequest(
        context: Context,
        request: JSONObject,
        responseTimeoutMs: Int = TIMEOUT_MS,
        port: Int = STAGING_PORT
    ): String {

        val address = InetSocketAddress(STAGING_PC_IP, port)
        val sslSocketFactory = createSslSocketFactory(context)
        val rawSocket = Socket()

        try {
            rawSocket.connect(address, TIMEOUT_MS)
            rawSocket.soTimeout = responseTimeoutMs

            val socket = sslSocketFactory.createSocket(
                rawSocket,
                TLS_HOSTNAME,
                address.port,
                true
            ) as SSLSocket

            socket.use {
                val parameters = it.sslParameters
                parameters.endpointIdentificationAlgorithm = "HTTPS"
                it.sslParameters = parameters

                it.startHandshake()

                val writer = OutputStreamWriter(
                    it.outputStream,
                    StandardCharsets.UTF_8
                )

                writer.write(request.toString() + "\n")
                writer.flush()

                val reader = BufferedReader(
                    InputStreamReader(
                        it.inputStream,
                        StandardCharsets.UTF_8
                    )
                )

                return reader.readLine()
                    ?: throw IllegalStateException(
                        "Server tidak memberikan respons."
                    )
            }
        } finally {
            if (!rawSocket.isClosed) {
                rawSocket.close()
            }
        }
    }

    fun checkStatus(context: Context): String {
        return sendRequest(
            context,
            JSONObject().put("action", "status")
        )
    }

    fun pairPhone(
        context: Context,
        cryptoManager: CryptoManager
    ): String {

        val publicKey = cryptoManager.getPublicKeyBase64()
        val localFingerprint = cryptoManager.getPublicKeyFingerprint()

        val request = JSONObject()
            .put("action", "pair")
            .put("public_key", publicKey)

        val responseText = sendRequest(
            context,
            request,
            responseTimeoutMs = 120_000
        )

        val response = JSONObject(responseText)

        if (!response.optBoolean("ok", false)) {
            throw IllegalStateException(
                response.optString(
                    "error",
                    "Pairing ditolak oleh PC."
                )
            )
        }

        val serverFingerprint = response.optString("fingerprint")

        if (!serverFingerprint.equals(
                localFingerprint,
                ignoreCase = true
            )
        ) {
            throw SecurityException(
                "Fingerprint dari PC tidak cocok dengan fingerprint HP."
            )
        }

        if (!response.optBoolean("paired", false)) {
            throw IllegalStateException(
                "PC belum mengonfirmasi status pairing."
            )
        }

        return serverFingerprint
    }

    /**
     * Pairing transport key terpisah dari kunci biometrik.
     */
    fun pairTransportKey(
        context: Context,
        transportKeyManager: TransportKeyManager
    ): JSONObject {

        check(transportKeyManager.hasKey()) {
            "Kunci transport belum dibuat."
        }

        val localFingerprint =
            transportKeyManager.getPublicKeyFingerprint()

        val beginRequest = JSONObject()
            .put("action", "pair_transport_begin")
            .put(
                "public_key",
                transportKeyManager.getPublicKeyBase64()
            )

        val beginText = sendRequest(
            context,
            beginRequest,
            responseTimeoutMs = 15_000,
            port = TRANSPORT_PORT
        )

        val beginResponse = JSONObject(beginText)

        if (!beginResponse.optBoolean("ok", false)) {
            throw IllegalStateException(
                beginResponse.optString(
                    "error",
                    "PC menolak permintaan pairing transport."
                )
            )
        }

        val requestId = beginResponse.getString("request_id")
        val serverFingerprint = beginResponse.getString("fingerprint")

        if (!serverFingerprint.equals(
                localFingerprint,
                ignoreCase = true
            )
        ) {
            throw SecurityException(
                "Fingerprint transport dari PC tidak cocok dengan HP."
            )
        }

        val payloadBytes = Base64.decode(
            beginResponse.getString("payload"),
            Base64.DEFAULT
        )

        val signatureBase64 =
            transportKeyManager.sign(payloadBytes)

        val proveRequest = JSONObject()
            .put("action", "pair_transport_prove")
            .put("request_id", requestId)
            .put("signature", signatureBase64)

        val proveText = sendRequest(
            context,
            proveRequest,
            responseTimeoutMs = 15_000,
            port = TRANSPORT_PORT
        )

        val proveResponse = JSONObject(proveText)

        if (!proveResponse.optBoolean("ok", false)) {
            throw IllegalStateException(
                proveResponse.optString(
                    "error",
                    "PC menolak bukti kepemilikan transport key."
                )
            )
        }

        if (!proveResponse.optBoolean("pending", false)) {
            throw SecurityException(
                "PC tidak mengonfirmasi status pending approval."
            )
        }

        val provedFingerprint =
            proveResponse.optString("fingerprint")

        if (!provedFingerprint.equals(
                localFingerprint,
                ignoreCase = true
            )
        ) {
            throw SecurityException(
                "Fingerprint hasil verifikasi PC tidak cocok."
            )
        }

        if (proveResponse.optString("request_id") != requestId) {
            throw SecurityException(
                "Request ID dari PC tidak cocok."
            )
        }

        return JSONObject()
            .put("request_id", requestId)
            .put("fingerprint", localFingerprint)
            .put("expires_at", proveResponse.optLong("expires_at"))
            .put(
                "message",
                proveResponse.optString(
                    "message",
                    "Menunggu persetujuan lokal di PC."
                )
            )
    }

    /**
     * Mengautentikasi sesi transport menggunakan transport key.
     *
     * Tahapan:
     * 1. Meminta challenge.
     * 2. Memvalidasi protokol dan purpose.
     * 3. Menandatangani payload menggunakan Android Keystore.
     * 4. Mengirim signature untuk memperoleh token sesi.
     * 5. Melakukan satu kali polling status.
     *
     * Token sesi tidak dikembalikan kepada UI.
     * Fitur ini tidak mengaktifkan integrasi sudo.
     */
    fun authenticateTransportSession(
        context: Context,
        transportKeyManager: TransportKeyManager
    ): JSONObject {

        check(transportKeyManager.hasKey()) {
            "Transport key belum tersedia."
        }

        // Tahap 1: meminta challenge autentikasi.
        val beginRequest = JSONObject()
            .put("action", "transport_auth_begin")

        val beginText = sendRequest(
            context,
            beginRequest,
            responseTimeoutMs = 15_000,
            port = TRANSPORT_PORT
        )

        val beginResponse = JSONObject(beginText)

        if (!beginResponse.optBoolean("ok", false)) {
            throw IllegalStateException(
                beginResponse.optString(
                    "error",
                    "PC gagal membuat challenge autentikasi transport."
                )
            )
        }

        val requestId = beginResponse.getString("request_id")

        check(requestId.isNotBlank()) {
            "Request ID challenge kosong."
        }

        // Tahap 2: decode dan validasi payload.
        val payloadBytes = Base64.decode(
            beginResponse.getString("payload"),
            Base64.DEFAULT
        )

        val payload = JSONObject(
            String(payloadBytes, StandardCharsets.UTF_8)
        )

        if (
            payload.optString("protocol") !=
                TRANSPORT_AUTH_PROTOCOL
        ) {
            throw SecurityException(
                "Protokol challenge autentikasi tidak cocok."
            )
        }

        if (
            payload.optString("purpose") !=
                TRANSPORT_AUTH_PURPOSE
        ) {
            throw SecurityException(
                "Tujuan challenge autentikasi tidak cocok."
            )
        }

        // Jika payload menyertakan request_id, pastikan cocok.
        if (
            payload.has("request_id") &&
            payload.optString("request_id") != requestId
        ) {
            throw SecurityException(
                "Request ID pada payload tidak cocok."
            )
        }

        // Tahap 3: tanda tangani payload asli, bukan JSON hasil serialisasi ulang.
        val signatureBase64 =
            transportKeyManager.sign(payloadBytes)

        // Tahap 4: kirim bukti kepemilikan private key.
        val proveRequest = JSONObject()
            .put("action", "transport_auth_prove")
            .put("request_id", requestId)
            .put("signature", signatureBase64)

        val proveText = sendRequest(
            context,
            proveRequest,
            responseTimeoutMs = 15_000,
            port = TRANSPORT_PORT
        )

        val proveResponse = JSONObject(proveText)

        if (!proveResponse.optBoolean("ok", false)) {
            throw IllegalStateException(
                proveResponse.optString(
                    "error",
                    "PC menolak tanda tangan autentikasi transport."
                )
            )
        }

        if (!proveResponse.optBoolean("authenticated", false)) {
            throw SecurityException(
                "PC tidak mengonfirmasi autentikasi sesi."
            )
        }

        val sessionToken =
            proveResponse.optString("session_token")

        if (sessionToken.isBlank()) {
            throw SecurityException(
                "PC tidak memberikan token sesi."
            )
        }

        // Tahap 5: polling status satu kali.
        val pollRequestId = UUID.randomUUID().toString()

        val pollRequest = JSONObject()
            .put("action", "transport_status")
            .put("session_token", sessionToken)
            .put("sequence", 0)
            .put("request_id", pollRequestId)

        val pollText = sendRequest(
            context,
            pollRequest,
            responseTimeoutMs = 15_000,
            port = TRANSPORT_PORT
        )

        val pollResponse = JSONObject(pollText)

        if (!pollResponse.optBoolean("ok", false)) {
            throw IllegalStateException(
                pollResponse.optString(
                    "error",
                    "Polling status sesi transport ditolak."
                )
            )
        }

        if (
            pollResponse.optString("status") !=
                "transport_session_active"
        ) {
            throw SecurityException(
                "Status sesi transport tidak sesuai."
            )
        }

        if (pollResponse.optInt("next_sequence", -1) != 1) {
            throw SecurityException(
                "Nomor urut polling tidak sesuai."
            )
        }

        val sudoIntegration =
            pollResponse.optString("sudo_integration")

        if (sudoIntegration != "disabled") {
            throw SecurityException(
                "Status integrasi sudo tidak sesuai dengan mode pengujian."
            )
        }

        // Hanya kembalikan informasi aman untuk ditampilkan.
        // Token sesi tidak disertakan.
        return JSONObject()
            .put("authenticated", true)
            .put("request_id", requestId)
            .put("status", pollResponse.getString("status"))
            .put("next_sequence", pollResponse.getInt("next_sequence"))
            .put("sudo_integration", sudoIntegration)
    }

    fun requestTestChallenge(context: Context): JSONObject {

        val responseText = sendRequest(
            context,
            JSONObject().put("action", "challenge_test")
        )

        val response = JSONObject(responseText)

        if (!response.optBoolean("ok", false)) {
            throw IllegalStateException(
                response.optString(
                    "error",
                    "PC gagal membuat challenge."
                )
            )
        }

        val payloadBase64 = response.getString("payload")

        val payloadBytes = Base64.decode(
            payloadBase64,
            Base64.DEFAULT
        )

        val payload = JSONObject(
            String(payloadBytes, StandardCharsets.UTF_8)
        )

        val challengeId = response.getString("challenge_id")
        val requestId = response.getString("request_id")

        if (
            payload.optString("challenge_id") != challengeId ||
            payload.optString("request_id") != requestId ||
            payload.optString("protocol") != "DroidSudo-Challenge-v1" ||
            payload.optString("request_type") != "protocol_test"
        ) {
            throw SecurityException(
                "Isi challenge dari PC tidak konsisten."
            )
        }

        return JSONObject()
            .put("challenge_id", challengeId)
            .put("request_id", requestId)
            .put("summary", response.getString("summary"))
            .put("expires_at", response.getLong("expires_at"))
            .put("payload", payloadBase64)
    }

    fun submitTestSignature(
        context: Context,
        challengeId: String,
        signatureBase64: String
    ): JSONObject {

        val request = JSONObject()
            .put("action", "verify_test")
            .put("challenge_id", challengeId)
            .put("signature", signatureBase64)

        val responseText = sendRequest(context, request)

        return JSONObject(responseText)
    }
}

