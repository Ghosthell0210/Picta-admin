package cu.picta.adminstudio

import cu.picta.adminstudio.core.model.CanalDto
import cu.picta.adminstudio.core.model.PaginatedResponse
import cu.picta.adminstudio.core.model.PublicacionDto
import cu.picta.adminstudio.core.model.PublicationUploadRequest
import cu.picta.adminstudio.core.model.UserGroup
import cu.picta.adminstudio.core.model.UserProfile
import cu.picta.adminstudio.core.network.AuthFailurePolicy
import cu.picta.adminstudio.core.network.InMemorySessionKeyValueStore
import cu.picta.adminstudio.core.network.PictaApiClient
import cu.picta.adminstudio.core.network.PictaApiException
import cu.picta.adminstudio.core.network.PublicationReconciler
import cu.picta.adminstudio.core.network.ReconciliationOutcome
import cu.picta.adminstudio.core.network.RequestAuthPolicy
import cu.picta.adminstudio.core.network.SessionStorageInitResult
import cu.picta.adminstudio.core.network.SessionStorageStatus
import cu.picta.adminstudio.core.network.SessionStore
import cu.picta.adminstudio.core.network.StorageFailureKind
import cu.picta.adminstudio.core.network.UploadDestinationValidator
import cu.picta.adminstudio.upload.StagingUriAdapter
import cu.picta.adminstudio.upload.UploadCompletionDecision
import cu.picta.adminstudio.upload.UploadOutcomePolicy
import cu.picta.adminstudio.upload.UploadUriStager
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException

class SessionAndUploadPolicyTest {

    @Test
    fun sessionStore_classifiesCorruptionSeparatelyFromTransientErrorsAndRecoversSafely() {
        assertEquals(
            StorageFailureKind.CORRUPTED_KEY_OR_CIPHERTEXT,
            SessionStore.classifyStorageException(AEADBadTagException("bad tag"))
        )
        assertEquals(
            StorageFailureKind.CORRUPTED_KEY_OR_CIPHERTEXT,
            SessionStore.classifyStorageException(RuntimeException("wrap", UnrecoverableKeyException("gone")))
        )
        assertEquals(
            StorageFailureKind.TRANSIENT_OR_UNAVAILABLE,
            SessionStore.classifyStorageException(IllegalStateException("binder busy"))
        )

        // Case 1: Confirmed AEAD/keystore corruption -> wipes once and recovers
        var corruptedWipes = 0
        var attempts = 0
        val recovered = SessionStore.initializeWithRecovery(
            openEncrypted = {
                attempts += 1
                if (attempts == 1) throw AEADBadTagException("Corrupted AEAD key")
                InMemorySessionKeyValueStore()
            },
            wipeCorruptedEncryptedState = { corruptedWipes += 1 },
            onRecoveryWarning = {}
        )
        assertEquals(1, corruptedWipes)
        assertEquals(SessionStorageStatus.RECOVERED_ENCRYPTED, recovered.status)
        assertNotNull(recovered.notice)

        // Case 2: Transient / platform failure -> does NOT wipe disk prefs, falls back to memory-only
        var transientWipes = 0
        val transientFallback = SessionStore.initializeWithRecovery(
            openEncrypted = { throw IllegalStateException("Keystore daemon unavailable") },
            wipeCorruptedEncryptedState = { transientWipes += 1 },
            onRecoveryWarning = {}
        )
        assertEquals(0, transientWipes)
        assertEquals(SessionStorageStatus.MEMORY_ONLY_NO_PERSISTENCE, transientFallback.status)
        assertTrue(transientFallback.store is InMemorySessionKeyValueStore)
        assertNotNull(transientFallback.notice)
    }

