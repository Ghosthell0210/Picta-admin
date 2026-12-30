package cu.picta.adminstudio.upload

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import cu.picta.adminstudio.PictaStudioApp
import cu.picta.adminstudio.R
import cu.picta.adminstudio.core.model.PublicationUploadRequest
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

class VideoUploadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    private val notificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    override suspend fun doWork(): Result {
        ensureNotificationChannel()

        val title = inputData.getString(KEY_NOMBRE) ?: return Result.failure()
        val request = PublicationUploadRequest(
            nombre = title,
            descripcion = inputData.getString(KEY_DESCRIPCION).orEmpty(),
            canalId = inputData.getInt(KEY_CANAL_ID, 0),
            tipologiaId = inputData.getInt(KEY_TIPOLOGIA_ID, 0),
            modelo = inputData.getString(KEY_MODELO) ?: "video",
            tipo = inputData.getString(KEY_TIPO) ?: "publicacion",
            publicado = inputData.getBoolean(KEY_PUBLICADO, true),
            descargable = inputData.getBoolean(KEY_DESCARGABLE, true),
            mostrarComentarios = inputData.getBoolean(KEY_COMENTARIOS, true),
            internacional = inputData.getBoolean(KEY_INTERNACIONAL, false),
            clasificacion = inputData.getString(KEY_CLASIFICACION) ?: "ATP",
            keywordIds = inputData.getIntArray(KEY_KEYWORDS)?.toList().orEmpty(),
            playlistId = inputData.getInt(KEY_PLAYLIST_ID, -1).takeIf { it > 0 },
            videoUriString = inputData.getString(KEY_VIDEO_URI) ?: return Result.failure(),
            videoFileName = inputData.getString(KEY_VIDEO_NAME) ?: "video.mp4",
            videoMimeType = inputData.getString(KEY_VIDEO_MIME) ?: "video/mp4",
            posterUriString = inputData.getString(KEY_POSTER_URI),
            posterFileName = inputData.getString(KEY_POSTER_NAME),
            subtitleUriString = inputData.getString(KEY_SUB_URI),
            subtitleFileName = inputData.getString(KEY_SUB_NAME)
        )

        val api = PictaStudioApp.from(applicationContext).apiClient
        val resolver = applicationContext.contentResolver
        val notifId = id.hashCode()

        runCatching {
            setForeground(createForegroundInfo(notifId, title, "Solicitando credenciales S3...", 0))
        }.onFailure { ex ->
            Log.w(TAG, "setForeground warning: ${ex.javaClass.simpleName}")
        }

