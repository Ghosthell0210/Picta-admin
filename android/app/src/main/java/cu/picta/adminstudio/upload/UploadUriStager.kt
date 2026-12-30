package cu.picta.adminstudio.upload

import cu.picta.adminstudio.core.model.PublicationUploadRequest
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID

interface StagingUriAdapter {
    fun isFileUri(uriString: String): Boolean
    fun isReadableFileUri(uriString: String): Boolean
    fun hasPersistedReadPermission(uriString: String): Boolean
    fun openInputStream(uriString: String): InputStream?
    fun toFileUriString(file: File): String
}

object UploadUriStager {
    fun ensureDurableRequest(
        req: PublicationUploadRequest,
        stagingDir: File,
        adapter: StagingUriAdapter
    ): PublicationUploadRequest {
        val createdTempFiles = mutableListOf<File>()

        fun resolveOrFail(uriString: String?, fallbackName: String): String? {
            if (uriString.isNullOrBlank()) return null

            if (adapter.isFileUri(uriString)) {
                check(adapter.isReadableFileUri(uriString)) {
                    "El archivo '$fallbackName' no existe o no es legible para la subida."
                }
                return uriString
            }

            if (adapter.hasPersistedReadPermission(uriString)) {
                return uriString
            }

            if (!stagingDir.exists() && !stagingDir.mkdirs()) {
                throw IOException("No se pudo crear el directorio temporal para preparar '$fallbackName'.")
            }

            val safeName = fallbackName.replace("[^A-Za-z0-9._-]".toRegex(), "_").ifBlank { "upload.bin" }
            val destFile = File(stagingDir, "${UUID.randomUUID()}_$safeName")
            val input = adapter.openInputStream(uriString)
                ?: throw IllegalStateException(
                    "No se pudo obtener acceso duradero al archivo '$fallbackName'. Selecciónalo nuevamente."
                )

            try {
                input.use { stream ->
                    destFile.outputStream().use { output ->
                        stream.copyTo(output, bufferSize = 64 * 1024)
                    }
                }
            } catch (ex: Exception) {
                destFile.delete()
                throw IllegalStateException(
                    "Falló la preparación local de '$fallbackName' para WorkManager: ${ex.message ?: ex.javaClass.simpleName}",
                    ex
                )
            }

            createdTempFiles += destFile
            return adapter.toFileUriString(destFile)
        }

        return try {
            val videoUri = resolveOrFail(req.videoUriString, req.videoFileName)
                ?: throw IllegalStateException("Falta el URI del video.")
            val posterUri = resolveOrFail(req.posterUriString, req.posterFileName ?: "poster.jpg")
            val subtitleUri = resolveOrFail(req.subtitleUriString, req.subtitleFileName ?: "subtitulo.vtt")
            req.copy(
                videoUriString = videoUri,
                posterUriString = posterUri,
                subtitleUriString = subtitleUri
            )
        } catch (ex: Exception) {
            createdTempFiles.forEach { file ->
                if (file.exists()) {
                    file.delete()
                }
            }
            throw ex
        }
    }
}
