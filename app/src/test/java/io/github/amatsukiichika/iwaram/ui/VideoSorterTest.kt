package io.github.amatsukiichika.iwaram.ui

import io.github.amatsukiichika.iwaram.data.VideoEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoSorterTest {

    private fun sort(field: SortField, direction: SortDirection) =
        SortState(field, mapOf(field to direction))

    private fun video(
        uri: String,
        title: String = uri,
        createdAt: Long? = null,
        addedAt: Long = 0L,
        viewCount: Int? = null,
        likeCount: Int? = null,
        fileModifiedAt: Long = 0L
    ) = VideoEntity(
        localUri = uri,
        fileName = "$uri.mp4",
        iwaraId = null,
        title = title,
        author = null,
        authorId = null,
        createdAt = createdAt,
        viewCount = viewCount,
        likeCount = likeCount,
        commentCount = null,
        rating = null,
        thumbnailUrl = null,
        localThumbnailPath = null,
        relPath = null,
        tagsCsv = null,
        metaFetched = true,
        addedAt = addedAt,
        fileModifiedAt = fileModifiedAt
    )

    private val a = video("a", title = "beta", createdAt = 100L, addedAt = 300L, viewCount = 50, likeCount = 200)
    private val b = video("b", title = "Alpha", createdAt = 300L, addedAt = 100L, viewCount = 500, likeCount = 50)
    private val c = video("c", title = "gamma", createdAt = null, addedAt = 200L, viewCount = 5000, likeCount = null)

    @Test
    fun `publish time descending puts newest first with missing dates last`() {
        assertEquals(
            listOf(b, a, c),
            VideoSorter.sortVideos(listOf(a, b, c), sort(SortField.PUBLISH_TIME, SortDirection.DESC))
        )
    }

    @Test
    fun `publish time ascending puts oldest first with missing dates last`() {
        assertEquals(
            listOf(a, b, c),
            VideoSorter.sortVideos(listOf(c, b, a), sort(SortField.PUBLISH_TIME, SortDirection.ASC))
        )
    }

    @Test
    fun `download time descending puts newest download first`() {
        assertEquals(
            listOf(a, c, b),
            VideoSorter.sortVideos(listOf(b, c, a), sort(SortField.DOWNLOAD_TIME, SortDirection.DESC))
        )
    }

    @Test
    fun `download time ascending puts oldest download first`() {
        assertEquals(
            listOf(b, c, a),
            VideoSorter.sortVideos(listOf(a, c, b), sort(SortField.DOWNLOAD_TIME, SortDirection.ASC))
        )
    }

    // 「下载时间 = 文件修改日期」的两段式比较器回归：取得到修改日期的行按其排，
    // 取不到（0，未匹配/SAF provider 不上报）的**恒垫底**、组内退回 addedAt 同方向排。
    // 未匹配视频（mtime=0）若被排到最顶部（单键升序置顶）即为回归。
    private val m1 = video("m1", fileModifiedAt = 500L, addedAt = 1L)
    private val m2 = video("m2", fileModifiedAt = 300L, addedAt = 999L)
    private val u1 = video("u1", fileModifiedAt = 0L, addedAt = 10_000L)
    private val u2 = video("u2", fileModifiedAt = 0L, addedAt = 20L)

    @Test
    fun `download newest sorts by file mtime and keeps unknown mtime last`() {
        // mtime 优先于 addedAt（m1 的 addedAt 最小却最新）；未知组内按 addedAt 降序。
        assertEquals(
            listOf(m1, m2, u1, u2),
            VideoSorter.sortVideos(listOf(u1, m2, u2, m1), sort(SortField.DOWNLOAD_TIME, SortDirection.DESC))
        )
    }

    @Test
    fun `download oldest sorts by file mtime ascending and keeps unknown mtime last`() {
        // 已知组按 mtime 升序（m2 < m1）；未知组垫底、按 addedAt 升序（u2 < u1）。
        assertEquals(
            listOf(m2, m1, u2, u1),
            VideoSorter.sortVideos(listOf(u1, m2, u2, m1), sort(SortField.DOWNLOAD_TIME, SortDirection.ASC))
        )
    }

    @Test
    fun `download sorts fall back to addedAt when no mtime known`() {
        // 三条都没有修改日期 → 完全退化为按 addedAt。
        assertEquals(
            listOf(a, c, b),
            VideoSorter.sortVideos(listOf(b, c, a), sort(SortField.DOWNLOAD_TIME, SortDirection.DESC))
        )
        assertEquals(
            listOf(b, c, a),
            VideoSorter.sortVideos(listOf(a, c, b), sort(SortField.DOWNLOAD_TIME, SortDirection.ASC))
        )
    }

    /**
     * 名称排序的分节回归（桶回退 / 同数值 tie-break 共用 nameOrder）：
     * 若直接按 `title.lowercase()` 排：ASCII 数字/符号（"2020…"、"#…"）排在所有字母
     * **前面**，中文/全角/符号排在**后面** —— 两堆都被 nameSection 归进 "#"，产生两个不相连
     * 的 # 标记。现在先按 sectionRank（# < A < … < Z）再按标题，同一分节必然连续。
     */
    @Test
    fun `section rank keeps hash section contiguous across ascii and cjk titles`() {
        val titles = listOf("2020 回顾", "#tag", "banana", "Apple", "中文标题", "★特别篇", "zeta")
        val asc = titles
            .mapIndexed { i, t -> video("v$i", title = t) }
            .sortedWith(VideoSorter.nameOrder(VideoEntity::title, desc = false))
        // 所有 "#" 档（非 a-z 开头）必须连续出现且只在开头一段；随后 A→Z 单调不减。
        val ranks = asc.map { VideoSorter.sectionRank(it.title) }
        assertEquals(0, ranks.count { it == 0 } - ranks.takeWhile { it == 0 }.size)
        assertTrue(ranks.zipWithNext().all { (x, y) -> x <= y })

        val desc = titles
            .mapIndexed { i, t -> video("v$i", title = t) }
            .sortedWith(VideoSorter.nameOrder(VideoEntity::title, desc = true))
        val descRanks = desc.map { VideoSorter.sectionRank(it.title) }
        // 降序：Z→A 单调不增，# 段恒在最后且连续。
        assertTrue(descRanks.zipWithNext().all { (x, y) -> x >= y })
        assertEquals(0, descRanks.last())
        assertTrue(descRanks.dropLastWhile { it == 0 }.last() > 0)
    }

    @Test
    fun `section rank maps letters to 1-26 and everything else to 0`() {
        assertEquals(1, VideoSorter.sectionRank("apple"))
        assertEquals(26, VideoSorter.sectionRank(" Zebra "))
        assertEquals(0, VideoSorter.sectionRank("2020"))
        assertEquals(0, VideoSorter.sectionRank("#tag"))
        assertEquals(0, VideoSorter.sectionRank("中文"))
        assertEquals(0, VideoSorter.sectionRank(""))
    }

    @Test
    fun `view count sort treats missing views as smallest in both directions`() {
        assertEquals(
            listOf(c, b, a),
            VideoSorter.sortVideos(listOf(a, b, c), sort(SortField.COUNT, SortDirection.DESC))
        )
        assertEquals(
            listOf(a, b, c),
            VideoSorter.sortVideos(listOf(c, b, a), sort(SortField.COUNT, SortDirection.ASC))
        )
    }

    @Test
    fun `like count sort puts most likes first and missing likes last`() {
        assertEquals(
            listOf(a, b, c),
            VideoSorter.sortVideos(listOf(b, c, a), sort(SortField.LIKES, SortDirection.DESC))
        )
        assertEquals(
            listOf(b, a, c),
            VideoSorter.sortVideos(listOf(c, a, b), sort(SortField.LIKES, SortDirection.ASC))
        )
    }

    private val authorBuckets = listOf(
        AuthorBucket("1", "B", 2, likes = 300),
        AuthorBucket("2", "A", 2, likes = 900),
        AuthorBucket("3", "C", 1, likes = 300)
    )

    @Test
    fun `author buckets sort by video count then name`() {
        assertEquals(
            listOf("A", "B", "C"),
            VideoSorter.sortAuthorBuckets(authorBuckets, sort(SortField.COUNT, SortDirection.DESC)).map { it.name }
        )
        assertEquals(
            listOf("C", "A", "B"),
            VideoSorter.sortAuthorBuckets(authorBuckets, sort(SortField.COUNT, SortDirection.ASC)).map { it.name }
        )
    }

    @Test
    fun `author buckets sort by total likes then name`() {
        // 点赞降序：A(900) 最前；B / C 同为 300，按名称升序 B 在 C 前。
        assertEquals(
            listOf("A", "B", "C"),
            VideoSorter.sortAuthorBuckets(authorBuckets, sort(SortField.LIKES, SortDirection.DESC)).map { it.name }
        )
        // 点赞升序：同为 300 的仍按名称升序（B、C），随后才是 900 的 A。
        assertEquals(
            listOf("B", "C", "A"),
            VideoSorter.sortAuthorBuckets(authorBuckets, sort(SortField.LIKES, SortDirection.ASC)).map { it.name }
        )
    }

    @Test
    fun `author buckets fall back to name ascending for publish and download sorts`() {
        assertEquals(
            listOf("A", "B", "C"),
            VideoSorter.sortAuthorBuckets(
                authorBuckets.reversed(),
                sort(SortField.PUBLISH_TIME, SortDirection.DESC)
            ).map { it.name }
        )
        assertEquals(
            listOf("A", "B", "C"),
            VideoSorter.sortAuthorBuckets(
                authorBuckets.reversed(),
                sort(SortField.DOWNLOAD_TIME, SortDirection.DESC)
            ).map { it.name }
        )
    }

    private val tagBuckets = listOf(
        TagBucket("t1", "night", 7, likes = 10),
        TagBucket("t2", "dance", 3, likes = 500),
        TagBucket("t3", "4k", 9, likes = 0)
    )

    @Test
    fun `tag buckets sort by video count then name`() {
        assertEquals(
            listOf("4k", "night", "dance"),
            VideoSorter.sortTagBuckets(tagBuckets, sort(SortField.COUNT, SortDirection.DESC)).map { it.name }
        )
        assertEquals(
            listOf("dance", "night", "4k"),
            VideoSorter.sortTagBuckets(tagBuckets, sort(SortField.COUNT, SortDirection.ASC)).map { it.name }
        )
    }

    @Test
    fun `tag buckets sort by total likes then name`() {
        assertEquals(
            listOf("dance", "night", "4k"),
            VideoSorter.sortTagBuckets(tagBuckets, sort(SortField.LIKES, SortDirection.DESC)).map { it.name }
        )
        assertEquals(
            listOf("4k", "night", "dance"),
            VideoSorter.sortTagBuckets(tagBuckets, sort(SortField.LIKES, SortDirection.ASC)).map { it.name }
        )
    }

    @Test
    fun `tag buckets fall back to name ascending for time fields`() {
        assertEquals(
            listOf("4k", "dance", "night"),
            VideoSorter.sortTagBuckets(tagBuckets.shuffled(), sort(SortField.PUBLISH_TIME, SortDirection.ASC))
                .map { it.name }
        )
        assertEquals(
            listOf("4k", "dance", "night"),
            VideoSorter.sortTagBuckets(tagBuckets.shuffled(), sort(SortField.DOWNLOAD_TIME, SortDirection.DESC))
                .map { it.name }
        )
    }
}
