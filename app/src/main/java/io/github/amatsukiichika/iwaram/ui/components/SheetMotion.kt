package io.github.amatsukiichika.iwaram.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing

/**
 * 抽屉与居中弹窗的动效（全 app 只有这一套，不提供设置项）。
 *
 * - 抽屉 [sheetMotionFrame]：从屏幕下方以「和屏幕平面只剩约 20° 的小倾角」淡入出现，
 *   再绕底边轻轻翻正到就位 —— 倾角很小、配合较远的透视几乎看不出旋转（远不是垂直/贴近 90° 的大翻面）；
 *   位置 / 旋转 / 淡入共用同一条强调曲线 [SheetEase]（动画器负责按该曲线推进进度，本文件只做几何换算）。
 *   模糊是**速度驱动动态模糊**：按该曲线还原面板当前瞬时速度（见 [MotionBlur.kt]），
 *   静止 / 慢速为 0、快速滑动的中段才模糊，不是按时间直接套一层固定模糊。
 * - 弹窗 [dialogMotionFrame]：原先「上浮 Rise」—— 轻微上移 28dp + 0.98→1 + 淡入，260ms。
 */

/** 抽屉 / 弹窗的统一强调曲线。 */
internal val SheetEase: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** 抽屉入场时长（毫秒）。 */
const val SHEET_MOTION_MS = 420

/** 抽屉退场时长（毫秒）：入场偏慢、退场统一更快。 */
internal const val SHEET_EXIT_MS = 190

/** 抽屉背景压暗（遮罩）最终不透明度。 */
const val SHEET_SCRIM_ALPHA = 0.42f

/** 居中弹窗入场时长（毫秒）—— 原「上浮 Rise」规格。 */
const val DIALOG_MOTION_MS = 260

/** 居中弹窗遮罩不透明度（比抽屉的 42% 稍重，把注意力集中到居中卡片）。 */
const val DIALOG_SCRIM_ALPHA = 0.50f

/**
 * 抽屉面板起始倾角：面板与屏幕平面的夹角 = |旋转角| = 20°（落在 20°~30° 区间）。
 * 绕底边向后仰（顶部向屏幕内退），幅度很小、配合较远的透视距离几乎看不出旋转，
 * 主要是模糊淡入与上浮；不是接近垂直的大翻面。
 */
const val SHEET_START_TILT_DEG = 20f

/** 抽屉面板最大动态模糊半径（dp）：只在快速移动时出现，静止 / 慢速为 0。 */
const val SHEET_MAX_BLUR_DP = 10f

/** 达到最大动态模糊的参考下移速度（dp/s）。 */
private const val SHEET_FULL_SPEED_DP_PER_S = 520f

/** 带缓动的进度 [p]（0..1，动画器用 [SheetEase] 推进）→ 延迟一点的翻正进度。 */
private fun turnProgress(p: Float): Float {
    val hold = ((p - 0.10f) / 0.90f).coerceIn(0f, 1f)
    return hold * hold * (3f - 2f * hold)
}

/**
 * 抽屉某一进度 [p]（0 起点 → 1 完全就位；已由动画器按 [SheetEase] 缓动）下的面板变换。
 *
 * 位置 / 缩放 / 透明度 / 模糊都跟随 [p]；角度用 [turnProgress] 稍晚翻正：
 * 「先看见带着 20° 小倾角的模糊虚影，再轻轻翻到就位」。
 * 纯函数便于单测（见 SheetMotionTest）。
 *
 * @property translationXDp / @property translationYDp 位移（正值 = 还在右 / 下方）
 * @property rotationXDeg / @property rotationYDeg / @property rotationZDeg 3D 倾斜角（度）
 * @property pivotX / @property pivotY 变换原点（面板宽高比例；0.5, 1 = 底边中点）
 * @property cornerRadiusDp 面板上方圆角（底边贴屏幕底，不圆角）
 * @property blurDp 整块面板的速度驱动动态模糊（低版本系统会被忽略）；静止为 0
 * @property shadowElevationDp 悬浮阴影高度（随升起加深）
 * @property contentAlpha / @property contentTranslationYDp 内容层附加变换（当前保持 1 / 0）
 */
data class SheetMotionFrame(
    val translationXDp: Float,
    val translationYDp: Float,
    val scaleX: Float,
    val scaleY: Float,
    val rotationXDeg: Float,
    val rotationYDeg: Float,
    val rotationZDeg: Float,
    val pivotX: Float,
    val pivotY: Float,
    val cornerRadiusDp: Float,
    val alpha: Float,
    val blurDp: Float,
    val shadowElevationDp: Float,
    val contentAlpha: Float,
    val contentTranslationYDp: Float
)