    @Test
    fun sessionStore_tokenExpiryRestartAndProfileConsistency() {
        var nowMs = 1_000_000L
        val backing = InMemorySessionKeyValueStore()
        val session = SessionStore(
            initResult = SessionStorageInitResult(backing, SessionStorageStatus.MEMORY_ONLY_NO_PERSISTENCE),
            clockMs = { nowMs }
        )
        val profile = UserProfile(
            id = 5,
            username = "editor",
            groups = listOf(UserGroup(2, "Jefe de canal"))
        )

        // Profile cannot be saved without an active token
        session.saveUser(profile)
        assertNull(session.user.value)

        session.saveToken("tok_abc", expiresInSeconds = 60L)
        session.saveUser(profile)
        assertEquals("tok_abc", session.getAccessToken())
        assertEquals(60L, session.getRemainingSeconds())
        assertNotNull(session.user.value)

        // Simulated process restart in memory-only mode: fresh in-memory store has empty consistent state
        val restarted = SessionStore(
            initResult = SessionStorageInitResult(
                InMemorySessionKeyValueStore(),
                SessionStorageStatus.MEMORY_ONLY_NO_PERSISTENCE,
                notice = "memory-only"
            ),
            clockMs = { nowMs }
        )
        assertNull(restarted.getAccessToken())
        assertNull(restarted.user.value)
        assertEquals(0L, restarted.expiresAtMs.value)

        // Advance time past expiry on first store -> clears both token and user
        nowMs += 61_000L
        assertNull(session.getAccessToken())
        assertNull(session.user.value)
        assertEquals(0L, session.expiresAtMs.value)
    }

    @Test
    fun authFailurePolicy_clearsSessionOnlyOnAuthenticatedApi401AndNot403() {
        assertTrue(AuthFailurePolicy.shouldClearSession(statusCode = 401, isAuthenticatedPictaApiCall = true))
        assertFalse(AuthFailurePolicy.shouldClearSession(statusCode = 403, isAuthenticatedPictaApiCall = true))
        assertFalse(AuthFailurePolicy.shouldClearSession(statusCode = 401, isAuthenticatedPictaApiCall = false))
        assertFalse(AuthFailurePolicy.shouldClearSession(statusCode = 500, isAuthenticatedPictaApiCall = true))
    }

    @Test
    fun requestAuthPolicy_attachesBearerOnlyToPictaApiAndNeverToStorageOrTokenUrl() {
        assertTrue(RequestAuthPolicy.shouldAttachBearerToken("https://api.picta.cu/v2/publicacion/".toHttpUrl()))
        assertFalse(RequestAuthPolicy.shouldAttachBearerToken("https://api.picta.cu:8443/v2/publicacion/".toHttpUrl()))
        assertFalse(RequestAuthPolicy.shouldAttachBearerToken("https://api.picta.cu/o/token/".toHttpUrl()))
        assertFalse(RequestAuthPolicy.shouldAttachBearerToken("https://s3.picta.cu/picta/".toHttpUrl()))
        assertFalse(RequestAuthPolicy.shouldAttachBearerToken("https://videos.picta.cu/a/manifest.mpd".toHttpUrl()))
        assertFalse(RequestAuthPolicy.shouldAttachBearerToken("http://api.picta.cu/v2/publicacion/".toHttpUrl()))
        assertFalse(RequestAuthPolicy.shouldAttachBearerToken("https://attacker.example/v2/publicacion/".toHttpUrl()))
    }

    @Test
    fun uploadDestinationValidator_requiresExactDocumentedHostAndHttps() {
        val valid = UploadDestinationValidator.validatePresignedUploadUrl("https://s3.picta.cu/picta/")
        assertEquals("s3.picta.cu", valid.host)

        assertThrows(PictaApiException::class.java) {
            UploadDestinationValidator.validatePresignedUploadUrl("https://evil.s3.picta.cu/picta/")
        }
        assertThrows(PictaApiException::class.java) {
            UploadDestinationValidator.validatePresignedUploadUrl("http://s3.picta.cu/picta/")
        }
        assertThrows(PictaApiException::class.java) {
            UploadDestinationValidator.validatePresignedUploadUrl("https://evil.example.com/upload")
        }
        assertThrows(PictaApiException::class.java) {
            UploadDestinationValidator.validatePresignedUploadUrl("https://user:secret@s3.picta.cu/picta/")
        }
        assertThrows(PictaApiException::class.java) {
            UploadDestinationValidator.validatePresignedUploadUrl("not-a-url")
        }
    }

