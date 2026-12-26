package io.github.amatsukiichika.iwaram.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 排序状态机的纯逻辑回归：
 * - 默认「发布时间 新→旧（降序）」；
 * - 没选过的字段第一次选中为「最新 / 最多」（降序）；
 * - 再点同一项切换升 / 降序；
 * - 四项各自记住自己的方向。
 */
class SortStateTest {

    @Test
    fun `default is publish time descending`() {
        val state = SortState.DEFAULT
        assertEquals(SortField.PUBLISH_TIME, state.field)
        assertEquals(SortDirection.DESC, state.direction())
        assertEquals(SortDirection.DESC, state.direction(SortField.PUBLISH_TIME))
    }

    @Test
    fun `menu fields are publish time, download time, count and likes`() {
        assertEquals(
            listOf(SortField.PUBLISH_TIME, SortField.DOWNLOAD_TIME, SortField.COUNT, SortField.LIKES),
            SortField.entries
        )
    }

    @Test
    fun `unselected fields default to descending (newest or most first)`() {
        val state = SortState.DEFAULT
        assertEquals(SortDirection.DESC, state.direction(SortField.DOWNLOAD_TIME))
        assertEquals(SortDirection.DESC, state.direction(SortField.COUNT))
        assertEquals(SortDirection.DESC, state.direction(SortField.LIKES))
    }

    @Test
    fun `first selection of a field is descending`() {
        val state = SortState.DEFAULT.choose(SortField.LIKES)
        assertEquals(SortField.LIKES, state.field)
        assertEquals(SortDirection.DESC, state.direction())
    }

    @Test
    fun `choosing the same field toggles its direction`() {
        val desc = SortState.DEFAULT.choose(SortField.DOWNLOAD_TIME)
        assertEquals(SortDirection.DESC, desc.direction())
        val asc = desc.choose(SortField.DOWNLOAD_TIME)
        assertEquals(SortField.DOWNLOAD_TIME, asc.field)
        assertEquals(SortDirection.ASC, asc.direction())
        val back = asc.choose(SortField.DOWNLOAD_TIME)
        assertEquals(SortDirection.DESC, back.direction())
    }

    @Test
    fun `tapping the default publish field toggles descending to ascending`() {
        val state = SortState.DEFAULT.choose(SortField.PUBLISH_TIME)
        assertEquals(SortField.PUBLISH_TIME, state.field)
        assertEquals(SortDirection.ASC, state.direction())
    }

    @Test
    fun `each field remembers its own direction`() {
        var state = SortState.DEFAULT
        state = state.choose(SortField.LIKES)     // 点赞第一次：最多（降序）
        assertEquals(SortDirection.DESC, state.direction())
        state = state.choose(SortField.LIKES)     // 点赞再点：最少（升序）
        assertEquals(SortDirection.ASC, state.direction())
        state = state.choose(SortField.COUNT)     // 切到播放量：第一次 → 最多（降序）
        assertEquals(SortField.COUNT, state.field)
        assertEquals(SortDirection.DESC, state.direction())
        state = state.choose(SortField.LIKES)     // 切回点赞：仍是记住的升序
        assertEquals(SortField.LIKES, state.field)
        assertEquals(SortDirection.ASC, state.direction())
    }

    @Test
    fun `choosing a different field stores its direction so it is remembered`() {
        val state = SortState.DEFAULT.choose(SortField.COUNT)
        assertEquals(SortDirection.DESC, state.directions[SortField.COUNT])
        assertEquals(SortDirection.DESC, state.directions[SortField.PUBLISH_TIME])
    }
}
