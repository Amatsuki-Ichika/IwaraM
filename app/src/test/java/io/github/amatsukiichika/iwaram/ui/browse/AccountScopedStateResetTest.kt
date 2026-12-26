package io.github.amatsukiichika.iwaram.ui.browse

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import io.github.amatsukiichika.iwaram.IwaraApp
import io.github.amatsukiichika.iwaram.data.IwaraImageItem
import io.github.amatsukiichika.iwaram.data.IwaraPlaylist
import io.github.amatsukiichika.iwaram.data.IwaraSession
import io.github.amatsukiichika.iwaram.data.IwaraVideoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 账号级状态必须在三种换账号路径上清空（Robolectric：ViewModel 需要 Application 上下文）。
 *
 * 这些槽位装的是"上一个账号能看到什么"。曾经 logout() 只清了关注/点赞，播放列表与评论
 * 原样留着，而 `PlaylistsOverlay` 又只在 `loaded == false` 时才重新拉取 —— B 登录后直接看到
 * A 的播放列表。收藏分页器同理：只在 items 为空时强制刷新，于是 B 的下一页被追加到 A 的列表后面。
 */
@RunWith(RobolectricTestRunner::class)
// 单元测试变体的 manifest 里没有 android:name，Robolectric 默认只会造一个裸 Application；
// 这里显式指定，否则测试拿到的是 android.app.Application，转不成 IwaraApp。
@Config(sdk = [34], application = IwaraApp::class)
class AccountScopedStateResetTest {

    private fun newViewModel(): IwaraClientViewModel =
        IwaraClientViewModel(ApplicationProvider.getApplicationContext<IwaraApp>())

