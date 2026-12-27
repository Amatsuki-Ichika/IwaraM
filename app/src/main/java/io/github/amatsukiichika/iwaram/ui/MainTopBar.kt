package io.github.amatsukiichika.iwaram.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import io.github.amatsukiichika.iwaram.ui.components.PressFilterChip as FilterChip
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Icon
import io.github.amatsukiichika.iwaram.ui.components.PressInputChip as InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.amatsukiichika.iwaram.data.IwaraTag
import io.github.amatsukiichika.iwaram.i18n.tr
import io.github.amatsukiichika.iwaram.ui.browse.CompactSearchSlot
import io.github.amatsukiichika.iwaram.ui.browse.HomeTab
import io.github.amatsukiichika.iwaram.ui.browse.IwaraClientViewModel
import io.github.amatsukiichika.iwaram.ui.browse.RATING_OPTIONS
import io.github.amatsukiichika.iwaram.ui.browse.SEARCH_ROW_HEIGHT
import io.github.amatsukiichika.iwaram.ui.browse.SearchResultChip
import io.github.amatsukiichika.iwaram.ui.browse.Segment
import io.github.amatsukiichika.iwaram.ui.browse.SelectorChip
import io.github.amatsukiichika.iwaram.ui.browse.TagFilterRow
import io.github.amatsukiichika.iwaram.ui.browse.VIDEO_SORTS
import io.github.amatsukiichika.iwaram.ui.browse.accentChipColors
import io.github.amatsukiichika.iwaram.ui.browse.accentInputChipColors
import io.github.amatsukiichika.iwaram.ui.components.AnchorMenu
import io.github.amatsukiichika.iwaram.ui.components.AnchorMenuItem
import io.github.amatsukiichika.iwaram.ui.components.MotionText
import io.github.amatsukiichika.iwaram.ui.components.PillBox
import io.github.amatsukiichika.iwaram.ui.components.PillIndicatorBox
import io.github.amatsukiichika.iwaram.ui.components.PillIndicatorState
import io.github.amatsukiichika.iwaram.ui.components.SearchFocusEvent
import io.github.amatsukiichika.iwaram.ui.components.SearchPhase
import io.github.amatsukiichika.iwaram.ui.components.TagSuggestionRow
import io.github.amatsukiichika.iwaram.ui.components.pillDragSelect
import io.github.amatsukiichika.iwaram.ui.components.shouldCommitOnDefocus
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * 主界面共用的悬浮顶栏内容（由 MainActivity 的静态材质条绘制，位于主 tab 的 AnimatedContent 之外）：
 *
 * 1. 药丸行 [MorphPillRow]：本地 3 格 ↔ Iwara 4 格做压缩 / 滑入变形，标签走统一的 [MotionText]
 *    流焦文字过渡；「我的」隐藏。药丸几何固定 360ms / 固定曲线，不跟随页面切换。
 * 2. 搜索 / 排序 / 分级行：**同一份常驻组合**，本地 ↔ Iwara 切页时不再整条淡入淡出
 *    （旧实现把两条顶栏放进 AnimatedContent 交叉淡化 → 搜索球与排序 chip 出现半透明重影闪烁）。
 *    只原位换排序文案（在箭头左侧裁切交叉淡入淡出 + 宽度平滑）与分级值。
 * 3. 下方附加行（结果 chip / 标签联想 / 已选标签 / 当前筛选）：按当前 tab 展示。
 */
