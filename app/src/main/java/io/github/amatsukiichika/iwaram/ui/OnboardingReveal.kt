package io.github.amatsukiichika.iwaram.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.core.view.WindowCompat
import io.github.amatsukiichika.iwaram.R
import io.github.amatsukiichika.iwaram.ui.components.ICON_CORNER_RATIO
import io.github.amatsukiichika.iwaram.ui.splash.IwaraLaunchSplash
import io.github.amatsukiichika.iwaram.ui.splash.SplashTimeline
import io.github.amatsukiichika.iwaram.ui.splash.findActivity

/**
 * 首次引导的收尾，两段连成一个动作：
 *
 * 1. **图标放大到中央**：页面最上方的打包图标（[startIcon]，当前页图标在屏幕上的像素矩形）以左上角
 *    为原点放大、平移到屏幕中央，让图标里的白色标志正好落成开屏标志（[markRect] 解析出的标志盒），
 *    同时整屏黑幕淡入（420ms，黑幕 360ms 先满）。放大结束的定格就是纯黑 + 标志盒。
 * 2. **开屏动画同款**：原样接上冷启动的 [IwaraLaunchSplash]——标志合入播放三角（采样拖尾）→ 停顿
 *    一拍 → 播放三角孔放大透出主界面，同一条时间轴与同一份绘制。
 *
 * 黑幕完全盖住后（放大结束）才调用 [onRevealRequest] 写入 18+ 自我声明与引导完成标记：主界面在
 * 之后的合入 400ms 里于黑幕下完成组合与布局，三角孔打开透出的就是它。整个收尾期间吞掉触摸、
 * 返回键不退出、系统栏图标强制浅色，结束后恢复。
 *
 * [startIcon] 为 null（没量到图标矩形）时直接从居中图标开始，只淡入黑幕再接开屏。
 * [markRect] 传冷启动时量到的系统启动图标志矩形（与开屏动画同大同位）；null 时与冷启动一样退回
 * 按屏宽比例居中。
 */
@Composable
internal fun OnboardingLaunchReveal(
    startIcon: OnboardingMotion.IconBox?,
    onRevealRequest: () -> Unit,
    onFinished: () -> Unit,
    markRect: State<SplashTimeline.SplashMarkRect?>? = null
) {
    // 收尾期间返回键不做什么；动画结束后恢复正常返回。
    BackHandler { }
    val currentOnReveal by rememberUpdatedState(onRevealRequest)
    val currentOnFinished by rememberUpdatedState(onFinished)

    // 放大阶段就已盖上黑幕：系统栏图标从放大开始就强制浅色，整段收尾结束后恢复调用前的值。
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

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val measured = markRect?.value
        val screenWidthPx = constraints.maxWidth
        val screenHeightPx = constraints.maxHeight
        val markBox = remember(measured, screenWidthPx, screenHeightPx) {
            OnboardingMotion.resolveMarkBox(
                screenWidthPx.toFloat(),
                screenHeightPx.toFloat(),
                measured
            )
        }
        val from = remember(startIcon, markBox) {
            startIcon ?: OnboardingMotion.iconTileForMark(markBox)
        }
        var splash by remember { mutableStateOf(false) }

        if (!splash) {
            val grow = remember { Animatable(0f) }
            LaunchedEffect(Unit) {
                grow.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(OnboardingMotion.REVEAL_GROW_MS, easing = LinearEasing)
                )
                // 黑幕已完全不透明：此刻换主界面，紧接着的合入与三角孔放大都在黑幕下完成。
                currentOnReveal()
                splash = true
            }
            Box(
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
                // 黑幕：0 → 1 退出式淡入；与开屏同为 Color.Black，衔接处看不出切换。
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val elapsed = grow.value * OnboardingMotion.REVEAL_GROW_MS
                            alpha = OnboardingMotion.revealFrame(from, markBox, elapsed).veilAlpha
                        }
                        .background(Color.Black)
                )
                // 打包图标本体：与页面上的图标同大同位（起点帧完全重合），放大到标志落在开屏标志盒上。
                val startWidth = with(density) { from.width.toDp() }
                val startHeight = with(density) { from.height.toDp() }
                val corner = with(density) { (from.height * ICON_CORNER_RATIO).toDp() }
                Box(
                    modifier = Modifier
                        .size(startWidth, startHeight)
                        .graphicsLayer {
                            val elapsed = grow.value * OnboardingMotion.REVEAL_GROW_MS
                            val frame = OnboardingMotion.revealFrame(from, markBox, elapsed)
                            translationX = from.left + frame.translationXPx
                            translationY = from.top + frame.translationYPx
                            scaleX = frame.scale
                            scaleY = frame.scale
                            transformOrigin = TransformOrigin(0f, 0f)
                        }
                        .clip(RoundedCornerShape(corner))
                ) {
                    Image(
                        painter = painterResource(R.drawable.app_icon),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        } else {
            // 放大结束的定格（纯黑 + 标志盒）与 [IwaraLaunchSplash] 的第 0 帧完全相同，直接衔接。
            val splashMarkRect = remember(markBox) {
                mutableStateOf(
                    SplashTimeline.SplashMarkRect(
                        left = markBox.left,
                        top = markBox.top,
                        width = markBox.width,
                        height = markBox.height
                    )
                )
            }
            val released = remember { mutableStateOf(true) }
            IwaraLaunchSplash(
                splashReleased = released,
                onFinished = { currentOnFinished() },
                markRect = splashMarkRect,
                // 系统栏图标由本层整段接管（放大阶段就已变黑），开屏不再重复设置与恢复。
                manageSystemBars = false
            )
        }
    }
}
