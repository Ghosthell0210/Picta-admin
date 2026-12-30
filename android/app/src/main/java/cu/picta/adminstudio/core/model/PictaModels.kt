package cu.picta.adminstudio.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@Serializable
data class OAuthTokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("expires_in") val expiresIn: Long = 3600L,
    @SerialName("token_type") val tokenType: String = "Bearer",
    @SerialName("scope") val scope: String = "",
    @SerialName("refresh_token") val refreshToken: String? = null
)

@Serializable
data class UserGroup(
    val id: Int? = null,
    val name: String = ""
)

@Serializable
data class UserProfile(
    val id: Int? = null,
    val username: String = "",
    val email: String? = null,
    val code: String? = null,
    @SerialName("first_name") val firstName: String? = null,
    @SerialName("last_name") val lastName: String? = null,
    @SerialName("url_avatar") val urlAvatar: String? = null,
    val groups: List<UserGroup> = emptyList(),
    val permisos: List<String> = emptyList()
) {
    val roleNames: List<String> get() = groups.map { it.name }

    fun canAccessAdmin(): Boolean {
        val roles = roleNames
        if (roles.isEmpty()) return false
        return !(roles.size == 1 && roles.first() == "Usuario común")
    }

    fun hasAnyRole(allowed: List<String>): Boolean {
        if (allowed.isEmpty()) return true
        val roles = roleNames
        return allowed.any { it in roles }
    }
}

@Serializable
data class PaginatedResponse<T>(
    val count: Int = 0,
    val next: String? = null,
    val previous: String? = null,
    val results: List<T> = emptyList()
)

@Serializable
data class MinioPresignedResponse(
    @SerialName("url_minio") val urlMinio: List<JsonElement> = emptyList()
)

@Serializable
data class TipologiaRef(
    val id: Int = 0,
    val nombre: String = "",
    val modelo: String? = null
)

@Serializable
data class CategoriaRef(
    val id: Int? = null,
    val tipologia: TipologiaRef? = null
)

@Serializable
data class CanalDto(
    val id: Int = 0,
    val nombre: String = "",
    val alias: String? = null,
    @SerialName("slug_url") val slugUrl: String? = null,
    val descripcion: String? = null,
    @SerialName("url_avatar") val urlAvatar: String? = null,
    val publicado: Boolean = true
)

@Serializable
data class PalabraClaveDto(
    val id: Int = 0,
    val palabra: String = "",
    val nombre: String? = null
) {
    val displayLabel: String get() = palabra.ifBlank { nombre ?: "" }
}

@Serializable
data class PlaylistCanalDto(
    val id: Int = 0,
    val nombre: String = "",
    val publicado: Boolean = false,
    val internacional: Boolean = false,
    val canal: JsonElement? = null
)

@Serializable
data class PublicacionDto(
    val id: Int = 0,
    val nombre: String = "",
    val descripcion: String? = null,
    @SerialName("slug_url") val slugUrl: String? = null,
    val tipo: String = "publicacion",
    val publicado: Boolean = false,
    val convertido: Boolean = false,
    val descargable: Boolean = false,
    val internacional: Boolean = false,
    val destacar: Boolean = false,
    @SerialName("mostrar_comentarios") val mostrarComentarios: Boolean = true,
    @SerialName("url_manifiesto") val urlManifiesto: String? = null,
    @SerialName("url_imagen") val urlImagen: String? = null,
    @SerialName("url_subtitulo") val urlSubtitulo: String? = null,
    val clasificacion: String? = null,
    @SerialName("fecha_creacion") val fechaCreacion: String? = null,
    val canal: CanalDto? = null,
    val categoria: CategoriaRef? = null,
    @SerialName("palabraClave_data") val palabraClaveData: List<PalabraClaveDto> = emptyList(),
    @SerialName("cant_visitas") val cantVisitas: Int? = null,
    @SerialName("cant_likes") val cantLikes: Int? = null,
    @SerialName("cant_comentarios") val cantComentarios: Int? = null
) {
    val minioId: String
        get() {
            val raw = urlManifiesto.orEmpty().trimEnd('/')
            val parts = raw.split('/').filter { it.isNotBlank() }
            return if (parts.size >= 2) parts[parts.size - 2] else parts.firstOrNull().orEmpty()
        }

    val statusLabel: String
        get() = when {
            !convertido -> "Convirtiendo"
            publicado -> "Publicado"
            else -> "Listo (sin publicar)"
        }
}

@Serializable
data class ComentarioUsuarioRef(
    val id: Int? = null,
    val username: String = ""
)

@Serializable
data class ComentarioPublicacionRef(
    val id: Int? = null,
    val nombre: String = "",
    @SerialName("slug_url") val slugUrl: String? = null
)

@Serializable
data class ComentarioDto(
    val id: Int = 0,
    val texto: String = "",
    val fecha: String? = null,
    val publicado: Boolean = true,
    val usuario: ComentarioUsuarioRef? = null,
    val publicacion: ComentarioPublicacionRef? = null
)

@Serializable
data class DenunciaDto(
    val id: Int = 0,
    val fecha: String? = null,
    val estado: String = "Pendiente",
    @SerialName("tipo_denuncia") val tipoDenuncia: String? = null,
    val descripcion: String? = null,
    val evidencia: String? = null,
    val usuario: ComentarioUsuarioRef? = null,
    val publicacion: ComentarioPublicacionRef? = null
) {
    val shortState: String
        get() = when (estado) {
            "Pendiente" -> "pe"
            "En proceso" -> "ep"
            "No procede" -> "np"
            "Procesada" -> "pr"
            else -> "pe"
        }
}

@Serializable
data class AprobacionDto(
    val id: Int = 0,
    val estado: String? = null,
    val fecha: String? = null,
    val tipo: String? = null,
    val usuario: ComentarioUsuarioRef? = null,
    val descripcion: String? = null,
    val extra: JsonObject? = null
)

@Serializable
data class SugerenciaDto(
    val id: Int = 0,
    val nombre: String = "",
    val descripcion: String? = null,
    @SerialName("tipologia_nombre") val tipologiaNombre: String? = null,
    val tipologia: Int? = null,
    @SerialName("usuario_nombre") val usuarioNombre: String? = null,
    @SerialName("dateAt") val dateAt: String? = null
)

@Serializable
data class GenericRecordDto(
    val id: Int? = null,
    val raw: JsonObject
)

data class PublicationUploadRequest(
    val nombre: String,
    val descripcion: String,
    val canalId: Int,
    val tipologiaId: Int,
    val modelo: String,
    val tipo: String = "publicacion",
    val publicado: Boolean = true,
    val descargable: Boolean = true,
    val mostrarComentarios: Boolean = true,
    val mostrarChat: Boolean = false,
    val internacional: Boolean = false,
    val esExclusivo: Boolean = false,
    val clasificacion: String = "ATP",
    val keywordIds: List<Int> = emptyList(),
    val playlistId: Int? = null,
    val videoUriString: String,
    val videoFileName: String,
    val videoMimeType: String,
    val posterUriString: String? = null,
    val posterFileName: String? = null,
    val subtitleUriString: String? = null,
    val subtitleFileName: String? = null
)