    @Test
    fun publicationReconciler_enforcesExactNormalizedKeyAndConfirmedChannel() {
        val candidates = listOf(
            // Partial key prefix collision ("uuid-99" contains "uuid-9")
            PublicacionDto(
                id = 100,
                nombre = "Collision",
                canal = CanalDto(id = 4, nombre = "Canal 4"),
                urlManifiesto = "https://s3.picta.cu/picta/uuid-99/video.mp4"
            ),
            // Missing canal ID
            PublicacionDto(
                id = 101,
                nombre = "Sin Canal",
                canal = null,
                urlManifiesto = "https://s3.picta.cu/picta/uuid-9/video.mp4"
            ),
            // Wrong channel ID
            PublicacionDto(
                id = 102,
                nombre = "Otro Canal",
                canal = CanalDto(id = 9, nombre = "Canal 9"),
                urlManifiesto = "https://s3.picta.cu/picta/uuid-9/video.mp4"
            ),
            // Exact match
            PublicacionDto(
                id = 202,
                nombre = "Exacto",
                canal = CanalDto(id = 4, nombre = "Canal 4"),
                urlManifiesto = "https://s3.picta.cu/picta/uuid-9/video.mp4"
            )
        )

        val matched = PublicationReconciler.reconcile(
            candidates = candidates,
            expectedManifestKey = "uuid-9/video.mp4",
            canalId = 4
        )
        assertTrue(matched is ReconciliationOutcome.Matched)
        assertEquals(202, (matched as ReconciliationOutcome.Matched).publication.id)

        // Missing channel-only candidate does not match
        val missingCanalOnly = PublicationReconciler.reconcile(
            candidates = listOf(candidates[1]),
            expectedManifestKey = "uuid-9/video.mp4",
            canalId = 4
        )
        assertEquals(ReconciliationOutcome.NotFound, missingCanalOnly)

        // Duplicate exact matches -> Ambiguous
        val ambiguous = PublicationReconciler.reconcile(
            candidates = listOf(candidates[3], candidates[3].copy(id = 203)),
            expectedManifestKey = "uuid-9/video.mp4",
            canalId = 4
        )
        assertEquals(ReconciliationOutcome.Ambiguous(2), ambiguous)
    }

    @Test
    fun paginationNextUrlValidator_allowsOnlyHttpsPictaApiHostPort443AndPublicationPath() {
        val rawValid = "https://api.picta.cu/v2/publicacion/?ordering=-fecha_creacion&page=3&page_size=25"
        val ok = cu.picta.adminstudio.core.network.PaginationNextUrlValidator.validateNextPageUrl(rawValid)
        assertEquals("api.picta.cu", ok.host)
        assertEquals(443, ok.port)
        assertEquals("/v2/publicacion/", ok.encodedPath)
        assertEquals("-fecha_creacion", ok.queryParameter("ordering"))
        assertEquals("3", ok.queryParameter("page"))
        assertEquals("25", ok.queryParameter("page_size"))

        val explicit443 = cu.picta.adminstudio.core.network.PaginationNextUrlValidator.validateNextPageUrl(
            "https://api.picta.cu:443/v2/publicacion/?page=2"
        )
        assertEquals(443, explicit443.port)
        assertEquals("2", explicit443.queryParameter("page"))

        assertThrows(PictaApiException::class.java) {
            cu.picta.adminstudio.core.network.PaginationNextUrlValidator.validateNextPageUrl(
                "http://api.picta.cu/v2/publicacion/?page=3"
            )
        }
        assertThrows(PictaApiException::class.java) {
            cu.picta.adminstudio.core.network.PaginationNextUrlValidator.validateNextPageUrl(
                "https://api.picta.cu:8443/v2/publicacion/?page=3"
            )
        }
        assertThrows(PictaApiException::class.java) {
            cu.picta.adminstudio.core.network.PaginationNextUrlValidator.validateNextPageUrl(
                "https://api.picta.cu/v2/usuario/me2/?page=3"
            )
        }
        assertThrows(PictaApiException::class.java) {
            cu.picta.adminstudio.core.network.PaginationNextUrlValidator.validateNextPageUrl(
                "https://api.picta.cu/v2/publicacion/123/?page=3"
            )
        }
        assertThrows(PictaApiException::class.java) {
            cu.picta.adminstudio.core.network.PaginationNextUrlValidator.validateNextPageUrl(
                "https://api.picta.cu/v2/publicacion/../o/token/?page=3"
            )
        }
        assertThrows(PictaApiException::class.java) {
            cu.picta.adminstudio.core.network.PaginationNextUrlValidator.validateNextPageUrl(
                "https://evil.example.com/v2/publicacion/?page=3"
            )
        }
        assertThrows(PictaApiException::class.java) {
            cu.picta.adminstudio.core.network.PaginationNextUrlValidator.validateNextPageUrl(
                "https://user:pass@api.picta.cu/v2/publicacion/?page=3"
            )
        }
        assertThrows(PictaApiException::class.java) {
            cu.picta.adminstudio.core.network.PaginationNextUrlValidator.validateNextPageUrl("not-a-url")
        }
    }

