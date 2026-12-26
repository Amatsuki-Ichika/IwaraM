package io.github.amatsukiichika.iwaram.ui.components

import android.content.Context
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedCallback
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import io.github.amatsukiichika.iwaram.ui.components.PressTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionContext
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.amatsukiichika.iwaram.LocalAppRepository
import io.github.amatsukiichika.iwaram.R
import io.github.amatsukiichika.iwaram.i18n.tr
import kotlinx.coroutines.delay

/** 弹窗退场时长：与抽屉一致；窗口要多活这么久，等动画画完再销毁。 */
private const val DIALOG_EXIT_MS = SHEET_EXIT_MS

/** 退场动画结束后再多留一点给最后一帧绘制，然后才销毁窗口。 */
private const val DIALOG_EXIT_SLACK_MS = 80L

/**
 * 弹窗遮罩的进程内镜像（0..1，入场走 [SheetEase] 与卡片上浮同步）。
 * 遮罩实际画在 Activity 根层（与抽屉遮罩同一层）：独立弹窗窗口不负责压暗系统栏，
 * 由 Activity 的 edge-to-edge 根层铺黑，通知栏 / 状态栏区域也会一起压暗。
 *
 * 弹窗状态切换（确认 → 进度 → 结果）时旧窗口播退场、新窗口播入场会重叠：每个窗口按自己的
 * token 记进度、对外取最大值（[dialogScrimAlpha]），遮罩在切换期间保持连续，不闪回亮再变暗。
 */
internal object DialogScrimState {
    private val entries = mutableStateMapOf<Any, Float>()

    /** 当前所有弹窗的遮罩进度最大值。 */
    val alpha: Float get() = dialogScrimAlpha(entries.values)

    /** 写入某个弹窗的遮罩进度；<= 0 视为移除。 */
    fun set(token: Any, value: Float) {
        val v = value.coerceIn(0f, 1f)
        if (v <= 0f) entries.remove(token) else entries[token] = v
    }

    /** 弹窗窗口销毁时清掉自己的进度。 */
    fun clear(token: Any) {
        entries.remove(token)
    }
}

/**
 * 全仓库唯一的居中弹窗（独立窗口 + 全屏遮罩 + 居中卡片）。
 *
 * 为什么是独立窗口而不是页面内的 AnimatedVisibility：页面内绘制要参与 Activity 的
 * 兄弟层排序，播放页 / 设置页 / 二级页都有自己的 zIndex，弹窗会被它们盖住
 * （用户反馈「完整性检查弹窗显示在播放页下面」）。独立 Dialog 窗口天然在所有窗口之上，
 * 顺序问题从根上消失；代价是窗口要自己管尺寸、系统栏和返回键。
 *
 * 窗口做法与 [AppBottomSheet] 的宿主完全一致（见 SheetDialogWrapper 的注释）：
 * 非浮窗全屏主题 + 自建 AbstractComposeView，避免 DialogLayout 把窗口压成「整屏−系统栏」。
 *
 * 统一设计（所有居中弹窗共用，M3 AlertDialog 不再使用）：
 * - 容器：最大宽 310dp、24dp 圆角、surfaceContainerHigh 表面 + 1dp 细描边 + 深阴影；
 * - 头部：图标与标题同一行（图标在左、标题在右），不再把图标单独占一行留出空白；
 * - 正文：只放必要的一句结果 / 数值，不放长篇说明；需要区分的后果直接写进标题；
 * - 按钮：取消 = 透明幽灵胶囊；确认 = 主色实心胶囊；破坏性确认 = 危险色浅底胶囊；
 *   可选第三个中性动作（[neutralText]，如「忽略此版本」）排在左边；
 * - 动效：原「上浮 Rise」（轻移 28dp、0.98→1、淡入，260ms，见 [dialogMotionFrame]）；退场统一 190ms。
 *   遮罩由 Activity 根层绘制（[DialogScrimState]），系统状态栏区域一并压暗。
 *
 * @param icon 标题左侧的 40dp 圆形图标；null = 只画标题。
 * @param iconTint 图标与圆底的强调色；null = primary。
 * @param titleTint 标题色；null = onSurface（损坏结果可传 error）。
 * @param neutralText / @param onNeutral 左侧附加的中性动作（幽灵按钮）；null = 不显示。
 * @param dismissOnOutside 点遮罩 / 按返回是否关闭；运行中的检查传 false（只能点按钮取消）。
 * @param maxWidth 卡片最大宽度（默认 310dp，与 24dp 屏幕边距配合）。
 */
