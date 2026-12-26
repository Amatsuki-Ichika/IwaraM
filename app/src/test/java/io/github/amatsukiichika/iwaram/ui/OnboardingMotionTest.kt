package io.github.amatsukiichika.iwaram.ui

import io.github.amatsukiichika.iwaram.ui.OnboardingMotion.CtaKind
import io.github.amatsukiichika.iwaram.ui.components.ICON_ASPECT_RATIO
import io.github.amatsukiichika.iwaram.ui.splash.MARK_PATH_DATA
import io.github.amatsukiichika.iwaram.ui.splash.SplashTimeline
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 首次引导的纯逻辑规则：页面推入流焦起止态与错峰、底部按钮文案 / 方向、进度条目标、
 * 文件夹扇出的落位几何，以及收尾时「上方图标放大到开屏标志盒」的放大帧。
 */
class OnboardingMotionTest {

    @Test
    fun incomingPageStartsShiftedBlurredAndFadedFromTheTravelDirection() {
        val forward = OnboardingMotion.pageInFrame(0f, 1)
        assertEquals("starts transparent", 0f, forward.alpha, 0.0001f)
        assertEquals("starts offset in the travel direction", OnboardingMotion.IN_OFFSET_DP, forward.offsetXDp, 0.001f)
        assertEquals(OnboardingMotion.IN_SCALE_FROM, forward.scale, 0.0001f)
        assertEquals(OnboardingMotion.IN_BLUR_DP, forward.blurDp, 0.001f)

        val backward = OnboardingMotion.pageInFrame(0f, -1)
        assertEquals("-34dp when returning", -OnboardingMotion.IN_OFFSET_DP, backward.offsetXDp, 0.001f)
    }

    @Test
    fun incomingPageLandsSharpAndCenteredAtItsDuration() {
        val end = OnboardingMotion.pageInFrame(OnboardingMotion.PUSH_IN_MS.toFloat(), 1)
        assertEquals(1f, end.alpha, 0.0001f)
        assertEquals(0f, end.offsetXDp, 0.0001f)
        assertEquals(1f, end.scale, 0.0001f)
        assertEquals(0f, end.blurDp, 0.0001f)

        // 进场途中单调靠近终点：越走越不透明、越不模糊。
        val mid = OnboardingMotion.pageInFrame(120f, 1)
        assertTrue("alpha rises", mid.alpha > 0f && mid.alpha < 1f)
        assertTrue("blur falls", mid.blurDp < OnboardingMotion.IN_BLUR_DP && mid.blurDp > 0f)
        assertTrue("offset shrinks", mid.offsetXDp > 0f && mid.offsetXDp < OnboardingMotion.IN_OFFSET_DP)
    }

    @Test
    fun outgoingPageLeavesInTheOppositeDirectionAndFadesOutAt260ms() {
        val start = OnboardingMotion.pageOutFrame(0f, 1)
        assertEquals(1f, start.alpha, 0.0001f)
        assertEquals(0f, start.offsetXDp, 0.0001f)
        assertEquals(0f, start.blurDp, 0.0001f)

        val end = OnboardingMotion.pageOutFrame(OnboardingMotion.PUSH_OUT_MS.toFloat(), 1)
        assertEquals(0f, end.alpha, 0.0001f)
        assertEquals(-OnboardingMotion.OUT_OFFSET_DP, end.offsetXDp, 0.001f)
        assertEquals(OnboardingMotion.OUT_SCALE_TO, end.scale, 0.0001f)
        assertEquals(OnboardingMotion.OUT_BLUR_DP, end.blurDp, 0.001f)

        // 返回时出场方向镜像：往右退。
        val back = OnboardingMotion.pageOutFrame(OnboardingMotion.PUSH_OUT_MS.toFloat(), -1)
        assertEquals(OnboardingMotion.OUT_OFFSET_DP, back.offsetXDp, 0.001f)
    }

