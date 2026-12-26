package io.github.amatsukiichika.iwaram.ui

import io.github.amatsukiichika.iwaram.data.VideoEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 本地页分节标签的回归用例：分节必须跟着当前排序字段走（播放量 / 点赞 / 视频数 → 数量档位、
 * 发布时间 → 月份、下载时间 → 按天）。
 */
class LibrarySectionTest {

    private fun sort(field: SortField, direction: SortDirection = SortDirection.DESC) =
        SortState(field, mapOf(field to direction))

    private fun videoOf(
        addedAt: Long,
        createdAt: Long? = null,
        viewCount: Int? = null,
        likeCount: Int? = null,
        title: String = "t$addedAt",
        fileModifiedAt: Long = 0L
    ) = VideoEntity(
        localUri = "u$addedAt", fileName = "f$addedAt", iwaraId = null, title = title,
        author = null, authorId = null, createdAt = createdAt, viewCount = viewCount, likeCount = likeCount,
        commentCount = null, rating = null, thumbnailUrl = null, localThumbnailPath = null,
        relPath = null, tagsCsv = null, metaFetched = true, addedAt = addedAt, fileModifiedAt = fileModifiedAt
    )

    /**
     * 视频页按下载日期分节：若按月份分节，视频集中在最近一两个月时只会剩 1 个分节，
     * `markers.size < 2` 会让滚动条整条消失；按天可保证近期下载也能一屏一屏跳。
     */
    @Test
    fun `download time sections on the video tab are daily so recent downloads still get markers`() {
        val sameDay = listOf(
            videoOf(addedAt = 1_760_000_000_000L),
            videoOf(addedAt = 1_760_000_100_000L)
        )
        val nextDay = videoOf(addedAt = 1_760_900_000_000L)
        val sections = (sameDay + nextDay).map { videoSection(it, sort(SortField.DOWNLOAD_TIME)) }
        // 同一天的分节标签相同、不同天不同 → 标记可连成 ≥2 段。
        assertEquals(sections[0], sections[1])
        assertNotEquals(sections[0], sections[2])
        assertTrue(sections.toSet().size >= 2)
        // 标签形如 "09月13日"。
        assertTrue(sections[0].matches(Regex("\\d{2}月\\d{2}日")))
    }

    @Test
    fun `download time sections prefer the file modification date used by the sorter`() {
        val withMtime = videoOf(addedAt = 1_760_000_000_000L, fileModifiedAt = 1_761_000_000_000L)
        val without = videoOf(addedAt = 1_760_000_000_000L, fileModifiedAt = 0L)
        assertNotEquals(
            videoSection(withMtime, sort(SortField.DOWNLOAD_TIME)),
            videoSection(without, sort(SortField.DOWNLOAD_TIME))
        )
    }

    @Test
    fun `publish time sections use the month and missing dates are marked unknown`() {
        val jan = videoOf(addedAt = 1L, createdAt = 1_767_225_600_000L) // 2026-01-01 零点附近（UTC 近似）
        assertTrue(videoSection(jan, sort(SortField.PUBLISH_TIME)).matches(Regex("\\d{4}年\\d{1,2}月")))
        assertEquals(
            listOf("未知", "未知"),
            listOf(1, 2).map { videoSection(videoOf(addedAt = it.toLong()), sort(SortField.PUBLISH_TIME)) }
        )
    }

    @Test
    fun `view count and like count sorts use the count tier`() {
        assertEquals(
            "100+",
            videoSection(videoOf(addedAt = 1L, viewCount = 320), sort(SortField.COUNT))
        )
        assertEquals(
            "<100",
            videoSection(videoOf(addedAt = 1L, viewCount = 7), sort(SortField.COUNT, SortDirection.ASC))
        )
        assertEquals(
            "1千+",
            videoSection(videoOf(addedAt = 1L, likeCount = 1500), sort(SortField.LIKES))
        )
        assertEquals(
            "<100",
            videoSection(videoOf(addedAt = 1L, likeCount = null), sort(SortField.LIKES, SortDirection.DESC))
        )
    }

    @Test
    fun `bucket sections use count tiers for count and likes, first letters otherwise`() {
        assertEquals("100+", bucketSection("任意名字", 320, 0L, sort(SortField.COUNT)))
        assertEquals("<100", bucketSection("任意名字", 7, 0L, sort(SortField.COUNT, SortDirection.ASC)))
        assertEquals("1万+", bucketSection("任意名字", 7, 12_000L, sort(SortField.LIKES)))
        assertEquals("<100", bucketSection("任意名字", 7, 0L, sort(SortField.LIKES)))
        // 发布 / 下载时间对桶没有条目含义 → 回退到名称首字母。
        assertEquals("A", bucketSection("Aki", 7, 0L, sort(SortField.PUBLISH_TIME)))
        assertEquals("A", bucketSection("Aki", 7, 0L, sort(SortField.DOWNLOAD_TIME)))
        assertEquals("#", bucketSection("2026年1月", 7, 0L, sort(SortField.PUBLISH_TIME)))
    }
}
