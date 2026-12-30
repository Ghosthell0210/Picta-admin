package cu.picta.adminstudio

import cu.picta.adminstudio.core.model.AdminModulesCatalog
import cu.picta.adminstudio.core.model.PublicacionDto
import cu.picta.adminstudio.core.model.UserGroup
import cu.picta.adminstudio.core.model.UserProfile
import cu.picta.adminstudio.core.network.PictaCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PictaCryptoAndRolesTest {
    @Test
    fun formatUsername_addsPrefixOnlyForNumericPhone() {
        assertEquals("+5356940000", PictaCrypto.formatUsername("56940000"))
        assertEquals("creator_user", PictaCrypto.formatUsername("creator_user"))
    }

    @Test
    fun canAccessAdmin_blocksPlainCommonUser() {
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
}