    @Test
    fun childrenEnterOneAfterAnotherAndAllLandByTheTransitionDuration() {
        // 第 0 项 70ms 才开始，第 3 项 70 + 3×42 = 196ms 才开始；总时长按最后一个子项算。
        val total = OnboardingMotion.transitionDurationMs(4)
        assertEquals(576, total)
        assertEquals(OnboardingMotion.PUSH_IN_MS, OnboardingMotion.transitionDurationMs(1))
        assertEquals(OnboardingMotion.PUSH_IN_MS, OnboardingMotion.transitionDurationMs(0))

        // 负时间夹到起点（离场 / 进场都不会倒着走）。
        assertEquals(0f, OnboardingMotion.pageInFrame(-40f, 1).alpha, 0.0001f)
        assertEquals(0f, OnboardingMotion.childFrame(-40f, 0).alpha, 0.0001f)

        val firstBefore = OnboardingMotion.childFrame(50f, 0)
        assertEquals("first child still hidden at 50ms", 0f, firstBefore.alpha, 0.0001f)
        assertEquals(OnboardingMotion.CHILD_OFFSET_DP, firstBefore.offsetYDp, 0.001f)

        val secondAtFirstStart = OnboardingMotion.childFrame(OnboardingMotion.CHILD_DELAY_MS.toFloat(), 1)
        assertEquals("second child waits for the stagger", 0f, secondAtFirstStart.alpha, 0.0001f)

        val mid = OnboardingMotion.childFrame(250f, 1)
        assertTrue("second child is halfway in", mid.alpha > 0f && mid.alpha < 1f)
        assertTrue(mid.offsetYDp > 0f && mid.offsetYDp < OnboardingMotion.CHILD_OFFSET_DP)

        val done = OnboardingMotion.childFrame(total.toFloat(), 3)
        assertEquals(1f, done.alpha, 0.0001f)
        assertEquals(0f, done.offsetYDp, 0.0001f)
    }

    @Test
    fun stepperFillsCurrentAndEarlierSegmentsOnly() {
        assertEquals(1f, OnboardingMotion.stepperTarget(0, 0), 0f)
        assertEquals(0f, OnboardingMotion.stepperTarget(1, 0), 0f)
        assertEquals(1f, OnboardingMotion.stepperTarget(1, 2), 0f)
        assertEquals(1f, OnboardingMotion.stepperTarget(2, 2), 0f)
        assertEquals(0f, OnboardingMotion.stepperTarget(3, 2), 0f)
    }

    @Test
    fun optionalStepsShowSkipUntilChosenThenNext() {
        // 欢迎页：下一步
        assertEquals(CtaKind.NEXT, OnboardingMotion.ctaKind(OnboardingMotion.PAGE_WELCOME, false, false))
        // 文件夹页：没选 → 跳过；选好 → 下一步
        assertEquals(CtaKind.SKIP, OnboardingMotion.ctaKind(OnboardingMotion.PAGE_FOLDER, false, false))
        assertEquals(CtaKind.NEXT, OnboardingMotion.ctaKind(OnboardingMotion.PAGE_FOLDER, true, false))
        // 登录页：未登录 → 跳过；已登录 → 下一步
        assertEquals(CtaKind.SKIP, OnboardingMotion.ctaKind(OnboardingMotion.PAGE_LOGIN, false, false))
        assertEquals(CtaKind.NEXT, OnboardingMotion.ctaKind(OnboardingMotion.PAGE_LOGIN, false, true))
        // 确认页：开始使用
        assertEquals(CtaKind.START, OnboardingMotion.ctaKind(OnboardingMotion.PAGE_CONFIRM, true, true))
    }

    @Test
    fun ctaFlowDirectionFollowsPageTravelAndStateChanges() {
        // 翻页跟翻页方向。
        assertEquals(1, OnboardingMotion.ctaFlowDirection(CtaKind.SKIP, pageDelta = 1))
        assertEquals(1, OnboardingMotion.ctaFlowDirection(CtaKind.START, pageDelta = 1))
        assertEquals(-1, OnboardingMotion.ctaFlowDirection(CtaKind.NEXT, pageDelta = -1))
        // 同页：选好文件夹 / 登录成功变「下一步」正向，退出登录变回「跳过」反向。
        assertEquals(1, OnboardingMotion.ctaFlowDirection(CtaKind.NEXT, pageDelta = 0))
        assertEquals(-1, OnboardingMotion.ctaFlowDirection(CtaKind.SKIP, pageDelta = 0))
    }

    @Test
    fun confirmPageNeedsAdultDeclarationAndTopSkipOnlyShowsOnWelcome() {
        assertTrue(OnboardingMotion.ctaEnabled(OnboardingMotion.PAGE_WELCOME, adultConfirmed = false))
        assertTrue(OnboardingMotion.ctaEnabled(OnboardingMotion.PAGE_FOLDER, adultConfirmed = false))
        assertTrue(OnboardingMotion.ctaEnabled(OnboardingMotion.PAGE_LOGIN, adultConfirmed = false))
        assertFalse(OnboardingMotion.ctaEnabled(OnboardingMotion.PAGE_CONFIRM, adultConfirmed = false))
        assertTrue(OnboardingMotion.ctaEnabled(OnboardingMotion.PAGE_CONFIRM, adultConfirmed = true))

        assertTrue(OnboardingMotion.showTopSkip(OnboardingMotion.PAGE_WELCOME))
        assertFalse(OnboardingMotion.showTopSkip(OnboardingMotion.PAGE_FOLDER))
        assertFalse(OnboardingMotion.showTopSkip(OnboardingMotion.PAGE_LOGIN))
        assertFalse(OnboardingMotion.showTopSkip(OnboardingMotion.PAGE_CONFIRM))
    }

