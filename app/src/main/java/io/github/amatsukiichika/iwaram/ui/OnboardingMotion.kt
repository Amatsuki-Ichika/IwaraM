package io.github.amatsukiichika.iwaram.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import io.github.amatsukiichika.iwaram.ui.components.ICON_CANVAS_HEIGHT
import io.github.amatsukiichika.iwaram.ui.components.ICON_CANVAS_WIDTH
import io.github.amatsukiichika.iwaram.ui.components.ICON_MARK_LEFT
import io.github.amatsukiichika.iwaram.ui.components.ICON_MARK_TOP
import io.github.amatsukiichika.iwaram.ui.splash.SplashTimeline

/**
 * 首次使用引导的纯逻辑：四步流程的页面 / 按钮状态判定，以及全部动效的时间轴与帧换算。
 *
 * 不含 Compose 状态与绘制（只引缓动曲线与冷启动时间轴常量），单测见 `OnboardingMotionTest`。
 */
internal object OnboardingMotion {

    const val PAGE_COUNT = 4
    const val PAGE_WELCOME = 0
    const val PAGE_FOLDER = 1
    const val PAGE_LOGIN = 2
    const val PAGE_CONFIRM = 3

    // ===================== 页面切换：A 推入流焦 =====================
    // 进场 470ms：从前进方向 34dp 外滑入、缩放 .99→1、模糊 7dp→0；
    // 出场 260ms：反向 22dp、缩到 .985、模糊到 5dp 并淡出；
    // 子项（插画 → 标题 → 控件）按 42ms 错峰，各上移 14dp 淡入。

    const val PUSH_IN_MS = 470
    const val PUSH_OUT_MS = 260
    const val CHILD_ENTER_MS = 380
    const val CHILD_DELAY_MS = 70
    const val CHILD_STAGGER_MS = 42
    const val IN_OFFSET_DP = 34f
    const val OUT_OFFSET_DP = 22f
    const val IN_BLUR_DP = 7f
    const val OUT_BLUR_DP = 5f
    const val IN_SCALE_FROM = 0.99f
    const val OUT_SCALE_TO = 0.985f
    const val CHILD_OFFSET_DP = 14f

    val PushInEase: Easing = CubicBezierEasing(0.2f, 0.9f, 0.25f, 1f)
    val PushOutEase: Easing = CubicBezierEasing(0.4f, 0f, 0.75f, 0.25f)

    data class PageInFrame(val alpha: Float, val offsetXDp: Float, val scale: Float, val blurDp: Float)
    data class PageOutFrame(val alpha: Float, val offsetXDp: Float, val scale: Float, val blurDp: Float)
    data class ChildFrame(val alpha: Float, val offsetYDp: Float)

    /** 整页切换总时长：取进场时长与最后一个子项完成时刻的较大值（4 个子项时 576ms）。 */
    fun transitionDurationMs(childCount: Int): Int {
        val lastChildEnd = CHILD_DELAY_MS + (childCount.coerceAtLeast(1) - 1) * CHILD_STAGGER_MS + CHILD_ENTER_MS
        return maxOf(PUSH_IN_MS, lastChildEnd)
    }

    fun pageInFrame(elapsedMs: Float, direction: Int): PageInFrame {
        val p = PushInEase.transform((elapsedMs / PUSH_IN_MS).coerceIn(0f, 1f))
        val dir = if (direction < 0) -1 else 1
        return PageInFrame(
            alpha = p,
            offsetXDp = dir * IN_OFFSET_DP * (1f - p),
            scale = IN_SCALE_FROM + (1f - IN_SCALE_FROM) * p,
            blurDp = IN_BLUR_DP * (1f - p)
        )
    }

    fun pageOutFrame(elapsedMs: Float, direction: Int): PageOutFrame {
        val p = PushOutEase.transform((elapsedMs / PUSH_OUT_MS).coerceIn(0f, 1f))
        val dir = if (direction < 0) -1 else 1
        return PageOutFrame(
            alpha = 1f - p,
            offsetXDp = -dir * OUT_OFFSET_DP * p,
            scale = 1f - (1f - OUT_SCALE_TO) * p,
            blurDp = OUT_BLUR_DP * p
        )
    }

    fun childFrame(elapsedMs: Float, index: Int): ChildFrame {
        val start = CHILD_DELAY_MS + index.coerceAtLeast(0) * CHILD_STAGGER_MS
        val p = PushInEase.transform(((elapsedMs - start) / CHILD_ENTER_MS).coerceIn(0f, 1f))
        return ChildFrame(alpha = p, offsetYDp = CHILD_OFFSET_DP * (1f - p))
    }

    // ===================== 分段进度条 =====================

