package io.github.amatsukiichika.iwaram.ui.browse

import io.github.amatsukiichika.iwaram.data.IwaraImageItem
import io.github.amatsukiichika.iwaram.data.IwaraVideoItem
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「播放页被作者页盖住时，从作者页打开视频」的层序判定。
 *
 * 回归场景：播放页 → 点作者 → 作者页盖在播放页上 → 点视频。旧实现直接复用底下那个播放页，
 * 它只会从"被盖让位"的位置滑回（看起来从左侧怪异地归位），而且作者页关掉后原视频已经没了。
 * 正确行为是把原播放页快照成下层，新播放页按新层序号滑入；上层页面全部关掉后再恢复下层。
 */
class PlayerStackTest {

    private fun page(seq: Long, overlay: IwaraOverlay) = OverlayEntry(seq, overlay)

    private fun profile(username: String) = IwaraOverlay.Profile(username = username)

    @Test
    fun `player below an author page is hidden and must be saved before a new video opens`() {
        val stack = listOf(page(5L, profile("alice")))
        assertTrue(playerHiddenBehindOverlay(stack, playerSeq = 2L, showingPlayer = true))
    }

    @Test
    fun `player above the author page is not hidden`() {
        // 作者页 → 进视频：播放页序号更大，本来就画在最上面。
        val stack = listOf(page(2L, profile("alice")))
        assertFalse(playerHiddenBehindOverlay(stack, playerSeq = 5L, showingPlayer = true))
    }

    @Test
    fun `a closed player is never hidden`() {
        val stack = listOf(page(5L, profile("alice")))
        assertFalse(playerHiddenBehindOverlay(stack, playerSeq = 2L, showingPlayer = false))
    }

    @Test
    fun `an action sheet above the player does not count as a covering page`() {
        // 动作面板是独立窗口、不占页面栈，打开视频前会先被弹掉。
        val stack = listOf(page(5L, IwaraOverlay.VideoActions(IwaraVideoItem())))
        assertFalse(playerHiddenBehindOverlay(stack, playerSeq = 2L, showingPlayer = true))
    }

    @Test
    fun `saved player stays hidden while a higher page remains`() {
        val stack = listOf(page(5L, profile("alice")))
        assertFalse(savedPlayerUncovered(stack, savedSeq = 2L))
    }

    @Test
    fun `saved player is restored once no higher page remains`() {
        assertTrue(savedPlayerUncovered(emptyList(), savedSeq = 2L))
        val onlyLower = listOf(page(1L, profile("bob")))
        assertTrue(savedPlayerUncovered(onlyLower, savedSeq = 2L))
    }

    @Test
    fun `an action sheet left in the stack does not block the restore`() {
        val stack = listOf(page(9L, IwaraOverlay.ImageActions(IwaraImageItem())))
        assertTrue(savedPlayerUncovered(stack, savedSeq = 2L))
    }
}
