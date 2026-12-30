package cu.picta.adminstudio.upload

sealed class UploadCompletionDecision {
    data class FullSuccess(val message: String) : UploadCompletionDecision()
    data class PartialWarning(val warningMessage: String) : UploadCompletionDecision()
    data class StageFailure(val errorMessage: String) : UploadCompletionDecision()
}

object UploadOutcomePolicy {
    fun evaluatePostUploadStages(
        publicationId: Int,
        playlistRequested: Boolean,
        playlistError: String?,
        minioId: String,
        conversionError: String?
    ): UploadCompletionDecision {
        if (minioId.isBlank()) {
            return UploadCompletionDecision.StageFailure(
                "Publicación #$publicationId creada, pero no se pudo determinar el ID MinIO para iniciar la conversión."
            )
        }
        if (!conversionError.isNullOrBlank()) {
            val playlistNote = if (playlistRequested && !playlistError.isNullOrBlank()) {
                " Además falló la asignación a la lista ($playlistError)."
            } else {
                ""
            }
            return UploadCompletionDecision.StageFailure(
                "Publicación #$publicationId creada, pero falló el inicio de conversión Nomad: $conversionError.$playlistNote"
            )
        }
        if (playlistRequested && !playlistError.isNullOrBlank()) {
            return UploadCompletionDecision.PartialWarning(
                "Video en conversión (#$publicationId), pero no se pudo agregar a la lista seleccionada: $playlistError"
            )
        }
        return UploadCompletionDecision.FullSuccess(
            "Video subido y enviado a conversión correctamente."
        )
    }
}