    @Test
    fun reconcileExistingPublication_followsNextUrlsReturnsIncompleteAtCapAndPropagatesCancellation() = runTest {
        val warnings = mutableListOf<String>()
        val api = PictaApiClient(
            sessionStore = SessionStore(
                SessionStorageInitResult(InMemorySessionKeyValueStore(), SessionStorageStatus.ENCRYPTED)
            ),
            logWarning = { msg -> warnings += msg }
        )

        // 1. Follows next links beyond page 2 (finds match on page 3)
        val visitedNextUrls = mutableListOf<String>()
        val page3Match = api.reconcileExistingPublication(
            canalId = 4,
            manifestKey = "uuid-page3/clip.mp4",
            maxPages = 5,
            fetchInitialPage = {
                PaginatedResponse(
                    count = 3,
                    next = "https://api.picta.cu/v2/publicacion/?page=2",
                    results = emptyList()
                )
            },
            fetchNextPage = { nextUrl ->
                visitedNextUrls += nextUrl
                if (nextUrl.contains("page=2")) {
                    PaginatedResponse(
                        count = 3,
                        next = "https://api.picta.cu/v2/publicacion/?page=3",
                        results = emptyList()
                    )
                } else {
                    PaginatedResponse(
                        count = 3,
                        next = null,
                        results = listOf(
                            PublicacionDto(
                                id = 303,
                                nombre = "Page 3 Match",
                                canal = CanalDto(id = 4, nombre = "C4"),
                                urlManifiesto = "uuid-page3/clip.mp4"
                            )
                        )
                    )
                }
            }
        )
        assertTrue(page3Match is ReconciliationOutcome.Matched)
        assertEquals(303, (page3Match as ReconciliationOutcome.Matched).publication.id)
        assertEquals(2, visitedNextUrls.size)

        // 2. Cap reached with non-empty next -> returns Incomplete (never false NotFound)
        val incomplete = api.reconcileExistingPublication(
            canalId = 4,
            manifestKey = "uuid-missing/clip.mp4",
            maxPages = 2,
            fetchInitialPage = {
                PaginatedResponse(count = 100, next = "https://api.picta.cu/v2/publicacion/?page=2", results = emptyList())
            },
            fetchNextPage = {
                PaginatedResponse(count = 100, next = "https://api.picta.cu/v2/publicacion/?page=3", results = emptyList())
            }
        )
        assertEquals(ReconciliationOutcome.Incomplete(2), incomplete)

        // 3. Exhausted pagination (next == null) -> returns NotFound
        val exhaustedNotFound = api.reconcileExistingPublication(
            canalId = 4,
            manifestKey = "uuid-missing/clip.mp4",
            maxPages = 5,
            fetchInitialPage = {
                PaginatedResponse(count = 0, next = null, results = emptyList())
            }
        )
        assertEquals(ReconciliationOutcome.NotFound, exhaustedNotFound)

        // 4. Non-cancellation IOException -> logs cleanly via injected logger and returns LookupFailed
        val lookupFailed = api.reconcileExistingPublication(
            canalId = 4,
            manifestKey = "uuid-err/clip.mp4",
            fetchInitialPage = { throw IOException("network timeout") }
        )
        assertTrue(lookupFailed is ReconciliationOutcome.LookupFailed)
        assertEquals(1, warnings.size)

        // 5. CancellationException MUST propagate (never swallowed as LookupFailed)
        var cancellationPropagated = false
        try {
            api.reconcileExistingPublication(
                canalId = 4,
                manifestKey = "uuid-cancel/clip.mp4",
                fetchInitialPage = {
                    throw kotlinx.coroutines.CancellationException("worker cancelled")
                }
            )
        } catch (_: kotlinx.coroutines.CancellationException) {
            cancellationPropagated = true
        }
        assertTrue(cancellationPropagated)
    }

