package io.github.amatsukiichika.iwaram.ui.splash

import kotlin.math.abs
import kotlin.math.pow

/**
 * 冷启动遮罩的时间轴与几何比例：纯逻辑、无 Android 依赖，便于单测。
 *
 * 时间从 Compose 首帧开始；系统启动窗口（图标/窗口展开）不在本时间轴内。
 * 所有距离都是相对标志宽度的比例，因此不同屏宽下动作比例一致。
 */
object SplashTimeline {

    // 阶段：合入并居中 → 落位停顿 → 空心三角放大
    // 交接后立刻开始合入（没有静止停留）：系统启动动画收尾那一帧的缩放跳变落在合入的运动里，
    // 与 X 启动时标志连续运动、把系统收尾藏进动作里的做法一致。
    const val HOLD_MS = 0
    const val MERGE_MS = 400
    const val BEAT_MS = 60
    const val ZOOM_MS = 250
    const val MERGE_START_MS = HOLD_MS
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

    /** 等待系统启动图退出监听的上限：个别 ROM 不回调，超时后照常开始动画，避免停在静止标志上。 */
    const val SYSTEM_SPLASH_WAIT_MS = 1500L

    // —— 以下都是相对标志盒子宽度的比例，与视觉稿的 78px 标志同构 ——
    /**
     * 标志宽度占屏幕宽度的比例：对齐 OEM 启动动画的终态尺寸。
     *
     * 真机录屏实测：ColorOS 启动动画结束时的标志约 391.5px，静止的系统启动图标与 Compose 首帧
     * 都是 386.8px（36% 屏宽）——动画终态比静止大一档，交接时会看到标志缩小约 1.25%。
     * 把两处属于我们的标志（启动图标与 Compose 遮罩）同步放大同一比例去对齐动画终态。
     */
    const val MARK_WIDTH_FRACTION = 0.3645f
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

    enum class Phase { HOLD, MERGE, BEAT, ZOOM, DONE }

    fun phaseAt(ms: Float): Phase = when {
        ms < MERGE_START_MS -> Phase.HOLD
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
