package io.github.amatsukiichika.iwaram.ui.splash

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow

/**
 * 冷启动遮罩的时间轴与几何比例：纯逻辑、无 Android 依赖，便于单测。
 *
 * 时间从 Compose 首帧开始；系统启动窗口（图标/窗口展开）不在本时间轴内。
 * 所有距离都是相对标志宽度的比例，因此不同屏宽下动作比例一致。
 */
object SplashTimeline {

    // 阶段：合入并居中 → 落位停顿 → 空心三角放大
    // 系统启动图退出后立刻开始合入（没有静止停留）：系统转场最后一帧的约 1% 缩放跳变
    // 落在合入运动里，与 X 启动时标志连续运动、把系统收尾藏进动作里的做法一致。
    const val MERGE_START_MS = 0
    const val MERGE_MS = 400
    const val BEAT_MS = 60
    const val ZOOM_MS = 250
    const val MERGE_END_MS = MERGE_START_MS + MERGE_MS
    const val ZOOM_START_MS = MERGE_END_MS + BEAT_MS
    const val TOTAL_MS = ZOOM_START_MS + ZOOM_MS

    /** 三角孔先从一个小点张开到播放三角的内孔。 */
    const val HOLE_OPEN_MS = 70

    /** 首页淡入等三角孔完全张开后再开始，否则亮起来的过程藏在孔还很小的时候。 */
    const val VEIL_DELAY_MS = HOLE_OPEN_MS

    /** 三角孔里的首页在孔张开后线性淡入完，早于放大结束。 */
    const val VEIL_MS = 150

    // 动态模糊：曝光时间内的多份位置采样（真实拖尾），不是给整层套模糊滤镜。
    const val GHOST_COUNT = 12
    const val GHOST_STEP_MS = 6

    // 合入 + 居中的 cubic-bezier。
    const val MERGE_X1 = 0.7f
    const val MERGE_Y1 = 0f
    const val MERGE_X2 = 0.2f
    const val MERGE_Y2 = 1f

    /** 完整空心三角放大到终点的倍率。 */
    const val ZOOM_SCALE_END = 60f

    /**
     * 系统启动图标保持静态、不跟随 OEM 退出动画淡出的时长。
     *
     * 真机录屏显示 OEM 的交接分两段：系统图标先淡出，应用窗口再淡入，两段不重叠时
     * 标志会暗到约两成再爬回全白。保持静态（与 Compose 遮罩首帧完全一致）盖住窗口淡入的
     * 开头，之后立即移除；合入动画在窗口淡入的剩余部分里运行，系统转场最后一帧的约 1%
     * 缩放跳变落在运动里（参照 X 启动时的连续运动）。
     */
    const val SYSTEM_SPLASH_HOLD_MS = 100L

    /**
     * 等待系统启动图退出监听的上限：个别 ROM 不回调，超时后照常开始动画。
     * 正常交接在首帧后 100ms 内完成；取 600ms 让卡住的静止标志不至于长时间堵住触摸。
     */
    const val SYSTEM_SPLASH_WAIT_MS = 600L

    // —— 以下都是相对标志盒子宽度的比例，与视觉稿的 78px 标志同构 ——
    /**
     * 标志宽度占屏幕宽度的比例：**仅在没有系统启动图标可实测时兜底**（Android 12 以下没有系统
     * 图标，且系统启动图退出监听没拿到图标视图）。Android 12+ 用 [markRectForGlyphBox]（逐像素量
     * 系统实际画出的白色标志）或 [markRectForIconViewLayer]（量不到像素时按平台绘制模型）换算，
     * 不再假设图标大小与屏宽成固定比例（不同设备宽高比 / 密度 / OEM 图标区大小不同，固定比例会在
     * 衔接时把标志放大或缩小）。
     */
    const val MARK_WIDTH_FRACTION = 0.3645f

