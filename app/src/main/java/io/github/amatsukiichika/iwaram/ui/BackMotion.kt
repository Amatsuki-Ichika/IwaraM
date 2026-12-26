package io.github.amatsukiichika.iwaram.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

/**
 * 预测返回动效：已固定为「分移 · 标准曲线 · 标准 320ms」（原先的开发者临时设置项已移除）。
 * 下面保留各设计 / 曲线 / 时长的纯函数规格与单测，实际使用 [ACTIVE_BACK_MOTION_*]。
 */
enum class BackMotionStyle(val storedValue: Int) {
    SLIDE(0),
    LIFT(1),
    SPLIT(2),
    CURTAIN(3);

    companion object {
        val DEFAULT = SLIDE

        fun fromStored(value: Int): BackMotionStyle =
            entries.firstOrNull { it.storedValue == value } ?: DEFAULT
    }
}

/** 退场曲线：0 快出慢停 LinearOutSlowIn（现状手势退场）/ 1 标准 FastOutSlowIn / 2 柔和 Emphasized。 */
enum class BackMotionCurve(val storedValue: Int) {
    DECEL(0),
    STANDARD(1),
    GENTLE(2);

    companion object {
        val DEFAULT = DECEL

        fun fromStored(value: Int): BackMotionCurve =
            entries.firstOrNull { it.storedValue == value } ?: DEFAULT
    }
}

/** 退场 / 让位时长上限：0 轻快 220ms / 1 标准 320ms（现状）/ 2 舒缓 420ms。 */
enum class BackMotionDuration(val storedValue: Int, val ms: Int) {
    QUICK(0, 220),
    STANDARD(1, 320),
    RELAXED(2, 420);

    companion object {
        val DEFAULT = STANDARD

        fun fromStored(value: Int): BackMotionDuration =
            entries.firstOrNull { it.storedValue == value } ?: DEFAULT
    }
}

/** 当前生效的预测返回规格：分移 · 标准曲线（FastOutSlowIn）· 标准时长（320ms）。 */
val ACTIVE_BACK_MOTION_STYLE: BackMotionStyle = BackMotionStyle.SPLIT
val ACTIVE_BACK_MOTION_CURVE: BackMotionCurve = BackMotionCurve.STANDARD
val ACTIVE_BACK_MOTION_DURATION: BackMotionDuration = BackMotionDuration.STANDARD

/** 曲线对应的 Compose 缓动。 */
fun BackMotionCurve.easing(): Easing = when (this) {
    BackMotionCurve.DECEL -> LinearOutSlowInEasing
    BackMotionCurve.STANDARD -> FastOutSlowInEasing
    BackMotionCurve.GENTLE -> CubicBezierEasing(0.2f, 0f, 0f, 1f)
}

/** 单帧页面变换规格（纯函数，单测覆盖）。 */
data class BackPageState(
    /** 位移比例（× 屏宽） */
    val translationFraction: Float,
    val scale: Float,
    /** 抬起时的圆角（dp，0 = 不额外裁圆角） */
    val cornerRadiusDp: Float,
    /** 卷帘裁切：从左侧裁掉的屏宽比例（0 = 不裁） */
    val clipLeftFraction: Float
)

/** 返回手势进度 [p]（0 被盖/原位 → 1 完全退出）时上层页的变换。 */
fun backPageState(style: BackMotionStyle, p: Float): BackPageState {
    val t = p.coerceIn(0f, 1f)
    return when (style) {
        BackMotionStyle.SLIDE -> BackPageState(t, 1f, 0f, 0f)
        BackMotionStyle.LIFT -> BackPageState(
            translationFraction = t,
            scale = 1f - 0.06f * t,
            cornerRadiusDp = 28f * t,
            clipLeftFraction = 0f
        )
        BackMotionStyle.SPLIT -> BackPageState(
            translationFraction = t,
            scale = 1f,
            cornerRadiusDp = if (t > 0.004f) 20f else 0f,
            clipLeftFraction = 0f
        )
        BackMotionStyle.CURTAIN -> BackPageState(
            translationFraction = 0f,
            scale = 1f,
            cornerRadiusDp = 0f,
            clipLeftFraction = t
        )
    }
}

/** 被盖页 / 主内容在 [cover]（0 完全露出 → 1 被完全盖住）时的让位位移（px）。 */
fun backCoverShiftPx(style: BackMotionStyle, screenWidthPx: Float, defaultShiftPx: Float): Float = when (style) {
    BackMotionStyle.SLIDE -> defaultShiftPx
    BackMotionStyle.LIFT, BackMotionStyle.CURTAIN -> 0f
    BackMotionStyle.SPLIT -> 0.18f * screenWidthPx
}

/** 被盖页 / 主内容压暗的最大强度（cover = 1 时；随 cover 线性缩放）。 */
fun backCoverDimAlpha(style: BackMotionStyle): Float = when (style) {
    BackMotionStyle.SLIDE -> COVER_DIM_ALPHA
    BackMotionStyle.LIFT -> 0.38f
    BackMotionStyle.SPLIT -> 0.22f
    BackMotionStyle.CURTAIN -> COVER_DIM_ALPHA
}

/**
 * 把「页内跟手进度」[gestureFraction] 与「外层入场 / 退场滑出比例」[slideFraction] 合成总进度。
 *
 * 外层滑出发生在跟手冻结之后：必须从 [gestureFraction] 接着走到 1 ——
 * `base + (1 - base) × slide`。若直接相加（`base + slide`），页面会在滑出动画只走了 (1 − base) 时就到达
 * 屏外、提前停在终点等剩余时长，表现为松手后的速度时快时慢、与实际动量对不上。
 */
fun combinedBackProgress(gestureFraction: Float, slideFraction: Float): Float {
    val base = gestureFraction.coerceIn(0f, 1f)
    val slide = slideFraction.coerceIn(0f, 1f)
    return (base + (1f - base) * slide).coerceIn(0f, 1f)
}

/** 卷帘裁切形状：从左侧裁掉 [leftFraction] × 宽度，只保留右侧矩形。 */
fun backCurtainClipShape(leftFraction: Float): Shape = object : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline = Outline.Rectangle(
        Rect(
            left = size.width * leftFraction.coerceIn(0f, 1f),
            top = 0f,
            right = size.width,
            bottom = size.height
        )
    )
}

/**
 * 手势松手 / 非手势关闭的退场时长（ms）：按剩余距离与松手速度换算，
 * 上限取 [duration] 的设定值（默认 320ms 与现状一致）。
 */
fun backExitDurationMs(
    remainingPx: Float,
    velocityPxPerS: Float,
    duration: BackMotionDuration
): Int = exitDurationMs(remainingPx, velocityPxPerS, duration.ms)
