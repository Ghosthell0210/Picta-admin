package cu.picta.adminstudio

import cu.picta.adminstudio.core.model.CanalDto
import cu.picta.adminstudio.core.model.PublicacionDto
import cu.picta.adminstudio.core.model.UserGroup
import cu.picta.adminstudio.core.model.UserProfile
import cu.picta.adminstudio.core.network.AuthFailurePolicy
import cu.picta.adminstudio.core.network.InMemorySessionKeyValueStore
import cu.picta.adminstudio.core.network.PictaApiException
import cu.picta.adminstudio.core.network.PublicationReconciler
import cu.picta.adminstudio.core.network.RequestAuthPolicy
import cu.picta.adminstudio.core.network.SessionStorageInitResult
import cu.picta.adminstudio.core.network.SessionStorageStatus
import cu.picta.adminstudio.core.network.SessionStore
import cu.picta.adminstudio.core.network.UploadDestinationValidator
import cu.picta.adminstudio.upload.UploadCompletionDecision
import cu.picta.adminstudio.upload.UploadOutcomePolicy
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.GeneralSecurityException

class SessionAndUploadPolicyTest {

    @Test
    fun sessionStore_failClosedRecoveryAndMemoryFallback() {
        var wipeCalls = 0
        var attempts = 0

        // Case 1: recovers after wiping corrupted encrypted store once
        val recovered = SessionStore.initializeWithRecovery(
            openEncrypted = {
                attempts += 1
                if (attempts == 1) throw GeneralSecurityException("Corrupted master key")
                InMemorySessionKeyValueStore()
            },
            wipeCorruptedEncryptedState = { wipeCalls += 1 },
            onRecoveryWarning = {}
        )
        assertEquals(1, wipeCalls)
        assertEquals(SessionStorageStatus.RECOVERED_ENCRYPTED, recovered.status)
        assertNotNull(recovered.notice)

        // Case 2: permanent Keystore failure falls back to in-memory-only volatile store (never plaintext disk)
        var secondWipeCalls = 0
        val memoryOnly = SessionStore.initializeWithRecovery(
            openEncrypted = { throw GeneralSecurityException("Keystore unavailable") },
            wipeCorruptedEncryptedState = { secondWipeCalls += 1 },
            onRecoveryWarning = {}
        )
        assertEquals(1, secondWipeCalls)
        assertEquals(SessionStorageStatus.MEMORY_ONLY_NO_PERSISTENCE, memoryOnly.status)
        assertTrue(memoryOnly.store is InMemorySessionKeyValueStore)
        assertNotNull(memoryOnly.notice)
    }

    @Test
    fun sessionStore_tokenExpiryAndClearBehavior() {
        var nowMs = 1_000_000L
        val backing = InMemorySessionKeyValueStore()
        val session = SessionStore(
            initResult = SessionStorageInitResult(backing, SessionStorageStatus.ENCRYPTED),
            clockMs = { nowMs }
        )
        val profile = UserProfile(
            id = 5,
            username = "editor",
            groups = listOf(UserGroup(2, "Jefe de canal"))
        )

        session.saveToken("tok_abc", expiresInSeconds = 60L)
        session.saveUser(profile)

        assertEquals("tok_abc", session.getAccessToken())
        assertEquals(60L, session.getRemainingSeconds())
        assertNotNull(session.user.value)

        // Advance time past expiry -> getAccessToken clears session automatically
        nowMs += 61_000L
        assertNull(session.getAccessToken())
        assertNull(session.user.value)
        assertEquals(0L, session.expiresAtMs.value)

        // Explicit clear also wipes saved state
        session.saveToken("tok_xyz", expiresInSeconds = 120L)
        session.saveUser(profile)
        session.clear()
        assertNull(session.getAccessToken())
        assertNull(session.user.value)
        assertEquals(0L, session.getRemainingSeconds())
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
        assertFalse(RequestAuthPolicy.shouldAttachBearerToken("https://api.picta.cu/o/token/".toHttpUrl()))
        assertFalse(RequestAuthPolicy.shouldAttachBearerToken("https://s3.picta.cu/picta/".toHttpUrl()))
        assertFalse(RequestAuthPolicy.shouldAttachBearerToken("https://videos.picta.cu/a/manifest.mpd".toHttpUrl()))
        assertFalse(RequestAuthPolicy.shouldAttachBearerToken("http://api.picta.cu/v2/publicacion/".toHttpUrl()))
        assertFalse(RequestAuthPolicy.shouldAttachBearerToken("https://attacker.example/v2/publicacion/".toHttpUrl()))
    }

    @Test
    fun uploadDestinationValidator_acceptsPictaS3HttpsAndRejectsUntrustedUrls() {
        val valid = UploadDestinationValidator.validatePresignedUploadUrl("https://s3.picta.cu/picta/")
        assertEquals("s3.picta.cu", valid.host)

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
    fun publicationReconciler_matchesExistingPublicationByManifestOrMinioIdAndChannel() {
        val candidates = listOf(
            PublicacionDto(
                id = 101,
                nombre = "Mismo Titulo",
                canal = CanalDto(id = 9, nombre = "Otro canal"),
                urlManifiesto = "https://videos.picta.cu/other-uuid/manifest.mpd"
            ),
            PublicacionDto(
                id = 202,
                nombre = "Mi Video",
                canal = CanalDto(id = 4, nombre = "Mi canal"),
                urlManifiesto = "https://videos.picta.cu/uuid-999/manifest.mpd"
            )
        )

        val matched = PublicationReconciler.findMatchingPublication(
            candidates = candidates,
            expectedManifestKey = "uuid-999/video.mp4",
            canalId = 4
        )
        assertNotNull(matched)
        assertEquals(202, matched?.id)

        val mismatchCanal = PublicationReconciler.findMatchingPublication(
            candidates = candidates,
            expectedManifestKey = "uuid-999/video.mp4",
            canalId = 9
        )
        assertNull(mismatchCanal)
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