    const val STEP_FILL_MS = 460
    const val STEP_SHRINK_MS = 240
    val StepFillEase: Easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val StepShrinkEase: Easing = CubicBezierEasing(0.4f, 0f, 0.7f, 0.2f)

    /** 当前页及之前的段填满，之后为空。 */
    fun stepperTarget(index: Int, page: Int): Float = if (index <= page) 1f else 0f

    // ===================== 底部按钮与顶部跳过 =====================

    enum class CtaKind { NEXT, SKIP, START }

    /**
     * 底部主按钮：欢迎页「下一步」；文件夹与登录两步在没选文件夹 / 未登录时是「跳过」，
     * 选好文件夹或登录成功后变成「下一步」；确认页「开始使用」。
     */
    fun ctaKind(page: Int, hasLibrary: Boolean, signedIn: Boolean): CtaKind = when (page) {
        PAGE_CONFIRM -> CtaKind.START
        PAGE_FOLDER -> if (hasLibrary) CtaKind.NEXT else CtaKind.SKIP
        PAGE_LOGIN -> if (signedIn) CtaKind.NEXT else CtaKind.SKIP
        else -> CtaKind.NEXT
    }

    /**
     * 按钮文案流焦的方向：翻页跟翻页方向；同页内选好文件夹 / 登录成功（变「下一步」）正向，
     * 退出登录（变回「跳过」）反向。
     */
    fun ctaFlowDirection(next: CtaKind, pageDelta: Int): Int = when {
        pageDelta != 0 -> if (pageDelta > 0) 1 else -1
        next == CtaKind.SKIP -> -1
        else -> 1
    }

    /** 确认页要先勾选 18+ 声明；其余页的按钮恒可用（可选步骤的「跳过」就是直接下一步）。 */
    fun ctaEnabled(page: Int, adultConfirmed: Boolean): Boolean =
        page != PAGE_CONFIRM || adultConfirmed

    /** 顶部「跳过」（整段跳过，走 18+ 确认弹窗）只在欢迎页出现，避免与可选两步底部的「跳过」同屏。 */
    fun showTopSkip(page: Int): Boolean = page == PAGE_WELCOME

    // ===================== 页内入场（图标 / 文件夹扇出 / 图标徽章） =====================

    const val HERO_POP_MS = 520
    const val FOLDER_POP_MS = 420
    const val FAN_MS = 460
    const val FAN_STAGGER_MS = 55
    const val FAN_START_DELAY_MS = 150
    const val BADGE_POP_MS = 420
    const val BADGE_POP_DELAY_MS = 360
    const val FOLDER_LIFT_MS = 420

    val HeroPopEase: Easing = CubicBezierEasing(0.2f, 1.1f, 0.3f, 1f)
    val FolderPopEase: Easing = CubicBezierEasing(0.2f, 1.12f, 0.3f, 1f)
    val FanEase: Easing = CubicBezierEasing(0.22f, 1.12f, 0.32f, 1f)
    val BadgePopEase: Easing = CubicBezierEasing(0.2f, 1.35f, 0.4f, 1f)
    val BadgeReadyEase: Easing = CubicBezierEasing(0.2f, 1.3f, 0.4f, 1f)

    /** 文件夹扇出的四个落位（相对文件夹中心，dp / 度 / 层级）；顺序与视频卡片顺序一致。 */
    data class FanSlot(val offsetXDp: Float, val offsetYDp: Float, val rotationDeg: Float, val zIndex: Float)

    val FanSlots = listOf(
        FanSlot(-96f, -54f, -12f, 1f),
        FanSlot(-33f, -82f, -4f, 2f),
        FanSlot(33f, -82f, 4f, 3f),
        FanSlot(96f, -54f, 12f, 4f)
    )

    data class FanFrame(
        val offsetXDp: Float,
        val offsetYDp: Float,
        val rotationDeg: Float,
        val scale: Float,
        val alpha: Float
    )

    /**
     * 扇出帧：从文件夹口里（下方 8dp、缩小到 .55、无旋转）弹到落位；[progress] 已含缓动，
     * 允许略微超过 1 以保留弹簧的一次小过冲。
     */
    fun fanFrame(slot: FanSlot, progress: Float): FanFrame {
        val p = progress
        return FanFrame(
            offsetXDp = slot.offsetXDp * p,
            offsetYDp = 8f + (slot.offsetYDp - 8f) * p,
            rotationDeg = slot.rotationDeg * p,
            scale = 0.55f + 0.45f * p,
            alpha = p
        )
    }

