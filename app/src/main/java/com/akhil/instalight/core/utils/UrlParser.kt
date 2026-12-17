package com.akhil.instalight.core.utils

import com.akhil.instalight.core.model.TargetPlatform
import java.net.URI

data class ParsedMediaUrl(
    val platform: TargetPlatform,
    val mediaId: String,
    val canonicalUrl: String
)

object UrlParser {

    private val URL_EXTRACT_REGEX = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val ID_CLEAN_REGEX = Regex("""^[A-Za-z0-9_-]{3,64}$""")

    private val INSTAGRAM_HOSTS = setOf("instagram.com", "www.instagram.com", "m.instagram.com")
    private val YOUTUBE_HOSTS = setOf("youtube.com", "www.youtube.com", "m.youtube.com")

    /**
     * Parses either a direct URL or a share-sheet message body containing an Instagram Reel
     * or YouTube Shorts link.
     *
     * Returns null for non-short-form links (e.g. regular youtube.com/watch?v=... or bare /reels/ tab URLs).
     */
    fun parse(input: String?): ParsedMediaUrl? {
        if (input.isNullOrBlank()) return null

        val candidate = extractFirstUrl(input) ?: return null
        val uri = runCatching { URI(candidate.trim()) }.getOrNull() ?: return null
        val host = uri.host?.lowercase()?.removeSuffix(".") ?: return null
        val pathSegments = (uri.path ?: "")
            .split('/')
            .filter { it.isNotBlank() }

        return when {
            host in INSTAGRAM_HOSTS -> parseInstagramSegments(pathSegments)
            host in YOUTUBE_HOSTS -> parseYoutubeSegments(pathSegments)
            else -> null
        }
    }

    private fun parseInstagramSegments(segments: List<String>): ParsedMediaUrl? {
        // Supported:
        // /reel/<shortcode>
        // /reels/<shortcode>
        // /share/reel/<shortcode>
        val mediaId = when {
            segments.size >= 2 && (segments[0].equals("reel", true) || segments[0].equals("reels", true)) ->
                segments[1]
            segments.size >= 3 && segments[0].equals("share", true) &&
                (segments[1].equals("reel", true) || segments[1].equals("reels", true)) ->
                segments[2]
            else -> return null
        }

        if (!ID_CLEAN_REGEX.matches(mediaId)) return null
        return ParsedMediaUrl(
            platform = TargetPlatform.INSTAGRAM,
            mediaId = mediaId,
            canonicalUrl = "https://www.instagram.com/reel/$mediaId/"
        )
    }

    private fun parseYoutubeSegments(segments: List<String>): ParsedMediaUrl? {
        // Supported: /shorts/<videoId>
        if (segments.size < 2 || !segments[0].equals("shorts", true)) return null
        val videoId = segments[1]
        if (!ID_CLEAN_REGEX.matches(videoId)) return null
        return ParsedMediaUrl(
            platform = TargetPlatform.YOUTUBE,
            mediaId = videoId,
            canonicalUrl = "https://www.youtube.com/shorts/$videoId"
        )
    }

    private fun extractFirstUrl(text: String): String? {
        val trimmed = text.trim()
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed.split(Regex("""\s+""")).firstOrNull()?.trimEnd('.', ',', ')', ']')
        }
        return URL_EXTRACT_REGEX.find(trimmed)?.value?.trimEnd('.', ',', ')', ']')
    }
}
