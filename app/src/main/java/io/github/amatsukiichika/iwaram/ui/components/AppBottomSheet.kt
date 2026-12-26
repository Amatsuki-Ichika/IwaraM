package io.github.amatsukiichika.iwaram.ui.components

import android.content.Context
import android.graphics.Color as AndroidColor
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.BackEventCompat
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedCallback
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.amatsukiichika.iwaram.LocalAppRepository
import io.github.amatsukiichika.iwaram.R
import io.github.amatsukiichika.iwaram.i18n.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** 抽屉的**最大**高度 = 屏高的 88%（把手也在这 88% 里），四个单列抽屉共用这个上限。 */
private const val SHEET_HEIGHT_FRACTION = 0.88f

/**
 * 在 [SHEET_HEIGHT_FRACTION] 的基础上再减掉两行（2 × 56dp = 112dp），作为内容自适应时的上限。
 * 用固定 dp 而不是再降比例，"少两行"这个意图才不随屏高漂移；内容比它高时仍顶到筛选抽屉那份高度。
 */
private val SHEET_HEIGHT_REDUCTION = 112.dp

/** 向下拖过这个比例就判定为"关"，否则弹回。 */
private const val DRAG_DISMISS_FRACTION = 0.25f

/**
 * 抽屉遮罩 alpha 的进程内镜像，给 Activity 侧的背景遮罩与底页后退用
 * （遮罩与后退本体 = MainActivity 根 Box 末尾的全屏单层黑 + 缩放/圆角，只在 Activity 画）。
 *
 * 注意：App 内抽屉从不叠开（筛选/诊断/动作面板互斥），这里按"最后写入者"同步即可；
 * 若未来允许叠开，必须改成"活跃抽屉计数 + 取最大 alpha"。
 */
internal object SheetScrimState {
    var alpha by mutableFloatStateOf(0f)
}

/**
 * 抽屉内容里「先播完抽屉退场动画、再继续下一步」的控制器。
 *
 * 抽屉里的动作如果会拉起居中弹窗（匹配 iwara ID、移除 / 删除确认、完整性检查），
 * 不能再同一帧直接弹窗 + 把抽屉从组合里摘掉（那样抽屉没有退场动画、直接闪过去）。
 * 用 [closeThen] 触发正常的退场动画；动画播完、[AppBottomSheet] 回调 onDismiss 之后才执行后续动作。
 */
class SheetCloseController internal constructor(
    private val close: (after: (() -> Unit)?) -> Unit
) {
    /** 播完抽屉退场动画并关闭后执行 [after]；已经在关闭中则忽略。 */
    fun closeThen(after: () -> Unit) = close(after)
}

/** 当前抽屉的关闭控制器（抽屉内容可读；不在抽屉里时为 null）。 */
val LocalSheetController = compositionLocalOf<SheetCloseController?> { null }

/**
 * 抽屉的内容视图 —— 故意不继承 `androidx.compose.ui.window.DialogLayout`。
 *
 * DialogLayout 在 `usePlatformDefaultWidth=false` 时，`internalOnMeasure` 强制按
 * `Configuration.screenWidthDp/HeightDp × density`（恰好扣掉系统栏）测量，`internalOnLayout`
 * 每次布局都把窗口 `setLayout(实测宽高)` 覆写回去，窗口因此永远被压成"整屏−系统栏"。
 * M3 官方抽屉（ModalBottomSheet）就是绕开它：自建内容视图 + 自己反复断言窗口全屏。
 * 本类继承 [AbstractComposeView]，没有那条覆写逻辑，窗口尺寸由 [SheetDialogWrapper] 自己管理。
 */
