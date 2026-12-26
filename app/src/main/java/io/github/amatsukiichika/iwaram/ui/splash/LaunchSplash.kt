package io.github.amatsukiichika.iwaram.ui.splash

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import io.github.amatsukiichika.iwaram.ui.splash.SplashTimeline.Phase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 冷启动遮罩：黑底完整标志 → IM 合入完整播放三角并居中（采样拖尾）→ 三角孔里淡入首页 → 放大退出。
 *
 * 遮罩整层铺在主页之上，播放期间吞掉触摸；系统栏图标在遮罩期间强制浅色，结束后恢复调用前的值。
 * 时间轴与几何比例都在 [SplashTimeline] 里，纯逻辑可单测。
 *
 * [splashReleased] 由 Activity 在系统启动图交接完成后置真（见 MainActivity 的说明）：
 * 系统图标会保持静态直到那一刻，因此这里的标志从第一帧起就必须与系统图标完全一致。
 * [markRect] 是系统启动图里实际画出的标志像素矩形（按测量到的白像素外框换算，见
 * [SplashTimeline.markRectForGlyphBox]）：有值时标志按它画（任何屏幕比例都与系统图标同大同位），
 * null（Android 12 以下 / 未测到）时退回按屏宽比例 [SplashTimeline.MARK_WIDTH_FRACTION] 居中。
 * [manageSystemBars] 为 false 时不由本遮罩改系统栏图标：引导收尾在放大阶段就已盖上黑幕，
 * 浅色图标由调用方（`OnboardingLaunchReveal`）整段接管，避免两处各自恢复顺序打架。
 */
@Composable
fun IwaraLaunchSplash(
    splashReleased: State<Boolean>,
    onFinished: () -> Unit,
    markRect: State<SplashTimeline.SplashMarkRect?>? = null,
    manageSystemBars: Boolean = true
) {
    // 遮罩期间返回键不退出应用；动画很短，结束后恢复正常返回。
    BackHandler { }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        // 与系统启动图的交接：等它保持静态盖住 OEM 的窗口淡入动画后再开始；
        // 个别 ROM 不回调退出监听，超时后照常开始，避免停在静止标志上。
        withTimeoutOrNull(SplashTimeline.SYSTEM_SPLASH_WAIT_MS) {
            snapshotFlow { splashReleased.value }.first { it }
        }
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(SplashTimeline.TOTAL_MS, easing = LinearEasing)
        )
        onFinished()
    }

    if (manageSystemBars) {
        val view = LocalView.current
        DisposableEffect(view) {
            val controller = view.context.findActivity()?.window
                ?.let { WindowCompat.getInsetsController(it, view) }
            val previousStatusBars = controller?.isAppearanceLightStatusBars
            val previousNavigationBars = controller?.isAppearanceLightNavigationBars
            controller?.isAppearanceLightStatusBars = false
            controller?.isAppearanceLightNavigationBars = false
            onDispose {
                controller?.isAppearanceLightStatusBars = previousStatusBars ?: false
                controller?.isAppearanceLightNavigationBars = previousNavigationBars ?: false
            }
        }
    }

    val markPath = remember { parsePath(MARK_PATH_DATA, PathFillType.EvenOdd) }
    val barPath = remember { parsePath(BAR_PATH_DATA, PathFillType.NonZero) }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            }
    ) {
        drawLaunchSplash(progress.value * SplashTimeline.TOTAL_MS, markPath, barPath, markRect?.value)
    }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private const val MARK_VIEW_WIDTH = SplashTimeline.MARK_VIEW_WIDTH
private const val MARK_VIEW_HEIGHT = SplashTimeline.MARK_VIEW_HEIGHT

// 裁剪矩形的下边界必须用路径的实际外框：三角右下的弧线画到 y≈416.78，比 413 的设计框
// 多出近 4 单位。若按 413 裁剪，合入与放大时三角底部会被平着切掉一条。
private const val MARK_CLIP_HEIGHT = 420f

// 标志在 645×413 画布上的三段轮廓：|、M+播放三角、三角内孔。EvenOdd 让内孔保持透明。
// 所有圆角都用贝塞尔曲线（以两条边的交点为控制点），不再用直线拐角，放大时边缘保持圆滑。
internal const val MARK_PATH_DATA =
    "M6 1 L25 1 C28.31 1 31 3.69 31 7 L31 407 C31 410.31 28.31 413 25 413 L6 413 " +
        "C2.69 413 0 410.31 0 407 L0 7 C0 3.69 2.69 1 6 1 Z " +
        "M624 236 C644.46 218.61 649.46 188.61 634 176 L434 13 C417.61 -0.36 391.11 0.14 381 14 " +
        "L268 169 L148 9 C145 5 138.5 1 135 1 L113 1 C111 1 109 3 109 5 L109 409 C109 411 111 413 113 413 " +
        "L136 413 C138 413 140 410.5 140 408 L141 191 L246 316 C257.4 329.55 278.4 331.55 288 320 " +
        "L378 212 L379 392 C379.15 418 401.65 425 424 406 L624 236 Z " +
        "M408 31 C407.75 29.2 409.75 29.2 412 31 L610 190 C616.4 195.15 618.9 203.65 615 207 " +
        "L410 381 C408.75 382.05 407.25 381.55 407 380 L408 31 Z"