@Composable
internal fun MainTopBar(
    currentTab: HomeTab,
    vm: VideoViewModel,
    cvm: IwaraClientViewModel,
    librarySearchPhase: SearchPhase,
    onLibrarySearchEvent: (SearchFocusEvent) -> Unit
) {
    val libraryState by vm.uiState.collectAsStateWithLifecycle()
    val segment = cvm.videoSegment
    val iwaraSearchMode = cvm.searchExpanded
    val iwaraSearchText = cvm.searchInput
    val iwaraSearchPhase = cvm.searchPhase
    val iwaraQuery by cvm.searchQuery.collectAsStateWithLifecycle()
    val tagSuggestions by cvm.tagSuggestions.collectAsStateWithLifecycle()
    val activeTags by cvm.searchTags.collectAsStateWithLifecycle()
    val iwaraSort by cvm.videoSort.collectAsStateWithLifecycle()
    val iwaraRating by cvm.rating.collectAsStateWithLifecycle()
    val iwaraDefaultR18 by cvm.defaultR18.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    // 失焦 / 关键盘时把"没提交过的输入"提交掉（与旧 IwaraTopBar 相同的实时判定）。
    fun iwaraCommitIfEditing() {
        if (shouldCommitOnDefocus(cvm.searchPhase, cvm.searchInput, cvm.searchQuery.value)) {
            cvm.search(cvm.searchInput)
        }
    }

    // 「我的」没有搜索行：它淡出的那 180ms 里沿用上一个非「我的」页的数据源，
    // 避免退场途中把排序文案 / 搜索展开态瞬间切到另一页再消失。
    var lastRowTab by remember { mutableStateOf(currentTab) }
    val rowTab = if (currentTab == HomeTab.ME) lastRowTab else currentTab
    SideEffect { if (currentTab != HomeTab.ME) lastRowTab = currentTab }

    Column(Modifier.fillMaxWidth()) {
        // 进度条自己订阅 scanProgress；放顶栏最上方，与旧本地顶栏位置一致。
        ImportProgressBar(vm)

        // 药丸行：本地 ↔ Iwara 常驻同一份组合做 3 ↔ 4 变形；切「我的」时整行淡出收起。
        AnimatedVisibility(
            visible = currentTab != HomeTab.ME,
            enter = fadeIn(tween(220)) + expandVertically(tween(220)),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(180))
        ) {
            MorphPillRow(
                currentTab = currentTab,
                localLabels = LibraryMode.entries.map { mode ->
                    when (mode) {
                        LibraryMode.VIDEO -> tr("视频", "Videos")
                        LibraryMode.AUTHOR -> tr("作者", "Authors")
                        LibraryMode.TAG -> tr("标签", "Tags")
                    }
                },
                localSelected = libraryState.mode.ordinal,
                onLocalSelect = { index -> vm.setMode(LibraryMode.entries[index]) },
                iwaraLabels = Segment.entries.map { it.label },
                iwaraSelected = segment.ordinal,
                onIwaraSelect = { index ->
                    cvm.selectVideoSegment(Segment.entries[index])
                    cvm.collapseSearch()
                }
            )
        }

        // 搜索 / 排序 / 分级行：本地与 Iwara（视频段）之间保持同一个组合实例，不重建、不整条淡化；
        // 只有切到「我的」或 Iwara「订阅」段（订阅流没有搜索 / 排序）时才淡出收起。
        val showSearchRow = when (currentTab) {
            HomeTab.MANAGER -> true
            HomeTab.VIDEO -> segment != Segment.SUBSCRIBED
            HomeTab.ME -> false
        }
        AnimatedVisibility(
            visible = showSearchRow,
            enter = fadeIn(tween(220)) + expandVertically(tween(240)),
            exit = fadeOut(tween(180)) + shrinkVertically(tween(200))
        ) {
            val isLocal = rowTab == HomeTab.MANAGER
            val open = if (isLocal) librarySearchPhase != SearchPhase.COLLAPSED else iwaraSearchMode
            val queryText = if (isLocal) libraryState.query else iwaraSearchText
            val placeholder = if (isLocal) {
                tr("搜索标题 / 作者 / 标签", "Search title / author / tag")
            } else {
                tr("搜索视频 / #tag…", "Search videos / #tag…")
            }
            val localSortLabel = sortFieldLabel(libraryState.sort.field, libraryState.mode)
            val iwaraSortLabel = VIDEO_SORTS.firstOrNull { it.value == iwaraSort }?.displayLabel ?: iwaraSort
            val sortLabel = if (isLocal) localSortLabel else iwaraSortLabel
            val showRating = if (isLocal) {
                !libraryState.defaultR18
            } else {
                segment != Segment.POSTS && !iwaraDefaultR18
            }
            val ratingCurrent = if (isLocal) libraryState.ratingFilter else iwaraRating
            val iwaraOnSearch: () -> Unit = {
                if (iwaraSearchText.isNotBlank()) cvm.search(iwaraSearchText)
                focusManager.clearFocus()
                keyboard?.hide()
                cvm.submitSearch()
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = SEARCH_ROW_HEIGHT)
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CompactSearchSlot(
                    open = open,
                    query = queryText,
                    onQueryChange = { value ->
                        if (isLocal) vm.setQuery(value) else cvm.updateSearchInput(value)
                    },
                    placeholder = placeholder,
                    onOpen = {
                        if (isLocal) onLibrarySearchEvent(SearchFocusEvent.TapField)
                        else cvm.expandSearch()
                    },
                    onClose = {
                        if (isLocal) {
                            vm.setQuery("")
                            onLibrarySearchEvent(SearchFocusEvent.Clear)
                        } else {
                            cvm.collapseSearch()
                            cvm.clearSearch("搜索框✕")
                        }
                    },
                    onSearch = if (isLocal) null else iwaraOnSearch,
                    onFocused = {
                        if (isLocal) onLibrarySearchEvent(SearchFocusEvent.FieldFocused)
                        else cvm.onSearchFocused()
                    },
                    onLostFocus = {
                        if (isLocal) {
                            onLibrarySearchEvent(SearchFocusEvent.FieldLostFocus)
                        } else {
                            iwaraCommitIfEditing()
                            cvm.defocusSearch()
                        }
                    },
                    onImeClosed = {
                        if (isLocal) {
                            onLibrarySearchEvent(SearchFocusEvent.ImeHidden)
                        } else {
                            iwaraCommitIfEditing()
                            focusManager.clearFocus()
                            cvm.defocusSearch()
                        }
                    },
                    modifier = Modifier.weight(1f),
                    trailing = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TopSortChip(
                                isLocal = isLocal,
                                label = sortLabel,
                                localSort = libraryState.sort,
                                localMode = libraryState.mode,
                                onLocalChoose = vm::chooseSort,
                                iwaraSort = iwaraSort,
                                iwaraOptions = VIDEO_SORTS,
                                onIwaraSelect = cvm::setVideoSort
                            )
                            if (showRating) {
                                SelectorChip(
                                    current = ratingCurrent,
                                    options = RATING_OPTIONS,
                                    onSelect = if (isLocal) vm::previewRatingFilter else cvm::setRating,
                                    onSelectCommitted = if (isLocal) vm::commitRatingFilter else null
                                )
                            }
                        }
                    }
                )
            }
        }

        // 附加行：按当前 tab 展示（结果 chip / 联想 / 已选标签 / 当前筛选）。
        when (currentTab) {
            HomeTab.MANAGER -> LocalTopExtras(libraryState, vm, librarySearchPhase)
            HomeTab.VIDEO -> if (segment != Segment.SUBSCRIBED) {
                IwaraTopExtras(
                    cvm = cvm,
                    searchPhase = iwaraSearchPhase,
                    searchText = iwaraSearchText,
                    searchQuery = iwaraQuery,
                    activeTags = activeTags,
                    tagSuggestions = tagSuggestions,
                    onClearFocus = {
                        focusManager.clearFocus()
                        keyboard?.hide()
                    }
                )
            }
            HomeTab.ME -> Unit
        }
    }
}

