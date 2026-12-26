package io.github.amatsukiichika.iwaram.ui.browse

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Person
import io.github.amatsukiichika.iwaram.ui.components.PressButton as Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import io.github.amatsukiichika.iwaram.ui.components.PressTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import io.github.amatsukiichika.iwaram.data.GlobalFilterHolder
import io.github.amatsukiichika.iwaram.data.IwaraAccount
import io.github.amatsukiichika.iwaram.data.IwaraClient
import io.github.amatsukiichika.iwaram.data.IwaraImageItem
import io.github.amatsukiichika.iwaram.data.IwaraPostItem
import io.github.amatsukiichika.iwaram.data.IwaraProfileData
import io.github.amatsukiichika.iwaram.data.IwaraVideoItem
import io.github.amatsukiichika.iwaram.data.VideoEntity
import io.github.amatsukiichika.iwaram.data.filterBy
import io.github.amatsukiichika.iwaram.data.localVideoKeys
import io.github.amatsukiichika.iwaram.data.videoKeys
import io.github.amatsukiichika.iwaram.i18n.tr
import io.github.amatsukiichika.iwaram.ui.DiagLog
import io.github.amatsukiichika.iwaram.ui.FastScrollbarBasicWithBubble
import io.github.amatsukiichika.iwaram.ui.components.ScrollToTopButton
import io.github.amatsukiichika.iwaram.ui.components.animateScrollToTop
import io.github.amatsukiichika.iwaram.ui.components.scrollToTopBottomPadding
import io.github.amatsukiichika.iwaram.ui.components.scrollToTopBottomPaddingOverlaid
import io.github.amatsukiichika.iwaram.ui.components.debugAwareErrorText
import io.github.amatsukiichika.iwaram.ui.components.glassScrollBackdropSource
import io.github.amatsukiichika.iwaram.ui.components.rememberGlassScrollBackdrop
import kotlin.math.roundToInt
import io.github.amatsukiichika.iwaram.ui.VideoCard
import io.github.amatsukiichika.iwaram.ui.VideoViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/* ---------- 作者页通用分页组件（原 IwaraProfilePage.kt 分页区块） ---------- */
/** 单个分段的分页状态（每段独立加载，互不阻塞）。 */
internal data class PagedState<T>(
    val items: List<T> = emptyList(),
    val page: Int = 0,
    val end: Boolean = false,
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null
)

/** 解析资料失败（在线内容拉不到）时的占位。 */
@Composable
internal fun OnlineFailedHint(onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                tr("在线内容加载失败", "Failed to load online content"),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 32.dp)
            )
            Spacer(Modifier.size(12.dp))
            TextButton(onClick = onRetry) { Text(tr("重试", "Retry")) }
        }
    }
}

/** 离线 / 无在线内容时的分段占位。 */
@Composable
internal fun OfflineHint(unmatchedLocal: Boolean, offlineText: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            if (unmatchedLocal) tr("未匹配 iwara，无在线内容", "Not matched to iwara; no online content") else offlineText,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp)
        )
    }
}

/**
 * 归一 target 不可用（既没有 handle 也没有 UUID）时的占位。
 *
 * 这种作者构造不出任何在线请求（重试也没用），页内直接说明「信息不完整」；
 * 从本地库「未指定」桶进来的再加一句为什么没有在线内容。
 */
@Composable
internal fun TargetUnavailableHint(showUnmatchedNote: Boolean) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                tr("该用户信息不完整", "User information is incomplete"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 32.dp)
            )
            if (showUnmatchedNote) {
                Spacer(Modifier.size(8.dp))
                Text(
                    tr(
                        "未匹配 iwara，无在线内容",
                        "Not matched to iwara; no online content"
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 32.dp)
                )
            }
        }
    }
}

/** 「在线可用性还没确定」时的占位（正在解析资料）—— 不能误显示成"需要联网"。 */
@Composable
internal fun SegmentLoading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

/**
 * 关注 / 粉丝关系列表二级页（从计数点进来）。
 * 复用 `PagedAccountList` 与 `loadFollowing` / `loadUserFollowers`。
 */

/**
 * 作者页网格的连续滚动条（视频 / 图片 / 帖子三段共用）。
 *
 * 轨道顶部从吸顶药丸栏（悬浮搜索栏）下沿开始，不穿过顶栏；头部是网格的通栏首项，
 * 按 [headerHeightPx] 的实测头高把通栏头计入真实像素进度，头滚出前后比例连续。
 *
 * @param topPaddingPx  轨道顶部下沿（吸顶块实测高，px）
 * @param headerHeightPx 通栏首项总高（作者信息 + 吸顶占位，px）
 * @param emptyLabel    拖动气泡文案（作者名）；null = 不画（非作者页调用点保持原样）
 */
