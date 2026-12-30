package cu.picta.adminstudio.core.network

import android.content.ContentResolver
import android.net.Uri
import android.util.Log
import cu.picta.adminstudio.core.model.AprobacionDto
import cu.picta.adminstudio.core.model.CanalDto
import cu.picta.adminstudio.core.model.ComentarioDto
import cu.picta.adminstudio.core.model.DenunciaDto
import cu.picta.adminstudio.core.model.MinioPresignedResponse
import cu.picta.adminstudio.core.model.OAuthTokenResponse
import cu.picta.adminstudio.core.model.PaginatedResponse
import cu.picta.adminstudio.core.model.PalabraClaveDto
import cu.picta.adminstudio.core.model.PlaylistCanalDto
import cu.picta.adminstudio.core.model.PublicacionDto
import cu.picta.adminstudio.core.model.PublicationUploadRequest
import cu.picta.adminstudio.core.model.SugerenciaDto
import cu.picta.adminstudio.core.model.TipologiaRef
import cu.picta.adminstudio.core.model.UserProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import okio.source
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class PictaApiException(
    val statusCode: Int,
    override val message: String,
    val fieldErrors: Map<String, String> = emptyMap()
) : IOException(message)

class PictaApiClient(
    private val sessionStore: SessionStore,
    private val logWarning: (String) -> Unit = { msg -> Log.w(TAG, msg) }
) {
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .addInterceptor { chain ->
            val original = chain.request()
            val attachAuth = RequestAuthPolicy.shouldAttachBearerToken(original.url)
            val builder = original.newBuilder()
                .header("Accept", "application/json")
            if (attachAuth) {
                val token = sessionStore.getAccessToken()
                if (!token.isNullOrBlank()) {
                    builder.header("Authorization", "Bearer $token")
                }
            }
            val response = chain.proceed(builder.build())
            if (AuthFailurePolicy.shouldClearSession(response.code, attachAuth)) {
                sessionStore.clear()
            }
            response
        }
        .build()

    // --- Authentication ---

    suspend fun login(rawUsername: String, password: String): UserProfile = withContext(Dispatchers.IO) {
        val formattedUser = PictaCrypto.formatUsername(rawUsername)
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("username", formattedUser)
            .addFormDataPart("password", password)
            .addFormDataPart("grant_type", "password")
            .addFormDataPart("client_id", PictaConfig.CLIENT_ID)
            .build()

        val request = Request.Builder()
            .url(PictaConfig.OAUTH_TOKEN_URL)
            .post(body)
            .build()

        val tokenBody = executeText(request)
        val tokenResp = json.decodeFromString<OAuthTokenResponse>(tokenBody)
        sessionStore.saveToken(tokenResp.accessToken, tokenResp.expiresIn)

        val profile = fetchCurrentUser()
        if (!profile.canAccessAdmin()) {
            sessionStore.clear()
            throw PictaApiException(403, "No tienes permisos de administración o canal para acceder.")
        }
        sessionStore.saveUser(profile)
        profile
    }

    suspend fun fetchCurrentUser(): UserProfile = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("${PictaConfig.BASE_V2}/usuario/me2/")
            .get()
            .build()
        val encrypted = executeText(request)
        val decryptedJson = PictaCrypto.decryptUserMe2Payload(encrypted)
        val profile = json.decodeFromString<UserProfile>(decryptedJson)
        sessionStore.saveUser(profile)
        profile
    }

    // --- Dashboard ---

    suspend fun getDashboardSummary(): JsonObject = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("${PictaConfig.BASE_V2}/resumen/datos/")
            .get()
            .build()
        val raw = executeWithRetry(request)
        val root = json.parseToJsonElement(raw).jsonObject
        val results = root["results"] as? JsonArray
        results?.firstOrNull()?.jsonObject ?: root
    }

    // --- Publications (Videos) ---

    suspend fun getPublications(
        page: Int = 1,
        pageSize: Int = 15,
        filterTab: String = "all",
        searchQuery: String = ""
    ): PaginatedResponse<PublicacionDto> = withContext(Dispatchers.IO) {
        val urlBuilder = "${PictaConfig.BASE_V2}/publicacion/".toHttpUrl().newBuilder()
            .addQueryParameter("ordering", "-fecha_creacion")
            .addQueryParameter("page", page.toString())
            .addQueryParameter("page_size", pageSize.toString())

        when (filterTab) {
            "convertida" -> urlBuilder.addQueryParameter("convertido", "false")
            "lista" -> {
                urlBuilder.addQueryParameter("convertido", "true")
                urlBuilder.addQueryParameter("publicado", "false")
            }
            "publicado" -> {
                urlBuilder.addQueryParameter("convertido", "true")
                urlBuilder.addQueryParameter("publicado", "true")
            }
        }
        if (searchQuery.isNotBlank()) {
            urlBuilder.addQueryParameter("nombre__contains", "${searchQuery.trim()}*")
        }

        val request = Request.Builder().url(urlBuilder.build()).get().build()
        val raw = executeWithRetry(request)
        json.decodeFromString(raw)
    }

    suspend fun getPublicationsByUrl(pageUrl: okhttp3.HttpUrl): PaginatedResponse<PublicacionDto> =
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(pageUrl).get().build()
            val raw = executeWithRetry(request)
            json.decodeFromString(raw)
        }

    suspend fun togglePublished(pub: PublicacionDto): PublicacionDto = withContext(Dispatchers.IO) {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("publicado", (!pub.publicado).toString())
            .addFormDataPart("tipo", pub.tipo)
        val tipologiaId = pub.categoria?.tipologia?.id
        if (pub.tipo != "publicacion_en_vivo" && tipologiaId != null) {
            form.addFormDataPart("tipologia", tipologiaId.toString())
        }
        val request = Request.Builder()
            .url("${PictaConfig.BASE_V1}/publicacion/${pub.id}/")
            .patch(form.build())
            .build()
        val raw = executeText(request)
        json.decodeFromString(raw)
    }

    suspend fun patchPublicationFlags(
        pub: PublicacionDto,
        internacional: Boolean? = null,
        descargable: Boolean? = null,
        convertido: Boolean? = null,
        nombre: String? = null,
        descripcion: String? = null
    ): PublicacionDto = withContext(Dispatchers.IO) {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("tipo", pub.tipo)
        pub.categoria?.tipologia?.id?.let { form.addFormDataPart("tipologia", it.toString()) }
        internacional?.let { form.addFormDataPart("internacional", it.toString()) }
        descargable?.let { form.addFormDataPart("descargable", it.toString()) }
        convertido?.let { form.addFormDataPart("convertido", it.toString()) }
        nombre?.let { form.addFormDataPart("nombre", it) }
        descripcion?.let { form.addFormDataPart("descripcion", it) }

        val request = Request.Builder()
            .url("${PictaConfig.BASE_V1}/publicacion/${pub.id}/")
            .patch(form.build())
            .build()
        val raw = executeText(request)
        json.decodeFromString(raw)
    }

    suspend fun destacarPublication(pubId: Int, destacar: Boolean) = withContext(Dispatchers.IO) {
        val body = """{"destacar":$destacar}""".toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url("${PictaConfig.BASE_V1}/publicacion/$pubId/destacar/")
            .post(body)
            .build()
        executeText(request)
    }

    suspend fun deletePublication(pubId: Int) = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("${PictaConfig.BASE_V1}/publicacion/$pubId/")
            .delete()
            .build()
        executeText(request)
    }

    suspend fun proxyNomadAction(action: String, minioId: String, descargable: Boolean? = null) =
        withContext(Dispatchers.IO) {
            val form = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("action", action)
                .addFormDataPart("minio_id", minioId)
            descargable?.let { form.addFormDataPart("descargable", it.toString()) }
            val request = Request.Builder()
                .url("${PictaConfig.BASE_V2}/publicacion/proxy_nomad/")
                .post(form.build())
                .build()
            executeText(request)
        }

    // --- Direct MinIO Upload & Publication Creation ---

    suspend fun getMinioUploadCredentials(subtitleForVideoKey: String? = null): MinioPresignedResponse =
        withContext(Dispatchers.IO) {
            val urlBuilder = "${PictaConfig.BASE_V2}/publicacion/devolver_url_minio/".toHttpUrl().newBuilder()
            if (!subtitleForVideoKey.isNullOrBlank()) {
                urlBuilder.addQueryParameter("url_minio_pub", subtitleForVideoKey)
            }
            val request = Request.Builder().url(urlBuilder.build()).get().build()
            val raw = executeWithRetry(request)
            json.decodeFromString(raw)
        }

    suspend fun uploadFileToMinio(
        presigned: MinioPresignedResponse,
        contentResolver: ContentResolver,
        fileUri: Uri,
        fileName: String,
        mimeType: String,
        onProgress: (Int) -> Unit
    ): String = withContext(Dispatchers.IO) {
        if (presigned.urlMinio.size < 2) {
            throw PictaApiException(500, "Respuesta inválida de MinIO al solicitar URL de subida.")
        }
        val rawUploadUrl = presigned.urlMinio[0].jsonPrimitive.content
        val validatedUploadUrl = UploadDestinationValidator.validatePresignedUploadUrl(rawUploadUrl)
        val fields = presigned.urlMinio[1].jsonObject
        val key = fields["key"]?.jsonPrimitive?.content
            ?: throw PictaApiException(500, "MinIO no devolvió la clave de destino.")

        val formBuilder = MultipartBody.Builder().setType(MultipartBody.FORM)
        val orderedKeys = listOf(
            "bucket", "key", "Content-Type", "policy",
            "x-amz-algorithm", "x-amz-credential", "x-amz-date", "x-amz-signature"
        )
        orderedKeys.forEach { fieldKey ->
            fields[fieldKey]?.jsonPrimitive?.content?.let { value ->
                formBuilder.addFormDataPart(fieldKey, value)
            }
        }
        // Include any extra fields returned by MinIO
        fields.entries.forEach { (k, v) ->
            if (k !in orderedKeys) {
                runCatching { v.jsonPrimitive.content }.getOrNull()?.let { value ->
                    formBuilder.addFormDataPart(k, value)
                }
            }
        }

        val streamingBody = ContentUriRequestBody(
            contentResolver = contentResolver,
            uri = fileUri,
            contentType = mimeType.toMediaType(),
            onProgress = onProgress
        )
        formBuilder.addFormDataPart("file", fileName, streamingBody)

        val request = Request.Builder()
            .url(validatedUploadUrl)
            .post(formBuilder.build())
            .build()

        executeText(request)
        key
    }

    suspend fun validatePublicationFields(
        req: PublicationUploadRequest,
        manifestKey: String,
        subtitleKey: String?
    ) = withContext(Dispatchers.IO) {
        val form = buildPublicationMultipart(
            req = req,
            manifestKey = manifestKey,
            subtitleKey = subtitleKey,
            contentResolver = null
        )
        val request = Request.Builder()
            .url("${PictaConfig.BASE_V1}/publicacion/validar_campos/")
            .post(form)
            .build()
        executeText(request)
    }

    suspend fun createPublication(
        req: PublicationUploadRequest,
        manifestKey: String,
        subtitleKey: String?,
        contentResolver: ContentResolver,
        onRetry: (Int) -> Unit = {}
    ): PublicacionDto = withContext(Dispatchers.IO) {
        val body = buildPublicationMultipart(req, manifestKey, subtitleKey, contentResolver)
        val request = Request.Builder()
            .url("${PictaConfig.BASE_V1}/publicacion/")
            .post(body)
            .build()
        try {
            val raw = executeText(request)
            return@withContext json.decodeFromString<PublicacionDto>(raw)
        } catch (ex: PictaApiException) {
            if (ex.statusCode != 500) throw ex
        } catch (_: IOException) {
            // Ambiguous network/timeout outcome: fall through to reconciliation without re-POSTing.
        }

        onRetry(1)
        when (val outcome = reconcileExistingPublication(req.canalId, manifestKey)) {
            is ReconciliationOutcome.Matched -> return@withContext outcome.publication
            is ReconciliationOutcome.Ambiguous -> throw PictaApiException(
                statusCode = 409,
                message = "Se detectaron ${outcome.matchCount} publicaciones con el mismo archivo ($manifestKey). Verifica 'Mis videos' antes de reintentar para evitar duplicados."
            )
            ReconciliationOutcome.NotFound -> throw PictaApiException(
                statusCode = 500,
                message = "El video ya fue subido a MinIO ($manifestKey), pero el registro devolvió error/timeout y no pudo confirmarse en el servidor. Revisa 'Mis videos' antes de reintentar para evitar duplicados."
            )
            is ReconciliationOutcome.Incomplete -> throw PictaApiException(
                statusCode = 502,
                message = "El video ya fue subido a MinIO ($manifestKey), pero se consultaron ${outcome.pagesChecked} páginas sin hallar confirmación y quedan más páginas por revisar. Verifica 'Mis videos' antes de reintentar."
            )
            is ReconciliationOutcome.LookupFailed -> throw PictaApiException(
                statusCode = 502,
                message = "El video ya fue subido a MinIO ($manifestKey), pero no pudo verificarse su estado en el catálogo (${outcome.reason}). Revisa 'Mis videos' antes de reintentar."
            )
        }
    }

    internal suspend fun reconcileExistingPublication(
        canalId: Int,
        manifestKey: String,
        maxPages: Int = 10,
        fetchInitialPage: suspend () -> PaginatedResponse<PublicacionDto> = {
            getPublications(page = 1, pageSize = 25, filterTab = "all", searchQuery = "")
        },
        fetchNextPage: suspend (String) -> PaginatedResponse<PublicacionDto> = { nextUrl ->
            val validated = PaginationNextUrlValidator.validateNextPageUrl(nextUrl)
            getPublicationsByUrl(validated)
        }
    ): ReconciliationOutcome {
        require(maxPages >= 1) { "maxPages must be at least 1" }
        return try {
            val collected = mutableListOf<PublicacionDto>()
            var resp = fetchInitialPage()
            var pagesChecked = 1
            collected += resp.results

            val firstOutcome = PublicationReconciler.reconcile(
                candidates = collected,
                expectedManifestKey = manifestKey,
                canalId = canalId
            )
            if (firstOutcome !is ReconciliationOutcome.NotFound) {
                return firstOutcome
            }

            while (!resp.next.isNullOrBlank()) {
                if (pagesChecked >= maxPages) {
                    return ReconciliationOutcome.Incomplete(pagesChecked)
                }
                val nextUrl = resp.next!!
                resp = fetchNextPage(nextUrl)
                pagesChecked += 1
                collected += resp.results
                val outcome = PublicationReconciler.reconcile(
                    candidates = collected,
                    expectedManifestKey = manifestKey,
                    canalId = canalId
                )
                if (outcome !is ReconciliationOutcome.NotFound) {
                    return outcome
                }
            }
            ReconciliationOutcome.NotFound
        } catch (c: CancellationException) {
            throw c
        } catch (ex: Exception) {
            logWarning("Publication reconciliation lookup failed: ${ex.javaClass.simpleName}")
            ReconciliationOutcome.LookupFailed(ex.javaClass.simpleName)
        }
    }

    suspend fun attachPublicationToPlaylist(publicationId: Int, playlistId: Int) =
        withContext(Dispatchers.IO) {
            val form = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("publicacion", publicationId.toString())
                .addFormDataPart("li_rep_canal", playlistId.toString())
                .build()
            val request = Request.Builder()
                .url("${PictaConfig.BASE_V1}/li_re_ca_pub/")
                .post(form)
                .build()
            executeText(request)
        }

    private fun buildPublicationMultipart(
        req: PublicationUploadRequest,
        manifestKey: String,
        subtitleKey: String?,
        contentResolver: ContentResolver?
    ): MultipartBody {
        val builder = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("nombre", req.nombre)
            .addFormDataPart("descripcion", req.descripcion)
            .addFormDataPart("canal", req.canalId.toString())
            .addFormDataPart("tipologia", req.tipologiaId.toString())
            .addFormDataPart("tipo", req.tipo)
            .addFormDataPart("url_manifiesto", manifestKey)
            .addFormDataPart("publicado", req.publicado.toString())
            .addFormDataPart("descargable", req.descargable.toString())
            .addFormDataPart("mostrar_comentarios", req.mostrarComentarios.toString())
            .addFormDataPart("mostrar_chat", req.mostrarChat.toString())
            .addFormDataPart("internacional", req.internacional.toString())
            .addFormDataPart("es_exclusivo", req.esExclusivo.toString())
            .addFormDataPart("clasificacion", req.clasificacion)

        if (!subtitleKey.isNullOrBlank()) {
            builder.addFormDataPart("url_subtitulo", subtitleKey)
        }
        if (req.keywordIds.isNotEmpty()) {
            builder.addFormDataPart("palabraClave", req.keywordIds.joinToString(","))
        }
        if (contentResolver != null && !req.posterUriString.isNullOrBlank()) {
            val posterUri = Uri.parse(req.posterUriString)
            val posterBody = ContentUriRequestBody(
                contentResolver = contentResolver,
                uri = posterUri,
                contentType = "image/*".toMediaType(),
                onProgress = {}
            )
            builder.addFormDataPart(
                "url_imagen",
                req.posterFileName ?: "poster.jpg",
                posterBody
            )
        }
        return builder.build()
    }

    // --- Catalogs ---

    suspend fun getCanales(query: String = ""): List<CanalDto> = withContext(Dispatchers.IO) {
        val url = "${PictaConfig.BASE_V2}/canal/".toHttpUrl().newBuilder()
            .addQueryParameter("page_size", "50")
            .addQueryParameter("ordering", "nombre")
            .apply { if (query.isNotBlank()) addQueryParameter("nombre__contains", query) }
            .build()
        val raw = executeWithRetry(Request.Builder().url(url).get().build())
        json.decodeFromString<PaginatedResponse<CanalDto>>(raw).results
    }

    suspend fun getTipologias(): List<TipologiaRef> = withContext(Dispatchers.IO) {
        val url = "${PictaConfig.BASE_V1}/tipologia/".toHttpUrl().newBuilder()
            .addQueryParameter("page_size", "100")
            .build()
        val raw = executeWithRetry(Request.Builder().url(url).get().build())
        val element = json.parseToJsonElement(raw)
        if (element is JsonArray) {
            json.decodeFromString(raw)
        } else {
            json.decodeFromString<PaginatedResponse<TipologiaRef>>(raw).results
        }
    }

    suspend fun getKeywords(query: String = ""): List<PalabraClaveDto> = withContext(Dispatchers.IO) {
        val url = "${PictaConfig.BASE_V2}/palabra_clave/".toHttpUrl().newBuilder()
            .addQueryParameter("page_size", "25")
            .apply { if (query.isNotBlank()) addQueryParameter("palabra__contains", query) }
            .build()
        val raw = executeWithRetry(Request.Builder().url(url).get().build())
        json.decodeFromString<PaginatedResponse<PalabraClaveDto>>(raw).results
    }

    suspend fun getChannelPlaylists(canalId: Int? = null): List<PlaylistCanalDto> =
        withContext(Dispatchers.IO) {
            val url = "${PictaConfig.BASE_V2}/lista_reproduccion_canal/".toHttpUrl().newBuilder()
                .addQueryParameter("page_size", "50")
                .apply { canalId?.let { addQueryParameter("canal", it.toString()) } }
                .build()
            val raw = executeWithRetry(Request.Builder().url(url).get().build())
            json.decodeFromString<PaginatedResponse<PlaylistCanalDto>>(raw).results
        }

    // --- Moderation: Comments, Denuncias, Approvals, Suggestions ---

    suspend fun getComments(page: Int = 1, publicado: Boolean? = null): PaginatedResponse<ComentarioDto> =
        withContext(Dispatchers.IO) {
            val url = "${PictaConfig.BASE_V2}/comentario/".toHttpUrl().newBuilder()
                .addQueryParameter("page", page.toString())
                .addQueryParameter("page_size", "15")
                .apply { publicado?.let { addQueryParameter("publicado", it.toString()) } }
                .build()
            val raw = executeWithRetry(Request.Builder().url(url).get().build())
            json.decodeFromString(raw)
        }

    suspend fun toggleCommentPublicado(commentId: Int, publicado: Boolean) = withContext(Dispatchers.IO) {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("publicado", publicado.toString())
            .build()
        val request = Request.Builder()
            .url("${PictaConfig.BASE_V1}/comentario/$commentId/")
            .patch(form)
            .build()
        executeText(request)
    }

    suspend fun replyComment(publicacionId: Int, text: String) = withContext(Dispatchers.IO) {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("publicacion", publicacionId.toString())
            .addFormDataPart("texto", text)
            .build()
        val request = Request.Builder()
            .url("${PictaConfig.BASE_V1}/comentario/")
            .post(form)
            .build()
        executeText(request)
    }

    suspend fun deleteComment(commentId: Int) = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("${PictaConfig.BASE_V1}/comentario/$commentId/")
            .delete()
            .build()
        executeText(request)
    }

    suspend fun getDenuncias(page: Int = 1): PaginatedResponse<DenunciaDto> =
        withContext(Dispatchers.IO) {
            val url = "${PictaConfig.BASE_V2}/denuncia/".toHttpUrl().newBuilder()
                .addQueryParameter("page", page.toString())
                .addQueryParameter("page_size", "15")
                .build()
            val raw = executeWithRetry(Request.Builder().url(url).get().build())
            json.decodeFromString(raw)
        }

    suspend fun updateDenunciaState(denunciaId: Int, newState: String) = withContext(Dispatchers.IO) {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("denuncia", denunciaId.toString())
            .addFormDataPart("estado", newState)
            .build()
        val request = Request.Builder()
            .url("${PictaConfig.BASE_V1}/estado_denuncia/")
            .post(form)
            .build()
        executeText(request)
    }

    suspend fun deleteDenuncia(denunciaId: Int) = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("${PictaConfig.BASE_V1}/denuncia/$denunciaId/")
            .delete()
            .build()
        executeText(request)
    }

    suspend fun getApprovals(page: Int = 1): PaginatedResponse<AprobacionDto> =
        withContext(Dispatchers.IO) {
            val url = "${PictaConfig.BASE_V2}/aprobacion_solicitud/".toHttpUrl().newBuilder()
                .addQueryParameter("page", page.toString())
                .addQueryParameter("page_size", "15")
                .build()
            val raw = executeWithRetry(Request.Builder().url(url).get().build())
            json.decodeFromString(raw)
        }

    suspend fun updateApprovalState(id: Int, estado: String) = withContext(Dispatchers.IO) {
        val body = """{"estado":"$estado"}""".toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url("${PictaConfig.BASE_V2}/aprobacion_solicitud/$id/")
            .patch(body)
            .build()
        executeText(request)
    }

    suspend fun getSugerencias(page: Int = 1): PaginatedResponse<SugerenciaDto> =
        withContext(Dispatchers.IO) {
            val url = "${PictaConfig.BASE_V3}/sugerencia_contenido/".toHttpUrl().newBuilder()
                .addQueryParameter("page", page.toString())
                .addQueryParameter("page_size", "15")
                .build()
            val raw = executeWithRetry(Request.Builder().url(url).get().build())
            json.decodeFromString(raw)
        }

    // --- Generic Explorer for ALL Remaining Role-Based Modules ---

    suspend fun fetchModuleRecords(endpointUrl: String, page: Int = 1): Pair<Int, List<JsonObject>> =
        withContext(Dispatchers.IO) {
            val url = endpointUrl.toHttpUrl().newBuilder()
                .setQueryParameter("page", page.toString())
                .setQueryParameter("page_size", "20")
                .build()
            val raw = executeWithRetry(Request.Builder().url(url).get().build())
            val parsed = json.parseToJsonElement(raw)
            if (parsed is JsonArray) {
                val list = parsed.mapNotNull { it as? JsonObject }
                list.size to list
            } else {
                val obj = parsed.jsonObject
                val count = obj["count"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
                val results = (obj["results"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
                count to results
            }
        }

    // --- Execution & Error Helpers ---

    private suspend fun executeWithRetry(request: Request, maxRetries: Int = 2): String {
        var lastEx: Exception? = null
        for (attempt in 0..maxRetries) {
            if (attempt > 0) delay(400L * attempt)
            try {
                return executeText(request)
            } catch (ex: PictaApiException) {
                lastEx = ex
                if (ex.statusCode !in setOf(500, 502, 503, 504)) throw ex
            } catch (ex: IOException) {
                lastEx = ex
            }
        }
        throw lastEx ?: PictaApiException(500, "Error de comunicación con Picta.")
    }

    private suspend fun executeText(request: Request): String =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation {
                call.cancel()
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { resp ->
                        val bodyStr = try {
                            resp.body?.string().orEmpty()
                        } catch (ex: IOException) {
                            if (continuation.isActive) continuation.resumeWithException(ex)
                            return
                        }
                        if (!resp.isSuccessful) {
                            val (msg, fields) = parseErrorBody(resp.code, bodyStr)
                            Log.w(TAG, "HTTP ${resp.code} on ${request.url.encodedPath}: $msg")
                            if (continuation.isActive) {
                                continuation.resumeWithException(PictaApiException(resp.code, msg, fields))
                            }
                            return
                        }
                        if (continuation.isActive) {
                            continuation.resume(bodyStr)
                        }
                    }
                }
            })
        }

    private fun parseErrorBody(code: Int, raw: String): Pair<String, Map<String, String>> {
        if (raw.isBlank()) {
            val fallback = when (code) {
                400 -> "Datos inválidos o credenciales incorrectas."
                401 -> "Sesión expirada o token inválido. Inicia sesión nuevamente."
                403 -> "No tienes permisos suficientes para esta acción (HTTP 403)."
                413 -> "Archivo demasiado grande para el servidor."
                502, 503, 504 -> "Servidor de Picta temporalmente saturado ($code)."
                else -> "Error HTTP $code al comunicarse con la API."
            }
            return fallback to emptyMap()
        }
        return try {
            val element: JsonElement = json.parseToJsonElement(raw)
            if (element is JsonObject) {
                val fields = mutableMapOf<String, String>()
                element.entries.forEach { (k, v) ->
                    val text = when (v) {
                        is JsonArray -> v.joinToString("; ") { it.jsonPrimitive.content }
                        else -> runCatching { v.jsonPrimitive.content }.getOrElse { v.toString() }
                    }
                    fields[k] = text
                }
                val primary = fields["error"]
                    ?: fields["detail"]
                    ?: fields["non_field_errors"]
                    ?: fields["error_description"]
                    ?: fields.entries.firstOrNull()?.let { "${it.key}: ${it.value}" }
                    ?: "Error HTTP $code"
                primary to fields
            } else {
                "Error HTTP $code" to emptyMap()
            }
        } catch (ex: Exception) {
            Log.w(TAG, "Failed parsing JSON error body (${ex.javaClass.simpleName})")
            "Error HTTP $code" to emptyMap()
        }
    }

    private class ContentUriRequestBody(
        private val contentResolver: ContentResolver,
        private val uri: Uri,
        private val contentType: okhttp3.MediaType,
        private val onProgress: (Int) -> Unit
    ) : RequestBody() {
        override fun contentType() = contentType

        override fun contentLength(): Long {
            return try {
                contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
            } catch (ex: Exception) {
                Log.w(TAG, "Could not resolve content length: ${ex.javaClass.simpleName}")
                -1L
            }
        }

        override fun writeTo(sink: BufferedSink) {
            val total = contentLength()
            contentResolver.openInputStream(uri)?.source()?.use { source ->
                var uploaded = 0L
                var lastPct = -1
                val buffer = okio.Buffer()
                while (true) {
                    val read = source.read(buffer, 64 * 1024L)
                    if (read == -1L) break
                    sink.write(buffer, read)
                    uploaded += read
                    if (total > 0L) {
                        val pct = ((uploaded * 100L) / total).toInt().coerceIn(0, 100)
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress(pct)
                        }
                    }
                }
                sink.flush()
            } ?: throw IOException("No se pudo abrir el archivo seleccionado.")
        }
    }

    companion object {
        private const val TAG = "PictaApiClient"
    }
}
