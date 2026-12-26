package io.github.amatsukiichika.iwaram.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.Dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import io.github.amatsukiichika.iwaram.ui.components.PressFilterChip as FilterChip
import androidx.compose.material3.Icon
import io.github.amatsukiichika.iwaram.ui.components.PressInputChip as InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import io.github.amatsukiichika.iwaram.i18n.tr
import io.github.amatsukiichika.iwaram.ui.browse.CompactSearchSlot
import io.github.amatsukiichika.iwaram.ui.browse.SearchResultChip
import io.github.amatsukiichika.iwaram.ui.browse.RATING_OPTIONS
import io.github.amatsukiichika.iwaram.ui.browse.SEARCH_ROW_HEIGHT
import io.github.amatsukiichika.iwaram.ui.components.AnchorMenu
import io.github.amatsukiichika.iwaram.ui.components.AnchorMenuItem
import io.github.amatsukiichika.iwaram.ui.components.ScrollToTopButton
import io.github.amatsukiichika.iwaram.ui.components.SearchFocusEvent
import io.github.amatsukiichika.iwaram.ui.components.SearchPhase
import io.github.amatsukiichika.iwaram.ui.browse.SelectorChip
import io.github.amatsukiichika.iwaram.ui.browse.TagFilterRow
import io.github.amatsukiichika.iwaram.ui.components.TagSuggestionRow
import io.github.amatsukiichika.iwaram.ui.browse.accentChipColors
import io.github.amatsukiichika.iwaram.ui.browse.accentInputChipColors
import io.github.amatsukiichika.iwaram.ui.browse.GRID_CARD_GAP
import io.github.amatsukiichika.iwaram.ui.components.animateScrollToTop
import io.github.amatsukiichika.iwaram.ui.components.PillSegment
import io.github.amatsukiichika.iwaram.ui.components.PageSurface
import io.github.amatsukiichika.iwaram.ui.components.pageSwitchSpec
import io.github.amatsukiichika.iwaram.ui.components.PillSelector
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import io.github.amatsukiichika.iwaram.ui.components.TOP_BAR_CONTENT_HEIGHT
import io.github.amatsukiichika.iwaram.ui.components.ReportMainContentScrollActivity
import io.github.amatsukiichika.iwaram.ui.components.glassScrollBackdropSource
import io.github.amatsukiichika.iwaram.ui.components.rememberGlassScrollBackdrop
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.amatsukiichika.iwaram.data.VideoEntity
import io.github.amatsukiichika.iwaram.data.linkIwaraId
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 检索/导入进度条。
 *
 * **自己订阅 [VideoViewModel.scanProgress]**，不让 [LibraryScreen] 顶层读进度状态：
 * 进度若是 `UiState` 的字段，每个进度 tick 都会换掉整个 UiState ⇒ `videos: List<>` 不稳定
 * ⇒ 网格无法跳过重组 ⇒ 扫描期间整个网格每 tick 重组。进度独立成流、只被这一个小组件订阅后，
 * 一个 tick 只重组这一小块。
 */
@Composable
internal fun ImportProgressBar(vm: VideoViewModel) {
    val progress by vm.scanProgress.collectAsStateWithLifecycle()
    AnimatedVisibility(visible = progress.running) {
        Column {
            LinearProgressIndicator(
                progress = {
                    if (progress.total > 0) progress.done.toFloat() / progress.total else 0f
                },
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = if (progress.total > 0) {
                    "${progress.label}  ${progress.done}/${progress.total}"
                } else progress.label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
            )
        }
    }
}

/**
 * 本地页当前视图滚回顶部：回顶按钮与「排序切换后自动回顶」共用同一个入口，
 * 动画统一走 [animateScrollToTop]（交给列表自带的 `animateScrollToItem(0)`，
 * 远距离时由它自己边动画边按步长跳过条目，速度连续、无预跳）。
 */