        return try {
            // 1. Fetch MinIO presigned policy
            val minioCreds = api.getMinioUploadCredentials()
            setProgressAsync(workDataOfProgress(title, "uploading", 2, "Subiendo video a MinIO..."))
            notificationManager.notify(notifId, buildNotification(title, "Subiendo video a MinIO...", 2))

            // 2. Stream video directly to s3.picta.cu
            val videoKey = api.uploadFileToMinio(
                presigned = minioCreds,
                contentResolver = resolver,
                fileUri = Uri.parse(request.videoUriString),
                fileName = request.videoFileName,
                mimeType = request.videoMimeType,
                onProgress = { pct ->
                    val scaled = 2 + (pct * 78 / 100)
                    setProgressAsync(workDataOfProgress(title, "uploading", scaled, "Subiendo video: $pct%"))
                    notificationManager.notify(
                        notifId,
                        buildNotification(title, "Subiendo video: $pct%", scaled)
                    )
                }
            )

            // 3. Optional subtitle upload
            var subtitleKey: String? = null
            if (!request.subtitleUriString.isNullOrBlank()) {
                setProgressAsync(workDataOfProgress(title, "uploading_sub", 82, "Subiendo subtítulo..."))
                notificationManager.notify(notifId, buildNotification(title, "Subiendo subtítulo...", 82))
                val subCreds = api.getMinioUploadCredentials(subtitleForVideoKey = videoKey)
                subtitleKey = api.uploadFileToMinio(
                    presigned = subCreds,
                    contentResolver = resolver,
                    fileUri = Uri.parse(request.subtitleUriString),
                    fileName = request.subtitleFileName ?: "subtitulo.vtt",
                    mimeType = "text/vtt",
                    onProgress = {}
                )
            }

            // 4. Validate metadata with /v1/publicacion/validar_campos/
            setProgressAsync(workDataOfProgress(title, "validating", 86, "Validando campos en API..."))
            notificationManager.notify(notifId, buildNotification(title, "Validando publicación...", 86))
            api.validatePublicationFields(request, videoKey, subtitleKey)

            // 5. Create publication with reconciliation + retry resilience
            setProgressAsync(workDataOfProgress(title, "creating", 92, "Registrando publicación..."))
            notificationManager.notify(notifId, buildNotification(title, "Registrando publicación...", 92))
            val created = api.createPublication(
                req = request,
                manifestKey = videoKey,
                subtitleKey = subtitleKey,
                contentResolver = resolver,
                onRetry = { attempt ->
                    setProgressAsync(workDataOfProgress(title, "creating", 92, "Verificando / reintentando ($attempt/4)..."))
                }
            )

            // 6. Optional playlist attachment
            var playlistError: String? = null
            request.playlistId?.let { plId ->
                try {
                    api.attachPublicationToPlaylist(created.id, plId)
                } catch (c: CancellationException) {
                    throw c
                } catch (ex: Exception) {
                    Log.w(TAG, "Playlist attach failed: ${ex.message}")
                    playlistError = ex.message ?: "Error al asignar lista"
                }
            }

            // 7. Required Nomad video conversion trigger
            val minioId = created.minioId.ifBlank {
                videoKey.trimEnd('/').split('/').filter { it.isNotBlank() }.let { parts ->
                    if (parts.size >= 2) parts[parts.size - 2] else parts.firstOrNull().orEmpty()
                }
            }
            var conversionError: String? = null
            if (minioId.isNotBlank()) {
                setProgressAsync(workDataOfProgress(title, "converting", 97, "Iniciando conversión Nomad..."))
                notificationManager.notify(notifId, buildNotification(title, "Iniciando conversión...", 97))
                try {
                    api.proxyNomadAction("convert", minioId, request.descargable)
                } catch (c: CancellationException) {
                    throw c
                } catch (ex: Exception) {
                    Log.w(TAG, "Nomad convert trigger failed: ${ex.message}")
                    conversionError = ex.message ?: "Error de conversión Nomad"
                }
            }

            when (
                val decision = UploadOutcomePolicy.evaluatePostUploadStages(
                    publicationId = created.id,
                    playlistRequested = request.playlistId != null,
                    playlistError = playlistError,
                    minioId = minioId,
                    conversionError = conversionError
                )
            ) {
                is UploadCompletionDecision.FullSuccess -> {
                    notificationManager.notify(
                        notifId + 1,
                        NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                            .setContentTitle("Publicado: $title")
                            .setContentText(decision.message)
                            .setAutoCancel(true)
                            .build()
                    )
                    Result.success(
                        Data.Builder()
                            .putString(KEY_NOMBRE, title)
                            .putInt(KEY_OUT_PUB_ID, created.id)
                            .putString(KEY_OUT_PUB_JSON, Json.encodeToString(created))
                            .build()
                    )
                }
                is UploadCompletionDecision.PartialWarning -> {
                    notificationManager.notify(
                        notifId + 1,
                        NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                            .setSmallIcon(android.R.drawable.stat_sys_warning)
                            .setContentTitle("Subido con advertencia: $title")
                            .setContentText(decision.warningMessage)
                            .setAutoCancel(true)
                            .build()
                    )
                    Result.success(
                        Data.Builder()
                            .putString(KEY_NOMBRE, title)
                            .putInt(KEY_OUT_PUB_ID, created.id)
                            .putString(KEY_OUT_PUB_JSON, Json.encodeToString(created))
                            .putString(KEY_OUT_WARNING, decision.warningMessage)
                            .build()
                    )
                }
                is UploadCompletionDecision.StageFailure -> {
                    notificationManager.notify(
                        notifId + 1,
                        NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                            .setSmallIcon(android.R.drawable.stat_notify_error)
                            .setContentTitle("Atención en subida: $title")
                            .setContentText(decision.errorMessage)
                            .setAutoCancel(true)
                            .build()
                    )
                    Result.failure(
                        Data.Builder()
                            .putString(KEY_NOMBRE, title)
                            .putInt(KEY_OUT_PUB_ID, created.id)
                            .putString(KEY_OUT_ERROR, decision.errorMessage)
                            .build()
                    )
                }
            }
        } catch (c: CancellationException) {
            Log.w(TAG, "Upload worker cancelled by user/system.")
            notificationManager.cancel(notifId)
            throw c
        } catch (ex: Exception) {
            Log.w(TAG, "Upload worker failed: ${ex.message}")
            notificationManager.notify(
                notifId + 1,
                NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentTitle("Error al subir: $title")
                    .setContentText(ex.message ?: "Error al subir el video.")
                    .setAutoCancel(true)
                    .build()
            )
            Result.failure(
                Data.Builder()
                    .putString(KEY_NOMBRE, title)
                    .putString(KEY_OUT_ERROR, ex.message ?: "Error al subir el video.")
                    .build()
            )
        } finally {
            cleanupStagedFiles(
                listOfNotNull(
                    request.videoUriString,
                    request.posterUriString,
                    request.subtitleUriString
                )
            )
        }
    }

    private fun cleanupStagedFiles(uriStrings: List<String>) {
        val stagedDir = File(applicationContext.filesDir, STAGED_UPLOADS_DIR)
        uriStrings.forEach { raw ->
            try {
                val parsed = Uri.parse(raw)
                if (parsed.scheme == "file" && !parsed.path.isNullOrBlank()) {
                    val file = File(parsed.path!!)
                    if (file.parentFile?.canonicalPath == stagedDir.canonicalPath && file.exists()) {
                        file.delete()
                    }
                }
            } catch (ex: Exception) {
                Log.w(TAG, "Failed cleaning staged upload file: ${ex.javaClass.simpleName}")
            }
        }
    }

    private fun workDataOfProgress(
        title: String,
        stage: String,
        percent: Int,
        message: String
    ): Data {
        return Data.Builder()
            .putString(KEY_NOMBRE, title)
            .putString(KEY_PROGRESS_STAGE, stage)
            .putInt(KEY_PROGRESS_PCT, percent)
            .putString(KEY_PROGRESS_MSG, message)
            .build()
    }

    private fun ensureNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            applicationContext.getString(R.string.upload_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = applicationContext.getString(R.string.upload_channel_desc)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun buildNotification(title: String, status: String, progress: Int) =
        NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("Subiendo: $title")
            .setContentText(status)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, progress == 0)
            .build()

    private fun createForegroundInfo(notifId: Int, title: String, status: String, progress: Int): ForegroundInfo {
        val notif = buildNotification(title, status, progress)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notifId, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notifId, notif)
        }
    }

    companion object {
        private const val TAG = "VideoUploadWorker"
        private const val CHANNEL_ID = "picta_video_uploads"
        private const val STAGED_UPLOADS_DIR = "pending_uploads"

        const val KEY_NOMBRE = "nombre"
        const val KEY_DESCRIPCION = "descripcion"
        const val KEY_CANAL_ID = "canal_id"
        const val KEY_TIPOLOGIA_ID = "tipologia_id"
        const val KEY_MODELO = "modelo"
        const val KEY_TIPO = "tipo"
        const val KEY_PUBLICADO = "publicado"
        const val KEY_DESCARGABLE = "descargable"
        const val KEY_COMENTARIOS = "mostrar_comentarios"
        const val KEY_INTERNACIONAL = "internacional"
        const val KEY_CLASIFICACION = "clasificacion"
        const val KEY_KEYWORDS = "keywords"
        const val KEY_PLAYLIST_ID = "playlist_id"
        const val KEY_VIDEO_URI = "video_uri"
        const val KEY_VIDEO_NAME = "video_name"
        const val KEY_VIDEO_MIME = "video_mime"
        const val KEY_POSTER_URI = "poster_uri"
        const val KEY_POSTER_NAME = "poster_name"
        const val KEY_SUB_URI = "sub_uri"
        const val KEY_SUB_NAME = "sub_name"

        const val KEY_PROGRESS_STAGE = "stage"
        const val KEY_PROGRESS_PCT = "pct"
        const val KEY_PROGRESS_MSG = "msg"
        const val KEY_OUT_PUB_ID = "pub_id"
        const val KEY_OUT_PUB_JSON = "pub_json"
        const val KEY_OUT_WARNING = "warning"
        const val KEY_OUT_ERROR = "error"

        fun enqueue(context: Context, req: PublicationUploadRequest): UUID {
            val durableReq = ensureDurableUris(context, req)
            val data = Data.Builder()
                .putString(KEY_NOMBRE, durableReq.nombre)
                .putString(KEY_DESCRIPCION, durableReq.descripcion)
                .putInt(KEY_CANAL_ID, durableReq.canalId)
                .putInt(KEY_TIPOLOGIA_ID, durableReq.tipologiaId)
                .putString(KEY_MODELO, durableReq.modelo)
                .putString(KEY_TIPO, durableReq.tipo)
                .putBoolean(KEY_PUBLICADO, durableReq.publicado)
                .putBoolean(KEY_DESCARGABLE, durableReq.descargable)
                .putBoolean(KEY_COMENTARIOS, durableReq.mostrarComentarios)
                .putBoolean(KEY_INTERNACIONAL, durableReq.internacional)
                .putString(KEY_CLASIFICACION, durableReq.clasificacion)
                .putIntArray(KEY_KEYWORDS, durableReq.keywordIds.toIntArray())
                .putInt(KEY_PLAYLIST_ID, durableReq.playlistId ?: -1)
                .putString(KEY_VIDEO_URI, durableReq.videoUriString)
                .putString(KEY_VIDEO_NAME, durableReq.videoFileName)
                .putString(KEY_VIDEO_MIME, durableReq.videoMimeType)
                .putString(KEY_POSTER_URI, durableReq.posterUriString)
                .putString(KEY_POSTER_NAME, durableReq.posterFileName)
                .putString(KEY_SUB_URI, durableReq.subtitleUriString)
                .putString(KEY_SUB_NAME, durableReq.subtitleFileName)
                .build()

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val workRequest = OneTimeWorkRequestBuilder<VideoUploadWorker>()
                .setInputData(data)
                .setConstraints(constraints)
                .addTag("picta_upload")
                .build()

            WorkManager.getInstance(context).enqueue(workRequest)
            return workRequest.id
        }

        private fun ensureDurableUris(
            context: Context,
            req: PublicationUploadRequest
        ): PublicationUploadRequest {
            val persisted = try {
                context.contentResolver.persistedUriPermissions
                    .filter { it.isReadPermission }
                    .map { it.uri }
                    .toSet()
            } catch (ex: Exception) {
                Log.w(TAG, "Unable to query persistedUriPermissions: ${ex.javaClass.simpleName}")
                emptySet()
            }

            fun resolveOrStage(uriString: String?, fallbackName: String): String? {
                if (uriString.isNullOrBlank()) return null
                val parsed = Uri.parse(uriString)
                if (parsed.scheme == "file" || parsed in persisted) {
                    return uriString
                }
                val stagedDir = File(context.filesDir, STAGED_UPLOADS_DIR).apply { mkdirs() }
                val safeName = fallbackName.replace("[^A-Za-z0-9._-]".toRegex(), "_")
                val destFile = File(stagedDir, "${UUID.randomUUID()}_$safeName")
                return try {
                    context.contentResolver.openInputStream(parsed)?.use { input ->
                        destFile.outputStream().use { output ->
                            input.copyTo(output, bufferSize = 64 * 1024)
                        }
                    } ?: return uriString
                    Uri.fromFile(destFile).toString()
                } catch (ex: Exception) {
                    Log.w(TAG, "Unable to stage non-persistable URI: ${ex.javaClass.simpleName}")
                    uriString
                }
            }

            return req.copy(
                videoUriString = resolveOrStage(req.videoUriString, req.videoFileName) ?: req.videoUriString,
                posterUriString = resolveOrStage(req.posterUriString, req.posterFileName ?: "poster.jpg"),
                subtitleUriString = resolveOrStage(req.subtitleUriString, req.subtitleFileName ?: "subtitulo.vtt")
            )
        }
    }
}