@Composable
fun AppDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String,
    text: String? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
    confirmText: String? = tr("知道了", "Got it"),
    onConfirm: (() -> Unit)? = null,
    dismissText: String? = null,
    confirmDestructive: Boolean = false,
    /** 确认按钮文字色；null = primary（[confirmDestructive] 时 error）。取消 / 关闭等中性动作用它压成灰色。 */
    confirmTint: Color? = null,
    /** 左侧附加的中性动作文案（如「忽略此版本」）；需要同时传 [onNeutral]。 */
    neutralText: String? = null,
    onNeutral: (() -> Unit)? = null,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    titleTint: Color? = null,
    dismissOnOutside: Boolean = true,
    maxWidth: Dp = 310.dp
) {
    val anchorView = LocalView.current
    val parentComposition = rememberCompositionContext()
    // 宿主每次重组可能传新 lambda；窗口只建一次，回调必须读最新值。
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentDismissOnOutside by rememberUpdatedState(dismissOnOutside)

    // 窗口比 visible 多活一个退场时长：宿主把 visible 置 false 时先把退场动画播完再销毁窗口，
    // 否则同一个弹窗连续切换状态（UpdateDialogs）会直接闪断。
    var windowShown by remember { mutableStateOf(visible) }
    LaunchedEffect(visible) {
        if (visible) {
            windowShown = true
        } else if (windowShown) {
            // 比退场动画多留 80ms：动画最后一帧画完才销毁窗口，否则偶尔会闪一下截断。
            delay(DIALOG_EXIT_MS.toLong() + DIALOG_EXIT_SLACK_MS)
            windowShown = false
        }
    }
    if (!windowShown) return

    val dialog = remember { AppDialogWindow(anchorView) }
    // 截图保护：弹窗是独立窗口，FLAG_SECURE 不会从 Activity 窗口继承 —— 按仓库设置同步到本窗口。
    val screenshotProtection by LocalAppRepository.current.screenshotProtection.collectAsStateWithLifecycle()
    // 系统栏图标外观跟随主题（浅色主题 = 深色图标，暗色自动翻转）。
    val lightStatusBars = MaterialTheme.colorScheme.background.luminance() > 0.5f
    SideEffect {
        // 每次重组重申窗口全屏 + 下发系统栏外观 + 更新返回键语义 + 截图保护。
        dialog.updateWindowSize()
        dialog.syncSystemBars(lightStatusBars)
        dialog.syncScreenshotProtection(screenshotProtection)
        dialog.onBackAction = {
            if (currentDismissOnOutside) currentOnDismiss()
        }
    }

    DisposableEffect(dialog) {
        dialog.show()
        onDispose {
            // 不能立刻 dismiss：调用点普遍是 `if (state != null) AppDialog(visible = true, …)`，
            // state 清空时整个 AppDialog 直接离开组合，没有 visible=false 的重组机会；
            // 留给窗口把窗口内组合的可见性置 false，播完退场（卡片下沉淡出 + 遮罩淡出）再销毁。
            dialog.exitAndDismiss()
        }
    }

    dialog.setContent(parentComposition) {
        AppDialogScaffold(
            // shown 由窗口持有：宿主离开组合时由 exitAndDismiss 置 false，窗口内组合仍能重组播退场。
            visible = visible && dialog.shown,
            onEnterStarted = { dialog.onEnterStarted() },
            onExitFinished = { dialog.onExitFinished() },
            onDismiss = { currentOnDismiss() },
            dismissOnOutside = dismissOnOutside,
            title = title,
            text = text,
            content = content,
            confirmText = confirmText,
            onConfirm = onConfirm,
            dismissText = dismissText,
            confirmDestructive = confirmDestructive,
            confirmTint = confirmTint,
            neutralText = neutralText,
            onNeutral = onNeutral,
            icon = icon,
            iconTint = iconTint,
            titleTint = titleTint,
            maxWidth = maxWidth
        )
    }
}

