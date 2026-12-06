package pl.bobrnikuj.tv.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class TitleNormalizerTest {
    @Test
    fun removesQualityTokensYearsAndBrackets() {
        assertEquals(
            "breaking bad",
            TitleNormalizer.normalize("Breaking.Bad.[1080p].[PL].WEB-DL.(2008)"),
        )
        assertEquals(
            "incepcja",
            TitleNormalizer.normalize("Incepcja 2010 1080p BluRay x264.mkv"),
        )
    }

    @Test
    fun stripsDiacriticsAndLowercases() {
        assertEquals("zycie na goraco", TitleNormalizer.normalize("Życie na gorąco"))
    }

    @Test
    fun removesSeasonEpisodeTokens() {
        assertEquals("breaking bad", TitleNormalizer.normalize("Breaking Bad S01E02"))
        assertEquals("chernobyl", TitleNormalizer.normalize("Chernobyl 1x03"))
    }

    @Test
    fun displayTitleKeepsCaseAndRemovesJunk() {
        assertEquals("Incepcja (2010)", TitleNormalizer.displayTitle("Incepcja.(2010).1080p.mkv"))
    }
}