    @Test
    fun fanPopsOutOfTheFolderAndSettlesOnItsSlot() {
        val slot = OnboardingMotion.FanSlots[3]
        val start = OnboardingMotion.fanFrame(slot, 0f)
        assertEquals(0f, start.offsetXDp, 0.001f)
        assertEquals("starts inside the folder mouth", 8f, start.offsetYDp, 0.001f)
        assertEquals(0f, start.rotationDeg, 0.001f)
        assertEquals(0.55f, start.scale, 0.0001f)
        assertEquals(0f, start.alpha, 0.0001f)

        val end = OnboardingMotion.fanFrame(slot, 1f)
        assertEquals(slot.offsetXDp, end.offsetXDp, 0.001f)
        assertEquals(slot.offsetYDp, end.offsetYDp, 0.001f)
        assertEquals(slot.rotationDeg, end.rotationDeg, 0.001f)
        assertEquals(1f, end.scale, 0.0001f)
        assertEquals(1f, end.alpha, 0.0001f)

        // 四个落位左右对称、层级 1..4。
        assertEquals(OnboardingMotion.FanSlots.size, 4)
        for (i in 0 until 2) {
            val left = OnboardingMotion.FanSlots[i]
            val right = OnboardingMotion.FanSlots[3 - i]
            assertEquals(-left.offsetXDp, right.offsetXDp, 0.001f)
            assertEquals(left.offsetYDp, right.offsetYDp, 0.001f)
            assertEquals(-left.rotationDeg, right.rotationDeg, 0.001f)
        }
        assertEquals(listOf(1f, 2f, 3f, 4f), OnboardingMotion.FanSlots.map { it.zIndex })
    }

    @Test
    fun markBoxUsesTheMeasuredSplashRectOrFallsBackToScreenWidthCentered() {
        val fallback = OnboardingMotion.resolveMarkBox(1080f, 2400f, measured = null)
        assertEquals(1080f * SplashTimeline.MARK_WIDTH_FRACTION, fallback.width, 0.01f)
        assertEquals(
            1080f * SplashTimeline.MARK_WIDTH_FRACTION * SplashTimeline.MARK_VIEW_HEIGHT / SplashTimeline.MARK_VIEW_WIDTH,
            fallback.height,
            0.01f
        )
        assertEquals(540f, fallback.left + fallback.width / 2f, 0.01f)
        assertEquals(1200f, fallback.top + fallback.height / 2f, 0.01f)

        // 实测矩形有效时用它（高度与开屏绘制一样按宽度换算）；退化（宽高 ≤ 1px）时退回屏宽比例。
        val measured = SplashTimeline.SplashMarkRect(left = 100f, top = 200f, width = 300f, height = 192f)
        val resolved = OnboardingMotion.resolveMarkBox(1080f, 2400f, measured)
        assertEquals(100f, resolved.left, 0.001f)
        assertEquals(200f, resolved.top, 0.001f)
        assertEquals(300f, resolved.width, 0.001f)
        assertEquals(
            300f * SplashTimeline.MARK_VIEW_HEIGHT / SplashTimeline.MARK_VIEW_WIDTH,
            resolved.height,
            0.01f
        )
        assertEquals(
            fallback,
            OnboardingMotion.resolveMarkBox(1080f, 2400f, SplashTimeline.SplashMarkRect(0f, 0f, 0f, 0f))
        )
    }