@Composable
internal fun ProfileGridScrollbar(
    state: LazyGridState,
    /** 轨道顶端（px）：= 视频卡片区域上边缘（吸顶块下沿），在测量相位读、随其移动同步。 */
    topPaddingPx: () -> Int,
    headerHeightPx: () -> Int,
    emptyLabel: String?,
    /** 拖动开始/结束回调：供页面把「正在拖滚动条」并入玻璃背景冻结判据。 */
    onDraggingChange: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (emptyLabel == null) return
    FastScrollbarBasicWithBubble(
        state = state,
        markers = emptyList(),
        modifier = modifier
            .fillMaxHeight()
            .padding(end = 2.dp)
            // 轨道顶端贴在卡片区域上边缘：吸顶块未锁定前随它一起上移，锁定后停在它下沿。
            // 只在测量相位读高度（滚动时不重组侧边栏，只重新测量这一条）。
            .layout { measurable, constraints ->
                val top = topPaddingPx().coerceIn(0, constraints.maxHeight.coerceAtLeast(0))
                val placeable = measurable.measure(
                    constraints.copy(
                        minHeight = 0,
                        maxHeight = (constraints.maxHeight - top).coerceAtLeast(0)
                    )
                )
                // 宽度必须回报实测宽度：本块只包着 16dp 滚动条，回报 constraints.maxWidth 会把
                //   整块撑成整屏宽、place(0, top) 又把它贴在左边 ⇒ 父级 CenterEnd 对齐失效，
                //   滚动条跑到屏幕左侧。高度仍占满整列，拖动气泡继续以视口中心定位。
                layout(placeable.width.coerceIn(constraints.minWidth, constraints.maxWidth), constraints.maxHeight) {
                    placeable.place(0, top)
                }
            },
        headerItemCount = 1,
        headerHeightPx = headerHeightPx,
        emptyLabel = emptyLabel,
        onDraggingChange = onDraggingChange
    )
}

/* ---------- 内容容器 ---------- */