fun sheetMotionFrame(p: Float): SheetMotionFrame {
    val t = p.coerceIn(0f, 1f)
    val turn = turnProgress(t)
    val tiltLeft = 1f - turn
    // 速度驱动动态模糊：p 已被动画器按 SheetEase 缓动，先还原该曲线此刻的瞬时速度，
    // 再换算面板下移速度（56dp × dp/dt ÷ 时长）；p=0/1 静止速度为 0 ⇒ 不模糊。
    val progressSpeedPerSec = easingVelocityAtProgress(SheetEase, t) / (SHEET_MOTION_MS / 1000f)
    val panelSpeedDpPerSec = 56f * progressSpeedPerSec
    return SheetMotionFrame(
        translationXDp = 0f,
        translationYDp = 56f * (1f - t),
        scaleX = 0.97f + 0.03f * t,
        scaleY = 0.97f + 0.03f * t,
        // 负角 = 顶部向屏幕内后仰（仰面向上），不是向屏幕外翻出来。
        rotationXDeg = -SHEET_START_TILT_DEG * tiltLeft,
        rotationYDeg = 0f,
        rotationZDeg = 0f,
        pivotX = 0.5f,
        pivotY = 1f,
        cornerRadiusDp = 28f,
        alpha = t,
        blurDp = motionBlurDp(panelSpeedDpPerSec, SHEET_MAX_BLUR_DP, SHEET_FULL_SPEED_DP_PER_S),
        shadowElevationDp = 8f + 16f * t,
        contentAlpha = 1f,
        contentTranslationYDp = 0f
    )
}

/**
 * 抽屉出场（遮罩 / 底页后退）进度：由入场进度与拖动 / 预测返回位移合成。
 * 0 = 完全露出、1 = 抽屉完全就位。拖动与返回手势里 [dragFraction] 线性跟手，
 * 入场时 [dragFraction] = 0、直接跟随 [openProgress]（同一条所选曲线）。
 */
fun sheetScrimProgress(openProgress: Float, dragFraction: Float): Float {
    val open = openProgress.coerceIn(0f, 1f)
    val drag = dragFraction.coerceIn(0f, 1f)
    return (open * (1f - drag)).coerceIn(0f, 1f)
}

/** 居中弹窗的「上浮 Rise」帧：轻移 28dp + 0.98→1 + 淡入；p 由动画器按 [SheetEase] 推进。 */
data class DialogMotionFrame(
    val alpha: Float,
    val translationYDp: Float,
    val scaleX: Float,
    val scaleY: Float
)

fun dialogMotionFrame(p: Float): DialogMotionFrame {
    val t = p.coerceIn(0f, 1f)
    val s = 0.98f + 0.02f * t
    return DialogMotionFrame(
        alpha = t,
        translationYDp = 28f * (1f - t),
        scaleX = s,
        scaleY = s
    )
}

/**
 * 多张弹窗遮罩并集时的对外进度：取各弹窗进度的最大值（夹到 0..1，空集合 = 0）。
 * 状态切换（确认 → 进度 → 结果）时旧弹窗退场与新弹窗入场并行，取最大值让遮罩保持连续，
 * 不会先退到亮再暗回去；只有全部弹窗都在退场时遮罩才开始变亮。
 */
fun dialogScrimAlpha(progresses: Collection<Float>): Float =
    progresses.maxOrNull()?.coerceIn(0f, 1f) ?: 0f

/**
 * 抽屉打开时底页的后退帧：缩小到 0.94、上移 4dp、收 22dp 圆角，并由 42% 遮罩压暗。
 * progress 与抽屉遮罩（[SheetScrimState.alpha]）同步：0 = 抽屉还没出来 / 全亮，1 = 抽屉完全打开。
 */
data class SheetBackdropFrame(
    val scale: Float,
    val translationYDp: Float,
    val cornerRadiusDp: Float,
    val scrimAlpha: Float
)

fun sheetBackdropFrame(progress: Float): SheetBackdropFrame {
    val t = progress.coerceIn(0f, 1f)
    return SheetBackdropFrame(
        scale = 1f - 0.06f * t,
        translationYDp = -4f * t,
        cornerRadiusDp = 22f * t,
        scrimAlpha = SHEET_SCRIM_ALPHA * t
    )
}