/* =========================================================
 * 药丸行 3 ↔ 4 变形
 * ========================================================= */

private val PillMorphEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/** 顶栏药丸标签左右最小留白：文字不能贴到药丸圆角边上。 */
private val PILL_LABEL_SIDE_PADDING = 4.dp

/** 为装下最长标签，整行标签允许缩到基础字号的下限；再长时由药丸边界裁切兜底。 */
internal const val PILL_LABEL_MIN_SCALE = 0.8f

/**
 * 顶栏药丸标签的字号缩放系数（纯函数，单测见 MainTopBarPillGeomTest）。
 * 最长标签 [widestPx] 放得进「格宽 − 两侧留白」时返回 1；放不下按比例缩小，下限 [minScale]。
 */
internal fun pillLabelScale(
    widestPx: Float,
    slotWidthPx: Float,
    sidePaddingPx: Float,
    minScale: Float = PILL_LABEL_MIN_SCALE
): Float {
    if (widestPx <= 0f) return 1f
    val availablePx = slotWidthPx - sidePaddingPx * 2f
    if (availablePx <= 0f) return minScale
    return (availablePx / widestPx).coerceIn(minScale, 1f)
}

/** 一段药丸状态：文案列表（3 或 4）+ 当前选中格。 */
internal data class PillSpec(val labels: List<String>, val selected: Int)

