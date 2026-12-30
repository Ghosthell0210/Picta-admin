package cu.picta.adminstudio.core.network

import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * Compatibility helper for Picta's /v2/usuario/me2/ response.
 *
 * Security note: Picta's backend encodes the user profile response using AES-128-ECB/PKCS5Padding
 * with the static public client key [PictaConfig.USER_PAYLOAD_KEY] (observed in admin.picta.cu).
 * Because ECB is deterministic and the key is embedded in all clients, this mechanism is legacy
 * wire encoding only; TLS provides confidentiality and integrity. Never log the input or output.
 */
object PictaCrypto {
    private const val AES_BLOCK_SIZE_BYTES = 16

    fun decryptUserMe2Payload(rawResponse: String): String {
        val trimmed = rawResponse.trim().let { text ->
            if (text.length >= 2 && text.startsWith("\"") && text.endsWith("\"")) {
                text.substring(1, text.length - 1)
            } else {
                text
            }
        }.replace("\\s".toRegex(), "")

        require(trimmed.isNotEmpty()) { "Payload de perfil vacío." }

        val cipherBytes = try {
            Base64.getDecoder().decode(trimmed)
        } catch (ex: IllegalArgumentException) {
            throw IllegalArgumentException("Payload Base64 inválido en respuesta de perfil.", ex)
        }

        require(cipherBytes.isNotEmpty() && cipherBytes.size % AES_BLOCK_SIZE_BYTES == 0) {
            "Longitud de bloque cifrado inválida en respuesta de perfil."
        }

        val keyBytes = PictaConfig.USER_PAYLOAD_KEY.toByteArray(StandardCharsets.UTF_8)
        val keySpec = SecretKeySpec(keyBytes, "AES")
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, keySpec)

        val decrypted = try {
            cipher.doFinal(cipherBytes)
        } catch (ex: Exception) {
            throw IllegalArgumentException("No se pudo descifrar la respuesta de perfil.", ex)
        }

        val decoded = String(decrypted, StandardCharsets.UTF_8)
        require(decoded.isNotBlank()) { "Perfil descifrado vacío." }
        return decoded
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

