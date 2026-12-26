package io.github.amatsukiichika.iwaram.ui.browse

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import io.github.amatsukiichika.iwaram.ui.components.PressTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.amatsukiichika.iwaram.ui.components.GlassTopBar
import io.github.amatsukiichika.iwaram.ui.components.TOP_BAR_CONTENT_HEIGHT
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.amatsukiichika.iwaram.data.imageKeys
import io.github.amatsukiichika.iwaram.data.postKeys
import io.github.amatsukiichika.iwaram.data.videoKeys
import io.github.amatsukiichika.iwaram.ui.components.PillSegment
import io.github.amatsukiichika.iwaram.i18n.tr
import io.github.amatsukiichika.iwaram.ui.components.PageSurface
import io.github.amatsukiichika.iwaram.ui.components.pageSwitchSpec
import io.github.amatsukiichika.iwaram.ui.components.PillSelector
import io.github.amatsukiichika.iwaram.ui.components.SearchPhase
import io.github.amatsukiichika.iwaram.ui.components.TagSuggestionRow
import io.github.amatsukiichika.iwaram.ui.components.shouldCommitOnDefocus
import kotlinx.coroutines.delay

/** 探索页（底栏「视频」tab）：订阅/视频/图片/帖子 四段内容 + 排序/分级/搜索/tag 检索/作者筛选。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IwaraExploreScreen(
    cvm: IwaraClientViewModel,
    actions: IwaraNavActions,
    /** 悬浮玻璃底栏高度 → 各网格底部 contentPadding（内容穿到栏后）。 */
    bottomPadding: Dp = 0.dp,
    /**
     * 顶栏占位高度：由 MainActivity 的静态材质条实测后下发（内容体见 MainTopBar.kt 的 [MainTopBar]）。
     *
     * 悬浮顶栏（分段栏 + 搜索/tag 块）已移到主 tab 的 `AnimatedContent` 之外：材质盒满宽，
     * 若仍随 tab 横滑，切页时它的左/右边界会扫入屏幕内，表现为顶栏边缘一条竖线划入。
     * 本页不再自行测量，只把该高度喂给各网格。
     * 值 = 页面条自身高度 + [TOP_BAR_CONTENT_HEIGHT]（App 顶栏那一格）。
     */
    topPadding: Dp = 0.dp,
    /** 主页面在最上层（没有二级页 / 播放页压着）时，返回键才先收搜索。 */
    backEnabled: Boolean = true
) {
    // 分段提升到 VM：切 tab 不丢、顶栏刷新与播放页作者筛选可感知。
    val segment = cvm.videoSegment
    // 搜索状态由 VM 持有（SearchPhase + 输入文字 + query/tag）—— 页面级 remember 会在切 tab / 重进页面时重置。
    val searchQuery by cvm.searchQuery.collectAsStateWithLifecycle()
    val tagSuggestions by cvm.tagSuggestions.collectAsStateWithLifecycle()
    // 当前 tag 筛选是一组（多标签，全都含）
    val activeTags by cvm.searchTags.collectAsStateWithLifecycle()
    // 回填只在 VM.expandSearch() 里做（从收起态展开时一次）；这里不再监听展开态 ——
    //   监听会在旋转/切 tab 重建时冲掉用户还没提交的输入。
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    // 返回键：搜索展开 / 结果在屏时先收搜索，收回小球并清结果，再让下一次返回走主界面层级返回。
    //   键盘在屏时系统先吃掉第一次返回（只收键盘）→ IME 下降沿落到「展开无焦点」，再按一次才走到这里。
    BackHandler(
        enabled = backEnabled &&
            (cvm.searchExpanded || searchQuery.isNotBlank() || activeTags.isNotEmpty())
    ) {
        focusManager.clearFocus()
        keyboard?.hide()
        cvm.clearSearch("返回键")
        cvm.collapseSearch()
    }

    // 顶栏已提升到 MainActivity 的主 Scaffold（固定不随页面滑动），这里只负责内容。
    // 内容区铺满整页，网格顶部 contentPadding 预留顶栏高度，卡片因此从顶栏底下穿过。
    // 见 GlassBackdrop.kt 里 GlassTopBar 的结构约束。
    Box(
        Modifier
            .fillMaxSize()
            // 点内容区空白（卡片之间的空隙）算「点输入框外」：交还焦点、收键盘，落到「展开无焦点」。
            //   卡片自己的点击会先消费按下事件（Compose 主遍历子节点优先），所以点卡片照常打开，
            //   滚动拖动也会因手势被消费而取消本次 tap，不会误触。
            .pointerInput(Unit) {
                detectTapGestures {
                    if (cvm.searchPhase == SearchPhase.EDITING) {
                        focusManager.clearFocus()
                        keyboard?.hide()
                    }
                }
            }
    ) {
        // 页面条的实测高度不再由本页测量：悬浮顶栏已移入 MainActivity 那条静态材质条
        //   （见 [IwaraExploreScreen] 的 topPadding 参数说明），高度由它实测后下发。

        // 背景源由各网格自建（滚动期可冻结的内容级源），回顶按钮消费网格那一份。
        Box(Modifier.fillMaxSize()) {

        // 内容区：按方向左右滑动切换（与本地页 modeContent 同规格：300ms 滑动 + 220ms 淡入淡出）。
        // 搜索/筛选结果视为最左的独立一档（index = -1），方向按内容序判定；query 一并进 key，
        // 让"再搜一次"也能带走方向动画，而不是硬切。
        // 结果态由 query/tag 决定，与"搜索框是否持有焦点"无关：收键盘、切 tab 回来结果都还在。
        val showSearchResults = activeTags.isNotEmpty() || searchQuery.isNotBlank()
        val tab = if (showSearchResults) ExploreTab(-1, searchQuery) else ExploreTab(segment.ordinal, null)
        // 内层分段（关注/视频/图片/帖子/搜索）各自保存状态：切走再切回时恢复滚动位置，
        //   而不是回到顶部重来。key 取分段身份；搜索档额外带上 query（换词转场时新旧两档会
        //   同时组合，同 key 会互相覆盖保存状态）。
        val saveableStateHolder = rememberSaveableStateHolder()
        AnimatedContent(
            targetState = tab,
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds(),
            transitionSpec = pageSwitchSpec(
                androidx.compose.ui.platform.LocalDensity.current
            ) { target, initial -> if (target.index >= initial.index) 1 else -1 },
            label = "exploreContent"
        ) { t ->
            PageSurface() {
            // 分段内容各自进 SaveableStateProvider：切走的那个分段保留滚动位置/列表状态，
            //   切回来时恢复（而不是从顶部重来）。搜索档的 key 带上 query —— 两次搜索同时在
            //   转场里组合（新旧各一份）时，key 不能相同，否则旧的那份会在退场时覆盖新档状态。
            saveableStateHolder.SaveableStateProvider(
                key = if (t.index == -1) "search:" + t.query.orEmpty() else "segment:" + t.index
            ) {
                when (t.index) {
                    -1 -> SearchResultsGrid(cvm, t.query.orEmpty(), actions, bottomPadding, topPadding = topPadding)
                    Segment.SUBSCRIBED.ordinal -> VideosGrid(cvm, actions, subscribedOnly = true, bottomPadding, topPadding = topPadding)
                    Segment.VIDEOS.ordinal -> VideosGrid(cvm, actions, subscribedOnly = false, bottomPadding, topPadding = topPadding)
                    Segment.IMAGES.ordinal -> ImagesGrid(cvm, actions, bottomPadding, topPadding = topPadding)
                    else -> PostsList(cvm, actions, bottomPadding, topPadding = topPadding)
                }
            }
            }
        }
        }   // Box(内容区)

        // 本页不再自己绘制顶栏：材质与内容都由 MainActivity 那条静态材质条绘制
        //   （内容体见 MainTopBar.kt 的 [MainTopBar]），本页只留内容区（网格），
        //   顶部占位高度由 `topPadding` 下发。
    }
}

