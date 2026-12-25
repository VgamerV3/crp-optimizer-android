package ro.cartierrp.optimizer.launchers

import org.junit.Assert.assertEquals
import org.junit.Test

class ServersDatCodecTest {

    @Test
    fun createsFreshServersDatWithCartierRp() {
        val bytes = ServersDatCodec.upsertCartierServer(null)
        val decoded = ServersDatCodec.decodeServers(bytes)
        assertEquals(1, decoded.size)
        assertEquals("Cartier RP", decoded[0].name)
        assertEquals("play.cartier-rp.com", decoded[0].ip)
        assertEquals(1.toByte(), decoded[0].acceptTextures)
    }

    @Test
    fun preservesExistingServersAndAvoidsDuplicates() {
        val initial = ServersDatCodec.encodeServers(
            listOf(
                ServersDatCodec.ServerEntry("Other Server", "play.example.org", 0),
                ServersDatCodec.ServerEntry("Old Cartier", "PLAY.CARTIER-RP.COM", 0),
            ),
        )

        val updated = ServersDatCodec.upsertCartierServer(initial)
        val decoded = ServersDatCodec.decodeServers(updated)
        assertEquals(2, decoded.size)
        assertEquals("Cartier RP", decoded[0].name)
        assertEquals("play.cartier-rp.com", decoded[0].ip)
        assertEquals(1.toByte(), decoded[0].acceptTextures)
        assertEquals("Other Server", decoded[1].name)
        assertEquals("play.example.org", decoded[1].ip)
    }
}
