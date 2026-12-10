package io.github.amatsukiichika.iwaram.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 外嵌视频地址归一化（`externalEmbedUrl`）的回归护栏。
 *
 * 归一化错了的后果是"点了没反应"：`ACTION_VIEW` 解析不出协议相对地址，
 * YouTube 的 `/embed/` 页在外部应用里也不是可播放的入口。
 */
class ExternalLinksTest {

    @Test
    fun `blank input has no external target`() {
        assertNull(externalEmbedUrl(null))
        assertNull(externalEmbedUrl(""))
        assertNull(externalEmbedUrl("   "))
    }

    @Test
    fun `protocol relative urls gain https`() {
        assertEquals(
            "https://files.example.com/video/1",
            externalEmbedUrl("//files.example.com/video/1")
        )
    }

    @Test
    fun `youtube embed urls become watch urls`() {
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            externalEmbedUrl("https://www.youtube.com/embed/dQw4w9WgXcQ")
        )
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            externalEmbedUrl("//www.youtube.com/embed/dQw4w9WgXcQ?autoplay=1")
        )
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            externalEmbedUrl("https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ")
        )
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            externalEmbedUrl("https://m.youtube.com/embed/dQw4w9WgXcQ")
        )
    }

    @Test
    fun `other external pages pass through unchanged`() {
        assertEquals(
            "https://player.bilibili.com/player.html?bvid=BV1xx411c7mD",
            externalEmbedUrl("https://player.bilibili.com/player.html?bvid=BV1xx411c7mD")
        )
    }

    @Test
    fun `a bare host gains https`() {
        assertEquals("https://vimeo.com/12345", externalEmbedUrl("vimeo.com/12345"))
    }

    /**
     * 本地已有副本时不能跳外部：卡片显示「本地」且不画外嵌角标，
     * 点开却打开浏览器，与封面承诺相反。
     */
    @Test
    fun `a local copy suppresses the external jump`() {
        val youtube = "https://www.youtube.com/embed/dQw4w9WgXcQ"
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            externalPlayUrl(youtube, hasLocalCopy = false)
        )
        assertNull(externalPlayUrl(youtube, hasLocalCopy = true))
        assertNull(externalPlayUrl(null, hasLocalCopy = false))
    }

    @Test
    fun `youtube ids are extracted from supported forms`() {
        val id = "dQw4w9WgXcQ"
        assertEquals(id, youTubeVideoId("https://www.youtube.com/embed/dQw4w9WgXcQ"))
        assertEquals(id, youTubeVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals(id, youTubeVideoId("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals(id, youTubeVideoId("https://www.youtube.com/shorts/dQw4w9WgXcQ"))
        assertNull(youTubeVideoId("https://vimeo.com/12345"))
    }

    @Test
    fun `youtube covers are derived from the video id`() {
        assertEquals(
            "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
            embeddedThumbnailUrl("https://www.youtube.com/embed/dQw4w9WgXcQ")
        )
        assertNull(embeddedThumbnailUrl("https://vimeo.com/12345"))
    }

    @Test
    fun `embed platforms are recognised by host`() {
        assertEquals(EmbedPlatform.YOUTUBE, embedPlatformInfo("https://youtu.be/dQw4w9WgXcQ")?.platform)
        assertEquals(
            EmbedPlatform.BILIBILI,
            embedPlatformInfo("https://player.bilibili.com/player.html?bvid=BV1xx411c7mD")?.platform
        )
        assertEquals(EmbedPlatform.VIMEO, embedPlatformInfo("https://vimeo.com/12345")?.platform)
        val other = embedPlatformInfo("https://example.com/embed/1")
        assertEquals(EmbedPlatform.OTHER, other?.platform)
        assertEquals("example.com", other?.label)
        assertNull(embedPlatformInfo("   "))
    }
}