// 左侧竖条单独成路径：合入时它要滑到三角左边并保留下来。
private const val BAR_PATH_DATA =
    "M6 1 L25 1 C28.31 1 31 3.69 31 7 L31 407 C31 410.31 28.31 413 25 413 L6 413 " +
        "C2.69 413 0 410.31 0 407 L0 7 C0 3.69 2.69 1 6 1 Z"

// 播放三角的内孔（放大时作为首页透出的孔）。
private val HOLE_POINTS = listOf(
    Offset(408f, 31f),
    Offset(412f, 31f),
    Offset(473f, 82f),
    Offset(610f, 190f),
    Offset(617f, 200f),
    Offset(615f, 207f),
    Offset(410f, 381f),
    Offset(407f, 380f)
)

private val PLAY_CENTROID_VIEW = Offset(
    SplashTimeline.PLAY_CENTROID_X * MARK_VIEW_WIDTH,
    SplashTimeline.PLAY_CENTROID_Y * MARK_VIEW_HEIGHT
)

// 竖条加宽/收束围绕自身中心（竖条在画布上的 x 是 0..31）。
private val BAR_SCALE_PIVOT = Offset(15.5f, MARK_VIEW_HEIGHT / 2f)

internal fun parsePath(data: String, fillType: PathFillType): Path =
    PathParser().parsePathString(data).toPath().apply { this.fillType = fillType }

private fun DrawScope.drawLaunchSplash(
    timeMs: Float,
    markPath: Path,
    barPath: Path,
    measuredRect: SplashTimeline.SplashMarkRect?
) {
    // 有系统图标实测矩形就按它画（尺寸与位置同系统图标）；否则退回按屏宽比例居中。
    val measured = measuredRect?.takeIf { it.width > 1f && it.height > 1f }
    val markWidth = measured?.width ?: (size.width * SplashTimeline.MARK_WIDTH_FRACTION)
    val markHeight = markWidth * MARK_VIEW_HEIGHT / MARK_VIEW_WIDTH
    val scale = markWidth / MARK_VIEW_WIDTH
    val left = measured?.left ?: ((size.width - markWidth) / 2f)
    val top = measured?.top ?: ((size.height - markHeight) / 2f)

    when (SplashTimeline.phaseAt(timeMs)) {
        Phase.BEAT -> {
            drawRect(Color.Black)
            drawMergedMark(timeMs, left, top, scale, markWidth, markPath, barPath, ghosts = false)
        }
        Phase.MERGE -> {
            drawRect(Color.Black)
            drawMergedMark(timeMs, left, top, scale, markWidth, markPath, barPath, ghosts = true)
        }
        Phase.ZOOM -> drawZoomReveal(timeMs, scale, markPath, barPath)
        Phase.DONE -> Unit
    }
}

/**
 * 合入 + 居中：三角左移与 IM 右滑共用 [SplashTimeline.mergeProgress]。
 * 动态模糊由 [SplashTimeline.GHOST_COUNT] 份历史位置的采样叠加而成；M 的每一份都裁在
 * “当前三角左缘”之内，因此拖尾不会从三角左右漏出去。
 */
private fun DrawScope.drawMergedMark(
    timeMs: Float,
    left: Float,
    top: Float,
    scale: Float,
    markWidth: Float,
    markPath: Path,
    barPath: Path,
    ghosts: Boolean
) {
    val progress = SplashTimeline.mergeProgress(timeMs)
    if (ghosts) {
        for (index in SplashTimeline.GHOST_COUNT - 1 downTo 0) {
            drawMarkLeft(
                left, top, scale, markWidth,
                sample = SplashTimeline.ghostMergeProgress(index, timeMs),
                bandProgress = progress,
                alpha = SplashTimeline.GHOST_WEIGHTS_A[index],
                markPath = markPath
            )
        }
        for (index in SplashTimeline.GHOST_COUNT - 1 downTo 0) {
            drawMarkRight(
                left, top, scale, markWidth,
                sample = SplashTimeline.ghostMergeProgress(index, timeMs),
                alpha = SplashTimeline.GHOST_WEIGHTS_B[index],
                markPath = markPath,
                barPath = barPath
            )
        }
    }
    drawMarkLeft(left, top, scale, markWidth, progress, progress, 1f, markPath)
    drawMarkRight(left, top, scale, markWidth, progress, 1f, markPath, barPath)
}