    // —— 系统启动图矢量画布（splash_mark_shape.xml）→ Compose 标志盒子（645×413 设计坐标系）——
    /** splash_mark_shape.xml 的 viewport 尺寸（其 dp 尺寸 75.9×49.04dp 与它同比例）。 */
    const val SYSTEM_VIEWPORT_WIDTH = 650f
    const val SYSTEM_VIEWPORT_HEIGHT = 420f
    /** splash_mark_shape.xml 里 group 的平移量（3.5, 1.1）；路径坐标系与 Compose 的 MARK_PATH_DATA 一致。 */
    const val SYSTEM_PATH_OFFSET_X = 3.5f
    const val SYSTEM_PATH_OFFSET_Y = 1.1f
    /** Compose 标志盒子的设计尺寸（LaunchSplash 的 MARK_PATH_DATA 坐标范围）。 */
    const val MARK_VIEW_WIDTH = 645f
    const val MARK_VIEW_HEIGHT = 413f

    // —— splash_mark.xml 的系统侧尺寸与 Android 12+ 的绘制模型 ——
    /** splash_mark.xml 的 layer-list item 尺寸（dp）：矢量画布被固定成这么大并居中。 */
    const val SYSTEM_DRAWABLE_WIDTH_DP = 75.9f
    const val SYSTEM_DRAWABLE_HEIGHT_DP = 49.04f
    /** 平台把 windowSplashScreenAnimatedIcon 当作 108dp 的自适应图标图层来画。 */
    const val SYSTEM_ICON_LAYER_DP = 108f

    // —— 标志路径（MARK_PATH_DATA）除圆角控制点外的实际外框（设计坐标）：宽 643.05、高 415.78 ——
    // 逐像素量到的是画出来的白像素外框，换算回标志盒子时要用这个外框，而不是 645×413 设计盒
    //（路径在盒子底部多出约 3.8 单位、右侧少约 2 单位）。
    const val GLYPH_MIN_X = 0f
    const val GLYPH_MAX_X = 643.05f
    const val GLYPH_MIN_Y = 1f
    const val GLYPH_MAX_Y = 416.78f
    /** 量到的白像素外框与标志外框的长宽比允许偏差（相对值）：超出多半是 OEM 卡片 / 拉伸，拒绝。 */
    const val GLYPH_ASPECT_TOLERANCE = 0.06f

    /** 标志盒子在屏幕上的像素矩形（与 Compose 遮罩画布同一坐标系）。 */
    data class SplashMarkRect(val left: Float, val top: Float, val width: Float, val height: Float)

    /**
     * 把**逐像素量到的白色标志外框**（系统启动图里实际画出来的标志像素外框，px）换算成 Compose
     * 标志盒子的像素矩形：外框与标志路径的实际外框（[GLYPH_MIN_X]..[GLYPH_MAX_X] ×
     * [GLYPH_MIN_Y]..[GLYPH_MAX_Y]）中心对齐、等比缩放。
     *
     * 系统把图标画进多大、画在哪个位置由 ROM / 图标底板决定，`iconView` 的矩形只是容器而不是
     * 实际标志（AOSP 16 上 192dp 的 iconView 里标志只占约 70% 宽）；直接量画出来的像素才是所见
     * 即所得。长宽比与标志不符（OEM 白底板 / 非等比拉伸）或尺寸无效时返回 null，调用方退回
     * [markRectForIconViewLayer]。
     */
    fun markRectForGlyphBox(
        left: Float,
        top: Float,
        width: Float,
        height: Float
    ): SplashMarkRect? {
        if (width <= 0f || height <= 0f) return null
        val glyphWidth = GLYPH_MAX_X - GLYPH_MIN_X
        val glyphHeight = GLYPH_MAX_Y - GLYPH_MIN_Y
        val scaleX = width / glyphWidth
        val scaleY = height / glyphHeight
        if (abs(scaleX - scaleY) > maxOf(scaleX, scaleY) * GLYPH_ASPECT_TOLERANCE) return null
        val scale = (scaleX + scaleY) / 2f
        val glyphCenterX = left + width / 2f
        val glyphCenterY = top + height / 2f
        val glyphLocalCenterX = (GLYPH_MIN_X + GLYPH_MAX_X) / 2f
        val glyphLocalCenterY = (GLYPH_MIN_Y + GLYPH_MAX_Y) / 2f
        return SplashMarkRect(
            left = glyphCenterX - glyphLocalCenterX * scale,
            top = glyphCenterY - glyphLocalCenterY * scale,
            width = MARK_VIEW_WIDTH * scale,
            height = MARK_VIEW_HEIGHT * scale
        )
    }

