package io.github.amatsukiichika.iwaram.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.amatsukiichika.iwaram.IwaraApp
import io.github.amatsukiichika.iwaram.data.APP_PREFS_NAME
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
        assertEquals(SortState.DEFAULT, vm.uiState.value.sort)

        vm.previewSort(SortState.DEFAULT.choose(SortField.LIKES))

        assertEquals(SortField.LIKES, vm.uiState.value.sort.field)
        assertEquals(SortDirection.DESC, vm.uiState.value.sort.direction())
    }

    @Test
    fun `choosing a field echoes immediately and toggles on the same field`() {
        val vm = VideoViewModel(app)

        vm.chooseSort(SortField.DOWNLOAD_TIME)
        assertEquals(SortField.DOWNLOAD_TIME, vm.uiState.value.sort.field)
        assertEquals(SortDirection.DESC, vm.uiState.value.sort.direction())

        vm.chooseSort(SortField.DOWNLOAD_TIME)
        assertEquals(SortDirection.ASC, vm.uiState.value.sort.direction())

        vm.commitSort()
        assertEquals(SortField.DOWNLOAD_TIME, vm.uiState.value.sort.field)
        assertEquals(SortDirection.ASC, vm.uiState.value.sort.direction())
    }

    @Test
    fun `preview echoes the caption and commit keeps it`() {
        val vm = VideoViewModel(app)

        val next = SortState.DEFAULT.choose(SortField.LIKES)
        vm.previewSort(next)
        assertEquals(next, vm.uiState.value.sort)
        vm.commitSort()
        assertEquals(next, vm.uiState.value.sort)

        vm.previewRatingFilter("ecchi")
        assertEquals("ecchi", vm.uiState.value.ratingFilter)
        vm.commitRatingFilter()
        assertEquals("ecchi", vm.uiState.value.ratingFilter)
    }

    @Test
    fun `committing a sort signals the list to scroll back to top`() = runBlocking {
        val vm = VideoViewModel(app)
        var signals = 0
        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            vm.sortCommitted.collect { signals += 1 }
        }
        vm.chooseSort(SortField.LIKES)
        delay(50)
        assertEquals("previewing the sort chip must not scroll yet", 0, signals)
        vm.commitSort()
        withTimeout(2_000) { while (signals < 1) delay(5) }
        assertEquals(1, signals)
        vm.commitSort()
        withTimeout(2_000) { while (signals < 2) delay(5) }
        assertEquals(2, signals)
        collector.cancel()
    }

    @Test
    fun `choosing a sort field requests the switch on the click frame`() = runBlocking {
        val vm = VideoViewModel(app)
        var requests = 0
        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            vm.sortRequested.collect { requests += 1 }
        }
        vm.chooseSort(SortField.LIKES)
        withTimeout(2_000) { while (requests < 1) delay(5) }
        assertEquals(1, requests)
        // 点击同一帧已经回显新字段（菜单收起动画还没结束）。
        assertEquals(SortField.LIKES, vm.uiState.value.sort.field)
        collector.cancel()
    }

    @Test
    fun `sort commit finishes even when the recomputed list equals the old one`() = runBlocking {
        val vm = VideoViewModel(app)
        val before = vm.recomputeTick.value
        vm.chooseSort(SortField.LIKES)
        vm.commitSort()
        withTimeout(2_000) { vm.recomputeTick.first { it > before } }
        assertTrue(vm.recomputeTick.value > before)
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
