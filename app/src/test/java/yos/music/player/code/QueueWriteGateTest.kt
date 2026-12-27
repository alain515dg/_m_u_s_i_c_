package yos.music.player.code

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import yos.music.player.data.libraries.PlayListV1

class QueueWriteGateTest {

    private val stored = PlayListV1(
        playingMusicUris = listOf("c"),
        nextInQueueMusicUris = listOf("b"),
        historyMusicUris = listOf("h"),
        musicPlayingUri = "a",
    )

    @Test
    fun allSongsAvailableIsComplete() {
        assertFalse(QueueWriteGate.isIncomplete(stored, setOf("a", "b", "c", "h")))
    }

    @Test
    fun anyMissingSongIsIncomplete() {
        listOf("a", "b", "c", "h").forEach { missing ->
            val available = setOf("a", "b", "c", "h") - missing
            assertTrue(QueueWriteGate.isIncomplete(stored, available))
        }
    }

    @Test
    fun emptyLibraryIsIncomplete() {
        assertTrue(QueueWriteGate.isIncomplete(stored, emptySet()))
    }

    @Test
    fun legacyDataWithoutUrisIsComplete() {
        assertFalse(QueueWriteGate.isIncomplete(PlayListV1(), emptySet()))
    }

    @Test
    fun heldQueueIsNotRewrittenWhileUnchanged() {
        val gate = QueueWriteGate()
        val reduced = stored.copy(nextInQueueMusicUris = emptyList())
        gate.hold(reduced)
        assertFalse(gate.admit(reduced.copy()))
        assertFalse(gate.admit(reduced.copy()))
    }

    @Test
    fun firstChangeReleasesTheHold() {
        val gate = QueueWriteGate()
        val reduced = stored.copy(nextInQueueMusicUris = emptyList())
        gate.hold(reduced)
        assertTrue(gate.admit(reduced.copy(musicPlayingUri = "c")))
        assertTrue(gate.admit(reduced))
    }
}