private suspend fun scrollLibraryListToTop(
    mode: LibraryMode,
    gridState: LazyGridState,
    authorState: LazyListState,
    tagState: LazyListState
) {
    when (mode) {
        LibraryMode.VIDEO -> gridState.animateScrollToTop()
        LibraryMode.AUTHOR -> authorState.animateScrollToTop()
        LibraryMode.TAG -> tagState.animateScrollToTop()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(
    vm: VideoViewModel,
    onOpenVideo: (VideoEntity) -> Unit,
    onImport: () -> Unit,
    /**
     * 进作者二级页。
     * [authorKey] = 本地分组键（`VideoEntity.authorId`，未匹配时为 `UNKNOWN_AUTHOR_KEY`）；
     * [authorName] = 显示名（缺失时作者页回退到分组键）。
     */
    onOpenAuthor: (authorKey: String, authorName: String?) -> Unit = { _, _ -> },
    /** 本地卡片长按：打开统一的本地动作面板（匹配 / 检查完整性 / 移除 / 彻底删除）。 */
    onOpenLocalActions: (VideoEntity) -> Unit = {},
    /**
     * **只有主页面在最上层时**，返回键才去"逐层清除筛选"。
     * 上层压着二级页/播放页/抽屉时，返回属于那一层 —— 否则从作者页/播放页返回时，
     * 这一按会被本页吃掉、顺手把筛选（药丸）清掉。
     */
    backEnabled: Boolean = true,
    /**
     * 搜索框的三态。提升到 MainActivity（主 tab 的 AnimatedContent 之外）才跨 tab 存活：
     * 顶栏子树在切 tab 时会销毁重建，页面级 remember 保不住「展开到哪儿」。
     */
    searchPhase: SearchPhase = SearchPhase.COLLAPSED,
    /** 顶栏搜索框的事件出口（转移规则集中在 SearchInteraction.reduceSearchPhase）。 */
    onSearchEvent: (SearchFocusEvent) -> Unit = {},
    /**
     * 悬浮玻璃底栏高度 → 四视图列表底部 contentPadding
     * （底栏后内容要穿过去，尾部空白由 contentPadding 承担，玻璃后面不露白块）。
     */
    bottomPadding: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp(0f),
    /**
     * 顶栏占位高度：由 MainActivity 的静态材质条实测后下发（内容体见 MainTopBar.kt 的 [MainTopBar]）。
     *
     * 悬浮顶栏（药丸栏 + 搜索行）已移到主 tab 的 `AnimatedContent` 之外：材质盒满宽，
     * 若仍随 tab 横滑，切页时它的左/右边界会扫入屏幕内，表现为顶栏边缘一条竖线划入。
     * 本页不再自行测量，只把该高度作为各视图的 `contentPadding(top)`。
     * 值 = 页面条自身高度 + [TOP_BAR_CONTENT_HEIGHT]（App 顶栏那一格）。
     */
    topPadding: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp(0f)
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    // 点内容区空白 = 「点输入框外」：交还焦点、收键盘（本地库是实时过滤，搜索词与结果保留）。
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    // 搜索框展开/结果态 → 搜索词 → 筛选 → 分级，返回键逐层清除，清空后返回才退出应用。
    //   搜索框那一层是新增的第一层：它会先收成小球（保留与 Iwara 页一致的心智模型）。
    BackHandler(
        enabled = backEnabled &&
            (searchPhase != SearchPhase.COLLAPSED ||
                state.query.isNotBlank() ||
                state.activeFilter != null ||
                (!state.defaultR18 && state.ratingFilter != "all"))
    ) {
        if (searchPhase != SearchPhase.COLLAPSED) {
            vm.setQuery("")
            onSearchEvent(SearchFocusEvent.Clear)
        } else if (state.query.isNotBlank()) {
            vm.setQuery("")
        } else if (state.activeFilter != null) {
            vm.clearFilter()
        } else {
            vm.clearRatingFilter()
        }
    }

    // 顶栏（标题/数量/刷新/设置）已提升到 MainActivity 主 Scaffold，这里只负责内容。
    // 内容区铺满整页，顶部由网格的 contentPadding 预留顶栏高度，滚动时卡片从顶栏底下穿过。
    //
    // 结构约束（见 GlassBackdrop.kt 的注释）：
    // ① 背景源挂在内容那一层上，回顶按钮是它的兄弟节点（消费点不在录制子树内，防自采样 SIGSEGV）；
    // ② 顶栏是覆盖层，其高度必须喂回内容的 contentPadding(top)，否则首行被压在条底下。
    Box(
        modifier = Modifier
            .fillMaxSize()
            // 点内容区空白（卡片之间的空隙）算「点输入框外」：交还焦点、收键盘，落到「展开无焦点」。
            //   卡片自身的点击会先消费按下事件，滚动拖动会取消本次 tap，正常交互不受影响。
            .pointerInput(searchPhase) {
                detectTapGestures {
                    if (searchPhase == SearchPhase.EDITING) {
                        focusManager.clearFocus()
                        keyboard?.hide()
                    }
                }
            }
    ) {
        // 滚动期可冻结的内容级背景源：拖动时停录，回顶按钮采样上一帧。
        val topBackdrop = rememberGlassScrollBackdrop()
        // 页面条的实测高度不再由本页测量：悬浮顶栏已移入 MainActivity 那条静态材质条
        //   （见 [LibraryScreen] 的 topPadding 参数说明），高度由它实测后下发。

        // 三个视图的滚动状态**提升到页面级** —— 因为"回顶按钮"必须待在**录制子树之外**。
        //   录制层包住整个内容区（`glassScrollBackdropSource` 在下面那层 Box 上），按钮若留在各模式内部
        //   就落在录制子树里了 ⇒ 违反库的"消费点不得位于源的录制子树内"（自采样 SIGSEGV）。
        //   副作用（正向）：切模式时滚动位置不再重建。
        val allState = rememberLazyGridState()
        val authorState = rememberLazyListState()
        // 标签云也有自己的 LazyColumn：状态提升到这里，滚动门才能看到它（见下面的 scrolling）。
        val tagState = rememberLazyListState()
        val pageScope = rememberCoroutineScope()
        // 拖滚动条不走手势滚动（走 requestScrollToItem），**不会**置 isScrollInProgress ⇒ 单独记「scrub 中」，
        //   并入下面的玻璃背景冻结判据：否则拖动期间每帧全屏重录背景，UI 线程掉帧。
        var scrollbarDragging by remember { mutableStateOf(false) }
        // 同一个判据喂两处：本页顶栏那条冻结门 + 宿主的整屏录制门（MainActivity）。
        val scrolling: () -> Boolean = {
            scrollbarDragging || when (state.mode) {
                LibraryMode.VIDEO -> allState.isScrollInProgress
                LibraryMode.AUTHOR -> authorState.isScrollInProgress
                LibraryMode.TAG -> tagState.isScrollInProgress
            }
        }
        ReportMainContentScrollActivity(scrolling)

        // 排序切换（点击同一帧开始）：视频视图走「逐卡上翻」：可见卡片上翻退场 → 跳到顶部并按新顺序
        //   重排 → 顶端卡片下翻入场；作者 / 标签视图直接提交并用回顶同款滚动动画回到顶部。
        //   排序菜单自己的收起弹簧并行进行，两者互不等待。
        //   视频视图的顺序重算在翻转开始时就发起（与退场动画并行），退场结束立刻换入新顺序，
        //   中间不再等后台重算而出现空白闪屏；退场期间列表冻结为点击时的旧列表，既保住上翻对象，
        //   也避免 LazyGrid 先按旧首项 key 锚到新下标再跳回。
        val sortFlip = remember { SortFlipController() }
        var sortFrozenVideos by remember { mutableStateOf<List<VideoEntity>?>(null) }
        LaunchedEffect(vm) {
            vm.sortRequested.collectLatest {
                val mode = vm.uiState.value.mode
                if (mode != LibraryMode.VIDEO) {
                    vm.commitSort()
                    pageScope.launch { scrollLibraryListToTop(mode, allState, authorState, tagState) }
                    return@collectLatest
                }
                val videosBefore = vm.uiState.value.videos
                val visibleKeys = allState.layoutInfo.visibleItemsInfo
                    .sortedBy { it.index }
                    .mapNotNull { info -> videosBefore.getOrNull(info.index)?.localUri }
                try {
                    if (visibleKeys.isEmpty()) {
                        // 空视口没有可翻转的卡片：直接重排，等重算落定后请求回顶。
                        val tickBefore = vm.recomputeTick.value
                        vm.commitSort()
                        vm.recomputeTick.first { it > tickBefore }
                        allState.requestScrollToItem(0)
                    } else {
                        sortFrozenVideos = videosBefore
                        sortFlip.startOut(visibleKeys)
                        // 与退场动画并行：后台立刻按新排序重算（通常远早于退场结束）。
                        val tickBefore = vm.recomputeTick.value
                        vm.commitSort()
                        val outMs = SORT_FLIP_OUT_MS +
                            SORT_FLIP_STAGGER_MS * visibleKeys.lastIndex.coerceAtLeast(0) + 20L
                        delay(outMs)
                        // 等新顺序落进 UiState（旧列表一直冻结显示）；等的是重算完成计数而不是列表实例，
                        // 重排结果与原列表恰好相等时也不会卡住。
                        vm.recomputeTick.first { it > tickBefore }
                        // 同一帧内换入新列表并请求回到 index 0。requestScrollToItem 会清掉
                        // lastKnownFirstItemKey —— 否则数据变更时 LazyGrid 按旧首项 key 把滚动位置
                        // 锚到它在新顺序里的下标，表现就是「本来在顶部、切完跑到下面去」。
                        sortFrozenVideos = null
                        allState.requestScrollToItem(0)
                        sortFlip.startIn()
                        delay(
                            SORT_FLIP_IN_MS.toLong() +
                                SORT_FLIP_STAGGER_MS * (SORT_FLIP_IN_COUNT - 1) + 30L
                        )
                        sortFlip.finish()
                    }
                } finally {
                    // 被下一次点击取消（collectLatest）时复位，卡片不能停在隐藏态。
                    sortFrozenVideos = null
                    sortFlip.finish()
                }
            }
        }

        Box(
            Modifier
                .fillMaxSize()
                .glassScrollBackdropSource(topBackdrop, scrolling)
        ) {
            // 内容区：按方向左右滑动切换（右往左进时向左推，左往右进时向右推）
            AnimatedContent(
                targetState = state.mode,
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds(),
                transitionSpec = pageSwitchSpec(
                    androidx.compose.ui.platform.LocalDensity.current
                ) { target, initial -> if (target.ordinal >= initial.ordinal) 1 else -1 },
                label = "modeContent"
            ) { mode ->
                PageSurface() {
                when (mode) {
                    LibraryMode.VIDEO -> {
                        // 分段标记由 VideoViewModel 在后台线程随 UiState 算好。
                        val markers = state.videoMarkers
                        Box(Modifier.fillMaxSize()) {
                            // 背景源已提升到页面级（`topBackdrop`，与回顶按钮共用），
                            //   这里不再各自 `rememberGlassViewBackdrop()`，避免两层嵌套录制白付成本。
                            //   网格自己铺满整个区域（顶部 contentPadding = 悬浮条高度）⇒ 卡片会**从顶栏底下穿过**。
                            // 拖动滚动条期间把卡片降级为骨架（见 [LocalScrubbingCards]）：
                            //   拖动每帧落位一屏新卡片，封面加载 + 标签行 subcompose 是那一帧的主要成本；
                            //   骨架高度与真实卡片逐像素一致，松手立刻恢复，排布不跳。
                            CompositionLocalProvider(LocalScrubbingCards provides scrollbarDragging) {
                                VideoGrid(
                                    // 排序过渡期间冻结为旧列表，等交接那一帧再切到新顺序。
                                    videos = sortFrozenVideos ?: state.videos,
                                    showTags = state.showTags,
                                    showR18Tag = state.showR18Tag,
                                    onOpenVideo = onOpenVideo,
                                    onTagClick = vm::selectTag,
                                    onLongClick = onOpenLocalActions,
                                    onImport = onImport,
                                    onAuthorClick = { v ->
                                        onOpenAuthor(v.authorId ?: VideoViewModel.UNKNOWN_AUTHOR_KEY, v.author)
                                    },
                                    // 被任意一层筛选（搜索 / 分类 / 全局）藏掉的条数：
                                    // 筛空时换一条空态文案（不然会显示"还没有视频，导入…"）
                                    hiddenByFilter = state.hiddenByFilter,
                                    state = allState,
                                    bottomPadding = bottomPadding,
                                    // 顶栏是覆盖层，首行需为其让出高度。
                                    topPadding = topPadding,
                                    sortFlip = sortFlip
                                )
                            }
                            // 换在线同款连续滚动条（拖动实时滚）+ 居中分节气泡；
                            //   左右 12dp 对称后滚动条悬浮右缘，不再占位。
                            //   轨道顶部让出悬浮顶栏：节点仍铺满，可见/可拖区域从顶栏下沿开始。
                            FastScrollbarBasicWithBubble(
                                allState,
                                markers,
                                Modifier.fillMaxSize().padding(top = topPadding),
                                onDraggingChange = { scrollbarDragging = it }
                            )
                        }
                    }
                    LibraryMode.AUTHOR -> {
                        val listState = authorState
                        val firstVisible by remember { derivedStateOf { listState.firstVisibleItemIndex } }
                        // 分段标记由 VideoViewModel 在后台线程随 UiState 算好。
                        val markers = state.authorMarkers
                        Box(Modifier.fillMaxSize()) {
                            // 背景源已提升到页面级（见「视频」视图的说明）。
                            AuthorList(state.authors, { bucket -> onOpenAuthor(bucket.id, bucket.name) }, listState, bottomPadding, topPadding)
                            FastScrollbar(
                                markers = markers,
                                currentIndex = { firstVisible },
                                onScrollToIndex = { idx -> pageScope.launch { listState.scrollToItem(idx) } },
                                // 顶部让出悬浮顶栏，右缘留 2dp（与连续滚动条对齐）。
                                modifier = Modifier.fillMaxSize().padding(top = topPadding, end = 2.dp),
                                onDraggingChange = { scrollbarDragging = it }
                            )
                        }
                    }
                    LibraryMode.TAG -> TagCloud(state.tags, state.selectedTags, vm::selectTag, bottomPadding, topPadding, state = tagState)
                }
                }
            }
        }

        // 回顶按钮统一提到这里 —— **录制子树之外**（见上面 allState 的注释）。
        //   位置/样式仍走唯一的 BoxScope.ScrollToTopButton（落点口径不变）。
        val showTop by remember {
            derivedStateOf {
                when (state.mode) {
                    LibraryMode.VIDEO -> allState.firstVisibleItemIndex > 0 || allState.firstVisibleItemScrollOffset > 0
                    LibraryMode.AUTHOR -> authorState.firstVisibleItemIndex > 0 || authorState.firstVisibleItemScrollOffset > 0
                    LibraryMode.TAG -> false
                }
            }
        }
        ScrollToTopButton(
            visible = showTop,
            onClick = {
                val mode = state.mode
                pageScope.launch { scrollLibraryListToTop(mode, allState, authorState, tagState) }
            },
            endPadding = 26.dp,
            bottomPadding = bottomPadding,
            backdrop = topBackdrop
        )

        // 本页不再自己绘制顶栏：材质与内容都由 MainActivity 那条静态材质条绘制
        //   （内容体见 MainTopBar.kt 的 [MainTopBar]），本页只留内容区 + 回顶按钮，
        //   顶部占位高度由 `topPadding` 参数下发（见 [LibraryScreen] 的说明）。
    }

}

/** 排序字段在当前页面的显示名：播放量（视频页）/ 视频数（作者 / 标签页）。 */
@Composable
internal fun sortFieldLabel(field: SortField, mode: LibraryMode): String = when (field) {
    SortField.PUBLISH_TIME -> tr("发布时间", "Published")
    SortField.DOWNLOAD_TIME -> tr("下载时间", "Downloaded")
    SortField.COUNT -> if (mode == LibraryMode.VIDEO) tr("播放量", "Views") else tr("视频数", "Video count")
    SortField.LIKES -> tr("点赞", "Likes")
}
