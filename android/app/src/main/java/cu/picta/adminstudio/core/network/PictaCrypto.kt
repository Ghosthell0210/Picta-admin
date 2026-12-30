package cu.picta.adminstudio.core.network

import android.util.Base64
import java.nio.charset.StandardCharsets
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

object PictaCrypto {
    fun decryptUserMe2Payload(rawResponse: String): String {
        val trimmed = rawResponse.trim().let { text ->
            if (text.length >= 2 && text.startsWith("\"") && text.endsWith("\"")) {
                text.substring(1, text.length - 1)
            } else {
                text
            }
        }
        val cipherBytes = Base64.decode(trimmed, Base64.DEFAULT)
        val keyBytes = PictaConfig.USER_PAYLOAD_KEY.toByteArray(StandardCharsets.UTF_8)
        val keySpec = SecretKeySpec(keyBytes, "AES")
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, keySpec)
        val decrypted = cipher.doFinal(cipherBytes)
        return String(decrypted, StandardCharsets.UTF_8)
    }

    fun formatUsername(rawUsername: String, countryCode: String = "+53"): String {
        val clean = rawUsername.trim()
        return if (clean.isNotEmpty() && clean.all { it.isDigit() }) {
            "$countryCode$clean"
        } else {
            clean
        }
    }
}
