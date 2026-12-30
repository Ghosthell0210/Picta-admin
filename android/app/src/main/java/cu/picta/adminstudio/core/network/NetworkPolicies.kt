package cu.picta.adminstudio.core.network

import cu.picta.adminstudio.core.model.PublicacionDto
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object RequestAuthPolicy {
    fun shouldAttachBearerToken(url: HttpUrl): Boolean {
        if (!url.scheme.equals("https", ignoreCase = true)) return false
        if (!url.host.equals(PictaConfig.API_HOST, ignoreCase = true)) return false
        if (url.port != 443) return false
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
            host == allowedHost.lowercase()
        }
        if (!allowed) {
            throw PictaApiException(502, "Host de almacenamiento no autorizado: $host")
        }
        return parsed
    }
}

object PaginationNextUrlValidator {
    private val ALLOWED_PUBLICATION_LIST_PATHS = setOf("/v2/publicacion/", "/v2/publicacion")

    fun validateNextPageUrl(rawNextUrl: String): HttpUrl {
        val trimmed = rawNextUrl.trim()
        val parsed = trimmed.toHttpUrlOrNull()
            ?: throw PictaApiException(502, "URL de paginación siguiente inválida o malformada.")
        if (!parsed.scheme.equals("https", ignoreCase = true)) {
            throw PictaApiException(502, "Paginación rechazada: se requiere HTTPS.")
        }
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) {
            throw PictaApiException(502, "Paginación rechazada: credenciales embebidas en URL.")
        }
        if (!parsed.host.equals(PictaConfig.API_HOST, ignoreCase = true)) {
            throw PictaApiException(502, "Host de paginación no autorizado: ${parsed.host}")
        }
        if (parsed.port != 443) {
            throw PictaApiException(502, "Puerto de paginación no autorizado: ${parsed.port}")
        }
        if (parsed.encodedPath !in ALLOWED_PUBLICATION_LIST_PATHS) {
            throw PictaApiException(502, "Ruta de paginación no autorizada: ${parsed.encodedPath}")
        }
        return parsed
    }
}

sealed class ReconciliationOutcome {
    data class Matched(val publication: PublicacionDto) : ReconciliationOutcome()
    data class Ambiguous(val matchCount: Int) : ReconciliationOutcome()
    data object NotFound : ReconciliationOutcome()
    data class Incomplete(val pagesChecked: Int) : ReconciliationOutcome()
    data class LookupFailed(val reason: String) : ReconciliationOutcome()
}

object PublicationReconciler {
    fun normalizeManifestKey(rawManifest: String?): String {
        val trimmed = rawManifest.orEmpty().trim()
        if (trimmed.isBlank()) return ""
        val rawPath = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed.toHttpUrlOrNull()?.encodedPath.orEmpty()
        } else {
            trimmed.substringBefore('?').substringBefore('#')
        }
        val cleaned = rawPath.trim('/').replace("\\s+".toRegex(), "")
        if (cleaned.isBlank()) return ""
        val withoutBucketPrefix = if (cleaned.startsWith("picta/")) {
            cleaned.removePrefix("picta/")
        } else {
            cleaned
        }
        return withoutBucketPrefix.trim('/')
    }

    fun reconcile(
        candidates: List<PublicacionDto>,
        expectedManifestKey: String,
        canalId: Int
    ): ReconciliationOutcome {
        val normalizedExpected = normalizeManifestKey(expectedManifestKey)
        if (normalizedExpected.isBlank() || canalId <= 0) {
            return ReconciliationOutcome.NotFound
        }

        val matches = candidates.filter { pub ->
            val confirmedCanalId = pub.canal?.id
            if (confirmedCanalId == null || confirmedCanalId != canalId) {
                return@filter false
            }
            val normalizedCandidate = normalizeManifestKey(pub.urlManifiesto)
            normalizedCandidate.isNotEmpty() && normalizedCandidate == normalizedExpected
        }

        return when (matches.size) {
            0 -> ReconciliationOutcome.NotFound
            1 -> ReconciliationOutcome.Matched(matches.first())
            else -> ReconciliationOutcome.Ambiguous(matches.size)
        }
    }
}

