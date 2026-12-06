package pl.bobrnikuj.tv.domain

import java.text.Normalizer
import java.util.Locale

object TitleNormalizer {
    private val QUALITY_TOKENS = setOf(
        "1080p", "720p", "2160p", "480p", "4k", "uhd", "fhd", "hd", "hdr", "hdr10",
        "hdr10+", "dovi", "dv", "web-dl", "webdl", "webrip", "web", "bluray", "blu-ray",
        "bdrip", "hdtv", "dvdrip", "brrip", "remux", "x264", "x265", "hevc", "h264",
        "aac", "ac3", "dts", "dts-hd", "truehd", "eac3", "10bit", "8bit", "multi",
        "dual", "pl", "pl.sub", "plsub", "pl.dubbing", "lektor", "dubbing", "napisy",
        "sub", "subs", "eng", "pol", "nlt", "lektor.pl", "sezon"
    )

    fun normalize(raw: String): String {
        var s = raw
        // Strip extension if present.
        val dot = s.lastIndexOf('.')
        if (dot > 0 && s.length - dot <= 5) s = s.substring(0, dot)
        // Replace separators with spaces.
        s = s.replace(Regex("[._]+"), " ")
        // Remove bracketed groups only if they look like quality/format info.
        s = s.replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ")
        val tokens = s.split(Regex("\\s+")).filter { it.isNotBlank() }
        val kept = tokens.filter { token ->
            val t = token.trim().lowercase(Locale.ROOT)
            t !in QUALITY_TOKENS && !Regex("^(19|20)\\d{2}$").matches(t) &&
                !Regex("^s\\d{1,2}(e\\d{1,3})?$").matches(t) &&
                !Regex("^\\d{1,2}x\\d{1,3}$").matches(t)
        }
        return normalizeDiacritics(kept.joinToString(" ")).lowercase(Locale.ROOT).trim()
    }

    fun displayTitle(raw: String): String {
        val dot = raw.lastIndexOf('.')
        val base = if (dot > 0 && raw.length - dot <= 5) raw.substring(0, dot) else raw
        val withSpaces = base.replace(Regex("[._]+"), " ")
        // Keep year groups like "(2008)", drop other bracketed groups.
        val kept = withSpaces.replace(
            Regex("\\([^)]*\\)|\\[[^]]*]"),
            { m ->
                val content = m.value.trim().trim('(', ')', '[', ']')
                if (Regex("^(19|20)\\d{2}$").matches(content)) m.value else " "
            }
        )
        val tokens = kept.split(Regex("\\s+")).filter { it.isNotBlank() }
        val cleaned = tokens.filter { token ->
            val t = token.trim().trim('(', ')', '[', ']').lowercase(Locale.ROOT)
            t !in QUALITY_TOKENS || Regex("^\\((19|20)\\d{2}\\)$").matches(token)
        }
        return cleaned.joinToString(" ")
            .replace(Regex("\\s+"), " ").trim()
    }

    private fun normalizeDiacritics(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
}

object EpisodeParser {
    private val SEASON_EPISODE = Regex("(?i)s(\\d{1,2})\\s*e(\\d{1,3})")
    private val DOTTED_SEASON_EPISODE = Regex("(?i)(?:^|[^0-9])s(\\d{1,2})[.e]?(\\d{1,3})(?:[^0-9]|$)")
    private val AXB = Regex("(?i)(?:^|[^0-9])(\\d{1,2})\\s*[x×]\\s*(\\d{1,3})(?:[^0-9]|$)")
    private val EPISODE_WORD = Regex("(?i)(?:episode|ep|odcinek|odc)[\\s._-]*(\\d{1,3})")
    private val LEADING_NUMBER = Regex("^\\s*(\\d{1,3})\\s*[-_.\\s]+")
    private val PURE_NUMBER = Regex("^\\s*(\\d{1,3})\\s*$")

    fun parseEpisodeNumber(fileName: String): Int? {
        val base = fileName.substringBeforeLast('.').substringAfterLast('/').substringAfterLast('\\')
        SEASON_EPISODE.find(base)?.let { return it.groupValues[2].toIntOrNull() }
        AXB.find(base)?.let { return it.groupValues[2].toIntOrNull() }
        DOTTED_SEASON_EPISODE.find(base)?.let { return it.groupValues[2].toIntOrNull() }
        EPISODE_WORD.find(base)?.let { return it.groupValues[1].toIntOrNull() }
        LEADING_NUMBER.find(base)?.let { return it.groupValues[1].toIntOrNull() }
        PURE_NUMBER.find(base)?.let { return it.groupValues[1].toIntOrNull() }
        return null
    }

    fun parseSeasonNumber(folderName: String): Int? {
        val base = folderName.trim()
        Regex("(?i)^(?:season|sezon|s)\\s*(\\d{1,2})$").find(base)?.let {
            return it.groupValues[1].toIntOrNull()
        }
        Regex("(?i)^.*?s(\\d{1,2})e").find(base)?.let { return it.groupValues[1].toIntOrNull() }
        return null
    }

    fun looksLikeSeasonFolder(folderName: String): Boolean = parseSeasonNumber(folderName) != null
}

object NaturalSort {
    private val NUMBER = Regex("(\\d+)")

    fun compare(a: String, b: String): Int {
        val pa = NUMBER.split(a)
        val pb = NUMBER.split(b)
        val n = minOf(pa.size, pb.size)
        for (i in 0 until n) {
            if (pa[i] == pb[i]) continue
            return pa[i].compareTo(pb[i], ignoreCase = true)
        }
        if (pa.size != pb.size) return pa.size.compareTo(pb.size)
        val numsA = NUMBER.findAll(a).map { it.value }.toList()
        val numsB = NUMBER.findAll(b).map { it.value }.toList()
        val m = minOf(numsA.size, numsB.size)
        for (i in 0 until m) {
            val va = numsA[i].toLongOrNull() ?: return a.compareTo(b, ignoreCase = true)
            val vb = numsB[i].toLongOrNull() ?: return a.compareTo(b, ignoreCase = true)
            if (va != vb) return va.compareTo(vb)
        }
        return a.compareTo(b, ignoreCase = true)
    }
}