    private fun IwaraClientViewModel.seedAccountScopedState() {
        _playlists.value = IwaraClientViewModel.PlaylistsState(
            items = listOf(IwaraPlaylist(id = "pl-1", title = "A 的播放列表")),
            loaded = true
        )
        commentsByTarget[commentsKey("video", "video-1")] = IwaraClientViewModel.CommentsState(
            type = "video",
            targetId = "video-1",
            title = "A 正在看的作品",
            items = emptyList()
        )
        followStates["author-1"] = true
        likeStates["video:video-1"] = true
        // 私密视频访问权也是账号级状态：好友表、待办表、打底标记、确认受限的 id 都必须随账号清空。
        friendStates["friend-1"] = true
        pendingFriendStates["pending-1"] = true
        friendsSeeded = true
        friendsComplete = true
        blockedPrivateVideoIds["private-1"] = true
        // 账号级分页器：直接向内部 FeedPager 种数据（公开的加载函数要求登录且走网络，单测不可用）。
        // load 在 viewModelScope 上执行，Robolectric 主线程 idle 后数据才会落进状态。
        subscribedPager.load { listOf(IwaraVideoItem(id = "sub-1")) }
        favoriteVideosPager.load { listOf(IwaraVideoItem(id = "fav-1")) }
        favoriteImagesPager.load { listOf(IwaraImageItem(id = "fav-img-1")) }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `logout moves the session epoch so in-flight account results are dropped`() {
        val vm = newViewModel()
        val before = vm.sessionEpoch.get()

        vm.logout()

        val after = vm.sessionEpoch.get()
        assertTrue("登出必须推进账号代际", after != before)
        assertTrue(accountResultIsStale(before, after))
        assertFalse(accountResultIsStale(after, after))
    }

    @Test
    fun `a session expiring moves the session epoch before the reset coroutine runs`() {
        val vm = newViewModel()
        val before = vm.sessionEpoch.get()

        IwaraSession.listener?.onSessionExpired()

        assertTrue("过期回调必须同步推进代际", vm.sessionEpoch.get() != before)
    }

    @Test
    fun `comment state is keyed per target so two panels cannot overwrite each other`() {
        val vm = newViewModel()
        vm.commentsByTarget[commentsKey("video", "a")] = IwaraClientViewModel.CommentsState(
            type = "video", targetId = "a", title = "A"
        )
        vm.commentsByTarget[commentsKey("image", "b")] = IwaraClientViewModel.CommentsState(
            type = "image", targetId = "b", title = "B"
        )

        assertEquals("a", vm.commentsState("video", "a").targetId)
        assertEquals("b", vm.commentsState("image", "b").targetId)
        val missing = vm.commentsState("video", "missing")
        assertEquals("缺少条目时返回带目标标识的空态", "missing", missing.targetId)
        assertTrue("空态不应有内容", missing.items.isEmpty())
        assertFalse(
            "同一 id 的不同目标类型也必须是不同槽位",
            commentsKey("video", "a") == commentsKey("image", "a")
        )
    }

    @Test
    fun `logout clears the account scoped state so the next account cannot inherit it`() {
        val vm = newViewModel()
        vm.seedAccountScopedState()
        // 先确认种子确实落进分页器：否则下面的"清空"断言会空转通过。
        assertTrue("订阅流的分页器必须先有数据", vm.subscribed.value.items.isNotEmpty())
        assertTrue("收藏视频的分页器必须先有数据", vm.favoriteVideos.value.items.isNotEmpty())
        assertTrue("收藏图片的分页器必须先有数据", vm.favoriteImages.value.items.isNotEmpty())

        vm.logout()

        assertTrue("播放列表必须清空", vm.playlists.value.items.isEmpty())
        assertFalse("loaded 必须复位，否则覆盖层不会重新拉取", vm.playlists.value.loaded)
        assertTrue("关注快照必须清空", vm.followStates.isEmpty())
        assertTrue("点赞快照必须清空", vm.likeStates.isEmpty())
        assertTrue("好友快照必须清空", vm.friendStates.isEmpty())
        assertTrue("待办好友快照必须清空", vm.pendingFriendStates.isEmpty())
        assertFalse("好友打底标记必须复位", vm.friendsSeeded)
        assertFalse("好友完整性标记必须复位", vm.friendsComplete)
        assertTrue("确认受限的私密视频必须清空", vm.blockedPrivateVideoIds.isEmpty())
        assertTrue("评论面板必须回到初始态", vm.commentsByTarget.isEmpty())
        // 三个账号级分页器必须回到初始态：漏掉任一个，B 登录后都会接着看到 A 的列表。
        assertEquals("订阅流必须回到初始态", FeedState<IwaraVideoItem>(), vm.subscribed.value)
        assertEquals("收藏视频必须回到初始态", FeedState<IwaraVideoItem>(), vm.favoriteVideos.value)
        assertEquals("收藏图片必须回到初始态", FeedState<IwaraImageItem>(), vm.favoriteImages.value)
    }

    @Test
    fun `a friend seed started under the previous account is dropped after a reset`() {
        val vm = newViewModel()
        vm.friendStates["old-friend"] = true
        // 请求发出时记下代际；返回前用户登出/换号（代际推进、状态清空）。
        val capturedEpoch = vm.sessionEpoch.get()
        vm.resetAccountScopedState()

        // 迟到的结果必须整份丢弃，不能把上一个账号的好友写进新会话。
        assertFalse(
            applyFriendSeedResult(
                capturedEpoch,
                vm.sessionEpoch.get(),
                listOf("a", "b"),
                emptyList(),
                vm.friendStates,
                vm.pendingFriendStates
            )
        )
        assertTrue("上一个账号的好友不能留下", vm.friendStates.isEmpty())
        assertTrue("上一个账号的待办不能留下", vm.pendingFriendStates.isEmpty())

        // 当前代际的结果正常写入。
        assertTrue(
            applyFriendSeedResult(
                vm.sessionEpoch.get(),
                vm.sessionEpoch.get(),
                listOf("a"),
                emptyList(),
                vm.friendStates,
                vm.pendingFriendStates
            )
        )
        assertTrue(vm.friendStates["a"] == true)
    }

    @Test
    fun `a pending friend added while the seed is in flight survives the late seed result`() {
        val vm = newViewModel()
        val epoch = vm.sessionEpoch.get()
        // 打底请求发出后、结果返回前，用户成功发出了好友请求（待办）。
        vm.pendingFriendStates["new-pending"] = true
        assertTrue(
            applyFriendSeedResult(
                epoch,
                vm.sessionEpoch.get(),
                listOf("a"),
                emptyList(),
                vm.friendStates,
                vm.pendingFriendStates
            )
        )
        assertTrue("服务端快照里的好友要写入", vm.friendStates["a"] == true)
        assertTrue("打底期间发出的待办不能被迟到的快照清掉", vm.pendingFriendStates["new-pending"] == true)
    }

    @Test
    fun `accepted friend leaves pending and pending edge never counts as friend`() {
        val vm = newViewModel()
        val epoch = vm.sessionEpoch.get()
        vm.pendingFriendStates["bob"] = true
        vm.friendStates["carol"] = true
        assertTrue(
            applyFriendSeedResult(
                epoch,
                vm.sessionEpoch.get(),
                acceptedIds = listOf("bob"),
                pendingIds = listOf("carol", "dave"),
                friendStates = vm.friendStates,
                pendingFriendStates = vm.pendingFriendStates
            )
        )
        assertTrue("对方已通过后应成为好友", vm.friendStates["bob"] == true)
        assertTrue("已成为好友后应从待办移除", vm.pendingFriendStates["bob"] != true)
        assertTrue("服务端标为待办的边仍是待办", vm.pendingFriendStates["dave"] == true)
        assertTrue("待办不是好友，不授予私密访问权", vm.friendStates["carol"] != true)
    }

    @Test
    fun `pending friend cache round-trips per account`() {
        val app = ApplicationProvider.getApplicationContext<IwaraApp>()
        app.repository.setPendingFriendIds("acct-a", setOf("u-1", "u-2"))
        assertEquals(setOf("u-1", "u-2"), app.repository.getPendingFriendIds("acct-a"))
        assertTrue("另一个账号不能读到别人的待办缓存", app.repository.getPendingFriendIds("acct-b").isEmpty())
        app.repository.setPendingFriendIds("acct-a", emptySet())
        assertTrue("待办清空后缓存也要清空", app.repository.getPendingFriendIds("acct-a").isEmpty())
    }

    @Test
    fun `account writes from an older epoch are dropped`() {
        val vm = newViewModel()
        val epoch = vm.sessionEpoch.get()
        var wrote = false
        vm.writeIfCurrentAccount(epoch) { wrote = true }
        assertTrue("同代际的写入必须执行", wrote)

        vm.sessionEpoch.incrementAndGet()
        wrote = false
        vm.writeIfCurrentAccount(epoch) { wrote = true }
        assertFalse("登出/换号后旧代际的写入必须丢弃", wrote)
    }

    @Test
    fun `a session expiring clears the same slots as an explicit logout`() {
        val vm = newViewModel()
        vm.seedAccountScopedState()
        assertTrue("订阅流的分页器必须先有数据", vm.subscribed.value.items.isNotEmpty())
        assertTrue("收藏视频的分页器必须先有数据", vm.favoriteVideos.value.items.isNotEmpty())
        assertTrue("收藏图片的分页器必须先有数据", vm.favoriteImages.value.items.isNotEmpty())

        // 真实路径：IwaraSession 在续期失败后清凭证并回调 VM.init 注册的 listener。
        // 回调可能来自 OkHttp 线程，VM 用 viewModelScope 回到主线程再清。
        IwaraSession.listener?.onSessionExpired()
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue("播放列表必须清空", vm.playlists.value.items.isEmpty())
        assertFalse("loaded 必须复位", vm.playlists.value.loaded)
        assertTrue("评论面板必须回到初始态", vm.commentsByTarget.isEmpty())
        assertTrue("关注快照必须清空", vm.followStates.isEmpty())
        assertTrue("好友快照必须清空", vm.friendStates.isEmpty())
        assertTrue("待办好友快照必须清空", vm.pendingFriendStates.isEmpty())
        assertFalse("好友打底标记必须复位", vm.friendsSeeded)
        assertFalse("好友完整性标记必须复位", vm.friendsComplete)
        assertTrue("确认受限的私密视频必须清空", vm.blockedPrivateVideoIds.isEmpty())
        assertEquals("订阅流必须回到初始态", FeedState<IwaraVideoItem>(), vm.subscribed.value)
        assertEquals("收藏视频必须回到初始态", FeedState<IwaraVideoItem>(), vm.favoriteVideos.value)
        assertEquals("收藏图片必须回到初始态", FeedState<IwaraImageItem>(), vm.favoriteImages.value)
    }
}
