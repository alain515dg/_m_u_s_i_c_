package yos.music.player.code

import yos.music.player.data.libraries.PlayListV1

/**
 * Decides whether a queue snapshot may replace the stored one. After a restore that
 * could not resolve every song, the stored queue is kept while nothing changes.
 * Call [hold] and [admit] from the persist dispatcher only.
 */
internal class QueueWriteGate {
    private var held: PlayListV1? = null

    fun hold(restored: PlayListV1) {
        held = restored
    }

    fun admit(snapshot: PlayListV1): Boolean {
        if (snapshot == held) return false
        held = null
        return true
    }

    companion object {
        fun isIncomplete(stored: PlayListV1, availableUris: Set<String>): Boolean {
            val storedUris = listOfNotNull(stored.musicPlayingUri) +
                stored.playingMusicUris.orEmpty() +
                stored.nextInQueueMusicUris.orEmpty() +
                stored.historyMusicUris.orEmpty()
            return storedUris.any { it !in availableUris }
        }
    }
}
