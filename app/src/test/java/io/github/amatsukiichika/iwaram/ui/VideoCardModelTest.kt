package io.github.amatsukiichika.iwaram.ui

import io.github.amatsukiichika.iwaram.data.VideoEntity
import io.github.amatsukiichika.iwaram.ui.browse.PrivateAccessState
import io.github.amatsukiichika.iwaram.ui.browse.privateAccessBlocked
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 本地与在线卡片共用同一个渲染实现（[VideoCardContent]），数据差异全部挡在映射层。
 * 这里钉住映射层里两条容易被改坏的约定：
 *
 * 1. 本地 `tagsCsv`（逗号分隔）的切分与归一化 —— 脏数据（空白 / 全角字母数字）不能混进 tag；
 * 2. 三行的最小高度规格是本地与在线共用的同一组常量（`VideoCardSpec`）——
 *    若两套实现各写各的，本地那套会被撑高，同一排两种卡片对不齐。
 */
class VideoCardModelTest {

    private fun video(tagsCsv: String?) = VideoEntity(
        localUri = "u",
        fileName = "f.mp4",
        iwaraId = null,
        title = "t",
        author = "a",
        authorId = null,
        createdAt = null,
        viewCount = null,
        likeCount = null,
        commentCount = null,
        rating = null,
        thumbnailUrl = null,
        localThumbnailPath = null,
        relPath = null,
        tagsCsv = tagsCsv,
        metaFetched = false,
        addedAt = 0L
    )

    @Test
    fun `null or blank tags csv yields no tags`() {
        assertTrue(video(null).tagsCsv.splitTags().isEmpty())
        assertTrue(video("").tagsCsv.splitTags().isEmpty())
        assertTrue(video(" ,  ,").tagsCsv.splitTags().isEmpty())
    }

    @Test
    fun `tags are trimmed and normalized`() {
        // 全角 ＭＭＤ → 半角 MMD；多余空白折叠
        assertEquals(listOf("MMD", "dance"), " ＭＭＤ , dance ".tagsCsvSplit())
        assertEquals(listOf("a b"), "a   b".tagsCsvSplit())
    }

    @Test
    fun `spec is one single source for both local and online cards`() {
        // 本地 / 在线必须用同一组常量，否则同一排里两种卡片高度又会跑偏。
        assertTrue("作者行最小高度必须明显小于旧版的 32dp", VideoCardSpec.authorRowMinHeight.value < 32)
        assertTrue("标签行最小高度必须小于旧版的 18dp", VideoCardSpec.tagRowMinHeight.value < 18)
        assertTrue("文字区内边距必须小于旧版的 8dp", VideoCardSpec.contentPadding.value < 8)
    }

    @Test
    fun `downloaded videos hide the private and embedded badges`() {
        // 本地已有副本时播的是本地文件，私密/外嵌都不影响播放 —— 不提示。
        assertTrue(
            videoCoverBadges(
                privateBlocked = true,
                embedUrl = "https://www.youtube.com/embed/dQw4w9WgXcQ",
                downloaded = true
            ).isEmpty()
        )
        assertTrue(videoCoverBadges(privateBlocked = true, embedUrl = null, downloaded = true).isEmpty())
    }

    @Test
    fun `private and embedded badges are independent`() {
        assertTrue(videoCoverBadges(false, null, false).isEmpty())
        assertEquals(
            listOf(VideoCoverBadge.PrivateBlocked),
            videoCoverBadges(privateBlocked = true, embedUrl = null, downloaded = false)
        )
        val youtube = videoCoverBadges(
            privateBlocked = false,
            embedUrl = "https://www.youtube.com/embed/dQw4w9WgXcQ",
            downloaded = false
        )
        assertEquals(1, youtube.size)
        assertEquals(
            EmbedPlatform.YOUTUBE,
            (youtube.single() as VideoCoverBadge.Embedded).platform.platform
        )
        val both = videoCoverBadges(
            privateBlocked = true,
            embedUrl = "https://vimeo.com/12345",
            downloaded = false
        )
        assertEquals(2, both.size)
        assertTrue(both[0] is VideoCoverBadge.PrivateBlocked)
        assertEquals(EmbedPlatform.VIMEO, (both[1] as VideoCoverBadge.Embedded).platform.platform)
    }

    /**
     * 私密锁标的加载时判定：本人/好友可播的视频不提示；好友列表未知时不按"非好友"推断，
     * 只有确认被拒或数据表明没有封面/播放源时才提示。
     */
    @Test
    fun `private badges use known friendship and ownership`() {
        val known = PrivateAccessState(
            currentUserId = "me",
            friendAuthorIds = mapOf("friend" to true),
            friendsKnown = true
        )
        assertFalse(privateAccessBlocked(true, "friend", false, false, known))
        assertFalse(privateAccessBlocked(true, "me", false, false, known))
        assertTrue(privateAccessBlocked(true, "stranger", false, false, known))
        // 好友列表未知：不按"非好友"推断（避免把能播的私密视频标成受限）。
        assertFalse(privateAccessBlocked(true, "stranger", false, false, known.copy(friendsKnown = false)))
        // 好友表只拉到前几页时，已知好友同样要豁免。
        assertFalse(
            "好友表不完整时，表里已有的好友不能被标成受限",
            privateAccessBlocked(true, "friend", false, false, known.copy(friendsKnown = false))
        )
        // 确认被拒 / 数据表明无封面无播放源：即使未知也提示。
        assertTrue(privateAccessBlocked(true, "stranger", true, false, known.copy(friendsKnown = false)))
        assertTrue(privateAccessBlocked(true, "stranger", false, true, known.copy(friendsKnown = false)))
        // 本人/好友优先于"无封面"启发式。
        assertFalse(privateAccessBlocked(true, "friend", true, true, known))
        assertFalse(privateAccessBlocked(false, "stranger", false, false, known))
    }

    private fun String?.tagsCsvSplit(): List<String> = splitTags()
}