internal data class SlotGeom(val left: Float, val width: Float, val alpha: Float)

/**
 * 第 [index] 格在 [spec] 下的目标几何（像素）。
 * 超出当前格数的第 4 格停在轨道右侧之外（alpha = 0）：3 → 4 时从右侧滑入，4 → 3 时向右滑出。
 */
internal fun slotGeom(index: Int, spec: PillSpec, widthPx: Float, gapPx: Float): SlotGeom {
    if (widthPx <= 0f) return SlotGeom(0f, 0f, 0f)
    val n = spec.labels.size
    if (n > 0 && index < n) {
        val w = (widthPx - gapPx * (n - 1)) / n
        return SlotGeom(index * (w + gapPx), w, 1f)
    }
    val w4 = (widthPx - gapPx * 3f) / 4f
    return SlotGeom(widthPx + gapPx, w4, 0f)
}

private class PillSlotAnim(
    val left: State<Float>,
    val width: State<Float>,
    val alpha: State<Float>
)

@Composable
private fun Transition<PillSpec>.pillSlot(
    index: Int,
    widthPx: Float,
    gapPx: Float
): PillSlotAnim {
    return PillSlotAnim(
        left = animateFloat(
            transitionSpec = {
                tween(if (initialState.labels != targetState.labels) 360 else 220, easing = PillMorphEase)
            },
            label = "pillLeft$index"
        ) { spec -> slotGeom(index, spec, widthPx, gapPx).left },
        width = animateFloat(
            transitionSpec = {
                tween(if (initialState.labels != targetState.labels) 360 else 220, easing = PillMorphEase)
            },
            label = "pillWidth$index"
        ) { spec -> slotGeom(index, spec, widthPx, gapPx).width },
        alpha = animateFloat(
            transitionSpec = {
                tween(if (initialState.labels != targetState.labels) 360 else 220, easing = PillMorphEase)
            },
            label = "pillAlpha$index"
        ) { spec -> slotGeom(index, spec, widthPx, gapPx).alpha }
    )
}