    @Test
    fun revealGrowsThePageIconUntilItsMarkLandsOnTheSplashMarkBox() {
        val mark = OnboardingMotion.resolveMarkBox(1080f, 2400f, measured = null)
        // 页面上量到的 84dp 图标（1050:1034 比例）。
        val from = OnboardingMotion.IconBox(
            left = 450f,
            top = 300f,
            width = 220f,
            height = 220f * OnboardingMotion.APP_ICON_HEIGHT / OnboardingMotion.APP_ICON_WIDTH
        )

        val start = OnboardingMotion.revealFrame(from, mark, 0f)
        assertEquals(1f, start.scale, 0.0001f)
        assertEquals(0f, start.translationXPx, 0.001f)
        assertEquals(0f, start.translationYPx, 0.001f)
        assertEquals(0f, start.veilAlpha, 0.0001f)

        val end = OnboardingMotion.revealFrame(from, mark, OnboardingMotion.REVEAL_GROW_MS.toFloat())
        assertEquals(1f, end.veilAlpha, 0.0001f)
        val landedTile = OnboardingMotion.IconBox(
            left = from.left + end.translationXPx,
            top = from.top + end.translationYPx,
            width = from.width * end.scale,
            height = from.height * end.scale
        )
        val landedMark = OnboardingMotion.markBoxInIcon(landedTile)
        assertEquals(mark.left, landedMark.left, 0.01f)
        assertEquals(mark.top, landedMark.top, 0.01f)
        assertEquals(mark.width, landedMark.width, 0.01f)
        assertEquals(mark.height, landedMark.height, 0.01f)
        // 放大的终点就是图标矩形 = iconTileForMark：交给开屏时尺寸与开屏遮罩画的一致。
        val target = OnboardingMotion.iconTileForMark(mark)
        assertEquals(target.width, landedTile.width, 0.01f)
        assertEquals(target.height, landedTile.height, 0.01f)

        // 黑幕比放大先满（360ms 全黑），换开屏时画面已是纯黑 + 标志盒。
        assertEquals(
            1f,
            OnboardingMotion.revealFrame(from, mark, OnboardingMotion.REVEAL_VEIL_MS.toFloat()).veilAlpha,
            0.0001f
        )
        val mid = OnboardingMotion.revealFrame(from, mark, 200f)
        assertTrue(mid.veilAlpha > 0f && mid.veilAlpha < 1f)
        assertTrue(mid.scale > 1f && mid.scale < end.scale)

        // 量不到图标矩形时的兜底：从终点的居中图标起步（不放大、不平移，只淡入黑幕）。
        val fallback = OnboardingMotion.revealFrame(OnboardingMotion.iconTileForMark(mark), mark, 123f)
        assertEquals(1f, fallback.scale, 0.0001f)
        assertEquals(0f, fallback.translationXPx, 0.001f)
        assertEquals(0f, fallback.translationYPx, 0.001f)
    }

    @Test
    fun appIconAspectRatioMatchesTheMotionCanvasConstants() {
        assertEquals(
            OnboardingMotion.APP_ICON_WIDTH / OnboardingMotion.APP_ICON_HEIGHT,
            ICON_ASPECT_RATIO,
            0.00001f
        )
    }

    @Test
    fun packagedAppIconCarriesTheSplashMarkAtTheDesignOffset() {
        val xml = appIconXml()
        assertTrue(xml.contains("android:viewportWidth=\"1050\""))
        assertTrue(xml.contains("android:viewportHeight=\"1034\""))
        val paths = Regex("android:pathData=\"([^\"]+)\"").findAll(xml).map { it.groupValues[1] }.toList()
        // 第一条是黑底，第二条是白色标志：减去设计偏移 (251, 307) 后应与开屏标志的路径逐点一致。
        assertEquals(2, paths.size)
        val iconTokens = pathTokens(paths[1])
        val markTokens = pathTokens(MARK_PATH_DATA)
        assertEquals(markTokens.size, iconTokens.size)
        var axis = 0
        for (index in markTokens.indices) {
            val expected = markTokens[index]
            val actual = iconTokens[index]
            if (expected.first().isLetter()) {
                assertEquals("第 $index 个命令", expected, actual)
            } else {
                val delta = if (axis % 2 == 0) {
                    OnboardingMotion.APP_ICON_MARK_LEFT
                } else {
                    OnboardingMotion.APP_ICON_MARK_TOP
                }
                assertEquals("第 $index 个坐标", expected.toFloat(), actual.toFloat() - delta, 0.011f)
                axis++
            }
        }
    }

    /** 单测工作目录通常是模块目录（app/）；第二个候选覆盖从仓库根目录直接跑的情况。 */
    private fun appIconXml(): String {
        val candidates = listOf(
            "src/main/res/drawable/app_icon.xml",
            "app/src/main/res/drawable/app_icon.xml"
        )
        val file = candidates.map { File(it) }.firstOrNull { it.isFile }
            ?: throw AssertionError("找不到打包图标 app_icon.xml（候选：$candidates）")
        return file.readText()
    }

    private fun pathTokens(data: String): List<String> =
        Regex("[MLCZ]|-?\\d+(?:\\.\\d+)?").findAll(data).map { it.value }.toList()
}