    /**
     * 量不到像素时的回退：按 Android 12+（AOSP）的绘制模型换算。
     *
     * 平台把 `windowSplashScreenAnimatedIcon`（这里就是 splash_mark.xml 的 75.9×49.04dp 画布）
     * 当成 108dp 的自适应图标图层，等比放大到图标视图宽度（图标视图宽 px ↔ 108dp）并居中，
     * 再把 650×420 矢量画布画进该画布的固有盒子。扣回矢量 (3.5, 1.1) 平移即得标志盒子。
     * 实测 AOSP Android 16（1080×2400，420dpi）：iconView 504×504px，模型算出的标志盒子宽
     * 351.5px，实际白像素外框宽 350px（差 1.5px 内）。
     */
    fun markRectForIconViewLayer(
        iconLeft: Float,
        iconTop: Float,
        iconWidth: Float,
        iconHeight: Float
    ): SplashMarkRect? {
        if (iconWidth <= 0f || iconHeight <= 0f) return null
        // 图标视图是正方形；取短边保证图层按宽高都画得下。
        val viewSize = min(iconWidth, iconHeight)
        val layerScale = viewSize / SYSTEM_ICON_LAYER_DP
        val drawableWidth = SYSTEM_DRAWABLE_WIDTH_DP * layerScale
        val drawableHeight = SYSTEM_DRAWABLE_HEIGHT_DP * layerScale
        // 矢量按 650×420 viewport 等比画进 drawable 的固有盒子（两者同比例，差值来自取整）。
        val scale = min(drawableWidth / SYSTEM_VIEWPORT_WIDTH, drawableHeight / SYSTEM_VIEWPORT_HEIGHT)
        val viewportWidth = SYSTEM_VIEWPORT_WIDTH * scale
        val viewportHeight = SYSTEM_VIEWPORT_HEIGHT * scale
        val viewportLeft = iconLeft + (iconWidth - viewportWidth) / 2f
        val viewportTop = iconTop + (iconHeight - viewportHeight) / 2f
        return SplashMarkRect(
            left = viewportLeft + SYSTEM_PATH_OFFSET_X * scale,
            top = viewportTop + SYSTEM_PATH_OFFSET_Y * scale,
            width = MARK_VIEW_WIDTH * scale,
            height = MARK_VIEW_HEIGHT * scale
        )
    }
    /** 左侧 M 与右侧三角的分割线：取三角左边竖条的左缘，合体后左边与其余两边等宽。 */
    const val SPLIT = 378.5f / 645f
    /** 播放三角中心在标志盒子里的位置（视觉稿中为 224.8/78）。 */
    const val PLAY_CENTROID_X = 0.7406f
    const val PLAY_CENTROID_Y = 0.5f
    /** 三角左移居中要走的距离。 */
    const val SHIFT = PLAY_CENTROID_X - 0.5f
    /** 竖条滑到三角左边的行程：落到左边竖条正中（条宽 31，中心 x≈393），不越过播放孔。 */
    const val BAR_TRAVEL = 45.65f / 78f
    /** M 向右滑入三角的行程。 */
    const val M_TRAVEL = 20f / 78f
    /** 三角外缘左侧在标志盒子里的位置（吸收边界基准）。 */
    const val ABSORB_SPLIT = 48f / 78f
    /** M 的裁剪从竖条右边之后开始。 */
    const val M_LEFT = 0.05f
    /** 竖条落位时纵向收束的比例：两端收进播放三角的上下斜边，避免角部戳出轮廓。 */
    const val BAR_SQUEEZE = 0.09f