    @Test
    fun uploadUriStager_stagesNonPersistedUrisAndFailsClosedWithoutFallback() {
        val tempDir = Files.createTempDirectory("picta_stage_test").toFile()
        try {
            val baseReq = PublicationUploadRequest(
                nombre = "Test",
                descripcion = "Desc",
                canalId = 1,
                tipologiaId = 2,
                modelo = "video",
                videoUriString = "content://transient/video/1",
                videoFileName = "demo.mp4",
                videoMimeType = "video/mp4",
                posterUriString = "content://transient/poster/2",
                posterFileName = "poster.jpg"
            )

            // Success path stages transient URIs into temp files
            val okAdapter = object : StagingUriAdapter {
                override fun isFileUri(uriString: String) = uriString.startsWith("file://")
                override fun isReadableFileUri(uriString: String) = true
                override fun hasPersistedReadPermission(uriString: String) = false
                override fun openInputStream(uriString: String): InputStream =
                    ByteArrayInputStream(byteArrayOf(1, 2, 3, 4))
                override fun toFileUriString(file: File) = file.toURI().toString()
            }
            val stagedReq = UploadUriStager.ensureDurableRequest(baseReq, tempDir, okAdapter)
            assertTrue(stagedReq.videoUriString.startsWith("file:"))
            assertTrue(stagedReq.posterUriString!!.startsWith("file:"))
            assertEquals(2, tempDir.listFiles()?.size ?: 0)
            tempDir.listFiles()?.forEach { it.delete() }

            // Failure on poster cleans up already-staged video file and throws (no non-durable fallback)
            val failingPosterAdapter = object : StagingUriAdapter {
                override fun isFileUri(uriString: String) = false
                override fun isReadableFileUri(uriString: String) = false
                override fun hasPersistedReadPermission(uriString: String) = false
                override fun openInputStream(uriString: String): InputStream? {
                    if (uriString.contains("video")) return ByteArrayInputStream(byteArrayOf(9, 8, 7))
                    return null
                }
                override fun toFileUriString(file: File) = file.toURI().toString()
            }
            assertThrows(IllegalStateException::class.java) {
                UploadUriStager.ensureDurableRequest(baseReq, tempDir, failingPosterAdapter)
            }
            assertEquals(0, tempDir.listFiles()?.size ?: 0)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun uploadOutcomePolicy_distinguishesFullSuccessPartialWarningAndStageFailure() {
        val success = UploadOutcomePolicy.evaluatePostUploadStages(
            publicationId = 55,
            playlistRequested = true,
            playlistError = null,
            minioId = "uuid-1",
            conversionError = null
        )
        assertTrue(success is UploadCompletionDecision.FullSuccess)

        val partialWarning = UploadOutcomePolicy.evaluatePostUploadStages(
            publicationId = 55,
            playlistRequested = true,
            playlistError = "HTTP 403",
            minioId = "uuid-1",
            conversionError = null
        )
        assertTrue(partialWarning is UploadCompletionDecision.PartialWarning)

        val conversionFailure = UploadOutcomePolicy.evaluatePostUploadStages(
            publicationId = 55,
            playlistRequested = false,
            playlistError = null,
            minioId = "uuid-1",
            conversionError = "Timeout"
        )
        assertTrue(conversionFailure is UploadCompletionDecision.StageFailure)

        val missingMinio = UploadOutcomePolicy.evaluatePostUploadStages(
            publicationId = 55,
            playlistRequested = false,
            playlistError = null,
            minioId = "",
            conversionError = null
        )
        assertTrue(missingMinio is UploadCompletionDecision.StageFailure)
    }
}
