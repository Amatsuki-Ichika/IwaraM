package io.github.amatsukiichika.iwaram.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 小菜单弹簧形变的一帧。
 *
 * 位置单位是 dp，坐标原点是 Popup 内容左上角；[contentScale]/[copyScale]/[fillProgress]
 * 是无量纲的 0..1。[panel] 是正在变形的菜单面，[copyCenter] 是触发区副本的中心。
 */
internal data class AnchorMenuFrame(
    val panel: Rect,
    val cornerRadius: Float,
    val contentScale: Float,
    val contentAlpha: Float,
    val contentBlur: Float,
    val surfaceBlur: Float,
    val copyCenter: Offset,
    val copyScale: Float,
    val copyAlpha: Float,
    val copyBlur: Float,
    val fillProgress: Float
)

/**
 * [AnchorMenu] 的打开/收起曲线（纯函数，回归护栏见 `AnchorMenuMotionTest`）。
 *
 * 打开：一根阻尼弹簧把菜单面从触发区矩形撑到菜单卡，底色从透明淡入；圆角从触发区
 * 的胶囊半径收到 16dp，70ms 后才开始收。菜单内容铺满整张卡、随菜单面宽度一起缩放，
 * 不参与尺寸动画。所有动态模糊（菜单面 / 内容 / 副本）都按弹簧进度的**瞬时速度**换算
 * （见 [MotionBlur.kt]）：静止与慢速为 0，弹簧加速伸展时才出现、慢下来就清掉。
 * 触发区副本自带按钮的完整外观，缩成四分之一大小并淡出，像被菜单面吸进去。
 *
 * 收起：空间上是展开序列的倒放（菜单面从卡片退回触发区，下沉弧线和圆角按展开的同一
 * 空间阶段出现），时间上仍用同一根正向弹簧（先快后慢），只是把时间轴放慢到整段
 * [OPEN_SECONDS]：进度 [closeProgress] 约在 220ms 走到 1，过冲峰值（约 2.5%）在
 * 281ms，450ms 精确落定。特效按"目标/源头"对调：展开时菜单是目标、按钮副本是源头
 * （缩小、淡出、速度模糊）；收起时按钮副本是目标，带着同一组弹簧过冲回弹从吸入口弹回
 * 触发区，菜单面是源头，整面速度模糊随快速收缩出现、慢下来清掉，内容与底色淡出。
 * 每一层由 [closeChoreo] 按空间进度给出，端点精确落在展开首帧；打开被中途打断时从打断帧
 * 无缝接回同一条正向曲线，不跳帧、不压缩节奏。收起始终以调用方锁定的触发区矩形为端点，
 * 时间曲线与时长不随选项改变。
 */
internal object AnchorMenuMotion {

    const val OPEN_SECONDS = 0.45f

    private const val OPEN_STIFFNESS = 400f
    private const val OPEN_DAMPING = 0.754f

    /** 展开进度 [springUp] 第一次到达 1 的时刻（阻尼弹簧的单调上升段终点）。 */
    private val PROGRESS_END_SECONDS: Float = run {
        val natural = sqrt(OPEN_STIFFNESS)
        val damped = natural * sqrt(1f - OPEN_DAMPING * OPEN_DAMPING)
        val decay = OPEN_DAMPING * natural
        ((PI - atan(damped / decay)) / damped).toFloat()
    }

    /**
     * 收起沿用的正向弹簧时间缩放：同一组刚度/阻尼放慢到整段 [OPEN_SECONDS]，
     * 进度在末尾精确归一，收起的加速/过冲/落定节奏与展开一致而不再被压进 185ms。
     */
    private const val CLOSE_SPRING_SCALE = 0.85f
    private val CLOSE_SPRING_END = springUp(
        OPEN_SECONDS * CLOSE_SPRING_SCALE,
        OPEN_STIFFNESS,
        OPEN_DAMPING
    )

    private const val CORNER_STIFFNESS = 324f
    private const val CORNER_DAMPING = 0.75f
    private const val CORNER_DELAY = 0.07f
    private const val COPY_SHARE = 0.25f
    private const val MENU_RADIUS = 16f

    /** 动态模糊全部速度驱动：按弹簧进度瞬时速度换算，静止 / 慢速为 0、快速移动才出现。 */
    private const val SURFACE_BLUR_PEAK = 7f
    private const val CONTENT_BLUR_MAX = 4.5f
    private const val COPY_BLUR_MAX = 7f
    private const val CLOSE_PANEL_BLUR_MAX = 4f

