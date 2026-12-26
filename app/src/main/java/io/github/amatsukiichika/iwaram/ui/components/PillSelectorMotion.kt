package io.github.amatsukiichika.iwaram.ui.components

import kotlin.math.abs

/**
 * 药丸选择条指示器的唯一切换动效「浮掠 Glide」（固定药丸条 / 顶栏药丸行 / 主页底栏共用）：
 * 指示器保持不透明、不消失，快出慢停地滑向目标并在途中做**速度驱动的动态模糊** ——
 * 只有快速移动的那一段才横向拖糊，越接近目标越慢、越清晰，落定完全清晰。
 *
 * 模糊半径由瞬时速度（位置 + 宽高变化）换算（见 [MotionBlur.kt] 的 [motionBlurDp]），
 * 不是固定进度套模糊；起步有一个极短的淡入斜坡，保证静止起点不糊。
 */

/** 分段在布局中的位置与尺寸（dp）。 */
internal data class PillBox(val x: Float, val y: Float, val w: Float, val h: Float)

/** 指示器某一帧的绘制状态：位置 / 尺寸（dp）、透明度、缩放、方向性动态模糊（dp）。 */
internal data class PillFrame(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val alpha: Float = 1f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val blurX: Float = 0f,
    val blurY: Float = 0f
)

/** 浮掠全程时长（毫秒）。 */
internal const val PILL_GLIDE_MS = 260

/** 浮掠最大动态模糊半径（dp）。 */
internal const val PILL_GLIDE_MAX_BLUR_DP = 7f

/** 达到最大动态模糊的参考移动速度（dp/s）。 */
internal const val PILL_GLIDE_FULL_SPEED_DP_PER_S = 900f

/** 起步模糊淡入斜坡（进度比例，约 16ms），避免静止起步第一帧就糊。 */
internal const val PILL_GLIDE_BLUR_RAMP = 0.06f

internal fun pillMotionTotalMs(): Int = PILL_GLIDE_MS

private fun easeOutCubic(t: Float): Float {
    val u = 1f - t.coerceIn(0f, 1f)
    return 1f - u * u * u
}

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/**
 * 计算指示器在 [p]（0..1 线性时间进度）时的绘制帧（浮掠：不淡出，速度驱动方向性动态模糊）。
 */
internal fun pillIndicatorFrame(
    from: PillBox,
    to: PillBox,
    p: Float
): PillFrame {
    val t = p.coerceIn(0f, 1f)
    if (from == to) return PillFrame(to.x, to.y, to.w, to.h)
    val e = easeOutCubic(t)
    val w = lerp(from.w, to.w, e)
    val h = lerp(from.h, to.h, e)
    val cx = lerp(from.x + from.w / 2f, to.x + to.w / 2f, e)
    val cy = lerp(from.y + from.h / 2f, to.y + to.h / 2f, e)

    // 瞬时速度 = 位置/尺寸变化量 × easeOutCubic 导数 3(1-t)² ÷ 时长。
    val slopePerSec = 3f * (1f - t) * (1f - t) / (PILL_GLIDE_MS / 1000f)
    val dxCenter = to.x + to.w / 2f - (from.x + from.w / 2f)
    val dyCenter = to.y + to.h / 2f - (from.y + from.h / 2f)
    // 左右 / 上下两条边的最大速度（中心位移 + 宽高伸缩的一半）。
    val speedX = (abs(dxCenter) + abs(to.w - from.w) * 0.5f) * slopePerSec
    val speedY = (abs(dyCenter) + abs(to.h - from.h) * 0.5f) * slopePerSec
    // 起点极短斜坡：t=0 处于静止，不让第一帧带着满速模糊出现；随后完全跟随瞬时速度。
    val ramp = (t / PILL_GLIDE_BLUR_RAMP).coerceIn(0f, 1f)
    return PillFrame(
        x = cx - w / 2f,
        y = cy - h / 2f,
        w = w,
        h = h,
        blurX = motionBlurDp(speedX, PILL_GLIDE_MAX_BLUR_DP, PILL_GLIDE_FULL_SPEED_DP_PER_S) * ramp,
        blurY = motionBlurDp(speedY, PILL_GLIDE_MAX_BLUR_DP, PILL_GLIDE_FULL_SPEED_DP_PER_S) * ramp
    )
}
