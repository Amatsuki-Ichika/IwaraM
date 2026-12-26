package io.github.amatsukiichika.iwaram.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonElevation
import androidx.compose.material3.Checkbox
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.min

/**
 * 全 app 统一的按下反馈：不用 MD3 水波纹 / 涟漪，改成元素自身的空间变化 ——
 * 被按下时自然略微缩小，并按手指落在元素内的位置产生细微倾角：按在哪一侧，哪一侧就朝屏幕内沉下去
 * （不是向下挤压 / 下移，而是向屏幕里压进去）。松手用强调曲线平滑回正。
 */

/** 松手回弹曲线：快回、长尾落定，不来回摇晃。 */
private val PressReleaseEase: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** 按下时最大倾角（小控件；大控件按尺寸线性减小）。 */
private const val PRESS_MAX_TILT_DEG = 3.6f

/** 小控件按下最大缩放量（4.2%）；大控件最小 2.2%。 */
private const val PRESS_SMALL_SCALE_DROP = 0.042f
private const val PRESS_LARGE_SCALE_DROP = 0.022f

/** 单帧按下形变（纯函数，单测见 PressMorphTest）。 */
data class PressMorphFrame(
    val scaleX: Float,
    val scaleY: Float,
    val rotationXDeg: Float,
    val rotationYDeg: Float
)

/**
 * @param press 0..1 按下进度
 * @param touchXNorm / @param touchYNorm 按下点相对元素左上角的归一化位置（0..1）
 * @param widthDp / @param heightDp 元素尺寸（dp；用于按尺寸收敛缩放与倾角幅度）
 *
 * 旋转方向（屏幕坐标 x 向右、y 向下、z 指向屏幕内）：
 * - 按在上半部时绕 X 轴负向旋转（顶部向屏幕内退），下半部正向；
 * - 按在左半部时绕 Y 轴正向旋转（左侧向屏幕内退），右半部负向。
 */
fun pressMorphFrame(
    press: Float,
    touchXNorm: Float,
    touchYNorm: Float,
    widthDp: Float,
    heightDp: Float
): PressMorphFrame {
    val p = press.coerceIn(0f, 1f)
    val nx = ((touchXNorm.coerceIn(0f, 1f) - 0.5f) * 2f)
    val ny = ((touchYNorm.coerceIn(0f, 1f) - 0.5f) * 2f)
    val minSide = min(widthDp.coerceAtLeast(1f), heightDp.coerceAtLeast(1f))
    // 44dp 及以下按小控件处理；264dp 以上按大卡片处理。
    val large = ((minSide - 44f) / 220f).coerceIn(0f, 1f)
    val scaleDrop = PRESS_SMALL_SCALE_DROP + (PRESS_LARGE_SCALE_DROP - PRESS_SMALL_SCALE_DROP) * large
    val maxTilt = PRESS_MAX_TILT_DEG * (1f - 0.5f * large)
    val scale = 1f - scaleDrop * p
    // 按在哪一侧，哪一侧就朝屏幕内沉下去；不做向下的平移挤压。
    return PressMorphFrame(
        scaleX = scale,
        scaleY = scale,
        rotationXDeg = ny * maxTilt * p,
        rotationYDeg = -nx * maxTilt * p
    )
}

/**
 * 给任意可点击元素加按下空间形变：用与 clickable / selectable / M3 控件相同的 [interactionSource]
 * 监听按下位置与松手，在绘制期改 graphicsLayer（不重组、不产生水波纹）。
 */
@Composable
internal fun Modifier.pressMorph(
    interactionSource: InteractionSource,
    enabled: Boolean = true
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    var pressPosition by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(interactionSource) {
        interactionSource.interactions.collect { interaction ->
            if (interaction is PressInteraction.Press) {
                pressPosition = interaction.pressPosition
            }
        }
    }
    val active = enabled && pressed
    val progress by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (active) 85 else 210,
            easing = if (active) FastOutSlowInEasing else PressReleaseEase
        ),
        label = "pressMorph"
    )
    return this
        .onSizeChanged { size = it }
        .graphicsLayer {
            val p = progress
            if (p <= 0.0001f || size.width <= 0 || size.height <= 0) return@graphicsLayer
            val w = size.width.toFloat()
            val h = size.height.toFloat()
            val frame = pressMorphFrame(
                press = p,
                touchXNorm = (pressPosition.x / w).coerceIn(0f, 1f),
                touchYNorm = (pressPosition.y / h).coerceIn(0f, 1f),
                widthDp = w / density,
                heightDp = h / density
            )
            scaleX = frame.scaleX
            scaleY = frame.scaleY
            rotationX = frame.rotationXDeg
            rotationY = frame.rotationYDeg
            transformOrigin = TransformOrigin(0.5f, 0.5f)
            // 按 density 放大透视距离：默认 8f 太近，会把细微倾角扭成夸张的透视变形。
            cameraDistance = 32f * density
        }
}

/** 没有水波纹的指示器：兜底给未显式走 [pressClickable] 的 clickable，避免漏出 MD3 涟漪。 */
internal object NoIndication : androidx.compose.foundation.IndicationNodeFactory {
    override fun create(
        interactionSource: InteractionSource
    ): androidx.compose.ui.node.DelegatableNode = object : Modifier.Node() {}

    override fun hashCode(): Int = 7

    override fun equals(other: Any?): Boolean = other === this
}

/** 带按下空间形变的 clickable（替代水波纹）。 */
@Composable
internal fun Modifier.pressClickable(
    enabled: Boolean = true,
    onClickLabel: String? = null,
    role: Role? = null,
    onClick: () -> Unit
): Modifier {
    val source = remember { MutableInteractionSource() }
    return this
        .pressMorph(source, enabled)
        .clickable(
            interactionSource = source,
            indication = null,
            enabled = enabled,
            onClickLabel = onClickLabel,
            role = role,
            onClick = onClick
        )
}

