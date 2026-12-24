
package id.droidsudo

import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.util.Base64
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var keyText: TextView
    private lateinit var connectionButton: Button
    private lateinit var pairButton: Button
    private lateinit var transportPairButton: Button
    private lateinit var challengeButton: Button
    private lateinit var transportAuthButton: Button

    private val cryptoManager = CryptoManager()
    private val transportKeyManager = TransportKeyManager()
    private val networkExecutor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val padding = (24 * resources.displayMetrics.density).toInt()

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(padding, padding, padding, padding)
        }

        val title = TextView(this).apply {
            text = "DroidSudo"
            textSize = 28f
            gravity = Gravity.CENTER
        }

        statusText = TextView(this).apply {
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(0, padding, 0, padding)
        }

        challengeButton = Button(this).apply {
            text = "Uji Challenge-Response PC"
            setOnClickListener {
                beginChallengeTest()
            }
        }

        connectionButton = Button(this).apply {
            text = "Test Connection"
            setOnClickListener {
                testPcConnection()
            }
        }

        pairButton = Button(this).apply {
            text = "Pair with PC (Biometric Key)"
            setOnClickListener {
                confirmPairing()
            }
        }

        transportPairButton = Button(this).apply {
            text = "Pair Transport Key"
            setOnClickListener {
                confirmTransportPairing()
            }
        }

        // TRANSPORT AUTH TEST
        transportAuthButton = Button(this).apply {
            text = "Test Transport Authentication"
            setOnClickListener {
                testTransportAuthentication()
            }
        }

        keyText = TextView(this).apply {
            textSize = 11f
            setPadding(0, padding, 0, 0)
        }

        layout.addView(title)
        layout.addView(statusText)
        layout.addView(challengeButton)
        layout.addView(connectionButton)
        layout.addView(pairButton)
        layout.addView(transportPairButton)
        layout.addView(transportAuthButton)
        layout.addView(keyText)

        setContentView(layout)

        updateBiometricAvailability()
        updateTransportKeyStatus()
    }

    private fun updateBiometricAvailability() {
        val result = BiometricManager.from(this)
            .canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG
            )

        statusText.text = when (result) {
            BiometricManager.BIOMETRIC_SUCCESS ->
                "Biometrik tersedia. DroidSudo siap diuji."

            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                "Belum ada biometrik yang didaftarkan."

            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
                "Perangkat tidak memiliki sensor biometrik."

            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                "Sensor biometrik sedang tidak tersedia."

            else -> "Biometrik belum siap. Kode: $result"
        }
    }

    private fun updateTransportKeyStatus() {
        try {
            keyText.text = if (transportKeyManager.hasKey()) {
                "Transport key: tersedia\n" +
                "Fingerprint:\n" +
                transportKeyManager.getPublicKeyFingerprint()
            } else {
                "Transport key: belum dibuat"
            }
        } catch (e: Exception) {
            keyText.text =
                "Status transport key tidak dapat dibaca: ${e.message}"
        }
    }

    private fun setNetworkButtonsEnabled(enabled: Boolean) {
        connectionButton.isEnabled = enabled
        pairButton.isEnabled = enabled
        transportPairButton.isEnabled = enabled
        challengeButton.isEnabled = enabled
        transportAuthButton.isEnabled = enabled
    }

    private fun testPcConnection() {
        setNetworkButtonsEnabled(false)
        statusText.text = "Menguji koneksi PC melalui TLS..."

        networkExecutor.execute {
            try {
                val response = PcTlsClient.checkStatus(this)

                runOnUiThread {
                    statusText.text =
                        "KONEKSI BERHASIL\n\n" +
                        "Respons server:\n$response"

                    setNetworkButtonsEnabled(true)
                }

            } catch (e: Exception) {
                val errorMessage =
                    "${e.javaClass.simpleName}: ${e.message}"

                runOnUiThread {
                    statusText.text =
                        "KONEKSI GAGAL\n\n$errorMessage"

                    setNetworkButtonsEnabled(true)
                }
            }
        }
    }

    // ---------------------------------------------------------
    // TRANSPORT AUTHENTICATION TEST
    // ---------------------------------------------------------

    private fun testTransportAuthentication() {

        if (!transportKeyManager.hasKey()) {
            statusText.text =
                "TRANSPORT AUTH GAGAL\n\n" +
                "Transport key belum tersedia. " +
                "Lakukan pairing terlebih dahulu."
            return
        }

        setNetworkButtonsEnabled(false)

        statusText.text =
            "Menguji autentikasi transport...\n\n" +
            "Meminta challenge dari PC."

        networkExecutor.execute {
            try {
                val result =
                    PcTlsClient.authenticateTransportSession(
                        this,
                        transportKeyManager
                    )

                runOnUiThread {
                    statusText.text =
                        "TRANSPORT AUTH BERHASIL\n\n" +
                        "Request ID:\n" +
                        result.optString("request_id") +
                        "\n\nStatus sesi:\n" +
                        result.optString("status") +
                        "\n\nNext sequence: " +
                        result.optInt("next_sequence") +
                        "\n\nSudo integration: " +
                        result.optString("sudo_integration") +
                        "\n\nTransport key berhasil membuktikan " +
                        "kepemilikannya.\n" +
                        "Polling status berhasil.\n\n" +
                        "Catatan: ini bukan persetujuan biometrik " +
                        "dan belum memberikan akses sudo."

                    setNetworkButtonsEnabled(true)
                }

            } catch (e: Exception) {
                val errorMessage =
                    "${e.javaClass.simpleName}: ${e.message}"

                runOnUiThread {
                    statusText.text =
                        "TRANSPORT AUTH GAGAL\n\n" +
                        errorMessage +
                        "\n\nIntegrasi sudo tetap nonaktif."

                    setNetworkButtonsEnabled(true)
                }
            }
        }
    }

    // ---------------------------------------------------------
    // BIOMETRIC KEY PAIRING LAMA - TIDAK DIUBAH
    // ---------------------------------------------------------

    private fun confirmPairing() {
        try {
            if (!cryptoManager.hasKey()) {
                throw IllegalStateException(
                    "Kunci perangkat tidak ditemukan. " +
                    "Pairing ulang diperlukan."
                )
            }

            val fingerprint =
                cryptoManager.getPublicKeyFingerprint()

            AlertDialog.Builder(this)
                .setTitle("Pair DroidSudo dengan PC")
                .setMessage(
                    "Fingerprint public key biometrik HP:\n\n" +
                    "$fingerprint\n\n" +
                    "Pairing ini menggunakan kunci biometrik lama.\n\n" +
                    "Lanjutkan?"
                )
                .setNegativeButton("Batal", null)
                .setPositiveButton("Lanjutkan") { _, _ ->
                    startPairing()
                }
                .show()

        } catch (e: Exception) {
            statusText.text =
                "PAIRING TIDAK DAPAT DILANJUTKAN\n\n${e.message}"
        }
    }

    private fun startPairing() {
        setNetworkButtonsEnabled(false)
        statusText.text =
            "Mengirim public key biometrik ke PC..."

        networkExecutor.execute {
            try {
                val fingerprint = PcTlsClient.pairPhone(
                    this,
                    cryptoManager
                )

                runOnUiThread {
                    statusText.text =
                        "PAIRING BIOMETRIK BERHASIL\n\n" +
                        "Fingerprint:\n$fingerprint"

                    keyText.text =
                        "Kunci biometrik dan transport ditangani terpisah."

                    updateTransportKeyStatus()
                    setNetworkButtonsEnabled(true)
                }

            } catch (e: Exception) {
                val errorMessage =
                    "${e.javaClass.simpleName}: ${e.message}"

                runOnUiThread {
                    statusText.text =
                        "PAIRING BIOMETRIK GAGAL\n\n$errorMessage"

                    setNetworkButtonsEnabled(true)
                }
            }
        }
    }

    // ---------------------------------------------------------
    // TRANSPORT KEY PAIRING
    // ---------------------------------------------------------

    private fun confirmTransportPairing() {
        try {
            if (transportKeyManager.hasKey()) {
                showTransportPairingConfirmation()
            } else {
                AlertDialog.Builder(this)
                    .setTitle("Buat Transport Key")
                    .setMessage(
                        "DroidSudo akan membuat kunci transport " +
                        "baru di Android Keystore.\n\n" +
                        "Kunci ini terpisah dari kunci biometrik.\n" +
                        "Kunci yang sudah ada tidak akan ditimpa.\n\n" +
                        "Lanjutkan membuat kunci?"
                    )
                    .setNegativeButton("Batal", null)
                    .setPositiveButton("Buat Kunci") { _, _ ->
                        createTransportKey()
                    }
                    .show()
            }

        } catch (e: Exception) {
            statusText.text =
                "TRANSPORT PAIRING GAGAL\n\n${e.message}"
        }
    }

    private fun createTransportKey() {
        try {
            if (transportKeyManager.hasKey()) {
                throw IllegalStateException(
                    "Transport key sudah tersedia. " +
                    "Tidak membuat kunci baru."
                )
            }

            transportKeyManager.createKeyForPairing()
            updateTransportKeyStatus()

            showTransportPairingConfirmation()

        } catch (e: Exception) {
            statusText.text =
                "GAGAL MEMBUAT TRANSPORT KEY\n\n${e.message}"

            updateTransportKeyStatus()
        }
    }

    private fun showTransportPairingConfirmation() {
        try {
            if (!transportKeyManager.hasKey()) {
                throw IllegalStateException(
                    "Transport key belum tersedia."
                )
            }

            val fingerprint =
                transportKeyManager.getPublicKeyFingerprint()

            AlertDialog.Builder(this)
                .setTitle("Pair Transport Key")
                .setMessage(
                    "Fingerprint transport key HP:\n\n" +
                    "$fingerprint\n\n" +
                    "PC akan menampilkan fingerprint yang sama " +
                    "setelah bukti kepemilikan diverifikasi.\n\n" +
                    "Persetujuan akhir harus dilakukan secara " +
                    "manual di terminal PC.\n\n" +
                    "Kirim permintaan pairing sekarang?"
                )
                .setNegativeButton("Batal", null)
                .setPositiveButton("Kirim") { _, _ ->
                    startTransportPairing()
                }
                .show()

        } catch (e: Exception) {
            statusText.text =
                "TRANSPORT PAIRING GAGAL\n\n${e.message}"
        }
    }

    private fun startTransportPairing() {
        setNetworkButtonsEnabled(false)
        statusText.text =
            "Mengirim permintaan pairing transport ke PC...\n" +
            "Tunggu verifikasi dari PC."

        networkExecutor.execute {
            try {
                val result = PcTlsClient.pairTransportKey(
                    this,
                    transportKeyManager
                )

                val requestId = result.getString("request_id")
                val fingerprint = result.getString("fingerprint")
                val expiresAt = result.getLong("expires_at")

                runOnUiThread {
                    statusText.text =
                        "BUKTI TRANSPORT KEY BERHASIL\n\n" +
                        "Fingerprint:\n$fingerprint\n\n" +
                        "Request ID:\n$requestId\n\n" +
                        "PC sedang menunggu persetujuan lokal.\n" +
                        "Masa berlaku approval: 120 detik.\n\n" +
                        "Bandingkan fingerprint HP dan terminal PC."

                    updateTransportKeyStatus()
                    setNetworkButtonsEnabled(true)

                    showTransportApprovalInstructions(
                        requestId,
                        fingerprint,
                        expiresAt
                    )
                }

            } catch (e: Exception) {
                val errorMessage =
                    "${e.javaClass.simpleName}: ${e.message}"

                runOnUiThread {
                    statusText.text =
                        "TRANSPORT PAIRING GAGAL\n\n$errorMessage"

                    updateTransportKeyStatus()
                    setNetworkButtonsEnabled(true)
                }
            }
        }
    }

    private fun showTransportApprovalInstructions(
        requestId: String,
        fingerprint: String,
        expiresAt: Long
    ) {
        AlertDialog.Builder(this)
            .setTitle("Menunggu Persetujuan PC")
            .setMessage(
                "Bukti kepemilikan transport key telah diverifikasi.\n\n" +
                "Fingerprint HP:\n$fingerprint\n\n" +
                "Request ID:\n$requestId\n\n" +
                "Pastikan fingerprint di terminal PC sama persis.\n\n" +
                "Jika cocok, jalankan perintah persetujuan " +
                "di terminal PC sebelum masa berlaku habis."
            )
            .setPositiveButton("Mengerti", null)
            .show()
    }

    // ---------------------------------------------------------
    // CHALLENGE-RESPONSE BIOMETRIK LAMA
    // ---------------------------------------------------------

    private fun beginChallengeTest() {
        if (!cryptoManager.hasKey()) {
            statusText.text =
                "Kunci perangkat tidak ditemukan. Pairing diperlukan."
            return
        }

        setNetworkButtonsEnabled(false)
        statusText.text =
            "Meminta challenge dari PC melalui TLS..."

        networkExecutor.execute {
            try {
                val challenge =
                    PcTlsClient.requestTestChallenge(this)

                runOnUiThread {
                    setNetworkButtonsEnabled(true)
                    showChallengeConfirmation(challenge)
                }

            } catch (e: Exception) {
                val errorMessage =
                    "${e.javaClass.simpleName}: ${e.message}"

                runOnUiThread {
                    statusText.text =
                        "GAGAL MENDAPATKAN CHALLENGE\n\n$errorMessage"

                    setNetworkButtonsEnabled(true)
                }
            }
        }
    }

    private fun showChallengeConfirmation(challenge: JSONObject) {
        val challengeId = challenge.getString("challenge_id")
        val requestId = challenge.getString("request_id")
        val summary = challenge.getString("summary")

        AlertDialog.Builder(this)
            .setTitle("Permintaan Verifikasi DroidSudo")
            .setMessage(
                "$summary\n\n" +
                "Challenge ID:\n$challengeId\n\n" +
                "Request ID:\n$requestId\n\n" +
                "Challenge berlaku selama maksimal 60 detik.\n\n" +
                "Lanjutkan dengan verifikasi sidik jari?"
            )
            .setNegativeButton("Tolak") { _, _ ->
                statusText.text = "Challenge ditolak oleh pengguna."
            }
            .setPositiveButton("Verifikasi") { _, _ ->
                authenticateChallenge(challenge)
            }
            .setOnCancelListener {
                statusText.text = "Verifikasi dibatalkan."
            }
            .show()
    }

    private fun authenticateChallenge(challenge: JSONObject) {
        try {
            val challengeId = challenge.getString("challenge_id")
            val payloadBase64 = challenge.getString("payload")

            val payloadBytes = Base64.decode(
                payloadBase64,
                Base64.DEFAULT
            )

            val signature = cryptoManager.getSignatureForSigning()

            val prompt = BiometricPrompt(
                this,
                ContextCompat.getMainExecutor(this),
                object : BiometricPrompt.AuthenticationCallback() {

                    override fun onAuthenticationSucceeded(
                        result: BiometricPrompt.AuthenticationResult
                    ) {
                        super.onAuthenticationSucceeded(result)

                        try {
                            val signer =
                                result.cryptoObject?.signature
                                    ?: throw IllegalStateException(
                                        "Objek tanda tangan tidak tersedia."
                                    )

                            signer.update(payloadBytes)
                            val signedBytes = signer.sign()

                            val signatureBase64 =
                                Base64.encodeToString(
                                    signedBytes,
                                    Base64.NO_WRAP
                                )

                            statusText.text =
                                "BIOMETRIK BERHASIL\n\n" +
                                "Challenge telah ditandatangani.\n" +
                                "Mengirim tanda tangan ke PC..."

                            setNetworkButtonsEnabled(false)

                            networkExecutor.execute {
                                try {
                                    val response =
                                        PcTlsClient.submitTestSignature(
                                            this@MainActivity,
                                            challengeId,
                                            signatureBase64
                                        )

                                    runOnUiThread {
                                        if (
                                            response.optBoolean(
                                                "verified",
                                                false
                                            )
                                        ) {
                                            statusText.text =
                                                "VERIFIKASI PC BERHASIL\n\n" +
                                                "Tanda tangan ECDSA valid.\n" +
                                                "Challenge diterima PC.\n\n" +
                                                "Challenge ID:\n" +
                                                challengeId + "\n\n" +
                                                "Fingerprint:\n" +
                                                response.optString(
                                                    "fingerprint"
                                                ) + "\n\n" +
                                                "Mode: " +
                                                response.optString("mode") +
                                                "\n\n" +
                                                "Ini hanya pengujian protokol, " +
                                                "belum memberikan akses sudo."
                                        } else {
                                            statusText.text =
                                                "VERIFIKASI DITOLAK PC\n\n" +
                                                response.optString(
                                                    "error",
                                                    "Tanda tangan tidak valid."
                                                )
                                        }

                                        setNetworkButtonsEnabled(true)
                                    }

                                } catch (e: Exception) {
                                    val errorMessage =
                                        "${e.javaClass.simpleName}: ${e.message}"

                                    runOnUiThread {
                                        statusText.text =
                                            "PENGIRIMAN TANDA TANGAN GAGAL\n\n" +
                                            errorMessage

                                        setNetworkButtonsEnabled(true)
                                    }
                                }
                            }

                        } catch (e: Exception) {
                            statusText.text =
                                "GAGAL MENANDATANGANI CHALLENGE\n\n${e.message}"

                            setNetworkButtonsEnabled(true)
                        }
                    }

                    override fun onAuthenticationError(
                        errorCode: Int,
                        errString: CharSequence
                    ) {
                        super.onAuthenticationError(errorCode, errString)

                        statusText.text =
                            "AUTENTIKASI DIBATALKAN\n\n$errString"

                        setNetworkButtonsEnabled(true)
                    }

                    override fun onAuthenticationFailed() {
                        super.onAuthenticationFailed()

                        statusText.text =
                            "Sidik jari tidak dikenali. Silakan coba lagi."
                    }
                }
            )

            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle("Verifikasi DroidSudo")
                .setSubtitle(
                    "Tandatangani challenge dari PC dengan sidik jari"
                )
                .setNegativeButtonText("Batal")
                .setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG
                )
                .build()

            prompt.authenticate(
                promptInfo,
                BiometricPrompt.CryptoObject(signature)
            )

        } catch (e: Exception) {
            statusText.text =
                "KESALAHAN AUTENTIKASI\n\n${e.message}"

            setNetworkButtonsEnabled(true)
        }
    }

    override fun onDestroy() {
        networkExecutor.shutdownNow()
        super.onDestroy()
    }
}

