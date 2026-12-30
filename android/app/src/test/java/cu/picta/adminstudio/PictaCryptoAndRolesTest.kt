package cu.picta.adminstudio

import cu.picta.adminstudio.core.model.AdminModulesCatalog
import cu.picta.adminstudio.core.model.PublicacionDto
import cu.picta.adminstudio.core.model.UserGroup
import cu.picta.adminstudio.core.model.UserProfile
import cu.picta.adminstudio.core.network.PictaConfig
import cu.picta.adminstudio.core.network.PictaCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

class PictaCryptoAndRolesTest {
    @Test
    fun formatUsername_addsPrefixOnlyForNumericPhone() {
        assertEquals("+5356940000", PictaCrypto.formatUsername("56940000"))
        assertEquals("creator_user", PictaCrypto.formatUsername("creator_user"))
    }

    @Test
    fun canAccessAdmin_blocksPlainCommonUserAndEmptyGroups() {
        val noGroups = UserProfile(username = "nobody", groups = emptyList())
        assertFalse(noGroups.canAccessAdmin())

        val common = UserProfile(
            username = "test_user",
            groups = listOf(UserGroup(1, "Usuario común"))
        )
        assertFalse(common.canAccessAdmin())

        val channelChief = UserProfile(
            username = "channel_chief",
            groups = listOf(UserGroup(2, "Jefe de canal"))
        )
        assertTrue(channelChief.canAccessAdmin())
        val visibleIds = AdminModulesCatalog.visibleForUser(channelChief).map { it.id }
        assertTrue("publicaciones" in visibleIds)
        assertTrue("comentarios" in visibleIds)
        assertFalse("usuarios" in visibleIds)
    }

    @Test
    fun minioId_extractsSegmentFromManifestUrl() {
        val pub = PublicacionDto(
            id = 10,
            nombre = "Demo",
            urlManifiesto = "https://videos.picta.cu/abc123def/manifest.mpd"
        )
        assertEquals("abc123def", pub.minioId)
    }

    @Test
    fun decryptUserMe2Payload_decryptsValidPlainAndJsonQuotedPayloads() {
        val sampleJson = """{"id":7,"username":"editor_demo","groups":[{"id":2,"name":"Jefe de canal"}]}"""
        val keySpec = SecretKeySpec(
            PictaConfig.USER_PAYLOAD_KEY.toByteArray(StandardCharsets.UTF_8),
            "AES"
        )
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec)
        val encoded = Base64.getEncoder().encodeToString(
            cipher.doFinal(sampleJson.toByteArray(StandardCharsets.UTF_8))
        )

        assertEquals(sampleJson, PictaCrypto.decryptUserMe2Payload(encoded))
        assertEquals(sampleJson, PictaCrypto.decryptUserMe2Payload(" \"$encoded\"\n"))
    }

    @Test
    fun decryptUserMe2Payload_rejectsBlankInvalidBase64BadBlockAndCorruptedPadding() {
        assertThrows(IllegalArgumentException::class.java) {
            PictaCrypto.decryptUserMe2Payload("   ")
        }
        assertThrows(IllegalArgumentException::class.java) {
            PictaCrypto.decryptUserMe2Payload("!!!not-valid-base64!!!")
        }
        // Valid base64 but 5 bytes (not a 16-byte AES block multiple)
        val shortBytes = Base64.getEncoder().encodeToString("hello".toByteArray(StandardCharsets.UTF_8))
        assertThrows(IllegalArgumentException::class.java) {
            PictaCrypto.decryptUserMe2Payload(shortBytes)
        }
        // 16 random bytes with invalid PKCS5 padding
        val badBlock = Base64.getEncoder().encodeToString(ByteArray(16) { 0x42 })
        assertThrows(IllegalArgumentException::class.java) {
            PictaCrypto.decryptUserMe2Payload(badBlock)
        }
    }
}

