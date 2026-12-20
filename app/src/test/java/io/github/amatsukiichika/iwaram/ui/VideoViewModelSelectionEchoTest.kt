package io.github.amatsukiichika.iwaram.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.amatsukiichika.iwaram.IwaraApp
import io.github.amatsukiichika.iwaram.data.APP_PREFS_NAME
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 排序 / 分级选择必须立即回显到 [UiState]，不能等后台重算落定。
 *
 * 这两个字段同时驱动菜单触发药丸的文案与宽度：如果标签晚于关闭动画才变，
 * 收起会按旧宽度落点、长标签还会在旧宽的副本里换行。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = IwaraApp::class)
class VideoViewModelSelectionEchoTest {

    private lateinit var app: IwaraApp

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences(APP_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun `sort chip label echoes before the background recompute settles`() {
        val vm = VideoViewModel(app)
        assertEquals(SortMode.NEWEST, vm.uiState.value.sortMode)

        vm.setSortMode(SortMode.NAME_ASC)

        assertEquals(SortMode.NAME_ASC, vm.uiState.value.sortMode)
    }

    @Test
    fun `preview echoes the caption and commit keeps it`() {
        val vm = VideoViewModel(app)

        vm.previewSortMode(SortMode.NAME_ASC)
        assertEquals(SortMode.NAME_ASC, vm.uiState.value.sortMode)
        vm.commitSortMode()
        assertEquals(SortMode.NAME_ASC, vm.uiState.value.sortMode)

        vm.previewRatingFilter("ecchi")
        assertEquals("ecchi", vm.uiState.value.ratingFilter)
        vm.commitRatingFilter()
        assertEquals("ecchi", vm.uiState.value.ratingFilter)
    }

    @Test
    fun `rating chip label echoes immediately on select and clear`() {
        val vm = VideoViewModel(app)
        assertEquals("all", vm.uiState.value.ratingFilter)

        vm.setRatingFilter("ecchi")
        assertEquals("ecchi", vm.uiState.value.ratingFilter)

        vm.clearRatingFilter()
        assertEquals("all", vm.uiState.value.ratingFilter)
    }
}