/** 窗口内的画面：全屏透明点击层 + 居中卡片。遮罩画在 Activity 根层（窗口透明、dimAmount = 0）。 */
@Composable
private fun AppDialogScaffold(
    visible: Boolean,
    onEnterStarted: () -> Unit,
    onExitFinished: () -> Unit,
    onDismiss: () -> Unit,
    dismissOnOutside: Boolean,
    title: String,
    text: String?,
    content: (@Composable ColumnScope.() -> Unit)?,
    confirmText: String?,
    onConfirm: (() -> Unit)?,
    dismissText: String?,
    confirmDestructive: Boolean,
    confirmTint: Color?,
    neutralText: String?,
    onNeutral: (() -> Unit)?,
    icon: ImageVector?,
    iconTint: Color?,
    titleTint: Color?,
    maxWidth: Dp
) {
    // 0 = 动效起点（透明、下移 28dp、0.98），1 = 就位；统一走原「上浮 Rise」与 SheetEase。
    val progress = remember { Animatable(0f) }
    val currentOnEnterStarted by rememberUpdatedState(onEnterStarted)
    val currentOnExitFinished by rememberUpdatedState(onExitFinished)
    LaunchedEffect(visible) {
        if (visible) {
            currentOnEnterStarted()
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(DIALOG_MOTION_MS, easing = SheetEase)
            )
        } else {
            progress.animateTo(
                targetValue = 0f,
                animationSpec = tween(DIALOG_EXIT_MS, easing = SheetEase)
            )
            // 退场画完通知窗口销毁（窗口可能是在宿主离开组合后替它播的退场）。
            currentOnExitFinished()
        }
    }
    // 遮罩画在 Activity 根层（覆盖系统状态栏），逐帧同步进度；离开组合时清掉自己的条目。
    val scrimToken = remember { Any() }
    LaunchedEffect(scrimToken) {
        snapshotFlow { progress.value.coerceIn(0f, 1f) }
            .collect { DialogScrimState.set(scrimToken, it) }
    }
    DisposableEffect(scrimToken) {
        onDispose { DialogScrimState.clear(scrimToken) }
    }
    Box(Modifier.fillMaxSize()) {
        // 全屏透明点击层：点弹窗外关闭；压暗由 Activity 根层负责（黑色不再画在这里）。
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(dismissOnOutside) {
                    detectTapGestures {
                        // 运行中的弹窗不响应点遮罩：避免「以为取消了其实 IO 还在读」。
                        if (dismissOnOutside) onDismiss()
                    }
                }
        )

        // 卡片层只做居中，不拦截全屏点击：拦截层一旦铺满屏幕，"点卡片外面关闭"就永远到不了遮罩。
        // 点卡片本身的点击由卡片自己的 pointerInput 吃掉，避免穿透到遮罩。
        // 键盘弹出时把可用高度让到 IME 之上（窗口是 adjustNothing）：带输入框的弹窗
        // 不能下半张卡片（含确认 / 取消按钮）被键盘整个盖住。
        Box(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 24.dp)
                .imePadding(),
            contentAlignment = Alignment.Center
        ) {
            AppDialogCard(
                modifier = Modifier
                    .graphicsLayer {
                        val frame = dialogMotionFrame(progress.value)
                        alpha = frame.alpha.coerceIn(0f, 1f)
                        translationY = frame.translationYDp.dp.toPx()
                        scaleX = frame.scaleX
                        scaleY = frame.scaleY
                    }
                    .pointerInput(Unit) { detectTapGestures { } },
                title = title,
                text = text,
                content = content,
                confirmText = confirmText,
                onDismiss = onDismiss,
                onConfirm = onConfirm,
                dismissText = dismissText,
                confirmDestructive = confirmDestructive,
                confirmTint = confirmTint,
                neutralText = neutralText,
                onNeutral = onNeutral,
                icon = icon,
                iconTint = iconTint,
                titleTint = titleTint,
                maxWidth = maxWidth
            )
        }
    }
}

