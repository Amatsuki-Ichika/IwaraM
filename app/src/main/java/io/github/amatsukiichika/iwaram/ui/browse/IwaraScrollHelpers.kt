package io.github.amatsukiichika.iwaram.ui.browse

import io.github.amatsukiichika.iwaram.ui.components.pressClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import io.github.amatsukiichika.iwaram.ui.components.PressInputChip as InputChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.zIndex
import io.github.amatsukiichika.iwaram.i18n.tr
import io.github.amatsukiichika.iwaram.ui.components.SearchPill
import io.github.amatsukiichika.iwaram.ui.components.SearchSlotMotion
import io.github.amatsukiichika.iwaram.ui.components.searchSlotChipAlpha

/* ---------- 搜索槽 / 网格间距 ---------- */
// 回顶按钮模块已独立到 `ui/components/ScrollToTopButton.kt`（唯一入口，跨页面复用）。
/** 收起态搜索槽宽度：与定高 44dp 同宽 → 正圆（"小球"）。 */
private val COLLAPSED_SEARCH_WIDTH = 44.dp

/**
 * 紧凑二级搜索槽（定高 44dp）：收起 = 同高 stadium 圆钮（只显示放大镜），点击后**同一个输入框
 * 就地向左长宽**铺满可用宽度。
 *
 * 展开 / 收起用与 [AnchorMenu] **同一套弹簧形变**（[SearchSlotMotion]，与菜单展开同一根弹簧、
 * 同一套速度驱动整面/内容动态模糊）：胶囊宽度由形变帧逐帧驱动，从 44dp 圆球长成
 * 整行宽度，末端约 2.7% 轻微过冲后落定；占位文字与清除键随弹簧淡入、动态模糊只在快速
 * 伸展时出现、慢下来清到 0；底色从主色 6% 加深到 10%。收起沿菜单收起的同一根正向弹簧缩回圆球。
 *
 * 右侧 [trailing]（排序 / 分级 chip）画在同一槽内：收起时靠右可点；胶囊长过来之前按两者间距
 * 淡出并在动画期间吞掉点击，收起缩回后重新出现。因此胶囊可以从圆球一路盖过 chip 的位置。
 *
 * 无搜索按钮——在线页用键盘搜索键触发 [onSearch]（本地页实时过滤，可不传）。
 * 清除按钮用于清空并收起。文字 14sp、图标 18dp。
 *
 * **焦点是一次性事件，不是展开态的副作用**：只有点了小球才在下一帧 requestFocus + show(IME)；
 * 展开态本身（切 tab 回来、旋转恢复、状态提升后重建）永远不请求焦点，因此不会自动拉起输入法。
 * 失焦与用户收键盘（IME 高度下降沿）都通过 [onLostFocus] / [onImeClosed] 交给调用方收敛到
 * 「展开但无焦点」——框不收、词不清、结果不动。状态机见 ui/components/SearchInteraction.kt。
 *
 * 胶囊框本体已抽成公用组件 `ui/components/AppSearchField.kt` 的 [SearchPill]（筛选面板共用同一份
 * 样式）。本函数只剩"形变动画驱动 + 整条槽可点 + 收起态盖点击层"这三件事。
 */
