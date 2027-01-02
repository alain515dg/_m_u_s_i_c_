package yos.music.player.data.libraries

import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistNamesTest {

    private val defaultDelimiters = listOf("、")

    @Test
    fun twoArtistsAreJoinedWithComma() {
        assertEquals("Artist A, Artist B", listOf("Artist A", "Artist B").toArtistsString())
    }

    @Test
    fun threeArtistsAreJoinedWithComma() {
        assertEquals(
            "Artist A, Artist B, Artist C",
            listOf("Artist A", "Artist B", "Artist C").toArtistsString()
        )
    }

    @Test
    fun singleArtistIsUnchanged() {
        assertEquals("Artist A", listOf("Artist A").toArtistsString())
    }

    @Test
    fun emptyListGivesEmptyString() {
        assertEquals("", emptyList<String>().toArtistsString())
    }

    @Test
    fun japaneseCommaIsStillParsed() {
        assertEquals(
            listOf("Artist A", "Artist B"),
            "Artist A、Artist B".splitArtists(defaultDelimiters)
        )
    }

    @Test
    fun tylerTheCreatorIsNotSplitByComma() {
        assertEquals(
            listOf("Tyler, The Creator", "Artist B"),
            "Tyler, The Creator, Artist B".splitArtists(listOf("、", ","))
        )
    }

    @Test
    fun commaInNameIsKeptWhenCommaIsNotASeparator() {
        assertEquals(
            listOf("Earth, Wind & Fire"),
            "Earth, Wind & Fire".splitArtists(defaultDelimiters)
        )
    }
}