/** 卡片本体：surfaceContainerHigh 底、24dp 圆角、细描边；内容超高时整卡纵向滚动。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppDialogCard(
    modifier: Modifier = Modifier,
    title: String,
    text: String?,
    content: (@Composable ColumnScope.() -> Unit)?,
    confirmText: String?,
    onDismiss: () -> Unit,
    onConfirm: (() -> Unit)?,
    dismissText: String?,
    confirmDestructive: Boolean,
    confirmTint: Color?,
    neutralText: String?,
    onNeutral: (() -> Unit)?,
    icon: ImageVector?,
    iconTint: Color?,
    titleTint: Color?,
    maxWidth: Dp
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .widthIn(max = maxWidth)
            .fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = cs.surfaceContainerHigh,
        tonalElevation = 0.dp,
        shadowElevation = 24.dp,
        border = BorderStroke(1.dp, cs.onSurface.copy(alpha = 0.07f))
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 14.dp)
        ) {
            val titleStyle = MaterialTheme.typography.titleMedium.copy(
                fontSize = 17.sp,
                lineHeight = 23.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (icon != null) {
                val tint = iconTint ?: cs.primary
                // 标题放到图标右边同一行：删掉说明文字后不再让图标单独占一行留白。
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(tint.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = title,
                        style = titleStyle,
                        color = titleTint ?: cs.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Text(
                    text = title,
                    style = titleStyle,
                    color = titleTint ?: cs.onSurface
                )
            }
            if (!text.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.sp,
                        lineHeight = 20.sp
                    ),
                    color = cs.onSurfaceVariant
                )
            }
            if (content != null) {
                Spacer(Modifier.height(14.dp))
                content()
            }
            val hasDismiss = onConfirm != null && dismissText != null
            val hasNeutral = onNeutral != null && neutralText != null
            if (confirmText != null) {
                Spacer(Modifier.height(16.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // 次要按钮只在「确认回调存在 + 给了取消文案」时出现（与旧 API 语义一致）。
                    if (hasNeutral) {
                        AppPillButton(
                            text = neutralText.orEmpty(),
                            color = cs.onSurfaceVariant,
                            onClick = { onNeutral?.invoke() }
                        )
                    }
                    if (hasDismiss) {
                        AppPillButton(
                            text = dismissText.orEmpty(),
                            color = cs.onSurfaceVariant,
                            onClick = onDismiss
                        )
                    }
                    val confirmBg: Color?
                    val confirmColor: Color
                    when {
                        confirmDestructive -> {
                            confirmBg = cs.error.copy(alpha = 0.16f)
                            confirmColor = cs.error
                        }
                        confirmTint != null -> {
                            // 中性动作（例如运行中的「取消」）：幽灵按钮，不抢主色。
                            confirmBg = null
                            confirmColor = confirmTint
                        }
                        else -> {
                            confirmBg = cs.primary
                            confirmColor = cs.onPrimary
                        }
                    }
                    AppPillButton(
                        text = confirmText,
                        color = confirmColor,
                        background = confirmBg,
                        onClick = { (onConfirm ?: onDismiss).invoke() }
                    )
                }
            }
        }
    }
}

/**
 * 统一胶囊按钮：ghost（background = null）或实心 / 浅底胶囊。
 * 居中弹窗与抽屉底部操作用同一个，确保两处按钮语言一致。
 */
@Composable
internal fun AppPillButton(
    text: String,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    background: Color? = null,
    enabled: Boolean = true
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        colors = ButtonDefaults.textButtonColors(
            containerColor = background ?: Color.Transparent,
            contentColor = color,
            disabledContainerColor = (background ?: Color.Transparent).copy(alpha = 0.5f),
            disabledContentColor = color.copy(alpha = 0.38f)
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp),
            fontWeight = FontWeight.SemiBold
        )
    }
}

/**
 * 弹窗内容视图：与 [AppBottomSheet] 的 SheetDialogLayout 同款，继承 [AbstractComposeView]。
 *
 * 故意不用 androidx.compose.ui.window.DialogLayout：它在 usePlatformDefaultWidth = false 时按
 * Configuration.screenWidthDp / screenHeightDp 测量，并在 layout 阶段把窗口 setLayout 覆写回去，
 * 窗口永远等于「整屏−系统栏」。这里窗口尺寸由 [AppDialogWindow] 自己断言成全屏。
 */
private class AppDialogLayout(context: Context) : AbstractComposeView(context) {
    /** 弹窗内容；宿主在 show 之前注入（父组合上下文一起给，主题等 locals 从调用点继承）。 */
    var content by mutableStateOf<(@Composable () -> Unit)?>(null)

    /**
     * 窗口内组合读的可见性：false = 播退场动画。
     * 宿主离开组合时由 [AppDialogWindow.exitAndDismiss] 置 false —— 窗口内组合独立于宿主分支，
     * 仍能重组把退场播完。
     */
    var shown by mutableStateOf(true)

    fun setContent(parent: CompositionContext, content: @Composable () -> Unit) {
        setParentCompositionContext(parent)
        this.content = content
    }

    @Composable
    override fun Content() {
        content?.invoke()
    }
}

/**
 * 弹窗宿主窗口：非浮窗全屏主题 + 全屏透明布局，遮罩与卡片都画在窗口内。
 *
 * 系统返回：ComponentDialog 在 API 33+ 会把窗口的 OnBackInvokedDispatcher 桥接进本 dialog
 * 的 OnBackPressedDispatcher（activity 1.13.0 已核验），所以这里注册的回调能拦到返回键；
 * 是否真的关闭由 [onBackPressed] 决定（运行中的弹窗吞掉返回，只能点按钮取消）。
 */