// isImeVisible 仍是实验 API（WindowInsets 的高度下降沿）；只在这里登记 OptIn。
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompactSearchSlot(
    open: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onSearch: (() -> Unit)? = null,
    /** 输入框真的拿到焦点（用户在编辑）。 */
    onFocused: (() -> Unit)? = null,
    /** 输入框失焦：调用方据此收键盘、保留输入与结果。 */
    onLostFocus: (() -> Unit)? = null,
    /** 用户主动收起软键盘（IME 高度下降沿）：与失焦同一个归宿。 */
    onImeClosed: (() -> Unit)? = null,
    /** 收起态排在右侧的 chip（排序 / 分级）。展开时被长出的胶囊盖住前淡出。 */
    trailing: @Composable () -> Unit = {}
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    // 焦点只由点击驱动：pendingFocus 是一次点击要请求焦点的意图，展开态本身不触发任何 requestFocus。
    //   （旧实现 LaunchedEffect(open) { requestFocus() } 在每次切 tab 重建顶栏时都会再弹一次输入法。）
    var pendingFocus by remember { mutableStateOf(false) }
    LaunchedEffect(pendingFocus) {
        if (!pendingFocus) return@LaunchedEffect
        // 等展开那一帧落定再请求焦点：补间首帧的布局还没就位，早请求会让 IME 把展开过程抖一下。
        withFrameNanos { }
        runCatching { focusRequester.requestFocus() }
        keyboard?.show()
        pendingFocus = false
    }
    // 用户收键盘（返回键 / 收起手势）没有焦点事件可听，只能看 IME 高度的下降沿。
    val imeVisible = WindowInsets.isImeVisible
    var imeWasVisible by remember { mutableStateOf(imeVisible) }
    LaunchedEffect(imeVisible) {
        // 只认"本槽展开时的收键盘"：收起态下别处（筛选面板等）开关键盘不能把这里当成编辑结束。
        if (open && imeWasVisible && !imeVisible) onImeClosed?.invoke()
        imeWasVisible = imeVisible
    }

    // 收起态：整条槽（chip 以左）可点（按下空间形变反馈，不用涟漪）；展开态：交给输入框与 ✕。

    // 形变帧：与 AnchorMenu 同一根弹簧（见 SearchSlotMotion）。首帧直接取目标态（切 tab 重建、
    // 旋转恢复时不再重播展开动画），此后每次 open 翻转才播 450ms。
    var frame by remember {
        mutableStateOf(if (open) SearchSlotMotion.settledFrame() else SearchSlotMotion.collapsedFrame())
    }
    // 展开已播到的秒数：收起中途要沿展开的进度连续缩回（与 AnchorMenu 的打断处理同源）。
    var openElapsed by remember { mutableStateOf(if (open) SearchSlotMotion.OPEN_SECONDS else 0f) }
    var animating by remember { mutableStateOf(false) }
    var initialized by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (!initialized) {
            initialized = true
            frame = if (open) SearchSlotMotion.settledFrame() else SearchSlotMotion.collapsedFrame()
            openElapsed = if (open) SearchSlotMotion.OPEN_SECONDS else 0f
            animating = false
            return@LaunchedEffect
        }
        animating = true
        try {
            if (open) {
                var seconds = 0f
                val start = withFrameNanos { it }
                frame = SearchSlotMotion.openFrame(0f)
                while (seconds < SearchSlotMotion.OPEN_SECONDS) {
                    seconds = (withFrameNanos { it } - start) / 1_000_000_000f
                    frame = SearchSlotMotion.openFrame(seconds)
                    openElapsed = seconds.coerceAtMost(SearchSlotMotion.OPEN_SECONDS)
                }
                frame = SearchSlotMotion.settledFrame()
                openElapsed = SearchSlotMotion.OPEN_SECONDS
            } else {
                val from = openElapsed
                openElapsed = 0f
                var seconds = 0f
                val start = withFrameNanos { it }
                frame = SearchSlotMotion.closeFrame(0f, from)
                while (seconds < SearchSlotMotion.OPEN_SECONDS) {
                    seconds = (withFrameNanos { it } - start) / 1_000_000_000f
                    frame = SearchSlotMotion.closeFrame(seconds, from)
                }
                frame = SearchSlotMotion.collapsedFrame()
            }
        } finally {
            animating = false
        }
    }

    // 外层 BoxWithConstraints 吃掉调用方的 weight(1f)：maxWidth 就是"整条行"的可用宽度。
    BoxWithConstraints(
        modifier = modifier.height(44.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        val fullWidth = maxWidth
        val pillWidth = lerp(COLLAPSED_SEARCH_WIDTH, fullWidth, frame.progress.coerceAtLeast(0f))
        val density = LocalDensity.current
        var trailingWidth by remember { mutableStateOf(0.dp) }

        // chip 可见度：静止收起态恒为 1 且可点（窄屏 / 大字号下 chip 很宽，几何淡出会把它们整块
        //   隐藏并吞掉点击）；只有展开 / 收起动画中才按胶囊右缘与 chip 左边的 26dp 过渡带淡出。
        val collapsedAtRest = !open && !animating
        val chipAlpha = searchSlotChipAlpha(
            collapsedAtRest = collapsedAtRest,
            fullWidthDp = fullWidth.value,
            trailingWidthDp = trailingWidth.value,
            pillWidthDp = pillWidth.value
        )
        val chipsInteractive = collapsedAtRest
        // chip 画在胶囊下层（zIndex 更低）：收起时靠右可点；动画期间吞掉指针，不被误触。
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .wrapContentHeight(align = Alignment.CenterVertically, unbounded = true)
                .graphicsLayer { alpha = chipAlpha }
                .onSizeChanged { trailingWidth = with(density) { it.width.toDp() } }
                .then(
                    if (chipsInteractive || trailingWidth == 0.dp) {
                        Modifier
                    } else {
                        Modifier.pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                                }
                            }
                        }
                    }
                )
        ) {
            trailing()
        }

        // 胶囊：宽度逐帧跟形变帧；整面动态模糊（API 31+ 生效，低版本无操作）；内容淡入与清晰化。
        // 模糊按胶囊圆角收边（BlurredEdgeTreatment 用 stadium 形状），不再默认矩形裁切。
        SearchPill(
            value = query,
            onValueChange = onQueryChange,
            placeholder = placeholder,
            modifier = Modifier
                .width(pillWidth)
                .zIndex(2f)
                .then(
                    if (frame.surfaceBlur > 0.01f) {
                        Modifier.blur(frame.surfaceBlur.dp, BlurredEdgeTreatment(RoundedCornerShape(50)))
                    } else {
                        Modifier
                    }
                ),
            // 收起动画期间胶囊仍有内容（随透明度淡出）；动画完全落定才是真正的收起态。
            collapsed = !open && !animating && frame.settled <= 0.01f,
            // 先收键盘、再收起（收起后失焦回调看到的是已收起，不会把 ✕ 当成一次提交），最后去焦点。
            onClear = {
                keyboard?.hide()
                onClose()
                focusManager.clearFocus()
            },
            onSearch = onSearch,
            focusRequester = focusRequester,
            onFocused = onFocused,
            onLostFocus = onLostFocus,
            containerAlpha = 0.06f + (0.10f - 0.06f) * frame.settled,
            contentAlpha = frame.contentAlpha,
            contentBlur = frame.contentBlur,
            // 展开动画一开始就能聚焦（点击后下一帧 requestFocus）；收起动画途中不再可交互。
            interactive = open
        )

        // 收起态在**整条槽的最上层**（chip 以左）盖一层透明点击层：
        //   任何位置（小球本身、小球右边那片空白）的点击都只会进 onOpen() —— 从结构上杜绝
        //   "点击被行内某个子项抢走 → 它自己聚焦弹键盘、搜索条却不展开"。点哪儿都是
        //   "展开 + 自动聚焦弹键盘"。展开态不加，输入框与清除按钮才接得到手。
        if (!open && !animating) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth()
                    .padding(end = trailingWidth)
                    .zIndex(3f)
                    .pressClickable {
                        onOpen()
                        pendingFocus = true
                    }
            )
        }
    }
}

/** 「搜索结果：xxx ✕」chip：一眼看出当前在看搜索结果，点 ✕ 清词回信息流（框保持展开）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchResultChip(
    label: String,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    InputChip(
        selected = true,
        onClick = onClear,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingIcon = {
            Icon(
                Icons.Filled.Close,
                contentDescription = tr("清除搜索", "Clear search"),
                modifier = Modifier.size(16.dp)
            )
        },
        colors = accentInputChipColors(),
        modifier = modifier
    )
}

/**
 * 卡片网格的**卡片之间**的间距（两轴共用）。
 *
 * - **只动这里**（卡片彼此的间隙）：10dp → 8dp；
 * - **不动**网格外侧的 `contentPadding`（本地库与在线都是左右各 12dp 的**对称**留白）——
 *   滚动条悬浮在右侧那条 12dp 里，收掉它就会"压到卡片"或者把留白变得不对称。
 * 本地库（LibraryScreen.VideoGrid）与在线信息流（[InfiniteGrid]）共用这一个常量。
 */
internal val GRID_CARD_GAP = 8.dp