@Composable
private fun MorphPillRow(
    currentTab: HomeTab,
    localLabels: List<String>,
    localSelected: Int,
    onLocalSelect: (Int) -> Unit,
    iwaraLabels: List<String>,
    iwaraSelected: Int,
    onIwaraSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val localSpec = remember(localLabels, localSelected) { PillSpec(localLabels, localSelected) }
    val iwaraSpec = remember(iwaraLabels, iwaraSelected) { PillSpec(iwaraLabels, iwaraSelected) }
    val liveSpec = when (currentTab) {
        HomeTab.MANAGER -> localSpec
        HomeTab.VIDEO -> iwaraSpec
        HomeTab.ME -> null
    }
    var lastSpec by remember { mutableStateOf(localSpec) }
    val targetSpec = liveSpec ?: lastSpec
    SideEffect { if (liveSpec != null && liveSpec != lastSpec) lastSpec = liveSpec }
    val transition = updateTransition(targetState = targetSpec, label = "MorphPillRow")
    val oldSpec = transition.currentState
    val newSpec = transition.targetState

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 5.dp)
            .height(32.dp)
            .clipToBounds()
            .selectableGroup()
    ) {
        val density = LocalDensity.current
        val haptic = LocalHapticFeedback.current
        val scope = rememberCoroutineScope()
        val widthPx = constraints.maxWidth.toFloat()
        val gapPx = with(density) { 8.dp.toPx() }
        val slotHeightPx = with(density) { 32.dp.toPx() }
        // 英文标签（Subscribed / Videos …）比中文长：四个等宽格子里放不下时整行等比例缩小字号，
        // 保持同一行字号一致、文字两侧有留白；缩到下限仍放不下时由药丸边界裁切兜底。
        val baseLabelStyle = MaterialTheme.typography.labelLarge
        val measurer = rememberTextMeasurer()
        val labelStyle = remember(baseLabelStyle, oldSpec.labels, newSpec.labels, widthPx, gapPx, density) {
            val sidePaddingPx = with(density) { PILL_LABEL_SIDE_PADDING.toPx() }
            fun fitScale(labels: List<String>): Float {
                if (labels.isEmpty()) return 1f
                val widestPx = labels.maxOf { label ->
                    measurer.measure(
                        text = AnnotatedString(label),
                        style = baseLabelStyle,
                        maxLines = 1,
                        softWrap = false,
                        density = density
                    ).size.width.toFloat()
                }
                val slotWidthPx = (widthPx - gapPx * (labels.size - 1)) / labels.size
                return pillLabelScale(widestPx, slotWidthPx, sidePaddingPx)
            }
            // 3 ↔ 4 变形期间旧文案仍要挤在过渡中的格子里淡出：取新旧两套标签里更小的缩放，
            // 整个过渡都不贴边（变形结束后当前状态收敛，字号回到新布局自己的值）。
            val scale = minOf(fitScale(oldSpec.labels), fitScale(newSpec.labels))
            if (scale >= 1f) {
                baseLabelStyle
            } else {
                baseLabelStyle.copy(
                    fontSize = baseLabelStyle.fontSize * scale,
                    lineHeight = baseLabelStyle.lineHeight * scale
                )
            }
        }
        val selectedNewIndex = newSpec.selected.coerceIn(0, (newSpec.labels.size - 1).coerceAtLeast(0))
        // 目标格几何（px；共享拖选模块吃 px，指示器状态吃 dp，按 density 换算）。
        val specBoxesPx: List<PillBox> = newSpec.labels.indices.map { i ->
            val g = slotGeom(i, newSpec, widthPx, gapPx)
            PillBox(g.left, 0f, g.width, slotHeightPx)
        }
        fun toDpBox(b: PillBox): PillBox =
            PillBox(b.x / density.density, b.y / density.density, b.w / density.density, b.h / density.density)
        fun dragBoxFor(centerDp: Float, index: Int): PillBox? {
            val b = specBoxesPx.getOrNull(index) ?: return null
            return PillBox(centerDp - b.w / density.density / 2f, 0f, b.w / density.density, b.h / density.density)
        }
        val targetBoxDp = specBoxesPx.getOrNull(selectedNewIndex)?.let(::toDpBox)
        // 与其它药丸条共用的指示器状态（浮掠 + 速度驱动动态模糊）。
        val indicator = remember { PillIndicatorState() }
        LaunchedEffect(targetBoxDp) {
            targetBoxDp?.let { indicator.animateTo(it) }
        }
        var dragging by remember { mutableStateOf(false) }
        var hoverIndex by remember { mutableIntStateOf(-1) }
        val activeIndex = if (dragging && hoverIndex in specBoxesPx.indices) hoverIndex else selectedNewIndex
        val commitIndex: (Int) -> Unit = { hit ->
            if (currentTab == HomeTab.MANAGER) onLocalSelect(hit)
            else if (currentTab == HomeTab.VIDEO) onIwaraSelect(hit)
        }
        val sgn = when {
            newSpec.labels.size > oldSpec.labels.size -> 1
            newSpec.labels.size < oldSpec.labels.size -> -1
            else -> 0
        }
        Box(
            Modifier
                .fillMaxSize()
                .pillDragSelect(
                    boxes = { specBoxesPx },
                    currentIndex = { selectedNewIndex },
                    enabled = newSpec.labels.size > 1,
                    direct = false,
                    deadZoneDp = 4f,
                    haptic = haptic,
                    onDragStart = { centerPx, hover ->
                        val box = dragBoxFor(centerPx / density.density, hover)
                        if (box != null) {
                            dragging = true
                            hoverIndex = hover
                            indicator.beginDrag(box)
                        }
                    },
                    onDragMove = { centerPx, hover, _, _ ->
                        if (dragging) {
                            hoverIndex = hover
                            dragBoxFor(centerPx / density.density, hover)?.let { indicator.updateDrag(it) }
                        }
                    },
                    onDragEnd = { hit ->
                        if (dragging) {
                            dragging = false
                            hoverIndex = -1
                            val start = indicator.dragBox()
                            val box = specBoxesPx.getOrNull(hit)?.let(::toDpBox)
                            if (start != null && box != null) indicator.endDrag(start, box, scope)
                            if (hit in newSpec.labels.indices) commitIndex(hit)
                        }
                    },
                    onDragCancel = {
                        if (dragging) {
                            dragging = false
                            hoverIndex = -1
                            val start = indicator.dragBox()
                            if (start != null && targetBoxDp != null) {
                                indicator.endDrag(start, targetBoxDp, scope)
                            }
                        }
                    }
                )
        ) {
            PillIndicatorBox(
                state = indicator,
                cornerRadius = 16.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
            )
            for (i in 0 until 4) {
                val slot = transition.pillSlot(i, widthPx, gapPx)
                val alpha = slot.alpha.value
                val left = slot.left.value
                val width = slot.width.value
                val label = newSpec.labels.getOrNull(i).orEmpty()
                val selectedNew = i == newSpec.selected
                val lit = i == activeIndex
                Box(
                    Modifier
                        .offset { IntOffset(left.roundToInt(), 0) }
                        .width(with(density) { width.coerceAtLeast(1f).toDp() })
                        .height(32.dp)
                        .alpha(alpha.coerceIn(0f, 1f))
                        .clip(RoundedCornerShape(16.dp))
                        .selectable(
                            selected = selectedNew,
                            enabled = alpha > 0.01f,
                            role = Role.RadioButton,
                            onClick = { commitIndex(i) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    // 标签统一交给 MotionText：文案变化走统一的流焦文字过渡，
                    // 第 4 格（"" ↔ 帖子）也从空文案过渡进来；药丸圆角外框负责模糊收边。
                    MotionText(
                        text = label,
                        direction = sgn,
                        modifier = Modifier.fillMaxSize(),
                        style = labelStyle,
                        color = if (lit) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        align = Alignment.Center,
                        startDelayMillis = if (i == 3) 60 else i * 8
                    )
                }
            }
        }
    }
}

/* =========================================================
 * 排序 chip（本地 / Iwara 共用同一颗；文案原位过渡并裁在箭头左侧）
 * ========================================================= */

@Composable
private fun TopSortChip(
    isLocal: Boolean,
    label: String,
    localSort: SortState,
    localMode: LibraryMode,
    onLocalChoose: (SortField) -> Unit,
    iwaraSort: String,
    iwaraOptions: List<io.github.amatsukiichika.iwaram.ui.browse.SortOption>,
    onIwaraSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var sortAnchor by remember { mutableStateOf(IntRect.Zero) }
    var triggerVisible by remember { mutableStateOf(true) }
    // 切页时收起当前菜单，避免新页挂着上一页的选项。
    LaunchedEffect(isLocal) { expanded = false }
    val chipColors = accentChipColors()
    Box(
        Modifier
            .onGloballyPositioned { coords ->
                val position = coords.positionInWindow()
                val x = position.x.roundToInt()
                val y = position.y.roundToInt()
                sortAnchor = IntRect(x, y, x + coords.size.width, y + coords.size.height)
            }
            .alpha(if (triggerVisible) 1f else 0f)
    ) {
        SortChipVisual(label = label, colors = chipColors, onClick = { expanded = true })
        AnchorMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            anchor = sortAnchor,
            visualInsetY = 8.dp,
            onTriggerVisibleChange = { visible -> triggerVisible = visible },
            triggerContent = {
                SortChipVisual(label = label, colors = chipColors, onClick = {})
            }
        ) {
            if (isLocal) {
                SortField.entries.forEach { field ->
                    val selected = field == localSort.field
                    val direction = localSort.direction(field)
                    AnchorMenuItem(
                        text = sortFieldLabel(field, localMode),
                        selected = selected,
                        selectedIcon = if (direction == SortDirection.ASC) {
                            Icons.Filled.ArrowUpward
                        } else {
                            Icons.Filled.ArrowDownward
                        },
                        selectedIconDescription = if (direction == SortDirection.ASC) {
                            tr("升序", "Ascending")
                        } else {
                            tr("降序", "Descending")
                        },
                        onClick = {
                            expanded = false
                            onLocalChoose(field)
                        }
                    )
                }
            } else {
                iwaraOptions.forEach { opt ->
                    AnchorMenuItem(
                        text = opt.displayLabel,
                        selected = opt.value == iwaraSort,
                        onClick = {
                            expanded = false
                            onIwaraSelect(opt.value)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SortChipVisual(
    label: String,
    colors: SelectableChipColors,
    onClick: () -> Unit
) {
    FilterChip(
        selected = true,
        onClick = onClick,
        label = { MorphChipLabel(label) },
        trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) },
        shape = RoundedCornerShape(50),
        colors = colors
    )
}

/**
 * 排序 chip 的标签：文案变化时走统一的 [MotionText] 流焦文字过渡，宽度按旧 / 新文字宽度插值
 * （FilterChip 跟着平滑变宽 / 变窄）；过渡期间标签区域按胶囊圆角裁切，旧字在箭头左侧柔和消失、
 * 新字从右侧进入，多出来的字不会压到向下箭头，也不会被切出矩形模糊框。
 */
@Composable
private fun MorphChipLabel(text: String) {
    MotionText(
        text = text,
        animateWidth = true,
        clipSwapCapsule = true,
        align = Alignment.CenterStart,
        direction = 1,
        style = LocalTextStyle.current
    )
}

/* =========================================================
 * 附加行
 * ========================================================= */

@Composable
private fun LocalTopExtras(state: UiState, vm: VideoViewModel, librarySearchPhase: SearchPhase) {
    val suggestions = remember(state.query, state.tags) {
        if (state.query.isBlank()) {
            emptyList()
        } else {
            state.tags
                .map { it.id }
                .filter { it.contains(state.query, ignoreCase = true) && !it.equals(state.query, ignoreCase = true) }
                .take(10)
        }
    }
    if (librarySearchPhase == SearchPhase.EDITING && suggestions.isNotEmpty()) {
        TagSuggestionRow(
            suggestions = suggestions,
            onPick = { tag ->
                vm.selectTag(tag)
                vm.setQuery("")
            },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
        )
    }
    if (state.query.isNotBlank()) {
        SearchResultChip(
            label = tr("搜索结果：", "Results for: ") + state.query,
            onClear = { vm.setQuery("") },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
        )
    }
    TagFilterRow(
        tags = state.selectedTags,
        onRemove = vm::selectTag,
        labelOf = { it },
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
    )
    if (state.selectedTags.isEmpty()) {
        AnimatedContent(
            targetState = state.activeFilter,
            transitionSpec = {
                (fadeIn(tween(220)) + expandVertically(tween(240))) togetherWith
                    (fadeOut(tween(180)) + shrinkVertically(tween(200)))
            },
            label = "activeFilter"
        ) { filter ->
            if (filter != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    InputChip(
                        selected = true,
                        onClick = vm::clearFilter,
                        label = { Text(filter.label) },
                        trailingIcon = {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = tr("清除", "Clear"),
                                Modifier.heightIn(max = 18.dp)
                            )
                        },
                        shape = RoundedCornerShape(50),
                        colors = accentInputChipColors()
                    )
                }
            }
        }
    }
}

@Composable
private fun IwaraTopExtras(
    cvm: IwaraClientViewModel,
    searchPhase: SearchPhase,
    searchText: String,
    searchQuery: String,
    activeTags: List<String>,
    tagSuggestions: List<IwaraTag>,
    onClearFocus: () -> Unit
) {
    if (searchQuery.isNotBlank() && activeTags.isEmpty()) {
        SearchResultChip(
            label = tr("搜索结果：", "Results for: ") + searchQuery,
            onClear = {
                cvm.clearSearch("结果chip")
                cvm.updateSearchInput("")
            },
            modifier = Modifier.padding(horizontal = 12.dp).zIndex(1f)
        )
    }
    val suggestable = searchPhase == SearchPhase.EDITING && searchText.isNotBlank() &&
        !searchText.startsWith("#") && !searchText.startsWith("@")
    // 防抖 effect 常驻组合位（条件块写法销毁重建会丢掉 350ms 内的请求）。
    LaunchedEffect(searchText, suggestable) {
        if (!suggestable) return@LaunchedEffect
        delay(350)
        cvm.searchTagSuggestions(searchText)
    }
    val suggestionIds = remember(tagSuggestions) {
        tagSuggestions.mapNotNull { it.id }.filter { it.isNotBlank() }
    }
    TagSuggestionRow(
        suggestions = if (suggestable) suggestionIds else emptyList(),
        onPick = { id ->
            cvm.searchByTag(id)
            cvm.updateSearchInput("")
            onClearFocus()
            cvm.onSearchTagPick()
        },
        modifier = Modifier.padding(horizontal = 12.dp).zIndex(1f)
    )
    TagFilterRow(
        tags = activeTags,
        onRemove = { cvm.removeSearchTag(it) },
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
    )
}
