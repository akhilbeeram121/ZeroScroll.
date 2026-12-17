package com.akhil.instalight

import com.akhil.instalight.core.model.TargetPlatform
import com.akhil.instalight.core.utils.TimeFormatter
import com.akhil.instalight.core.utils.UrlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class UrlParserAndFormatterTest {

    @Test
    fun `parses instagram reel and reels links`() {
        val r1 = UrlParser.parse("https://www.instagram.com/reel/CxYz123AbC/?igsh=abcd")
        assertNotNull(r1)
        assertEquals(TargetPlatform.INSTAGRAM, r1!!.platform)
        assertEquals("CxYz123AbC", r1.mediaId)

        val r2 = UrlParser.parse("https://instagram.com/reels/Reel_9988/")
        assertNotNull(r2)
        assertEquals(TargetPlatform.INSTAGRAM, r2!!.platform)
        assertEquals("Reel_9988", r2.mediaId)

        val r3 = UrlParser.parse("Look at this! https://www.instagram.com/share/reel/ShareId77")
        assertNotNull(r3)
        assertEquals(TargetPlatform.INSTAGRAM, r3!!.platform)
        assertEquals("ShareId77", r3.mediaId)
    }

    @Test
    fun `parses youtube shorts links and ignores regular watch links`() {
        val s1 = UrlParser.parse("https://www.youtube.com/shorts/dQw4w9WgXcQ?si=test")
        assertNotNull(s1)
        assertEquals(TargetPlatform.YOUTUBE, s1!!.platform)
        assertEquals("dQw4w9WgXcQ", s1.mediaId)

        val s2 = UrlParser.parse("Check this short: https://m.youtube.com/shorts/abcDEF_123.")
        assertNotNull(s2)
        assertEquals("abcDEF_123", s2!!.mediaId)

        assertNull(UrlParser.parse("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertNull(UrlParser.parse("https://www.youtube.com/shorts/"))
        assertNull(UrlParser.parse("https://www.instagram.com/reels/"))
        assertNull(UrlParser.parse("https://www.instagram.com/p/Post123/"))
    }

    @Test
    fun `formats countdown and duration labels accurately`() {
        assertEquals("01:24:10", TimeFormatter.formatCountdown(5_050_000L))
        assertEquals("00:00:00", TimeFormatter.formatCountdown(0L))
        assertEquals("30 min", TimeFormatter.formatDurationLabel(30 * 60_000L))
        assertEquals("2 hr", TimeFormatter.formatDurationLabel(120 * 60_000L))
        assertEquals("1h 30m", TimeFormatter.formatDurationLabel(90 * 60_000L))
    }
}