private class AppDialogWindow(
    anchorView: View
) : ComponentDialog(anchorView.context, R.style.IwaraDialogWindowTheme) {

    private val layout = AppDialogLayout(context)
    private val mainHandler = Handler(Looper.getMainLooper())
    /** 宿主离开组合后要求播退场；退场结束时据此销毁窗口。 */
    private var dismissRequested = false
    /** 窗口内组合已经播完退场动画（visible=false 的路径先完成动画、后离开组合）。 */
    private var exitAnimFinished = false
    private val dismissFallback = Runnable { dismiss() }

    /** 窗口内组合读的可见性（快照状态，置 false 会触发窗口内重组播退场）。 */
    val shown: Boolean get() = layout.shown

    /**
     * 返回键语义；由 AppDialog 每次重组按 dismissOnOutside 下发。
     * 不能命名成 onBackPressed：ComponentDialog 自带同名方法，之前属性被解析成
     * 调用父类 onBackPressed() → 返回分发器再次回调本回调 → 无限递归崩栈。
     */
    var onBackAction: () -> Unit = {}

    init {
        setupWindow()
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    onBackAction.invoke()
                }
            }
        )
        setContentView(layout)
    }

    private fun setupWindow() {
        val window = window ?: return
        window.setBackgroundDrawableResource(android.R.color.transparent)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        // 窗口透明、自身不压暗：全屏 50% 遮罩（连同状态栏区域）由 Activity 根层按 DialogScrimState
        // 绘制，本窗口内只保留透明点击层与卡片；键盘弹出时由卡片层的 imePadding 让出高度。
        window.setDimAmount(0f)
        // 进出场动画自己画，平台窗口动画关掉（否则同一动画会播两遍）。
        window.setWindowAnimations(0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        updateWindowSize()
        // 照抄 Compose DialogWrapper：关掉 decor 的裁剪（scale 动画不被硬裁）。
        (window.decorView as? ViewGroup)?.clipChildren = false
    }

    /** 每次重组重申窗口全屏（构造器已断言一次，这里防任何后续覆写）。 */
    fun updateWindowSize() {
        window?.setLayout(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT
        )
    }

    /** 状态栏 / 导航栏：透明 + 图标外观跟随主题（浅色主题 = 深色图标）。 */
    fun syncSystemBars(lightStatusBars: Boolean) {
        window?.let { w ->
            @Suppress("DEPRECATION")
            w.statusBarColor = AndroidColor.TRANSPARENT
            WindowCompat.getInsetsController(w, w.decorView).apply {
                isAppearanceLightStatusBars = lightStatusBars
                isAppearanceLightNavigationBars = lightStatusBars
            }
        }
    }

    /** 截图保护：FLAG_SECURE 是窗口级标记，独立弹窗必须自己同步（关闭设置时清除）。 */
    fun syncScreenshotProtection(enabled: Boolean) {
        val window = window ?: return
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    /**
     * 播完退场动画再销毁窗口。
     *
     * 调用点普遍是 `if (state != null) AppDialog(visible = true, …)`：状态清空时整个弹窗直接
     * 离开组合，没有 visible=false 的重组机会，以前在这里立刻 dismiss 会让卡片和遮罩同一帧闪没。
     * 现在把窗口内组合的可见性置 false，让 progress 退到 0（卡片下沉淡出 + 遮罩淡出），
     * 退场画完由 [onExitFinished] 销毁窗口。退场期间窗口不再接收触摸/返回，点按落到下面已恢复的页面。
     */
    fun exitAndDismiss() {
        if (dismissRequested) return
        dismissRequested = true
        onBackAction = {}
        window?.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        layout.shown = false
        if (exitAnimFinished) {
            dismiss()
            return
        }
        // 兜底：窗口内组合若已无法重组（例如整个 Activity 组合销毁），超时仍销毁窗口。
        mainHandler.postDelayed(dismissFallback, DIALOG_EXIT_MS.toLong() + DIALOG_EXIT_SLACK_MS * 2)
    }

    /** 窗口内组合开始播入场（窗口在整个退出过程中被重新打开时清掉已退场标记）。 */
    fun onEnterStarted() {
        exitAnimFinished = false
    }

    /** 窗口内组合播完退场动画：若宿主已在等退场，立刻销毁窗口。 */
    fun onExitFinished() {
        exitAnimFinished = true
        if (dismissRequested) {
            mainHandler.removeCallbacks(dismissFallback)
            dismiss()
        }
    }

    fun setContent(parent: CompositionContext, content: @Composable () -> Unit) {
        layout.setContent(parent, content)
    }
}