    val GHOST_WEIGHTS_A: FloatArray = FloatArray(GHOST_COUNT) { 0.22f * 0.82f.pow(it.toFloat()) }
    val GHOST_WEIGHTS_B: FloatArray = FloatArray(GHOST_COUNT) { 0.14f * 0.82f.pow(it.toFloat()) }

    enum class Phase { MERGE, BEAT, ZOOM, DONE }

    fun phaseAt(ms: Float): Phase = when {
        ms < MERGE_END_MS -> Phase.MERGE
        ms < ZOOM_START_MS -> Phase.BEAT
        ms < TOTAL_MS -> Phase.ZOOM
        else -> Phase.DONE
    }

    fun mergeProgress(ms: Float): Float =
        easeMerge(((ms - MERGE_START_MS) / MERGE_MS).coerceIn(0f, 1f))

    /** 第 [index] 份动态模糊样本的合入进度（采样发生在当前时刻之前）。 */
    fun ghostMergeProgress(index: Int, ms: Float): Float =
        mergeProgress(ms - (index + 1) * GHOST_STEP_MS)

    /** 竖条当前纵向缩放：落位时两端内收，收进三角斜边之内。 */
    fun barScaleY(sample: Float): Float = 1f - BAR_SQUEEZE * sample.coerceIn(0f, 1f)

    fun zoomProgress(ms: Float): Float =
        ((ms - ZOOM_START_MS) / ZOOM_MS).coerceIn(0f, 1f)

    fun zoomScale(ms: Float): Float {
        val q = zoomProgress(ms)
        return 1f + (ZOOM_SCALE_END - 1f) * q * q * q
    }

    /** 三角孔张开：0 = 闭，1 = 与三角内孔同大。 */
    fun holeOpen(ms: Float): Float =
        easeOutCubic(((ms - ZOOM_START_MS) / HOLE_OPEN_MS).coerceIn(0f, 1f))

    /** 三角孔里的黑色遮罩：1 = 首页还看不见，0 = 完全露出；线性淡出，亮起来的过程才看得见。 */
    fun veilAlpha(ms: Float): Float =
        1f - ((ms - ZOOM_START_MS - VEIL_DELAY_MS) / VEIL_MS).coerceIn(0f, 1f)

    fun easeMerge(x: Float): Float =
        cubicBezier(MERGE_X1, MERGE_Y1, MERGE_X2, MERGE_Y2, x.coerceIn(0f, 1f))

    fun easeOutCubic(p: Float): Float {
        val t = p.coerceIn(0f, 1f)
        return 1f - (1f - t) * (1f - t) * (1f - t)
    }

    /** 标准 cubic-bezier 求值（x 单调，用 Newton 迭代求参数 t）。 */
    fun cubicBezier(x1: Float, y1: Float, x2: Float, y2: Float, x: Float): Float {
        val cx = 3f * x1
        val bx = 3f * (x2 - x1) - cx
        val ax = 1f - cx - bx
        val cy = 3f * y1
        val by = 3f * (y2 - y1) - cy
        val ay = 1f - cy - by
        fun sampleX(t: Float) = ((ax * t + bx) * t + cx) * t
        fun sampleY(t: Float) = ((ay * t + by) * t + cy) * t
        fun derivativeX(t: Float) = (3f * ax * t + 2f * bx) * t + cx
        var t = x.coerceIn(0f, 1f)
        for (i in 0 until 8) {
            val d = sampleX(t) - x
            if (abs(d) < 1e-5f) break
            val slope = derivativeX(t)
            if (abs(slope) < 1e-6f) break
            t -= d / slope
        }
        return sampleY(t.coerceIn(0f, 1f))
    }
}