    /** 展开弹簧进度速度（进度 / 秒）达到满速的参考值：展开峰速约 8.8。 */
    private const val BLUR_FULL_SPEED = 8f

    /** 收起副本速度满速参考（收起峰速约 7.45）。 */
    private const val COPY_BLUR_FULL_SPEED = 7f

    /** 打开时菜单面朝目标卡方向的一个短促下沉，给出空间感。 */
    private const val DIP_PEAK = 0.098f
    private const val DIP_SHARPNESS = 3.3f
    private const val DIP_NEAR = 23f
    private const val DIP_FAR = 0.124f

    fun openFrame(seconds: Float, anchor: Rect, card: Rect): AnchorMenuFrame {
        if (seconds >= OPEN_SECONDS) return settledFrame(card)
        val progress = springUp(seconds, OPEN_STIFFNESS, OPEN_DAMPING)
        val settled = progress.coerceIn(0f, 1f)

        val panelW = lerp(anchor.width, card.width, progress)
        val panelH = lerp(anchor.height, card.height, progress)

        val cornerPulse = springDown(
            max(0f, seconds - CORNER_DELAY),
            CORNER_STIFFNESS,
            CORNER_DAMPING
        )
        val triggerRadius = min(anchor.width, anchor.height) / 2f
        val radius = min(panelH / 2f, lerp(MENU_RADIUS, triggerRadius, cornerPulse))

        val dip = openCenterDip(seconds, anchor, card)
        val centerX = lerp(anchor.center.x, card.center.x, progress)
        val centerY = lerp(anchor.center.y, card.center.y, progress) + dip

        val contentScale = if (card.width > 0f) panelW / card.width else 1f
        val contentBlur = openContentBlur(seconds)
        val under = min(1f, settled / COPY_SHARE)
        val copyTargetX = lerp(anchor.center.x, card.center.x, COPY_SHARE)
        val copyTargetY = lerp(anchor.center.y, card.center.y, COPY_SHARE)
        val copyX = lerp(anchor.center.x, copyTargetX, progress)
        val copyY = lerp(anchor.center.y, copyTargetY, progress)

        return AnchorMenuFrame(
            panel = Rect(
                left = centerX - panelW / 2f,
                top = centerY - panelH / 2f,
                right = centerX + panelW / 2f,
                bottom = centerY + panelH / 2f
            ),
            cornerRadius = radius,
            contentScale = contentScale,
            contentAlpha = settled,
            contentBlur = contentBlur,
            surfaceBlur = surfaceBlur(seconds),
            copyCenter = Offset(copyX, copyY),
            copyScale = lerp(1f, COPY_SHARE, progress),
            copyAlpha = 1f - under,
            copyBlur = motionBlurDp(openProgressVelocity(seconds), CONTENT_BLUR_MAX, BLUR_FULL_SPEED),
            fillProgress = (settled / 0.3f).coerceIn(0f, 1f)
        )
    }

    fun settledFrame(card: Rect): AnchorMenuFrame = AnchorMenuFrame(
        panel = card,
        cornerRadius = MENU_RADIUS,
        contentScale = 1f,
        contentAlpha = 1f,
        contentBlur = 0f,
        surfaceBlur = 0f,
        copyCenter = card.center,
        copyScale = COPY_SHARE,
        copyAlpha = 0f,
        copyBlur = 0f,
        fillProgress = 1f
    )

    /** 菜单内容的速度驱动动态模糊（按展开弹簧进度瞬时速度换算；静止 / 慢速为 0）。 */
    internal fun openContentBlur(seconds: Float): Float =
        motionBlurDp(openProgressVelocity(seconds), CONTENT_BLUR_MAX, BLUR_FULL_SPEED)

    /** 打开时面板中心相对"锚点→卡片"直线的额外偏移（下沉脉冲）。 */
    fun openCenterDip(seconds: Float, anchor: Rect, card: Rect): Float {
        val toCard = card.center.y - anchor.center.y
        val distance = abs(toCard)
        return sign(toCard) *
            (min(1f, distance / 30f) * DIP_NEAR + DIP_FAR * distance) *
            riseAndFall(seconds.coerceIn(0f, OPEN_SECONDS), DIP_PEAK, DIP_SHARPNESS)
    }

    /** 打开到 [seconds] 时的弹簧进度（未截断，可能略微过冲）。 */
    fun openProgress(seconds: Float): Float =
        springUp(seconds.coerceIn(0f, OPEN_SECONDS), OPEN_STIFFNESS, OPEN_DAMPING)