/** 带按下空间形变的 selectable（替代水波纹）。 */
@Composable
internal fun Modifier.pressSelectable(
    selected: Boolean,
    enabled: Boolean = true,
    role: Role? = null,
    onClick: () -> Unit
): Modifier {
    val source = remember { MutableInteractionSource() }
    return this
        .pressMorph(source, enabled)
        .selectable(
            selected = selected,
            interactionSource = source,
            indication = null,
            enabled = enabled,
            role = role,
            onClick = onClick
        )
}

/** 带按下空间形变的 combinedClickable（点击 + 长按，替代水波纹）。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.pressCombinedClickable(
    enabled: Boolean = true,
    onClickLabel: String? = null,
    role: Role? = null,
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier {
    val source = remember { MutableInteractionSource() }
    return this
        .pressMorph(source, enabled)
        .combinedClickable(
            interactionSource = source,
            indication = null,
            enabled = enabled,
            onClickLabel = onClickLabel,
            role = role,
            onLongClickLabel = onLongClickLabel,
            onLongClick = onLongClick,
            onClick = onClick
        )
}

/* ---------- 常用 Material3 控件的空间按下版本（导入别名后与原名用法一致） ---------- */

@Composable
internal fun PressIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    IconButton(
        onClick = onClick,
        modifier = modifier.pressMorph(source, enabled),
        enabled = enabled,
        interactionSource = source,
        content = content
    )
}

@Composable
internal fun PressTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.textShape,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    elevation: ButtonElevation? = null,
    border: androidx.compose.foundation.BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    val source = remember { MutableInteractionSource() }
    TextButton(
        onClick = onClick,
        modifier = modifier.pressMorph(source, enabled),
        enabled = enabled,
        shape = shape,
        colors = colors,
        elevation = elevation,
        border = border,
        contentPadding = contentPadding,
        interactionSource = source,
        content = content
    )
}

@Composable
internal fun PressButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    elevation: ButtonElevation? = ButtonDefaults.buttonElevation(),
    border: androidx.compose.foundation.BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    val source = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        modifier = modifier.pressMorph(source, enabled),
        enabled = enabled,
        shape = shape,
        colors = colors,
        elevation = elevation,
        border = border,
        contentPadding = contentPadding,
        interactionSource = source,
        content = content
    )
}

@Composable
internal fun PressOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    val source = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.pressMorph(source, enabled),
        enabled = enabled,
        interactionSource = source,
        content = content
    )
}

@Composable
internal fun PressSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val source = remember { MutableInteractionSource() }
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier.pressMorph(source, enabled),
        enabled = enabled,
        interactionSource = source
    )
}

@Composable
internal fun PressCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val source = remember { MutableInteractionSource() }
    Checkbox(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier.pressMorph(source, enabled),
        enabled = enabled,
        interactionSource = source
    )
}

/** Material3 Surface(onClick = …) 的空间按下版本（替代水波纹）。 */
@Composable
internal fun PressSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RectangleShape,
    color: Color = androidx.compose.material3.MaterialTheme.colorScheme.surface,
    contentColor: Color = contentColorFor(color),
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 0.dp,
    border: androidx.compose.foundation.BorderStroke? = null,
    content: @Composable () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        modifier = modifier.pressMorph(source, enabled),
        enabled = enabled,
        shape = shape,
        color = color,
        contentColor = contentColor,
        tonalElevation = tonalElevation,
        shadowElevation = shadowElevation,
        border = border,
        interactionSource = source,
        content = content
    )
}

/** Material3 FilterChip 的空间按下版本。 */
@Composable
internal fun PressFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    shape: Shape = androidx.compose.material3.FilterChipDefaults.shape,
    colors: androidx.compose.material3.SelectableChipColors =
        androidx.compose.material3.FilterChipDefaults.filterChipColors()
) {
    val source = remember { MutableInteractionSource() }
    androidx.compose.material3.FilterChip(
        selected = selected,
        onClick = onClick,
        label = label,
        modifier = modifier.pressMorph(source, enabled),
        enabled = enabled,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        shape = shape,
        colors = colors,
        interactionSource = source
    )
}

/** Material3 InputChip 的空间按下版本。 */
@Composable
internal fun PressInputChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    shape: Shape = androidx.compose.material3.InputChipDefaults.shape,
    colors: androidx.compose.material3.SelectableChipColors =
        androidx.compose.material3.InputChipDefaults.inputChipColors()
) {
    val source = remember { MutableInteractionSource() }
    androidx.compose.material3.InputChip(
        selected = selected,
        onClick = onClick,
        label = label,
        modifier = modifier.pressMorph(source, enabled),
        enabled = enabled,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        shape = shape,
        colors = colors,
        interactionSource = source
    )
}

/** Material3 SuggestionChip 的空间按下版本。 */
@Composable
internal fun PressSuggestionChip(
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val source = remember { MutableInteractionSource() }
    androidx.compose.material3.SuggestionChip(
        onClick = onClick,
        label = label,
        modifier = modifier.pressMorph(source, enabled),
        enabled = enabled,
        interactionSource = source
    )
}

/** Material3 可点击 Card 的空间按下版本。 */
@Composable
internal fun PressCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val source = remember { MutableInteractionSource() }
    androidx.compose.material3.Card(
        onClick = onClick,
        modifier = modifier.pressMorph(source, enabled),
        enabled = enabled,
        interactionSource = source,
        content = content
    )
}