private class SheetDialogLayout(context: Context) : AbstractComposeView(context) {
    /** 抽屉内容；宿主在 show 之前注入（父组合上下文一起给，主题等 locals 从调用点继承）。 */
    var content by mutableStateOf<(@Composable () -> Unit)?>(null)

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
 * 抽屉宿主窗口 —— 复刻 M3 `ModalBottomSheetDialogWrapper` 的做法：
 * 自建 `ComponentDialog`（非浮窗主题 [R.style.IwaraDialogWindowTheme]）+ 构造器与每次重组
 * 双路径断言 `setLayout(MATCH_PARENT, MATCH_PARENT)`，窗口内容框 = 整屏，面板贴底。
 *
 * 生命周期/组合上下文：不拷贝 ViewTree owners（lifecycle 2.8 对 app 模块收窄了该 API），
 * 改走 `setParentCompositionContext`，抽屉内容继承调用点的全部 CompositionLocal
 * （LocalLifecycleOwner / LocalSavedStateRegistryOwner 等都在里面，collectAsStateWithLifecycle、
 * rememberSaveable 照常工作）。
 */
private class SheetDialogWrapper(
    /** 调用点的 View：取其 context 构建窗口。 */
    anchorView: View,
    onDismissRequest: () -> Unit
) : ComponentDialog(anchorView.context, R.style.IwaraDialogWindowTheme) {

    private val layout = SheetDialogLayout(context)

    /** 预测返回跟手中：progress 0f（抽屉完全就位）..1f（整块到屏幕下方）。由 AppBottomSheet 逐帧注入。 */
    var onBackProgress: (Float) -> Unit = {}

    /** 预测返回取消（没越过阈值就松手 / 系统中断）：回弹到就位。由 AppBottomSheet 注入。 */
    var onBackCancelled: () -> Unit = {}

    init {
        setupWindow()
        // 返回 → 关闭请求（原 Dialog dismissOnBackPress=true 的语义），并接**窗口级预测返回**：
        //   ComponentDialog 在 API 33+ 会把窗口的 OnBackInvokedDispatcher 桥接进本 dialog 的
        //   OnBackPressedDispatcher（activity 1.13.0 核验过），所以在这里注册的回调能拿到
        //   BackEventCompat —— API 34+ 带 progress，可驱动抽屉跟手；33 及以下只有"按下"，
        //   直接退场（无跟手）。不要再只挂 view 的 onBackPressedDispatcher：那样没有 progress。
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackProgressed(backEvent: BackEventCompat) {
                    onBackProgress(backEvent.progress.coerceIn(0f, 1f))
                }

                override fun handleOnBackCancelled() {
                    onBackCancelled()
                }

                override fun handleOnBackPressed() {
                    onDismissRequest()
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
        // 背景遮罩归一在 Activity：窗口自身不压暗、不画遮罩。
        window.setDimAmount(0f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        updateWindowSize()
        // 照抄 Compose DialogWrapper：关掉 decor 的裁剪（面板越界动画不被硬裁）。
        (window.decorView as? ViewGroup)?.clipChildren = false
    }

    /** 每次重组重申窗口全屏（M3 同款双路径：构造器已断言一次，这里防任何后续覆写）。 */
    fun updateWindowSize() {
        window?.setLayout(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT
        )
    }

    /** 状态栏/导航栏：透明 + 图标外观跟随主题（浅色主题 = 深色图标）。 */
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

    /** 截图保护：FLAG_SECURE 是窗口级标记，独立抽屉窗口必须自己同步（关闭设置时清除）。 */
    fun syncScreenshotProtection(enabled: Boolean) {
        val window = window ?: return
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    fun setContent(parent: CompositionContext, content: @Composable () -> Unit) {
        layout.setContent(parent, content)
    }
}

/**
 * 自实现的底部抽屉，全仓库唯一实现。
 *
 * 不用 M3 的 `ModalBottomSheet`：material3 1.3.0 的 `ModalBottomSheetKt$ModalBottomSheet$3` 里
 * 硬编码了 `Box(Modifier.fillMaxSize().imePadding())`，把整张抽屉（含拖拽把手）包在里面，
 * 键盘一弹整张抽屉被顶上去，且没有任何参数能关掉（`contentWindowInsets` 只管内容那一层）。
 * 需要"把手永远不动、只有内容随键盘让位"时，M3 的抽屉结构上做不到，所以这里自己搭。
 *
 * - 宿主窗口（见 [SheetDialogWrapper]）：非浮窗全屏窗口，窗口尺寸自己断言（不用
 *   androidx.compose.ui.window.Dialog，它的 DialogLayout 会把窗口覆写回"整屏−系统栏"）；
 * - 外观：通栏抽屉 —— 宽度占满屏幕、底边贴住屏幕底（只有上方 28dp 圆角、无边框、底角直角），
 *   像从屏幕下面伸出来的一整块；打开时底页后退（缩小 0.94、上移 4dp、收 22dp 圆角并压暗），
 *   形成前后层级；
 * - 头部：把手 + 单行标题 + 右侧动作 + 关闭按钮（不画副标题小字）；
 * - 高度：**按内容自适应**，上限 = 打开那一刻按屏高算好的基准高度（与筛选抽屉同高）；
 *   内容短就只占内容那么高（不再留一大片空白），内容长则顶到上限后内部滚动；
 *   键盘/切 tab 不改变这个上限，键盘高度只加在内容区底部；
 * - 键盘：自己读 `WindowInsets.ime`，只把它加在内容区底部，外框与把手纹丝不动，
 *   内容区被压缩、可滚动（聚焦的输入框会被 Compose 自动滚进可视区）；
 * - 背景遮罩与底页后退：画在 Activity（全屏单层黑 alpha 由 [SheetScrimState] 逐帧镜像，
 *   MainActivity 据此缩放/收圆底页）；
 * - 入场动效：低角度仰翻（见 SheetMotion.kt：先以和屏幕平面约 20° 的小倾角淡入出现，
 *   再绕底边翻正到就位；位置 / 旋转 / 淡入统一走 [SheetEase]，模糊是速度驱动的动态模糊），
 *   位移/缩放/角度/圆角/模糊/阴影都在绘制期算，不触发重组；
 * - 关闭：点背景 / 按返回 / 向下拖过 1/4 / 关闭按钮都能关；只有开、关两态，不中间停。
 *   返回手势走**窗口级预测返回**：API 34+ 跟手（progress 驱动位移/遮罩，松手回弹或关闭），
 *   更低版本按下即关。
 */
@Composable
fun AppBottomSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    /** 抽屉标题；传入后在把手下方显示单行标题 + 右上角关闭按钮（统一头部）。 */
    title: String? = null,
    /** 标题行右侧的自定义动作（如筛选抽屉的总开关 / 清空按钮），排在关闭按钮左边。 */
    headerActions: (@Composable RowScope.() -> Unit)? = null,
    /** 调用方持有的滚动状态（例如需要把某一行滚进可视区）；不传则内部自建。 */
    scrollState: ScrollState? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val inner = scrollState ?: rememberScrollState()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val anchorView = LocalView.current
    val parentComposition = rememberCompositionContext()

    // 高度锁死：只跟"屏幕高度"走（键盘不会改变它 —— 窗口设了 ADJUST_NOTHING）。
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val sheetHeight = remember(screenHeightDp) {
        (screenHeightDp * SHEET_HEIGHT_FRACTION).dp - SHEET_HEIGHT_REDUCTION
    }
    val sheetHeightPx = with(density) { sheetHeight.toPx() }

    // 内容自适应高度：只给上限，实际高度由内容决定（见下方 heightIn）。
    //   测到实际高度之前用上限兜底：入场/拖动都从「内容高度」算，首帧就是正确位置的等值换算
    //   （dragFraction=1 时位移 = 高度，两种高度都恰好在屏幕下方），不会看到一次高度跳变。
    var measuredHeightPx by remember { mutableIntStateOf(0) }
    fun currentHeightPx(): Float =
        if (measuredHeightPx > 0) measuredHeightPx.toFloat() else sheetHeightPx

    // 入场进度（0 = 动效起点，1 = 完全就位；动画器统一按标准强调曲线 SheetEase 推进，与底页后退同一条曲线）
    // 与拖动 / 预测返回进度（0 = 就位，1 = 整块到屏幕下方）。
    val openProgress = remember { Animatable(0f) }
    val dragFraction = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    fun requestClose(after: (() -> Unit)? = null) {
        if (closing) return
        closing = true
        scope.launch {
            var dismissed = false
            try {
                if (dragFraction.value > 0.01f) {
                    // 拖动 / 预测返回松手后的关闭：顺着手指方向继续滑到底，不要先弹回再缩。
                    dragFraction.animateTo(1f, tween(SHEET_EXIT_MS, easing = SheetEase))
                } else {
                    openProgress.animateTo(0f, tween(SHEET_EXIT_MS, easing = SheetEase))
                }
                currentOnDismiss()
                dismissed = true
                // 退场动画已播完、抽屉窗口即将摘掉：此时再拉起后续浮层（居中弹窗），不会闪切。
                after?.invoke()
            } catch (cancelled: CancellationException) {
                // 退场动画一旦被取消（组合销毁，或手势 snapTo 抢占了动画），closing 不能留在 true：
                // 否则抽屉卡在打开态、遮罩已归零，之后所有 requestClose() 都在开头提前返回。
                // 组合销毁时回调已无意义（scope 不再活跃），其余取消必须把关闭补完再抛出。
                if (!dismissed && scope.isActive) currentOnDismiss()
                closing = false
                throw cancelled
            }
        }
    }

    // 把遮罩 / 底页后退进度逐帧镜像给 Activity 侧（入场走 SheetEase，拖动 / 返回手势跟手）。
    LaunchedEffect(Unit) {
        snapshotFlow {
            sheetScrimProgress(openProgress.value, dragFraction.value)
        }.collect { SheetScrimState.alpha = it }
    }

    // 宿主窗口（自管，见 SheetDialogWrapper 注释）。remember 持有、组合离开时 dismiss。
    val dialog = remember {
        SheetDialogWrapper(anchorView, onDismissRequest = { requestClose() })
    }

    // 截图保护：抽屉是独立窗口，FLAG_SECURE 不会从 Activity 窗口继承 —— 按仓库设置同步到本窗口。
    val screenshotProtection by LocalAppRepository.current.screenshotProtection.collectAsStateWithLifecycle()

    // 图标外观跟随主题（浅色主题 = 深色图标，暗色自动翻转）——组合期算值，SideEffect 里只下发窗口。
    val lightStatusBars = MaterialTheme.colorScheme.background.luminance() > 0.5f

    SideEffect {
        // 每次重组重申窗口全屏（M3 同款）+ 下发系统栏透明/图标外观 + 截图保护。
        dialog.updateWindowSize()
        dialog.syncSystemBars(lightStatusBars)
        dialog.syncScreenshotProtection(screenshotProtection)
        // 预测返回跟手：面板是独立窗口，手势由**窗口自己**接（见 SheetDialogWrapper），
        //   这里把 progress 接到抽屉位移/遮罩上 —— 拖动逐帧跟手；越过阈值松手 = 直接关闭；
        //   没越过阈值（handleOnBackCancelled）→ 回弹到就位。
        //   API 33 及以下没有 progress，只有"按下"，走 handleOnBackPressed 直接退场。
        dialog.onBackProgress = { progress ->
            if (!closing) {
                scope.launch {
                    dragFraction.snapTo(progress.coerceIn(0f, 1f))
                }
            }
        }
        dialog.onBackCancelled = {
            if (!closing) {
                scope.launch {
                    dragFraction.animateTo(0f, tween(320, easing = SheetEase))
                }
            }
        }
    }

    DisposableEffect(dialog) {
        dialog.show()
        onDispose {
            dialog.dismiss()
            SheetScrimState.alpha = 0f
        }
    }

    LaunchedEffect(Unit) {
        // 几何由 sheetMotionFrame 从已缓动进度换算；缓动统一由动画器按 SheetEase 施加。
        openProgress.animateTo(1f, tween(SHEET_MOTION_MS, easing = SheetEase))
    }

    // 内容经它「先退场再弹窗」。
    val closeController = remember { SheetCloseController { after -> requestClose(after) } }

    // 键盘高度只喂给内容区（把手与外框不碰它）。
    val imeBottom = WindowInsets.ime.getBottom(density)
    val navBottom = WindowInsets.navigationBars.getBottom(density)
    val bottomInset = with(density) { maxOf(imeBottom, navBottom).toDp() }

    dialog.setContent(parentComposition) {
        CompositionLocalProvider(LocalSheetController provides closeController) {
        Box(Modifier.fillMaxSize()) {
            // 全屏透明点击层：点背景关抽屉（背景遮罩与底页后退画在 Activity）。
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures { requestClose() } }
            )

            // 通栏抽屉：宽度占满屏幕、底边贴住屏幕底（只有上方 28dp 圆角、没有边框），
            // 像从屏幕下面伸出来的一整块（屏幕外还该有看不见的一段）。
            Column(
                modifier = modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    // 不给死高度：内容多高抽屉就多高，最多到 sheetHeight（筛选抽屉那份高度）。
                    .heightIn(max = sheetHeight)
                    .onSizeChanged { measuredHeightPx = it.height }
                    // 入场动效（倾角翻正）+ 拖动位移 + 圆角/缩放/模糊/阴影全部在绘制期读，不触发重组。
                    .graphicsLayer {
                        val frame = sheetMotionFrame(openProgress.value)
                        translationX = frame.translationXDp.dp.toPx()
                        translationY = frame.translationYDp.dp.toPx() +
                            dragFraction.value * currentHeightPx()
                        scaleX = frame.scaleX
                        scaleY = frame.scaleY
                        rotationX = frame.rotationXDeg
                        rotationY = frame.rotationYDeg
                        rotationZ = frame.rotationZDeg
                        transformOrigin = TransformOrigin(frame.pivotX, frame.pivotY)
                        // 透视距离要按 density 放大并取远值（Compose 默认 8f 过近，会把 20° 小倾角
                        // 拉成「几乎平面塌陷」）；96f × density 只留一点纵深，几乎看不出旋转。
                        cameraDistance = 96f * density.density
                        alpha = frame.alpha.coerceIn(0f, 1f)
                        // 只圆上方两角，底部直角贴住屏幕底。
                        shape = RoundedCornerShape(
                            topStart = frame.cornerRadiusDp.dp,
                            topEnd = frame.cornerRadiusDp.dp
                        )
                        clip = true
                        shadowElevation = frame.shadowElevationDp.dp.toPx()
                        if (Build.VERSION.SDK_INT >= 31) {
                            val r = frame.blurDp.dp.toPx()
                            renderEffect = if (r > 0.05f) BlurEffect(r, r, TileMode.Clamp) else null
                        }
                    }
                    // 不给出外层位移之外的空白点击穿透：标题行 / 底部留白等没有自身手势的
                    // 区域若不吃掉点击，会落到下层全屏遮罩把抽屉关掉。必须放在 graphicsLayer
                    // 之后（图层内侧），入场 / 拖动位移期间命中区才跟可见面板一致。
                    .pointerInput(Unit) { detectTapGestures { } }
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                // ---- 固定区：把手（这里也是"向下拖关闭"的手柄）----
                Box(
                    Modifier
                        .fillMaxWidth()
                        .draggable(
                            state = rememberDraggableState { delta ->
                                // 关闭动画进行中忽略拖动：snapTo 会取消退场动画，把关闭流程打断在半路。
                                if (!closing) {
                                    scope.launch {
                                        dragFraction.snapTo(
                                            (dragFraction.value + delta / currentHeightPx()).coerceIn(0f, 1f)
                                        )
                                    }
                                }
                            },
                            orientation = Orientation.Vertical,
                            onDragStopped = {
                                // 关闭中不再回弹 / 再次请求关闭。
                                if (!closing) {
                                    if (dragFraction.value > DRAG_DISMISS_FRACTION) {
                                        requestClose()
                                    } else {
                                        scope.launch {
                                            dragFraction.animateTo(0f, tween(200, easing = SheetEase))
                                        }
                                    }
                                }
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier
                            .padding(top = 10.dp, bottom = 4.dp)
                            .size(width = 36.dp, height = 4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
                    )
                }

                // ---- 头部：单行标题 + 右侧动作 + 圆形关闭按钮（不画副标题小字）----
                if (title != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (headerActions != null) {
                            headerActions()
                            Spacer(Modifier.size(4.dp))
                        }
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .pressClickable(onClick = { requestClose() })
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = tr("关闭", "Close"),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // ---- 内容区：键盘高度只加在这里；漫起动效对内容做延迟上浮视差 ----
                Column(
                    Modifier
                        .fillMaxWidth()
                        // fill=false：内容短时不再撑满抽屉；长到上限时才由 scroll 接管。
                        .weight(1f, fill = false)
                        .graphicsLayer {
                            val frame = sheetMotionFrame(openProgress.value)
                            alpha = frame.contentAlpha.coerceIn(0f, 1f)
                            translationY = frame.contentTranslationYDp.dp.toPx()
                        }
                        .padding(bottom = bottomInset + 4.dp)
                        .verticalScroll(inner)
                ) {
                    content()
                }
            }
        }
        }
    }
}
