package pl.bobrnikuj.tv.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeParserTest {
    @Test
    fun parsesSeasonEpisodePatterns() {
        assertEquals(2, EpisodeParser.parseEpisodeNumber("Breaking.Bad.S01E02.1080p.mkv"))
        assertEquals(12, EpisodeParser.parseEpisodeNumber("Show S1E12.mkv"))
        assertEquals(12, EpisodeParser.parseEpisodeNumber("Show.s1e12.mkv"))
        assertEquals(7, EpisodeParser.parseEpisodeNumber("Show [1080p] s03e07.mp4"))
    }

    @Test
    fun parsesAxBPattern() {
        assertEquals(5, EpisodeParser.parseEpisodeNumber("Show.1x05.mkv"))
        assertEquals(5, EpisodeParser.parseEpisodeNumber("Show 2×05.mkv"))
        assertEquals(10, EpisodeParser.parseEpisodeNumber("serial 3 x 10.mp4"))
    }

    @Test
    fun parsesEpisodeWordAndLeadingNumber() {
        assertEquals(4, EpisodeParser.parseEpisodeNumber("Episode 4 - Title.mkv"))
        assertEquals(4, EpisodeParser.parseEpisodeNumber("Odcinek 4.mkv"))
        assertEquals(9, EpisodeParser.parseEpisodeNumber("09 - Some title.mp4"))
        assertEquals(1, EpisodeParser.parseEpisodeNumber("01.mkv"))
    }

    @Test
    fun returnsNullWhenUnparsable() {
        assertNull(EpisodeParser.parseEpisodeNumber("Some movie (2020).mkv"))
        assertNull(EpisodeParser.parseEpisodeNumber("title-abc.mp4"))
    }

    @Test
    fun parsesSeasonFolders() {
        assertEquals(1, EpisodeParser.parseSeasonNumber("Season 1"))
        assertEquals(12, EpisodeParser.parseSeasonNumber("Sezon 12"))
        assertEquals(3, EpisodeParser.parseSeasonNumber("S03"))
        assertEquals(4, EpisodeParser.parseSeasonNumber("S04E01"))
        assertTrue(EpisodeParser.looksLikeSeasonFolder("Season 2"))
    }

    @Test
    fun naturalSortOrdersNumbersCorrectly() {
        val list = listOf("S01E10.mkv", "S01E2.mkv", "S01E01.mkv")
        val sorted = list.sortedWith(compareBy(NaturalSort::compare) { it })
        assertEquals(listOf("S01E01.mkv", "S01E2.mkv", "S01E10.mkv"), sorted)
    }
}
