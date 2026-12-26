package io.github.amatsukiichika.iwaram.ui.components

import androidx.compose.animation.core.Easing
import kotlin.math.abs

/**
 * 速度驱动的动态模糊（全 app 动态模糊只此一处换算）。
 *
 * 模糊半径只看当前瞬时移动速度：静止 / 慢速为 0，超过死区后随速度增强、到满速封顶。
 * 不是按进度或时间直接套一层固定模糊 —— 停下来就清晰，只有快速移动时才有拖影。
 */

/** 慢速死区：低于满速的 15% 一律不模糊（避免起步 / 收尾慢速时也糊一层）。 */
internal const val MOTION_BLUR_DEAD_ZONE_RATIO = 0.15f

/**
 * 速度 [speedDpPerSec]（dp/s，或与位移成正比的归一化速度）对应的动态模糊半径（dp）：
 * - ≤ 满速 × [deadZoneRatio]：0（静止 / 慢速不模糊）；
 * - 随速度线性增大，到 [fullSpeedDpPerSec] 达到 [maxBlurDp] 并封顶。
 */
internal fun motionBlurDp(
    speedDpPerSec: Float,
    maxBlurDp: Float,
    fullSpeedDpPerSec: Float,
    deadZoneRatio: Float = MOTION_BLUR_DEAD_ZONE_RATIO
): Float {
    if (maxBlurDp <= 0f || fullSpeedDpPerSec <= 0f) return 0f
    val speed = abs(speedDpPerSec)
    val start = fullSpeedDpPerSec * deadZoneRatio.coerceIn(0f, 0.9f)
    if (speed <= start) return 0f
    val fraction = ((speed - start) / (fullSpeedDpPerSec - start)).coerceIn(0f, 1f)
    return maxBlurDp * fraction
}

/**
 * 缓动曲线 [easing] 在输出进度为 [progress] 时的瞬时速度（d进度 / d时间比例）：
 * 帧函数只拿到动画器已缓动的进度时，用它在同一进度还原真实速度，再交给 [motionBlurDp]。
 * 仅适用于单调缓动曲线（如抽屉的强调曲线）。
 */
internal fun easingVelocityAtProgress(easing: Easing, progress: Float): Float {
    val target = progress.coerceIn(0f, 1f)
    var lo = 0f
    var hi = 1f
    repeat(24) {
        val mid = (lo + hi) * 0.5f
        if (easing.transform(mid) < target) lo = mid else hi = mid
    }
    val t = (lo + hi) * 0.5f
    val h = 0.001f
    val a = (t - h).coerceAtLeast(0f)
    val b = (t + h).coerceAtMost(1f)
    if (b <= a) return 0f
    return (easing.transform(b) - easing.transform(a)) / (b - a)
}