    /**
     * 收起在 [seconds] 时的正向弹簧进度：0 → 1（约 2.5% 过冲，[OPEN_SECONDS] 精确
     * 回到 1）。与 [openProgress] 同组刚度/阻尼，只是时间轴放慢到整段收起，所以展开
     * 先快后慢，收起也同样先快后慢、在末尾过冲回弹落定。
     */
    fun closeProgress(seconds: Float): Float {
        if (seconds <= 0f) return 0f
        if (seconds >= OPEN_SECONDS) return 1f
        return springUp(
            seconds * CLOSE_SPRING_SCALE,
            OPEN_STIFFNESS,
            OPEN_DAMPING
        ) / CLOSE_SPRING_END
    }

    /**
     * 收起一帧。[seconds] 是收起开始后经过的秒数；[fromElapsed] 是打断时展开已经播到的
     * 秒数（完整展开传 [OPEN_SECONDS]）。
     *
     * 完整收起按 [closeProgress] 驱动 [closeChoreo]。展开中途被打断时从打断帧无缝接回
     * 同一条正向曲线：还在上升段时沿展开自身的帧原路退回；已在过冲/落定段时把打断帧
     * 相对落定态的残余偏移叠加在收起基底上衰减，不改变收起曲线本身的速度节奏。
     */
    fun closeFrame(
        seconds: Float,
        fromElapsed: Float,
        anchor: Rect,
        card: Rect
    ): AnchorMenuFrame {
        if (seconds <= 0f) {
            return if (fromElapsed >= OPEN_SECONDS) {
                settledFrame(card)
            } else {
                openFrame(fromElapsed.coerceAtLeast(0f), anchor, card)
            }
        }
        val progress = closeProgress(seconds)
        if (fromElapsed < PROGRESS_END_SECONDS) {
            // 展开还在上升段：首帧就是打断帧，随后沿展开帧原路退回触发区。
            val startProgress = springUp(
                fromElapsed.coerceAtLeast(0f),
                OPEN_STIFFNESS,
                OPEN_DAMPING
            ).coerceIn(0f, 1f)
            val remaining = (startProgress * (1f - progress)).coerceIn(0f, 1f)
            return openFrame(timeForProgress(remaining), anchor, card)
        }
        val base = closeChoreo(progress, seconds, anchor, card)
        if (fromElapsed >= OPEN_SECONDS) return base
        // 展开已在过冲/落定段被打断：残余偏移线性叠加并快速衰减，不拖慢/压快收起基线。
        val open = openFrame(fromElapsed, anchor, card)
        val decay = (1f - progress).coerceIn(0f, 1f).let { it * it }
        val copyDecay = decay * (1f - (progress / COPY_SHARE).coerceIn(0f, 1f))
        return addOpenOffset(base, open, decay, copyDecay, anchor, card)
    }