/** 探索页内容身份：index 决定滑动方向（搜索/筛选结果固定 = -1，其余 = [Segment] 序号），query 仅搜索档有意义。 */
private data class ExploreTab(val index: Int, val query: String?)

@Composable
fun VideosGrid(
    cvm: IwaraClientViewModel,
    actions: IwaraNavActions,
    subscribedOnly: Boolean,
    /** 悬浮底栏高度 → 网格底部 contentPadding（内容穿到栏后）。 */
    bottomPadding: Dp = 0.dp,
    /** 悬浮顶栏高度 → 网格顶部 contentPadding（内容从条底下穿过）。 */
    topPadding: Dp = 0.dp,
) {
    val state by (if (subscribedOnly) cvm.subscribed else cvm.videos).collectAsStateWithLifecycle()
    val session by cvm.session.collectAsStateWithLifecycle()
    if (subscribedOnly && !session.loggedIn && !session.checking) {
        LoginRequiredPanel(tr("订阅流需要登录后使用", "Sign in to use the subscription feed"))
        return
    }
    // key 里带上 `session.checking` —— 冷启动时"已登录但凭证还没换新"窗口里拉到的订阅数据
    // 不可信（见 IwaraClientViewModel.loadMoreSubscribed 的说明）；会话就绪（checking 翻 false）
    // 时这里会重跑，但列表已有内容就直接跳过（见下）。不可信数据由 VM 的 `subscribedTrusted`
    // 在用户下一次翻页/重试时自愈：那时 load 会强制从第 0 页重拉。
    LaunchedEffect(subscribedOnly, session.loggedIn, session.checking) {
        // 内层分段用 SaveableStateProvider 保留滚动位置：切回来时列表非空，这里不能再补拉一页。
        //   FeedPager.load(force = false) 只挡 loading/endReached，分页器被重置后挡不住，
        //   白拉一页还会把恢复的滚动位置顶掉。只有空列表才首拉。
        if (state.items.isNotEmpty()) return@LaunchedEffect
        // 冷启动"已登录但凭证还没换新"窗口里拉到的订阅数据不可信；此时列表为空，
        //   force = true 让 VM 从第 0 页重拉（见 IwaraClientViewModel.loadMoreSubscribed 的说明）。
        if (subscribedOnly) cvm.loadMoreSubscribed(force = true) else cvm.loadMoreVideos(force = true)
    }
    // 全局筛选器在渲染前过最后一道 —— 过滤实现收在 InfiniteGrid 内部
    // （所有在线列表共用一处，调用处只声明"怎么取键"）。
    InfiniteGrid(
        items = state.items,
        loading = state.loading,
        endReached = state.endReached,
        error = state.error,
        onLoadMore = { if (subscribedOnly) cvm.loadMoreSubscribed() else cvm.loadMoreVideos() },
        onRetry = {
            if (subscribedOnly) cvm.loadMoreSubscribed(force = true) else cvm.loadMoreVideos(force = true)
        },
        emptyHint = if (subscribedOnly) tr("还没有订阅内容", "No subscriptions yet") else tr("暂无视频", "No videos yet"),
        globalFilter = ::videoKeys,
        bottomPadding = bottomPadding,
        topPadding = topPadding,
        itemKey = { it.id.orEmpty().ifEmpty { it.hashCode().toString() } },
    ) { video ->
        OnlineVideoCard(video, actions)
    }
}

