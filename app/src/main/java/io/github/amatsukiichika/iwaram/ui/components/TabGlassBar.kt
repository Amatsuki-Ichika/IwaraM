package io.github.amatsukiichika.iwaram.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import android.os.Build
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import io.github.amatsukiichika.iwaram.ui.DiagLog
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.min

/** 底栏选项数据：图标**成对**（实心/空心），随选中切换并带过渡。 */
data class GlassTabItem(
    val label: String,
    val filled: ImageVector,
    val outlined: ImageVector
)

/** 某一段的目标位（dp，相对玻璃栏左上角；onGloballyPositioned 采集）。 */
internal data class GlassPillBounds(val x: Dp, val y: Dp, val w: Dp, val h: Dp)

/* ---------- 玻璃几何 ---------- */

/** 玻璃高度**基准**。实际高度 = 基准 × [glassScale]。 */
internal val BAR_HEIGHT_BASE = 72.dp

/** 玻璃左右内缩**基准**（实际值见 [glassSideInset]）。 */
internal val BAR_SIDE_BASE = 22.dp

/** 玻璃距屏幕底（含手势条）的内缩 —— 锚点位于底边的由来。 */
internal val BAR_BOTTOM_INSET = 10.dp

/**
 * 底栏大小 0f..1f → 等比比例 k（0.70~1.00）。
 *
 * 高度与可见宽度**按同一个 k 收**，锚点 = **底边中心**（高度从上方收、左右对称内收），
 * 图标 24dp 与 labelSmall 文字**不变**。k=1 时即基准尺寸（72dp / 22dp）。
 */
internal fun glassScale(sizeValue: Float): Float = 0.70f + 0.30f * sizeValue.coerceIn(0f, 1f)

/**
 * 左右内缩 = 基准 22dp + "可见宽度按 k 收窄"的那一半。
 *
 * 基准可见宽 = 屏宽 − 44dp；收窄后可见宽 = 基准 × k ⇒ 每侧多收 `(1−k) × 基准宽 / 2`。
 * 这样"高度比例"与"宽度比例"严格一致（等比），底边中心始终是锚点。
 */
internal fun glassSideInset(sizeValue: Float, screenWidthDp: Int): Dp {
    val k = glassScale(sizeValue)
    return BAR_SIDE_BASE + ((1f - k) * (screenWidthDp - 44f) / 2f).dp
}


/* ---------- 微反馈物理（纯函数，无 Compose 依赖；单测见 TabGlassBarLogicTest） ---------- */

/** 跟手档位（0f..1f）→ 横向位移系数：拖动 dx 的最大跟踪比例（1.0 档 ≈ 0.12）。 */
internal fun glassTrackingFactor(amount: Float): Float = amount.coerceIn(0f, 1f) * 0.12f

/** 形变档位（0f..1f）→ 挤压峰值：scaleX 最大增量（1.0 档 ≈ 0.05）。 */
internal fun glassDeformPeak(amount: Float): Float = amount.coerceIn(0f, 1f) * 0.05f

/** 原始位移 clamp 到 ±[maxPx]（横竖各调一次；app 的微动上限比手指幅度小一个量级）。 */
internal fun glassClamp(raw: Float, maxPx: Float): Float = raw.coerceIn(-maxPx, maxPx)

/**
 * 拖动水平位移（归一到 [GLASS_STRETCH_SPAN_PX]）→ 挤压量。
 * scaleX = 1 + [glassStretch]，scaleY = 1 − [glassStretch] × 0.6（横向拉伸、纵向压缩）。
 */
internal fun glassStretch(dxFraction: Float, peak: Float): Float =
    abs(dxFraction).coerceAtMost(1f) * peak

/** 形变随位移的归一跨度：|dx| 达到这个像素数即到峰值（≈ 半屏滑动的拇指行程）。 */
internal const val GLASS_STRETCH_SPAN_PX = 300f

/**
 * 分段的内边距常量 —— 与内容 Row 的 padding **同一来源**。
 * 解析式段位（segBounds）与拖动命中测试（按同一组段框）都从这里推导，
 * 保证"吸附目标 / 命中网格 / 视觉分段"三者逐像素一致，避免各写一份数字漂移。
 * 取值 4dp 与纵向内缩相等，让玻璃栏的圆帽圆心（距栏边 barH/2 = 30.06dp）
 * 与选中药丸的圆帽圆心（内缩 + pillH/2 = 4 + 26.06 = 30.06dp）**重合** = 同心圆
 * （内缩更大时圆心会横向错开，外弧与内药丸弧度不匹配）。
 */
