package cu.picta.adminstudio.core.network

import cu.picta.adminstudio.core.model.PublicacionDto
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object RequestAuthPolicy {
    fun shouldAttachBearerToken(url: HttpUrl): Boolean {
        if (!url.scheme.equals("https", ignoreCase = true)) return false
        if (!url.host.equals(PictaConfig.API_HOST, ignoreCase = true)) return false
        return !url.encodedPath.startsWith("/o/token")
    }
}

object AuthFailurePolicy {
    fun shouldClearSession(statusCode: Int, isAuthenticatedPictaApiCall: Boolean): Boolean {
        return isAuthenticatedPictaApiCall && statusCode == 401
    }
}

object UploadDestinationValidator {
    fun validatePresignedUploadUrl(rawUrl: String): HttpUrl {
        val trimmed = rawUrl.trim()
        val parsed = trimmed.toHttpUrlOrNull()
            ?: throw PictaApiException(502, "URL de subida MinIO inválida o malformada.")
        if (!parsed.scheme.equals("https", ignoreCase = true)) {
            throw PictaApiException(502, "Destino de subida MinIO rechazado: se requiere HTTPS.")
        }
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) {
            throw PictaApiException(502, "Destino de subida MinIO rechazado: credenciales embebidas en URL.")
        }
        val host = parsed.host.lowercase()
        val allowed = PictaConfig.ALLOWED_STORAGE_HOSTS.any { allowedHost ->
            host == allowedHost || host.endsWith(".$allowedHost")
        }
        if (!allowed) {
            throw PictaApiException(502, "Host de almacenamiento no autorizado: $host")
        }
        return parsed
    }
}

object PublicationReconciler {
    fun extractMinioIdFromKey(manifestKey: String): String {
        val normalized = manifestKey.trim().trim('/')
        if (normalized.isBlank()) return ""
        val parts = normalized.split('/').filter { it.isNotBlank() }
        return when {
            parts.size >= 2 && parts.last().contains('.') -> parts[parts.size - 2]
            parts.size >= 2 -> parts.last()
            else -> parts.firstOrNull().orEmpty()
        }
    }

    fun findMatchingPublication(
        candidates: List<PublicacionDto>,
        expectedManifestKey: String,
        canalId: Int
    ): PublicacionDto? {
        val cleanKey = expectedManifestKey.trim()
        if (cleanKey.isBlank()) return null
        val expectedMinioId = extractMinioIdFromKey(cleanKey)

        return candidates.firstOrNull { pub ->
            val canalMatches = pub.canal?.id == null || pub.canal.id == canalId
            if (!canalMatches) return@firstOrNull false

            val rawManifest = pub.urlManifiesto.orEmpty().trim()
            if (rawManifest.isBlank()) return@firstOrNull false

            rawManifest == cleanKey ||
                rawManifest.endsWith("/$cleanKey") ||
                rawManifest.contains(cleanKey) ||
                (expectedMinioId.isNotBlank() && pub.minioId == expectedMinioId)
        }
    }
}
