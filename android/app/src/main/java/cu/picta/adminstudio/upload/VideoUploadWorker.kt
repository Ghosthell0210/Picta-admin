package cu.picta.adminstudio.core.network

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import cu.picta.adminstudio.PictaStudioApp
import cu.picta.adminstudio.R
import cu.picta.adminstudio.core.model.PublicationUploadRequest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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

        setForeground(createForegroundInfo(notifId, title, "Solicitando credenciales S3...", 0))

        return try {
            // 1. Fetch MinIO presigned policy
            val minioCreds = api.getMinioUploadCredentials()
            setProgressAsync(workDataOfProgress("uploading", 2, "Subiendo video a MinIO..."))

            // 2. Stream video directly to s3.picta.cu
            val videoKey = api.uploadFileToMinio(
                presigned = minioCreds,
                contentResolver = resolver,
                fileUri = Uri.parse(request.videoUriString),
                fileName = request.videoFileName,
                mimeType = request.videoMimeType,
                onProgress = { pct ->
                    val scaled = 2 + (pct * 78 / 100)
                    setProgressAsync(workDataOfProgress("uploading", scaled, "Subiendo video: $pct%"))
                    notificationManager.notify(
                        notifId,
                        buildNotification(title, "Subiendo video: $pct%", scaled)
                    )
                }
            )

            // 3. Optional subtitle upload
            var subtitleKey: String? = null
            if (!request.subtitleUriString.isNullOrBlank()) {
                setForeground(createForegroundInfo(notifId, title, "Subiendo subtítulo...", 82))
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
            setForeground(createForegroundInfo(notifId, title, "Validando publicación...", 86))
            setProgressAsync(workDataOfProgress("validating", 86, "Validando campos en API..."))
            api.validatePublicationFields(request, videoKey, subtitleKey)

            // 5. Create publication with 500-retry resilience
            setForeground(createForegroundInfo(notifId, title, "Registrando publicación...", 92))
            val created = api.createPublication(
                req = request,
                manifestKey = videoKey,
                subtitleKey = subtitleKey,
                contentResolver = resolver,
                onRetry = { attempt ->
                    setProgressAsync(workDataOfProgress("creating", 92, "Reintentando registro ($attempt/4)..."))
                }
            )

            // 6. Optional playlist attachment
            request.playlistId?.let { plId ->
                runCatching { api.attachPublicationToPlaylist(created.id, plId) }
                    .onFailure { ex -> Log.w(TAG, "Playlist attach failed: ${ex.message}") }
            }

            // 7. Trigger Nomad video conversion
            val minioId = created.minioId.ifBlank {
                videoKey.trimEnd('/').split('/').filter { it.isNotBlank() }.let { parts ->
                    if (parts.size >= 2) parts[parts.size - 2] else parts.firstOrNull().orEmpty()
                }
            }
            if (minioId.isNotBlank()) {
                setForeground(createForegroundInfo(notifId, title, "Iniciando conversión...", 97))
                runCatching { api.proxyNomadAction("convert", minioId, request.descargable) }
                    .onFailure { ex -> Log.w(TAG, "Nomad convert trigger failed: ${ex.message}") }
            }

            notificationManager.notify(
                notifId + 1,
                NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                    .setContentTitle("Publicado: $title")
                    .setContentText("Video subido y enviado a conversión correctamente.")
                    .setAutoCancel(true)
                    .build()
            )

            Result.success(
                Data.Builder()
                    .putInt(KEY_OUT_PUB_ID, created.id)
                    .putString(KEY_OUT_PUB_JSON, Json.encodeToString(created))
                    .build()
            )
        } catch (ex: Exception) {
            Log.w(TAG, "Upload worker failed: ${ex.message}")
            Result.failure(
                Data.Builder()
                    .putString(KEY_OUT_ERROR, ex.message ?: "Error al subir el video.")
                    .build()
            )
        }
    }

    private fun workDataOfProgress(stage: String, percent: Int, message: String): Data {
        return Data.Builder()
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
        const val KEY_OUT_ERROR = "error"

        fun enqueue(context: Context, req: PublicationUploadRequest): java.util.UUID {
            val data = Data.Builder()
                .putString(KEY_NOMBRE, req.nombre)
                .putString(KEY_DESCRIPCION, req.descripcion)
                .putInt(KEY_CANAL_ID, req.canalId)
                .putInt(KEY_TIPOLOGIA_ID, req.tipologiaId)
                .putString(KEY_MODELO, req.modelo)
                .putString(KEY_TIPO, req.tipo)
                .putBoolean(KEY_PUBLICADO, req.publicado)
                .putBoolean(KEY_DESCARGABLE, req.descargable)
                .putBoolean(KEY_COMENTARIOS, req.mostrarComentarios)
                .putBoolean(KEY_INTERNACIONAL, req.internacional)
                .putString(KEY_CLASIFICACION, req.clasificacion)
                .putIntArray(KEY_KEYWORDS, req.keywordIds.toIntArray())
                .putInt(KEY_PLAYLIST_ID, req.playlistId ?: -1)
                .putString(KEY_VIDEO_URI, req.videoUriString)
                .putString(KEY_VIDEO_NAME, req.videoFileName)
                .putString(KEY_VIDEO_MIME, req.videoMimeType)
                .putString(KEY_POSTER_URI, req.posterUriString)
                .putString(KEY_POSTER_NAME, req.posterFileName)
                .putString(KEY_SUB_URI, req.subtitleUriString)
                .putString(KEY_SUB_NAME, req.subtitleFileName)
                .build()

            val workRequest = OneTimeWorkRequestBuilder<VideoUploadWorker>()
                .setInputData(data)
                .addTag("picta_upload")
                .build()

            WorkManager.getInstance(context).enqueue(workRequest)
            return workRequest.id
        }
    }
}