@Composable
private fun SearchResultsGrid(
    cvm: IwaraClientViewModel,
    query: String,
    actions: IwaraNavActions,
    bottomPadding: Dp = 0.dp,
    /** 悬浮顶栏高度 → 网格顶部 contentPadding。 */
    topPadding: Dp = 0.dp,
) {
    val state by cvm.searchResults.collectAsStateWithLifecycle()
    // 搜索结果为空时要说清"当前有几条看不见的规则在起作用"。
    // 搜索框展开时排序/分级 chip 被隐藏（见上方 `if (!searchMode)`），但 `rating` 依然会带进
    // `/search` 请求 —— 而界面上看不到这条隐藏规则。
    val rating by cvm.rating.collectAsStateWithLifecycle()
    val defaultR18 by cvm.defaultR18.collectAsStateWithLifecycle()
    LaunchedEffect(query) { if (state.items.isEmpty()) cvm.loadMoreSearch() }
    val ratingHint: (@Composable () -> Unit)? = if (rating == "all") null else {
        {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 10.dp)
            ) {
                Text(
                    tr(
                        "当前分级筛选是「${if (rating == "ecchi") "只看 R18" else "只看一般"}」，可能把它过滤掉了",
                        "The rating filter is “${if (rating == "ecchi") "R18 only" else "general only"}”, which may be hiding it"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
                if (defaultR18) {
                    // 这份 ecchi 是「默认 R18」设置项强制的：清除按钮无用（会被再强制回去），
                    // 只能如实提示去哪儿关。
                    Text(
                        tr("关闭「默认 R18」以查看全部分级", "Turn off “Default R18” to see every rating"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
                    )
                } else {
                    TextButton(onClick = { cvm.setRating("all") }) { Text(tr("改看全部内容", "Show all content")) }
                }
            }
        }
    }
    // 全局筛选器：搜索结果同样要过最后一道。
    InfiniteGrid(
        items = state.items,
        loading = state.loading,
        endReached = state.endReached,
        error = state.error,
        onLoadMore = { cvm.loadMoreSearch() },
        onRetry = { cvm.retrySearch() },
        emptyHint = tr("没有找到相关视频", "No matching videos"),
        globalFilter = ::videoKeys,
        emptyExtra = ratingHint,
        bottomPadding = bottomPadding,
        topPadding = topPadding,
        itemKey = { it.id.orEmpty().ifEmpty { it.hashCode().toString() } },
    ) { video ->
        OnlineVideoCard(video, actions)
    }
}

@Composable
fun ImagesGrid(cvm: IwaraClientViewModel, actions: IwaraNavActions, bottomPadding: Dp = 0.dp, topPadding: Dp = 0.dp) {
    val state by cvm.images.collectAsStateWithLifecycle()
    // 登录感知 key：LaunchedEffect(Unit) 只在首次组合跑一次，登录后进入页面不加载、
    // 首拉失败也不重试。守卫防循环：items 非空不 force（FeedPager 的 force=true 会
    // 从第 0 页重拉），loading 中不重复触发；翻页交给 InfiniteGrid.onLoadMore。
    val session by cvm.session.collectAsStateWithLifecycle()
    // 图片流需要登录：未登录时给登录入口，而不是一句"暂无图片"让人以为站点没内容。
    // （与订阅段同一个 LoginRequiredPanel；顶栏刷新在 VM 的 loadMoreImages 里同样被拦。）
    if (!session.loggedIn && !session.checking) {
        LoginRequiredPanel(tr("图片流需要登录后使用", "Sign in to use the image feed"))
        return
    }
    LaunchedEffect(session.loggedIn) {
        if (session.loggedIn && cvm.images.value.let { it.items.isEmpty() && !it.loading }) {
            cvm.loadMoreImages(force = true)
        }
    }
    // 全局筛选器：图片列表不含标签字段，故只过名字规则（见 imageKeys）。
    InfiniteGrid(
        items = state.items,
        loading = state.loading,
        endReached = state.endReached,
        error = state.error,
        onLoadMore = { cvm.loadMoreImages() },
        onRetry = { cvm.loadMoreImages(force = true) },
        // 与骨架一致：固定三列（不再按 120dp 自适应；360dp 宽的手机原本只排两列）。
        columns = GridCells.Fixed(3),
        emptyHint = tr("暂无图片", "No images yet"),
        globalFilter = ::imageKeys,
        bottomPadding = bottomPadding,
        topPadding = topPadding,
        skeletonKind = FeedSkeletonKind.IMAGE,
        itemKey = { it.id.orEmpty().ifEmpty { it.hashCode().toString() } },
    ) { image ->
        ImageCardOnline(
            image = image,
            onClick = { actions.openImage(image) },
            onLongClick = { actions.openImageActions(image) },
            onAuthorClick = { image.user?.let { actions.openAccountProfile(it) } }
        )
    }
}

@Composable
fun PostsList(cvm: IwaraClientViewModel, actions: IwaraNavActions, bottomPadding: Dp = 0.dp, topPadding: Dp = 0.dp) {
    val state by cvm.posts.collectAsStateWithLifecycle()
    // 同 ImagesGrid，登录感知 key + 防循环守卫。
    val session by cvm.session.collectAsStateWithLifecycle()
    // 同 ImagesGrid：帖子流同样需要登录，未登录时给出登录入口。
    if (!session.loggedIn && !session.checking) {
        LoginRequiredPanel(tr("帖子流需要登录后使用", "Sign in to use the posts feed"))
        return
    }
    LaunchedEffect(session.loggedIn) {
        if (session.loggedIn && cvm.posts.value.let { it.items.isEmpty() && !it.loading }) {
            cvm.loadMorePosts(force = true)
        }
    }
    // 全局筛选器：帖子列表同样不含标签字段，故只过名字规则。
    InfiniteGrid(
        items = state.items,
        loading = state.loading,
        endReached = state.endReached,
        error = state.error,
        onLoadMore = { cvm.loadMorePosts() },
        onRetry = { cvm.loadMorePosts(force = true) },
        columns = GridCells.Fixed(1),
        emptyHint = tr("暂无帖子", "No posts yet"),
        globalFilter = ::postKeys,
        bottomPadding = bottomPadding,
        topPadding = topPadding,
        skeletonKind = FeedSkeletonKind.POST,
        itemKey = { it.id.orEmpty().ifEmpty { it.hashCode().toString() } },
    ) { post ->
        PostCard(
            post = post,
            onClick = { actions.openPost(post) },
            onAuthorClick = { post.user?.let { actions.openAccountProfile(it) } }
        )
    }
}