    /**
     * 收起基底一帧。[progress] 是收起进度（0 → 过冲到 1），[seconds] 供目标副本的
     * 动态模糊脉冲计时。空间形态是展开序列的倒放：`q = 1 - progress` 对应展开的同一
     * 空间阶段，但特效按目标/源头对调：菜单面作为源头被吸收（模糊随收缩升到 4dp、
     * 内容与底色淡出）；按钮副本作为目标沿用展开目标入场的弹簧（含过冲）和 7dp
     * 动态模糊脉冲，从吸入口弹回触发区。
     */
    private fun closeChoreo(
        progress: Float,
        seconds: Float,
        anchor: Rect,
        card: Rect
    ): AnchorMenuFrame {
        val p = progress
        val q = (1f - p).coerceIn(0f, 1f)
        val triggerRadius = min(anchor.width, anchor.height) / 2f

        val panel: Rect
        val cornerRadius: Float
        val contentScale: Float
        val contentAlpha: Float
        val contentBlur: Float
        val surfaceBlur: Float
        val fillProgress: Float
        when {
            q >= 1f -> {
                panel = card
                cornerRadius = MENU_RADIUS
                contentScale = 1f
                contentAlpha = 1f
                contentBlur = 0f
                surfaceBlur = 0f
                fillProgress = 1f
            }
            q <= 0f -> {
                // 端点与展开首帧逐项一致（面板此时已淡出，静止不残留模糊）。
                panel = anchor
                cornerRadius = triggerRadius
                contentScale = if (card.width > 0f) anchor.width / card.width else 1f
                contentAlpha = 0f
                contentBlur = 0f
                surfaceBlur = 0f
                fillProgress = 0f
            }
            else -> {
                val openTime = timeForProgress(q)
                val panelW = lerp(anchor.width, card.width, q)
                val panelH = lerp(anchor.height, card.height, q)

                val cornerEnd = springDown(
                    max(0f, PROGRESS_END_SECONDS - CORNER_DELAY),
                    CORNER_STIFFNESS,
                    CORNER_DAMPING
                )
                val cornerPulse = (
                    springDown(max(0f, openTime - CORNER_DELAY), CORNER_STIFFNESS, CORNER_DAMPING) -
                        cornerEnd * q
                    ).coerceIn(0f, 1f)
                val radius = min(panelH / 2f, lerp(MENU_RADIUS, triggerRadius, cornerPulse))

                val dipEnd = openCenterDip(PROGRESS_END_SECONDS, anchor, card)
                val dip = openCenterDip(openTime, anchor, card) - dipEnd * q
                val centerX = lerp(anchor.center.x, card.center.x, q)
                val centerY = lerp(anchor.center.y, card.center.y, q) + dip

                panel = Rect(
                    left = centerX - panelW / 2f,
                    top = centerY - panelH / 2f,
                    right = centerX + panelW / 2f,
                    bottom = centerY + panelH / 2f
                )
                cornerRadius = radius
                contentScale = if (card.width > 0f) panelW / card.width else 1f
                contentAlpha = q
                contentBlur = 0f
                // 菜单面是源头：像展开时的按钮副本那样被吸收，整面速度驱动模糊随快速收缩出现、慢下来清掉。
                surfaceBlur = closeSurfaceBlur(seconds)
                fillProgress = (q / 0.3f).coerceIn(0f, 1f)
            }
        }

        // 按钮副本是目标：沿用展开菜单入场的正向弹簧（含过冲）和 7dp 动态模糊脉冲。
        val copyTargetX = lerp(anchor.center.x, card.center.x, COPY_SHARE)
        val copyTargetY = lerp(anchor.center.y, card.center.y, COPY_SHARE)
        val copyX = lerp(anchor.center.x, copyTargetX, 1f - p)
        val copyY = lerp(anchor.center.y, copyTargetY, 1f - p)

        return AnchorMenuFrame(
            panel = panel,
            cornerRadius = cornerRadius,
            contentScale = contentScale,
            contentAlpha = contentAlpha,
            contentBlur = contentBlur,
            surfaceBlur = surfaceBlur,
            copyCenter = Offset(copyX, copyY),
            copyScale = lerp(COPY_SHARE, 1f, p),
            copyAlpha = p.coerceIn(0f, 1f),
            copyBlur = motionBlurDp(
                closeProgressVelocity(seconds),
                COPY_BLUR_MAX,
                COPY_BLUR_FULL_SPEED
            ),
            fillProgress = fillProgress
        )
    }

    /**
     * 在收起基底上叠加展开打断帧相对落定态的残余偏移（[decay] 衰减）：位置连续，
     * 但基底本身按收起曲线照常走，不会因为打断时刻不同而改变速度节奏。
     */
    private fun addOpenOffset(
        base: AnchorMenuFrame,
        open: AnchorMenuFrame,
        decay: Float,
        copyDecay: Float,
        anchor: Rect,
        card: Rect
    ): AnchorMenuFrame {
        val copyTargetX = lerp(anchor.center.x, card.center.x, COPY_SHARE)
        val copyTargetY = lerp(anchor.center.y, card.center.y, COPY_SHARE)
        return AnchorMenuFrame(
            panel = Rect(
                left = base.panel.left + (open.panel.left - card.left) * decay,
                top = base.panel.top + (open.panel.top - card.top) * decay,
                right = base.panel.right + (open.panel.right - card.right) * decay,
                bottom = base.panel.bottom + (open.panel.bottom - card.bottom) * decay
            ),
            cornerRadius = base.cornerRadius + (open.cornerRadius - MENU_RADIUS) * decay,
            contentScale = base.contentScale + (open.contentScale - 1f) * decay,
            contentAlpha = (base.contentAlpha + (open.contentAlpha - 1f) * decay).coerceIn(0f, 1f),
            contentBlur = base.contentBlur + open.contentBlur * decay,
            surfaceBlur = base.surfaceBlur + open.surfaceBlur * decay,
            copyCenter = Offset(
                base.copyCenter.x + (open.copyCenter.x - copyTargetX) * copyDecay,
                base.copyCenter.y + (open.copyCenter.y - copyTargetY) * copyDecay
            ),
            copyScale = base.copyScale + (open.copyScale - COPY_SHARE) * copyDecay,
            copyAlpha = (base.copyAlpha + open.copyAlpha * copyDecay).coerceIn(0f, 1f),
            copyBlur = base.copyBlur + open.copyBlur * copyDecay,
            fillProgress = (base.fillProgress + (open.fillProgress - 1f) * decay).coerceIn(0f, 1f)
        )
    }