    // ===================== 收尾：上方图标放大到中间，再接开屏动画 =====================
    // 起点是页面上量到的打包图标矩形（px）；终点让图标里的白色标志（645×413 设计盒）正好落在
    // 开屏标志盒上——打包图标 res/drawable/app_icon.xml 的画布 1050×1034 里，标志就在 (251, 307)。
    // 放大 420ms（cubic-bezier 0.7, 0, 0.2, 1），黑幕 360ms 退出式淡入；之后交给 IwaraLaunchSplash。

    /** 打包图标画布尺寸与标志在画布里的位置（定义在 AppIcon.kt 旁，这里沿用同一份常量）。 */
    const val APP_ICON_WIDTH = ICON_CANVAS_WIDTH
    const val APP_ICON_HEIGHT = ICON_CANVAS_HEIGHT
    const val APP_ICON_MARK_LEFT = ICON_MARK_LEFT
    const val APP_ICON_MARK_TOP = ICON_MARK_TOP

    const val REVEAL_GROW_MS = 420
    const val REVEAL_VEIL_MS = 360

    val RevealGrowEase: Easing = CubicBezierEasing(0.7f, 0f, 0.2f, 1f)
    val RevealVeilEase: Easing = CubicBezierEasing(0f, 0f, 0.58f, 1f)

    /** 屏幕上的像素矩形（收尾起点的图标 / 开屏标志盒）。 */
    data class IconBox(val left: Float, val top: Float, val width: Float, val height: Float)

    /** 收尾起点：页面上量到的图标矩形；icon 为 null 时直接从居中图标开始（量不到时的兜底）。 */
    data class RevealStart(val icon: IconBox?)

    data class RevealFrame(
        val scale: Float,
        val translationXPx: Float,
        val translationYPx: Float,
        val veilAlpha: Float
    )

    /**
     * 开屏标志盒：有系统启动图实测矩形就用它；否则与冷启动遮罩的兜底一样按屏宽比例
     *（[SplashTimeline.MARK_WIDTH_FRACTION]）居中。
     */
    fun resolveMarkBox(
        screenWidth: Float,
        screenHeight: Float,
        measured: SplashTimeline.SplashMarkRect?
    ): IconBox {
        val m = measured?.takeIf { it.width > 1f && it.height > 1f }
        val markWidth = m?.width ?: (screenWidth * SplashTimeline.MARK_WIDTH_FRACTION)
        val markHeight = markWidth * SplashTimeline.MARK_VIEW_HEIGHT / SplashTimeline.MARK_VIEW_WIDTH
        val left = m?.left ?: ((screenWidth - markWidth) / 2f)
        val top = m?.top ?: ((screenHeight - markHeight) / 2f)
        return IconBox(left, top, markWidth, markHeight)
    }

    /** 让图标里的标志盒正好落在 [markBox] 上时，整块打包图标在屏幕上的矩形。 */
    fun iconTileForMark(markBox: IconBox): IconBox {
        val scale = markBox.width / SplashTimeline.MARK_VIEW_WIDTH
        return IconBox(
            left = markBox.left - APP_ICON_MARK_LEFT * scale,
            top = markBox.top - APP_ICON_MARK_TOP * scale,
            width = APP_ICON_WIDTH * scale,
            height = APP_ICON_HEIGHT * scale
        )
    }

    /** 图标里标志盒在屏幕上的矩形（[iconTileForMark] 的逆运算）。 */
    fun markBoxInIcon(icon: IconBox): IconBox {
        val scale = icon.width / APP_ICON_WIDTH
        return IconBox(
            left = icon.left + APP_ICON_MARK_LEFT * scale,
            top = icon.top + APP_ICON_MARK_TOP * scale,
            width = SplashTimeline.MARK_VIEW_WIDTH * scale,
            height = SplashTimeline.MARK_VIEW_HEIGHT * scale
        )
    }

    /**
     * 放大帧：从 [from]（页面上量到的图标）以左上角为原点等比放大、平移到标志落在 [markBox] 上；
     * 黑幕在 [REVEAL_VEIL_MS]（360ms）内淡到全黑，比放大（420ms）先结束，交给开屏时画面已是纯黑。
     */
    fun revealFrame(from: IconBox, markBox: IconBox, elapsedMs: Float): RevealFrame {
        val target = iconTileForMark(markBox)
        val p = RevealGrowEase.transform((elapsedMs / REVEAL_GROW_MS).coerceIn(0f, 1f))
        val endScale = target.width / from.width
        val veil = RevealVeilEase.transform((elapsedMs / REVEAL_VEIL_MS).coerceIn(0f, 1f))
        return RevealFrame(
            scale = 1f + (endScale - 1f) * p,
            translationXPx = (target.left - from.left) * p,
            translationYPx = (target.top - from.top) * p,
            veilAlpha = veil
        )
    }
}
