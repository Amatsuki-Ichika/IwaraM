package io.github.amatsukiichika.iwaram.ui.browse

import io.github.amatsukiichika.iwaram.data.IwaraVideoItem
import io.github.amatsukiichika.iwaram.data.VideoEntity
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 作者页「视频」栏来源筛选的回归守卫。
 *
 * 「全部」是唯一的主列表（在线顺序），「本地」只列本地；纯本地作者没有在线标识时，
 * 「全部」必须回退到本地而不是空页。
 */
class AuthorRowSelectionTest {

    private fun online(id: String) = IwaraVideoItem(id = id, title = id)

    private fun local(uri: String) = VideoEntity(
        localUri = uri,
        fileName = "$uri.mp4",
        iwaraId = null,
        title = uri,
        author = "author",
        authorId = "author",
        createdAt = null,
        viewCount = null,
        likeCount = null,
        commentCount = null,
        rating = null,
        thumbnailUrl = null,
        localThumbnailPath = null,
        relPath = null,
        tagsCsv = null,
        metaFetched = false,
        addedAt = 0L
    )

    private fun keys(rows: List<AuthorVideoRow>) = rows.map {
        when (it) {
            is AuthorVideoRow.LocalV -> "L:" + it.video.localUri
            is AuthorVideoRow.OnlineV -> "O:" + it.item.id
        }
    }

    @Test
    fun `all shows the online list when online content is available`() {
        val rows = authorRowsFor(
            source = SOURCE_ALL,
            online = listOf(online("a"), online("b")),
            local = listOf(local("f1")),
            onlineAvailable = true
        )
        assertEquals(listOf("O:a", "O:b"), keys(rows))
    }

    @Test
    fun `all falls back to local videos when the author has no online identity`() {
        val rows = authorRowsFor(
            source = SOURCE_ALL,
            online = emptyList(),
            local = listOf(local("f1"), local("f2")),
            onlineAvailable = false
        )
        assertEquals(listOf("L:f1", "L:f2"), keys(rows))
    }

    @Test
    fun `local shows only local videos`() {
        val rows = authorRowsFor(
            source = SOURCE_LOCAL,
            online = listOf(online("a")),
            local = listOf(local("f1")),
            onlineAvailable = true
        )
        assertEquals(listOf("L:f1"), keys(rows))
    }
}