    /** 展开进度 q 在上升段对应的时刻：在 [0, PROGRESS_END_SECONDS] 上二分反解 [springUp]。 */
    private fun timeForProgress(progress: Float): Float {
        val target = progress.coerceIn(0f, 1f)
        if (target <= 0f) return 0f
        if (target >= 1f) return PROGRESS_END_SECONDS
        var low = 0f
        var high = PROGRESS_END_SECONDS
        repeat(24) {
            val mid = (low + high) * 0.5f
            if (springUp(mid, OPEN_STIFFNESS, OPEN_DAMPING) < target) low = mid else high = mid
        }
        return (low + high) * 0.5f
    }

    /** 菜单展开的面板动态模糊（速度驱动；搜索槽展开复用同一条速度曲线）。 */
    internal fun surfaceBlur(seconds: Float): Float =
        motionBlurDp(openProgressVelocity(seconds), SURFACE_BLUR_PEAK, BLUR_FULL_SPEED)

    /** 收起时面板整面动态模糊（按收起进度速度；[amount] 用于搜索槽按起始进度缩放）。 */
    internal fun closeSurfaceBlur(seconds: Float, amount: Float = 1f): Float =
        motionBlurDp(
            closeProgressVelocity(seconds) * amount.coerceIn(0f, 1f),
            CLOSE_PANEL_BLUR_MAX,
            BLUR_FULL_SPEED
        )

    /** 展开弹簧进度速度（进度 / 秒；静止为 0）。 */
    private fun openProgressVelocity(seconds: Float): Float =
        springUpVelocity(seconds.coerceIn(0f, OPEN_SECONDS), OPEN_STIFFNESS, OPEN_DAMPING)

    /** 收起正向弹簧的进度速度（进度 / 秒；端点静止为 0）。 */
    private fun closeProgressVelocity(seconds: Float): Float {
        if (seconds <= 0f || seconds >= OPEN_SECONDS) return 0f
        return springUpVelocity(seconds * CLOSE_SPRING_SCALE, OPEN_STIFFNESS, OPEN_DAMPING) *
            CLOSE_SPRING_SCALE / CLOSE_SPRING_END
    }

    /** 0 → 1 阻尼弹簧的速度（对秒求导，进度 / 秒）。 */
    private fun springUpVelocity(seconds: Float, stiffness: Float, damping: Float): Float {
        if (seconds <= 0f) return 0f
        val natural = sqrt(stiffness)
        val damped = natural * sqrt(1f - damping * damping)
        val decay = damping * natural
        return exp(-decay * seconds) * sin(damped * seconds) * stiffness / damped
    }

    /** 0 → 1 的阻尼弹簧（零初速）。 */
    private fun springUp(seconds: Float, stiffness: Float, damping: Float): Float {
        if (seconds <= 0f) return 0f
        val natural = sqrt(stiffness)
        val damped = natural * sqrt(1f - damping * damping)
        val decay = damping * natural
        return 1f - exp(-decay * seconds) *
            (cos(damped * seconds) + (decay / damped) * sin(damped * seconds))
    }

    /** 1 → 0 的阻尼弹簧（零初速）。 */
    private fun springDown(seconds: Float, stiffness: Float, damping: Float): Float {
        if (seconds <= 0f) return 1f
        val natural = sqrt(stiffness)
        val damped = natural * sqrt(1f - damping * damping)
        val decay = damping * natural
        return exp(-decay * seconds) *
            (cos(damped * seconds) + (decay / damped) * sin(damped * seconds))
    }

    /** [peak] 秒到 1、随后衰减的脉冲，打开时的下沉与内容模糊脉冲共用。 */
    private fun riseAndFall(seconds: Float, peak: Float, sharpness: Float): Float {
        if (seconds <= 0f) return 0f
        val x = seconds / peak
        return x.pow(sharpness) * exp(sharpness * (1f - x))
    }

    private fun lerp(start: Float, stop: Float, fraction: Float): Float =
        start + (stop - start) * fraction
}