internal val SEGMENT_INSET_DP = 4.dp

/** 分段的纵向内边距（药丸上下各留 4dp，撑满选项高度 —— TG 同款）。 */
internal val SEGMENT_INSET_VERTICAL_DP = 4.dp

/**
 * 解析式段位（**纯函数**，单测见 TabGlassBarLogicTest）。
 *
 * 分段等 weight 均分（Row 水平内边距 [SEGMENT_INSET_DP]、纵向 [SEGMENT_INSET_VERTICAL_DP]），
 * 几何完全确定：bounds[i] = ([SEGMENT_INSET_DP] + i·segW, [SEGMENT_INSET_VERTICAL_DP], segW, barH − 2·[SEGMENT_INSET_VERTICAL_DP])。
 * 不用 onGloballyPositioned 采集：采集点挂在形变 graphicsLayer **之后**，拖动拉伸期间
 * （scale 最高 ≈1.03）采到的坐标被整层缩放污染（右端误差 ~5-8dp）；松手后若不再发生布局
 * pass，污染值残留成吸附目标 —— 表现为"药丸停在正确格子但位置偏"。
 * 宽度来自 onSizeChanged（**尺寸**不受图层变换影响），命中测试同步扣除同一内边距（调用处）。
 */
internal fun segmentBounds(barWidth: Dp, barHeight: Dp, count: Int): List<GlassPillBounds> {
    if (barWidth <= 0.dp || count <= 0) return emptyList()
    val segW = (barWidth - SEGMENT_INSET_DP * 2) / count
    return List(count) { i ->
        GlassPillBounds(
            x = SEGMENT_INSET_DP + segW * i,
            y = SEGMENT_INSET_VERTICAL_DP,
            w = segW,
            h = barHeight - SEGMENT_INSET_VERTICAL_DP * 2
        )
    }
}

/**
 * 拖动时**内容层的滞后上限**（dp）。
 *
 * 刻度上的 scale 本来就在父层（图标/文字会一起缩放），
 * 但只靠等比缩放，肉眼只会觉得"整条放大了一点点" —— 所以再给内容一点**滞后**：
 * 框体先动、里面的东西略跟不上（有上限），这才是"拉扯感"。
 */
internal val CONTENT_LAG_DP = 4.dp

/**
 * 拖动落点 → 命中的分段下标（带 [deadZonePx] 越界死区防抖）。
 * 手指跨过分段边界不足 [deadZonePx] 时**不**切换（保持 [current]），消掉边界处的来回抖动。
 */
internal fun hoverSegment(x: Float, width: Int, count: Int, deadZonePx: Float, current: Int): Int {
    // 非法输入原样返回 current（调用方以 `hit in items.indices` 兜底），不做 clamp 免得伪造出段下标。
    if (count <= 0 || width <= 0) return current
    val segW = width.toFloat() / count
    val idx = (x / segW).toInt().coerceIn(0, count - 1)
    if (idx == current) return current
    val depthInto = min(x - idx * segW, (idx + 1) * segW - x)
    return if (depthInto < deadZonePx) current else idx
}

/**
 * TG 同款悬浮「柔光玻璃」底栏（唯一调用点 IwaraBottomBar）。
 *
 * 玻璃 = surface 半透明（按亮度自动取）+ 上缘高光 + 双层柔光投影；微反馈 = 横竖双向微动
 * （y = x×0.6、声明式 spring 粘滞）+ 微形变（横向拉伸/纵向压缩、底部锚定）；跨段 4dp 死区 +
 * TextHandleMove 触觉（compose-ui 1.7.3 无 SegmentTick）；与 [PillSelector] 不构成重复实现。
 *
 * 单击可切换；拖动中药丸中心连续跟手指（snap、不跳段），松手 spring 吸附到最近段；
 * 选中药丸撑满选项高度（上下只留 4dp）。
 * 几何：高度与左右内缩**等比缩放**（锚点 = 底边中心，图标与文字大小不变），
 * 见 [BAR_HEIGHT_BASE] / [glassScale] / [glassSideInset]；材质来自 [glassMaterialFor]（不写死颜色）；
 * 拖动时内容层带**滞后**（见 [CONTENT_LAG_DP]）。
 *
 * @param backdrop 液态玻璃的背景源（实现库 [com.kyant.backdrop.Backdrop] 接口；宿主创建并将主内容录进自有层）。
 *   null / API<31 → 自动退回半透明；宿主在二级页/播放页在屏时也传 null。
 */