@Composable
internal fun <T> PagedGrid(
    state: PagedState<T>,
    columns: GridCells,
    emptyHint: String,
    gridState: LazyGridState,
    header: @Composable () -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    key: (T) -> Any,
    /** 连续滚动条：拖动气泡文案；null = 不画（非作者页调用点保持原样）。 */
    scrollbarEmptyLabel: String? = null,
    /** 轨道顶端（px，测量相位读取）。 */
    scrollbarTopPaddingPx: () -> Int = { 0 },
    /** 通栏首项（作者信息 + 吸顶占位）总高（px）。 */
    scrollbarHeaderHeightPx: () -> Int = { 0 },
    /** 骨架形态（视频 / 图片 / 帖子）与揭示键前缀（区分不同分段的已播标记）。 */
    skeletonKind: FeedSkeletonKind = FeedSkeletonKind.VIDEO,
    revealKeyPrefix: String = "pagedGrid",
    itemContent: @Composable (T) -> Unit
) {
    val scope = rememberCoroutineScope()
    // 滚动期可冻结的内容级源：拖动时停录（长列表掉帧大头），回顶按钮采样上一帧。
    val scrollBackdrop = rememberGlassScrollBackdrop()
    // 拖滚动条不走手势滚动（走 requestScrollToItem），**不会**置 isScrollInProgress ⇒ 单独记「scrub 中」并入冻结判据。
    var scrollbarDragging by remember { mutableStateOf(false) }
    val showTop by remember {
        derivedStateOf { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0 }
    }
    // 图片/帖子同样可能在偏移分页的页边界重复；Lazy 容器不允许重复 key，先唯一化再渲染。
    val itemKeys = remember(state.items, key) { uniqueLazyKeys(state.items) { key(it).toString() } }
    Box(Modifier.fillMaxSize()) {
        SkeletonShimmerHost(
            Modifier.fillMaxSize(),
            enabled = state.loading && state.error == null
        ) {
        LazyVerticalGrid(
            state = gridState,
            columns = columns,
            modifier = Modifier.fillMaxSize().glassScrollBackdropSource(scrollBackdrop) { gridState.isScrollInProgress || scrollbarDragging },
            // 顶部 12dp 由首项（通栏头部）自带；网格间距与骨架一致用 GRID_CARD_GAP（8dp）。
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(GRID_CARD_GAP),
            verticalArrangement = Arrangement.spacedBy(GRID_CARD_GAP)
        ) {
            // 头部 = 通栏首 item（作者信息 + 吸顶块占位），与「视频」栏同一条滚动链。
            item(span = { GridItemSpan(maxLineSpan) }, key = "__header__") { header() }
            if (state.items.isEmpty() && state.loading && state.error == null) {
                // 首屏骨架：与真实卡片同构（视频 12 / 图片 15 / 帖子 8，铺满整屏并多出一截），不显示居中转圈。
                items(
                    count = skeletonKind.firstCount,
                    key = { "__sk_first_$it" },
                    contentType = { "skeleton" }
                ) {
                    skeletonKind.SkeletonCard(Modifier.fillMaxWidth())
                }
            } else if (state.items.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "__placeholder__") {
                    // 懒布局子项高度约束无限，占位给固定高度才能居中。
                    Box(
                        Modifier.fillMaxWidth().height(280.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        SegmentPlaceholder(state, emptyHint, onRetry)
                    }
                }
            } else {
                itemsIndexed(state.items, key = { index, _ -> itemKeys[index] }, contentType = { _, _ -> "content" }) { index, _ ->
                    SkeletonRevealItem(
                        key = "$revealKeyPrefix:${itemKeys[index]}",
                        row = index / skeletonKind.columns
                    ) {
                        itemContent(state.items[index])
                    }
                }
                // 翻页占位：底部追加同构骨架卡（视频 4 / 图片 6 / 帖子 2）。
                if (state.loading) {
                    items(
                        count = skeletonKind.footerCount,
                        key = { "__sk_footer_$it" },
                        contentType = { "skeleton" }
                    ) {
                        skeletonKind.SkeletonCard(Modifier.fillMaxWidth())
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    PagedFooter(state, onLoadMore, onRetry)
                }
            }
        }
        }   // 骨架微光宿主到此结束
        // 连续滚动条（顶端贴着吸顶块下沿 / 卡片区域上边缘，随其同步移动）。
        ProfileGridScrollbar(
            state = gridState,
            topPaddingPx = scrollbarTopPaddingPx,
            headerHeightPx = scrollbarHeaderHeightPx,
            emptyLabel = scrollbarEmptyLabel,
            onDraggingChange = { scrollbarDragging = it },
            modifier = Modifier.align(Alignment.CenterEnd)
        )
        // 统一落点：与主页底栏同高（底栏块高 + 手势条 + 13dp），不再贴屏幕底。
        ScrollToTopButton(
            visible = showTop,
            onClick = { scope.launch { gridState.animateScrollToTop() } },
            bottomPadding = scrollToTopBottomPaddingOverlaid(),
            endPadding = 24.dp,
            backdrop = scrollBackdrop
        )
    }
}

@Composable
internal fun PagedAccountList(
    state: PagedState<IwaraAccount>,
    emptyHint: String,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    /** 回传整个账号对象（含 UUID）—— 作者页凭它直接拉内容，省掉一次 profile 解析。 */
    onOpen: (IwaraAccount) -> Unit
) {
    if (state.items.isEmpty() && state.loading && state.error == null) {
        // 12 行同构账号占位：铺满整屏并多出一截。
        SkeletonColumn(contentPadding = PaddingValues(12.dp), spacing = 8.dp) {
            repeat(12) { SkeletonAccountRow() }
        }
        return
    }
    if (state.items.isEmpty()) {
        SegmentPlaceholder(state, emptyHint, onRetry)
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        itemsIndexed(
            state.items,
            key = { _, account -> account.id ?: account.username ?: account.name ?: account.hashCode().toString() }
        ) { index, account ->
            SkeletonRevealItem(key = "account:$index:${account.id ?: account.username ?: account.name}", row = index) {
                AccountListRow(account = account, onOpen = { onOpen(account) })
            }
        }
        if (state.loading) {
            item(key = "__sk_footer__") {
                SkeletonShimmerHost(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(4) { SkeletonAccountRow() }
                    }
                }
            }
        }
        item(key = "__footer__") {
            PagedFooter(state, onLoadMore, onRetry)
        }
    }
}

/** 列表/网格底部：加载中（骨架占位由调用方紧邻铺出）/ 加载更多 / 出错重试。 */
@Composable
internal fun <T> PagedFooter(state: PagedState<T>, onLoadMore: () -> Unit, onRetry: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
        when {
            // 加载中已由同构骨架卡 / 骨架行占位（见 PagedGrid / PagedAccountList），这里不再叠转圈。
            state.loading -> Unit
            state.error != null -> TextButton(onClick = onRetry) { Text(tr("重试", "Retry")) }
            !state.end -> TextButton(onClick = onLoadMore) { Text(tr("加载更多", "Load more")) }
            else -> Text(
                tr("没有更多了", "No more items"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 空 / 错误 / 加载占位（首屏）。 */
@Composable
internal fun <T> SegmentPlaceholder(state: PagedState<T>, emptyHint: String, onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
            state.loading -> CircularProgressIndicator()
            state.error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    // 普通模式显示人话，debug 开关打开时显示原样技术串
                    debugAwareErrorText(state.error),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
                Spacer(Modifier.size(12.dp))
                TextButton(onClick = onRetry) { Text(tr("重试", "Retry")) }
            }
            else -> Text(emptyHint, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
