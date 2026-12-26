package io.github.amatsukiichika.iwaram.ui.components

import androidx.compose.runtime.Immutable

/**
 * 搜索槽展开 / 收起的一帧（纯数据，回归护栏见 SearchSlotMotionTest）。
 *
 * [progress] 是宽度比例：0 = 收起的 44dp 圆球，1 = 铺满整行；弹簧轻微过冲时可略大于 1。
 * [settled] 是夹到 0..1 的进度（底色 / 内容透明度用它）；[contentBlur] / [surfaceBlur] 单位为 dp。
 */
@Immutable
internal data class SearchSlotFrame(
    val progress: Float,
    val settled: Float,
    val contentAlpha: Float,
    val contentBlur: Float,
    val surfaceBlur: Float
)

/**
 * 搜索槽形变曲线：与 [AnchorMenuMotion] 用同一根弹簧、同一套速度驱动动态模糊（[MotionBlur.kt]）
 * （「和按钮菜单展开一样的动画过渡」）。
 *
 * 展开：0 → 1 的阻尼弹簧（约 450ms，约 180ms 到位、280ms 处约 2.7% 轻微过冲再落定），
 * 整面与内容的模糊都是速度驱动：弹簧快速伸展时出现，速度降下来即清到 0（静止不模糊）。
 * 收起：沿用菜单收起的同一根正向弹簧（放慢到 450ms、先快后慢），从当前进度沿关闭曲线缩回；
 * 中途打断时从打断时的进度连续缩回，不跳变。宽度在收尾处夹在 0（44dp 圆球）不再继续缩小，
 * 避免弹簧末端的小过冲把圆球压到 44dp 以下裁掉图标。
 */
internal object SearchSlotMotion {

    const val OPEN_SECONDS = AnchorMenuMotion.OPEN_SECONDS

    fun openFrame(seconds: Float): SearchSlotFrame {
        if (seconds >= OPEN_SECONDS) return settledFrame()
        val progress = AnchorMenuMotion.openProgress(seconds).coerceAtLeast(0f)
        val settled = progress.coerceIn(0f, 1f)
        return SearchSlotFrame(
            progress = progress,
            settled = settled,
            contentAlpha = settled,
            contentBlur = AnchorMenuMotion.openContentBlur(seconds),
            surfaceBlur = AnchorMenuMotion.surfaceBlur(seconds)
        )
    }

    fun settledFrame(): SearchSlotFrame = SearchSlotFrame(
        progress = 1f,
        settled = 1f,
        contentAlpha = 1f,
        contentBlur = 0f,
        surfaceBlur = 0f
    )

    fun collapsedFrame(): SearchSlotFrame = SearchSlotFrame(
        progress = 0f,
        settled = 0f,
        contentAlpha = 0f,
        // 静止收起态不残留模糊（模糊只在快速形变过程中出现）。
        contentBlur = 0f,
        surfaceBlur = 0f
    )

    /**
     * 收起一帧。[seconds] 是收起开始后经过的秒数；[fromElapsed] 是打断时展开已经播到的秒数
     * （完整展开传 [OPEN_SECONDS]）。完整收起按菜单收起的正向弹簧回到 0；
     * 展开中途被打断时从当时的进度按同一曲线连续缩回。
     */
    fun closeFrame(seconds: Float, fromElapsed: Float): SearchSlotFrame {
        if (seconds <= 0f) {
            return if (fromElapsed >= OPEN_SECONDS) settledFrame() else openFrame(fromElapsed.coerceAtLeast(0f))
        }
        val startProgress = if (fromElapsed >= OPEN_SECONDS) {
            1f
        } else {
            AnchorMenuMotion.openProgress(fromElapsed.coerceAtLeast(0f)).coerceIn(0f, 1f)
        }
        val progress = (startProgress * (1f - AnchorMenuMotion.closeProgress(seconds))).coerceAtLeast(0f)
        val settled = progress.coerceIn(0f, 1f)
        return SearchSlotFrame(
            progress = progress,
            settled = settled,
            contentAlpha = settled,
            // 收起时内容随透明度淡出；整面是速度驱动的动态模糊（快速收缩才糊，慢下来清掉）。
            contentBlur = 0f,
            surfaceBlur = AnchorMenuMotion.closeSurfaceBlur(seconds, startProgress)
        )
    }
}

/** 搜索槽右侧 chip 与胶囊右缘之间的淡出过渡带（dp）。 */
internal const val SEARCH_SLOT_CHIP_FADE_DP = 26f

/**
 * 搜索槽右侧 chip 的可见度（0..1）。
 * 静止收起态恒为 1：窄屏 / 大字号下 chip 本身很宽，按胶囊几何算会把它们整块淡没并吞掉点击；
 * 展开 / 收起动画中才按胶囊右缘与 chip 左边之间 [SEARCH_SLOT_CHIP_FADE_DP] 过渡带淡出。
 */
internal fun searchSlotChipAlpha(
    collapsedAtRest: Boolean,
    fullWidthDp: Float,
    trailingWidthDp: Float,
    pillWidthDp: Float
): Float = if (collapsedAtRest) {
    1f
} else {
    ((fullWidthDp - trailingWidthDp - pillWidthDp) / SEARCH_SLOT_CHIP_FADE_DP).coerceIn(0f, 1f)
}
