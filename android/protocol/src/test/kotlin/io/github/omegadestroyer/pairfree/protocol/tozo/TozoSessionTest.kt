package io.github.omegadestroyer.pairfree.protocol.tozo

import io.github.omegadestroyer.pairfree.protocol.Command
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TozoSessionTest {
    private fun hex(s: String): ByteArray = s.trim().split(" ").map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun decodesLiveHardwareProbeReplies() {
        val session = TozoSession(TozoModels.fromName("TOZO AeroSound6 Pro"))

        val fw = session.feed(hex("00 01 06 00 00 45 00 00 45 8a"))
        assertTrue(fw.changed)
        assertEquals("0.0.69", session.state.firmware?.text)

        val bat = session.feed(hex("00 02 02 64 64 c8"))
        assertTrue(bat.changed)
        assertEquals(100, session.state.batteryLeft)
        assertEquals(100, session.state.batteryRight)

        val anc = session.feed(hex("00 30 01 01 01"))
        assertTrue(anc.changed)
        assertEquals(1, session.state.number(Command.ANC_MODE))

        val mp = session.feed(hex("00 25 01 01 01"))
        assertTrue(mp.changed)
        assertEquals(true, session.state.switch(Command.MULTIPOINT))

        assertTrue(session.feed(hex("00 12 01 01 01")).changed)
        assertTrue(session.feed(hex("00 16 01 00 00")).changed)
        assertTrue(session.feed(hex("00 29 01 00 00")).changed)
        assertTrue(session.feed(hex("00 0f 01 04 04")).changed)
        assertTrue(session.feed(hex("00 26 01 02 02")).changed)
        assertTrue(session.feed(hex("00 03 0a 01 02 03 04 00 01 02 03 08 00 18")).changed)
        assertEquals(4, session.groups.size)
    }

    @Test
    fun blocksNeverSendPowerOffAndBadChecksum() {
        val session = TozoSession(null)
        assertTrue(session.allowed(TozoSession.frame(0x10, 0x04, 0x01)))
        assertFalse(session.allowed(TozoSession.frame(0x10, 0x10, 0x00)))
        assertFalse(session.allowed(byteArrayOf(0x10, 0x04, 0x01, 0x01, 0x99.toByte())))
    }
}