@Composable
fun TabGlassBar(
    items: List<GlassTabItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    /** 液态玻璃背景层（宿主创建）。null = 走色罩路径。 */
    backdrop: Backdrop? = null,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val isLight = cs.surface.luminance() > 0.5f
    val shape = RoundedCornerShape(50)
    // 等比缩放（锚点 = 底边中心）—— 高度从上方收、左右对称内收，图标与文字不变。
    // 大小/跟手/形变三根滑条已去掉，固定用 GlassMaterial.kt 的常量。
    val barHeight = BAR_HEIGHT_BASE * glassScale(GLASS_BAR_SIZE)
    val glassActive = backdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    // **材质统一由 GlassMaterial 模块给出**（底色/叠加色相/模糊半径/噪点/上缘受光）。
    //   液态玻璃只在"方案选了它 + API 31+ + 宿主此刻给了背景层"时才算数
    //   （二级页/播放页在屏上时宿主会传 null ⇒ 自动按半透明档画，不会露馅）。
    val glassSettings = LocalGlassSettings.current
    val material = glassMaterialFor(
        role = GlassRole.BAR,
        settings = glassSettings,
        surface = cs.surface,
        dark = !isLight,
        backdropActive = glassActive
    )
    // 模糊半径来自**材质模块**（material.blurRadius）。
    val barBlurDp = material.blurRadius
    // 玻璃管线状态一次性诊断：在设置 › 开发者 › 诊断日志里能看到断在哪一层
    //   （未启用 = 宿主给了 null：降级/二级页在屏/非液态玻璃档/API<31；启用后若被看门狗降级
    //   会有单独一行"连续 3 帧超时"）。同时打印**实际下发到库的像素半径**，便于判断观感异常
    //   是否与半径有关。
    //   ⚠️ CompositionLocal 只能在组合期读 ⇒ 先取成普通值再进 LaunchedEffect（写进去会编译报错）。
    val glassModeLabel = glassSettings.mode.label
    LaunchedEffect(glassActive, barBlurDp, glassModeLabel) {
        val radiusPx = with(density) { barBlurDp.toPx() }
        DiagLog.log(
            "Backdrop",
            if (glassActive) {
                "底栏磨砂管线已启用（API ${Build.VERSION.SDK_INT}；材质=$glassModeLabel；" +
                    "折射已撤；下发 blur=$barBlurDp / ${radiusPx}px）"
            } else {
                "底栏玻璃管线未启用（backdrop=null：二级页在屏 / 拉伸冻结 / 非磨砂档，或 API<31）"
            }
        )
    }


    // 段位用**解析式**（纯函数 [segmentBounds]，宽度来自 onSizeChanged）。
    val barWidthPx = remember { mutableIntStateOf(0) }
    val barWidthDp = with(density) { barWidthPx.intValue.toDp() }
    val segBounds: List<GlassPillBounds> = segmentBounds(barWidthDp, barHeight, items.size)

    // ---- 共享药丸指示器（与 PillSelector 同一个模块：浮掠 + 速度驱动动态模糊、同一套拖选）----
    val scope = rememberCoroutineScope()
    val indicator = remember { PillIndicatorState() }
    val segBoundsPx: List<PillBox> = segBounds.map { b ->
        PillBox(
            b.x.value * density.density,
            b.y.value * density.density,
            b.w.value * density.density,
            b.h.value * density.density
        )
    }
    val selectedBoxDp = segBounds.getOrNull(selected)?.let {
        PillBox(it.x.value, it.y.value, it.w.value, it.h.value)
    }
    val selectedBoxDpNow = rememberUpdatedState(selectedBoxDp)
    // 选中段变化（点击 / 拖动松手）：指示器从当前位置浮掠到新段。
    LaunchedEffect(selected, barWidthPx.intValue) {
        selectedBoxDp?.let { indicator.animateTo(it) }
    }

    // ---- 按压反馈：按下 / 长按实时缩小并向屏幕内微倾（拖动拉伸仍走下面延续多版本的旧逻辑）----
    var barPressed by remember { mutableStateOf(false) }
    var touchNorm by remember { mutableStateOf(Offset(0.5f, 0.5f)) }
    // 按下快速起压；按住后 hold 缓慢爬升（长按越压越深）；松手都用同一条强调曲线收回。
    val pressNow = animateFloatAsState(
        targetValue = if (barPressed) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (barPressed) 80 else 220,
            easing = if (barPressed) FastOutSlowInEasing else SheetEase
        ),
        label = "barPress"
    )
    val holdNow = animateFloatAsState(
        targetValue = if (barPressed) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (barPressed) 520 else 160,
            easing = if (barPressed) FastOutSlowInEasing else SheetEase
        ),
        label = "barHold"
    )

    // ---- 拖动微反馈状态（整条跟手 / 拉伸形变归底栏自己；跨段命中 / 死区 / 触觉走共享模块）----
    var dragging by remember { mutableStateOf(false) }
    var rawDx by remember { mutableFloatStateOf(0f) }
    var rawDy by remember { mutableFloatStateOf(0f) }
    var hoverIndex by remember { mutableIntStateOf(-1) }

    val maxShiftX = with(density) { 8.dp.toPx() }
    val maxShiftY = with(density) { 5.dp.toPx() }
    val deadZoneDp = 4f

    // 跟手/回弹共用一条 spring（延续多版本的底栏拉伸）：拖动中目标每帧变 → 追随有迟滞（粘滞感）；
    // 松手目标 0 → 回弹归零。
    val followSpec: FiniteAnimationSpec<Float> = if (dragging) {
        spring(dampingRatio = 0.75f, stiffness = 380f)
    } else {
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
    }
    val followXState = animateFloatAsState(rawDx, followSpec, label = "glassFollowX")
    val followYState = animateFloatAsState(rawDy, followSpec, label = "glassFollowY")

    val kx = glassTrackingFactor(GLASS_BAR_TRACKING)
    // 内容层滞后的上限（px）；拖动中在绘制期读 followXState，不再逐帧重组整条底栏。
    val contentLagPx = with(density) { CONTENT_LAG_DP.toPx() }

    fun dragBoxFor(centerDp: Float, hover: Int): PillBox? {
        val b = segBounds.getOrNull(hover) ?: return null
        return PillBox(centerDp - b.w.value / 2f, b.y.value, b.w.value, b.h.value)
    }

    Box(modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                // 高度随「底栏大小」等比缩放。
                .height(barHeight)
                // 整条微动 + 微形变挂**外层 graphicsLayer**，不能迁进 layerBlock：
                //   库把调用方传入的 `layerBlock` **只**转发给 `Backdrop.drawBackdrop(...)`（在
                //   LayerBackdrop 里当"反向补偿变换"用：glass 自己变形时让背景内容锚住不动）；
                //   节点自己的层由 `layoutLayerBlock` 单独布置，而那里面**只设 clip / shape /
                //   CompositingStrategy.Offscreen**，从头到尾不调用该 lambda ⇒ 迁进去 =
                //   形变彻底消失（MainContentBackdrop 更是直接忽略该参数）。
                //   ⇒ 用外层 graphicsLayer；layerBlock 参数不再传。
                .graphicsLayer {
                    val fx = followXState.value
                    val fy = followYState.value
                    val shiftX = glassClamp(fx * kx, maxShiftX)
                    val shiftY = glassClamp(fy * (kx * 0.6f), maxShiftY)
                    val stretch = glassStretch(fx / GLASS_STRETCH_SPAN_PX, glassDeformPeak(GLASS_BAR_DEFORM))
                    // 按压反馈：中心缩小 + 按位置向屏幕内微倾（长按稍微加深），不改变旧拉伸的手感。
                    val press = pressNow.value.coerceIn(0f, 1f)
                    val holdBoost = 1f + 0.45f * holdNow.value
                    val densityScale = this.density
                    val pressFrame = pressMorphFrame(
                        press = press,
                        touchXNorm = touchNorm.x,
                        touchYNorm = touchNorm.y,
                        widthDp = if (this.size.width > 0) this.size.width / densityScale else 240f,
                        heightDp = if (this.size.height > 0) this.size.height / densityScale else 52f
                    )
                    translationX = shiftX
                    translationY = shiftY
                    rotationX = pressFrame.rotationXDeg * holdBoost
                    rotationY = pressFrame.rotationYDeg * holdBoost
                    scaleX = (1f + stretch) * (1f - (1f - pressFrame.scaleX) * holdBoost)
                    scaleY = (1f - stretch * 0.6f) * (1f - (1f - pressFrame.scaleY) * holdBoost)
                    transformOrigin = TransformOrigin(0.5f, 1f)
                    cameraDistance = 32f * densityScale
                }
                // 单层黑色柔影：只给"悬浮深度"，不带任何色相 —— 此前的双层主色调柔光，
                //   环境光分量沿药丸外缘绕一圈，深色主题下是一圈可见的主色光环，
                //   看起来就像底栏多了一道"外边框"（已按反馈去除）。黑色低透明度
                //   在深色底上不可见、浅色底上留一点落影，悬浮感还在。
                .shadow(
                    8.dp, shape, clip = false,
                    ambientColor = Color.Black.copy(alpha = if (isLight) 0.12f else 0.16f),
                    spotColor = Color.Black.copy(alpha = if (isLight) 0.14f else 0.18f)
                )
                .clip(shape)
                // 液态玻璃 = AndroidLiquidGlass 的 drawBackdrop ——
                //   库按本节点的位置从主内容背景源采样（坐标换算它自己完成），效果链在
                //   `effects` 里声明；底色/色相仍由下面的 fill 子节点画（与半透明档同一份 material）。
                //   消费点在录制子树**之外**（bottomBar 槽），不会产生自采样绘制环。
                .then(
                    if (glassActive && backdrop != null) {
                        Modifier.drawBackdrop(
                            backdrop = backdrop,
                            shape = { shape },
                            // highlight 必须显式置 null —— 库默认注入
                            //   Highlight.Default（白 50% + BlendMode.Plus + 45° 方向光的 SDF 边缘光，
                            //   Stroke 沿形状描一圈），会在边缘多出一道灰色描边。
                            highlight = null,
                            // shadow 也必须显式置 null —— 库默认注入 Shadow.Default
                            //   （radius 24dp / offset (0, 4dp)，画在形状之外）。本栏**自己**已经画了
                            //   「双层柔光投影」（见上面 `.shadow(14.dp, …)`）⇒ 不关就是**两层影**
                            //   （顶栏底边多出的"一条线分割"就是这个默认投影；顶栏已同修）。
                            shadow = null,
                            // 效果链配方说明：
                            // ① lens 只在"距形状边界 refractionHeight 以内"的折射带里做位移采样，
                            //    带外（栏的中间）纯透传，因此它只影响两端/上下边缘 ⇒ 撤掉后整条栏为均匀磨砂。
                            // ② blur 提到链首并去掉 vibrancy()：库的 padding 通道假设"第一个吃 padding 的效果
                            //    就是 blur"，且实际可用的消费链是 `blur(...) → lens(...)`、不含 vibrancy。
                            // ③ 半径见 GlassMaterial（8dp）：可用的实测区间约为按钮的 14px。
                            // 效果配方收敛到 `GlassBackdrop` 模块（全 app 唯一处，调模糊/折射只改那里）。
                            effects = { glassBarEffects(barBlurDp.toPx()) }
                        )
                    } else {
                        Modifier
                    }
                )
                .onSizeChanged { barWidthPx.intValue = it.width }
                // 手指按下 / 长按 / 移动 → 记录按压位置与按住时长（不消费事件，点按仍交给下面的子项）。
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(
                            requireUnconsumed = false,
                            pass = PointerEventPass.Initial
                        )
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        touchNorm = Offset(
                            (down.position.x / w).coerceIn(0f, 1f),
                            (down.position.y / h).coerceIn(0f, 1f)
                        )
                        barPressed = true
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                touchNorm = Offset(
                                    (change.position.x / w).coerceIn(0f, 1f),
                                    (change.position.y / h).coerceIn(0f, 1f)
                                )
                            }
                        } finally {
                            barPressed = false
                        }
                    }
                }
                // 拖动选段：与 PillSelector 共用同一套命中 / 死区 / 触觉（Initial 阶段识别，不被子项吃掉）。
                .pillDragSelect(
                    boxes = { segBoundsPx },
                    currentIndex = { selected },
                    enabled = items.size > 1,
                    direct = true,
                    deadZoneDp = deadZoneDp,
                    haptic = haptic,
                    onDragStart = { centerPx, hover ->
                        dragging = true
                        rawDx = 0f
                        rawDy = 0f
                        hoverIndex = hover
                        dragBoxFor(centerPx / density.density, hover)?.let { indicator.beginDrag(it) }
                    },
                    onDragMove = { centerPx, hover, dx, dy ->
                        rawDx += dx
                        rawDy += dy
                        hoverIndex = hover
                        dragBoxFor(centerPx / density.density, hover)?.let { indicator.updateDrag(it) }
                    },
                    onDragEnd = { hit ->
                        dragging = false
                        hoverIndex = -1
                        rawDx = 0f
                        rawDy = 0f
                        val start = indicator.dragBox()
                        val box = segBounds.getOrNull(hit)?.let {
                            PillBox(it.x.value, it.y.value, it.w.value, it.h.value)
                        }
                        if (start != null && box != null) {
                            indicator.endDrag(start, box, scope)
                        }
                        if (hit in items.indices) onSelect(hit)
                    },
                    onDragCancel = {
                        dragging = false
                        hoverIndex = -1
                        rawDx = 0f
                        rawDy = 0f
                        val start = indicator.dragBox()
                        val back = selectedBoxDpNow.value
                        if (start != null && back != null) {
                            indicator.endDrag(start, back, scope)
                        }
                    }
                )
        ) {
            // ---- 底色 + 叠加色相（全部来自 [glassMaterialFor]）----
            // 液态玻璃档下这层罩画在 drawBackdrop 的折射/模糊结果**之上**
            //   （fill 与半透明档**同值**，两档的区别只剩有没有模糊）。
            Box(
                Modifier
                    .matchParentSize()
                    .drawWithContent {
                        drawRect(color = material.fill)
                        material.tints.forEach { drawRect(color = it) }
                    }
            )
            // 选中高亮指示器：与固定药丸条共用同一模块（同一套帧函数 + 拖动跟手）。
            PillIndicatorBox(
                state = indicator,
                cornerRadius = 50.dp,
                color = cs.primary.copy(alpha = 0.15f)
            )
            // 上下 4dp 内缩：药丸撑满选项高度（TG 同款），段 bounds 即药丸目标位。
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    // 三个 tab 互斥：selectableGroup + Role.Tab 让读屏能报出当前选中项。
                    .selectableGroup()
                    // 内容层**滞后**（框体先动、内容略跟不上）—— 见 [CONTENT_LAG_DP]。
                    //   缩放（形变）由父层统一施加，所以图标/文字/药丸与框体是"一致"地拉伸的；
                    //   这里只额外加一点位移滞后，让"拉扯"看得见。
                    .graphicsLayer { translationX = glassClamp(-followXState.value * 0.05f, contentLagPx) }
                    // 内边距走常量 —— segBounds 与命中测试共用同一来源（防数字漂移）。
                    .padding(horizontal = SEGMENT_INSET_DP, vertical = SEGMENT_INSET_VERTICAL_DP),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { index, item ->
                    val lit = index == (if (dragging && hoverIndex >= 0) hoverIndex else selected)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            // 单击切换；选中态同时下发给无障碍服务（selectable + Role.Tab），
                            //   不再只靠颜色/实心图标区分。
                            // indication = null —— 默认水波纹在玻璃上就是"扩散噪点"。
                            .selectable(
                                selected = index == selected,
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                                onClick = { onSelect(index) }
                            )
                    ) {
                        GlassTabIcon(item, selected = lit)
                        Text(
                            item.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (lit) cs.primary else cs.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
            // 浅色下不再补描边 —— 半透明表面一概不画外圈线（与深色/玻璃档一致），
            //   边界感由 fill 的不透明度与落影承担（描边在浅玻璃上就是"外边框"，已按反馈去除）。
        }
    }
}

/**
 * 底栏 tab 图标：空心（常态）与实心（选中）同位叠放，alpha + scale 过渡 180ms
 * （Crossfade 会拆两层树，两个 Icon + 一个动画值更省）。
 */
@Composable
private fun GlassTabIcon(item: GlassTabItem, selected: Boolean) {
    val cs = MaterialTheme.colorScheme
    val progress by animateFloatAsState(if (selected) 1f else 0f, tween(150), label = "glassIcon")
    Box(Modifier.size(24.dp)) {
        Icon(
            item.outlined,
            contentDescription = null,
            tint = cs.onSurfaceVariant,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = 1f - progress
                    scaleX = 1f + 0.25f * progress
                    scaleY = 1f + 0.25f * progress
                }
        )
        Icon(
            item.filled,
            contentDescription = null,
            tint = cs.primary,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = progress
                    scaleX = 0.86f + 0.14f * progress
                    scaleY = 0.86f + 0.14f * progress
                }
        )
    }
}