/** 左侧 M：从竖条右边开始裁，右缘跟着“三角左缘 - 当前 M 行程”走。 */
private fun DrawScope.drawMarkLeft(
    left: Float,
    top: Float,
    scale: Float,
    markWidth: Float,
    sample: Float,
    bandProgress: Float,
    alpha: Float,
    markPath: Path
) {
    val travel = SplashTimeline.M_TRAVEL * markWidth * sample
    val localLeft = SplashTimeline.M_LEFT * MARK_VIEW_WIDTH
    val localRight = (
        SplashTimeline.ABSORB_SPLIT -
            SplashTimeline.SHIFT * bandProgress -
            SplashTimeline.M_TRAVEL * sample
        ) * MARK_VIEW_WIDTH
    if (alpha <= 0f || localRight <= localLeft) return
    withTransform({
        translate(left + travel, top)
        scale(scale, scale, Offset.Zero)
    }) {
        clipRect(localLeft, 0f, localRight, MARK_CLIP_HEIGHT) {
            drawPath(markPath, Color.White, alpha = alpha)
        }
    }
}

/** 右侧完整播放三角 + 竖条：三角始终包含它与 M 共用的左边竖线；竖条落位时对准左边竖条并纵向收束。 */
private fun DrawScope.drawMarkRight(
    left: Float,
    top: Float,
    scale: Float,
    markWidth: Float,
    sample: Float,
    alpha: Float,
    markPath: Path,
    barPath: Path
) {
    if (alpha <= 0f) return
    withTransform({
        translate(left - SplashTimeline.SHIFT * markWidth * sample, top)
        scale(scale, scale, Offset.Zero)
    }) {
        clipRect(SplashTimeline.SPLIT * MARK_VIEW_WIDTH, 0f, MARK_VIEW_WIDTH, MARK_CLIP_HEIGHT) {
            drawPath(markPath, Color.White, alpha = alpha)
        }
        withTransform({
            translate(SplashTimeline.BAR_TRAVEL * MARK_VIEW_WIDTH * sample, 0f)
            scale(1f, SplashTimeline.barScaleY(sample), BAR_SCALE_PIVOT)
        }) {
            drawPath(barPath, Color.White, alpha = alpha)
        }
    }
}

/**
 * 放大进入：黑层按播放三角内孔挖出一个洞，洞外始终黑；洞内先压一层黑幕，在
 * [SplashTimeline.VEIL_MS] 内淡出（首页的快速淡入，早于放大结束）。
 * 白色三角按 ≈t³ 放大，孔与三角同步；最后整个三角移出屏幕。
 */
private fun DrawScope.drawZoomReveal(
    timeMs: Float,
    scale: Float,
    markPath: Path,
    barPath: Path
) {
    val zoom = SplashTimeline.zoomScale(timeMs)
    val open = SplashTimeline.holeOpen(timeMs)
    val veil = SplashTimeline.veilAlpha(timeMs)
    val centerX = size.width / 2f
    val centerY = size.height / 2f

    val holeScale = scale * zoom * open
    val hole = Path()
    HOLE_POINTS.forEachIndexed { index, point ->
        val x = centerX + (point.x - PLAY_CENTROID_VIEW.x) * holeScale
        val y = centerY + (point.y - PLAY_CENTROID_VIEW.y) * holeScale
        if (index == 0) hole.moveTo(x, y) else hole.lineTo(x, y)
    }
    hole.close()

    val backdrop = Path().apply {
        addRect(Rect(0f, 0f, size.width, size.height))
        addPath(hole)
        fillType = PathFillType.EvenOdd
    }
    drawPath(backdrop, Color.Black)
    if (veil > 0f) drawPath(hole, Color.Black, alpha = veil)

    val zoomScale = scale * zoom
    val translateX = centerX - PLAY_CENTROID_VIEW.x * zoomScale
    val translateY = centerY - PLAY_CENTROID_VIEW.y * zoomScale
    withTransform({
        translate(translateX, translateY)
        scale(zoomScale, zoomScale, Offset.Zero)
    }) {
        clipRect(SplashTimeline.SPLIT * MARK_VIEW_WIDTH, 0f, MARK_VIEW_WIDTH, MARK_CLIP_HEIGHT) {
            drawPath(markPath, Color.White)
        }
        withTransform({
            translate(SplashTimeline.BAR_TRAVEL * MARK_VIEW_WIDTH, 0f)
            scale(1f, SplashTimeline.barScaleY(1f), BAR_SCALE_PIVOT)
        }) {
            drawPath(barPath, Color.White)
        }
    }
}
