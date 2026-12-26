package io.github.amatsukiichika.iwaram.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import io.github.amatsukiichika.iwaram.ui.components.PressIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.amatsukiichika.iwaram.data.IwaraSession
import io.github.amatsukiichika.iwaram.i18n.AppLanguage
import io.github.amatsukiichika.iwaram.i18n.LanguageMode
import io.github.amatsukiichika.iwaram.i18n.tr
import io.github.amatsukiichika.iwaram.ui.settings.UpdateViewModel
import io.github.amatsukiichika.iwaram.ui.browse.coverTargetFor
import io.github.amatsukiichika.iwaram.ui.browse.layerStillOnScreen
import io.github.amatsukiichika.iwaram.ui.components.AppEntryCard
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 设置的二级分类。主页只列分类名，点进分类子页才是功能选项。
 *
 * 共 5 类：
 * - 通用（原「外观」+「内容分级」合并，页内两个集合区块：外观 / 内容分级）；
 * - 播放（页内两个集合区块：默认 / 超分）；
 * - 存储 / 开发者 / 关于。
 * 页内的"集合区块"= [SettingsSection] 小标题 + 卡片，不占一层页面。
 */
internal enum class SettingsCategory(
    val icon: ImageVector,
    private val titleZh: String,
    private val titleEn: String
) {
    // 图标用 Tune（横向推子）而非 Palette：本页是"外观 + 内容分级"的通用设置，
    //   调色盘容易让人误以为只有主题色，Tune 是「偏好/通用设置」的通用符号。
    GENERAL(Icons.Filled.Tune, "通用", "General"),
    PLAYBACK(Icons.Filled.Fullscreen, "播放", "Playback"),
    STORAGE(Icons.Filled.FolderOpen, "存储", "Storage"),
    DEVELOPER(Icons.Filled.Code, "开发者", "Developer"),
    ABOUT(Icons.Filled.Info, "关于", "About");

    /** 当前界面语言下的分类名（组合期求值，切语言立即生效）。 */
    val title: String get() = tr(titleZh, titleEn)
}

/**
 * 设置页：统一收纳外观、播放、存储等自定义选项。
 *
 * 二级分类结构：主页只有分类入口（[SettingsCategory]），点进分类子页才是功能选项。
 * 子页过渡与全仓二级页同一套规格：整页横滑 320ms（只滑不淡）、主页让位（[COVER_SHIFT_DP] 左移 +
 * [COVER_DIM_ALPHA] 压暗 + 同速回位）、圆角自适应（[rememberAdaptivePageShape]）、
 * 预测式返回（子页 handler 后注册者优先）。
 *
 * 主页分类入口与子页每个设置项各是一张独立 [AppEntryCard]（「我的」页同款）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    vm: VideoViewModel,
    /** 应用内更新状态机：设置页「关于」分类的内容与更新弹窗共用。 */
    updateVm: UpdateViewModel,
    onBack: () -> Unit,
    onPickFolder: () -> Unit,
    onPickDownloadFolder: () -> Unit,
    /** 预测式返回手势进度：拖动中回调 0f..1f，松手/取消回调 null（主界面据此实时让位）。 */
    onBackProgress: (Float?) -> Unit = {},
    /**
     * 预测式返回**松手完成**：回调（冻结的跟手进度, 松手速度 进度/秒），在 [onBack] 之前同步调用。
     * 宿主据此让退场滑出按"剩余距离 / 速度"换算时长、带动量衔接（按钮/返回键关闭不回调）。
     */
    onBackReleased: (Float, Float) -> Unit = { _, _ -> },
    /** 进出场动画是否正在播（宿主 visibleState 下发）：动画中圆角可见，静止后收成直角。 */
    pageAnimating: Boolean = false,
    /** 被更新的层盖住 → 与其它二级页一样让位（左移 + 压暗 + 收圆角）。 */
    covered: Boolean = false,
    /** 被盖住时让出系统返回键（PredictiveBackHandler 后注册者优先，不让就会被下层抢走手势）。 */
    backEnabled: Boolean = true,
    /** 当前界面语言（通用页语言选项的选中值）。 */
    language: LanguageMode = AppLanguage.mode,
    /** 切换界面语言：由宿主负责落盘并同步 [AppLanguage]（不重建 Activity）。 */
    onLanguageChange: (LanguageMode) -> Unit = {},
    /** 重新查看首次引导（宿主重建引导页）。 */
    onShowOnboarding: () -> Unit = {}
) {
    // 设置值全部收进分类子页（[CategoryPage]）按需收集；主页只剩分类入口、零收集。

    // 预测式返回：跟手右滑（与播放页同款，无透明度变化），越过阈值松手即退出。
    // 动效已固定为分移 · 标准曲线 · 标准 320ms（相关开发者设置项已移除）。
    val backMotionStyle = ACTIVE_BACK_MOTION_STYLE
    val backMotionCurve = ACTIVE_BACK_MOTION_CURVE
    val backMotionDuration = ACTIVE_BACK_MOTION_DURATION
    val backMotionDensity = LocalDensity.current
    var backProgress by remember { mutableFloatStateOf(0f) }
    // 手势取消时平滑退回原位（与主内容让位回位同一时长 / 缓动），不瞬移。
    val backSettleScope = rememberCoroutineScope()
    var backSettleJob by remember { mutableStateOf<Job?>(null) }
    val screenWidthPx = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    // 被上层盖住时的让位进度（与播放页/覆盖层栈内被盖页同一套）。
    // 让位量按当前预测返回设计换算（分移 = 18% 屏宽，压暗 22%）。
    val coverShiftPx = backCoverShiftPx(
        backMotionStyle,
        screenWidthPx,
        with(LocalDensity.current) { COVER_SHIFT_DP.toPx() }
    )
    val coverDimAlpha = backCoverDimAlpha(backMotionStyle)
    // 拿 State 而不是 `by` 委托值：这个动画只在绘制相位读（graphicsLayer / drawWithContent），
    //   以及下面 derivedStateOf 的布尔判定里；在组合相位裸读会让 320ms 让位/退场动画的每一帧
    //   都重组整页设置页。
    val coverAnim = animateFloatAsState(
        targetValue = if (covered) 1f else 0f,
        animationSpec = tween(backMotionDuration.ms, easing = FastOutSlowInEasing),
        label = "settingsCover"
    )
    // 圆角自适应：动画中/跟手中/被盖让位中弧线可见（四角裁屏幕物理圆角），静止铺满收成实心直角。
    val pageShape = rememberAdaptivePageShape(
        exposed = remember(pageAnimating) {
            derivedStateOf { pageAnimating || backProgress > 0f || coverAnim.value > 0f }
        }.value
    )
    // ---- 二级分类子页 ----
    // 用 plain remember（与 showDiagnostics 同理）：关掉设置页 = 状态丢弃，重开回主页。
    var openCategory by remember { mutableStateOf<SettingsCategory?>(null) }
    // 每次点开分类自增：退场途中重新点开同一分类也拿到全新的子页状态（不残留冻结的跟手位移）。
    var categoryToken by remember { mutableIntStateOf(0) }
    // 退场动画期间 openCategory 已是 null，内容改用 lastCategory 渲染（SideEffect 回写，无组合期写入）。
    var lastCategory by remember { mutableStateOf<SettingsCategory?>(null) }
    SideEffect { if (openCategory != null) lastCategory = openCategory }
    val subVisible = remember { MutableTransitionState(false) }
    SideEffect { subVisible.targetState = openCategory != null }

    // 父页与二级子页的返回**互斥**：子页在屏时返回只归子页（父页不注册）；
    //   子页退场那 320ms 里 openCategory 已是 null 而子页仍在屏 —— 父页此时注册但要吞掉这次返回，
    //   否则「刚关掉子页又立刻返回」会连续退两层，把整个设置页关掉。
    PredictiveBackHandler(
        enabled = backEnabled && openCategory == null
    ) { flow ->
        if (layerStillOnScreen(openCategory != null, subVisible.currentState, subVisible.targetState)) {
            // 子页还在退场：收下这次手势（不跟手、不退出），等它滑完。
            flow.collect { }
            return@PredictiveBackHandler
        }
        // 每次手势一个新实例：对 progress 事件做时间差分，估算松手瞬间的跟手速度。
        val velocity = BackVelocityTracker()
        try {
            flow.collect { event ->
                backSettleJob?.cancel()
                backSettleJob = null
                backProgress = event.progress.coerceIn(0f, 1f)
                velocity.onEvent(backProgress, System.nanoTime())
                onBackProgress(backProgress)
            }
            // 松手完成：**不复位** backProgress —— 冻结的位移留在原地，
            // 交给外层 AnimatedVisibility 的滑出动画（p×w → (p+1)×w，与二级页/播放页一致）。
            // 先上报动量（冻结进度 + 松手速度），宿主的退场滑出据此按剩余距离衔接时长。
            onBackProgress(null)
            onBackReleased(backProgress, velocity.velocityAt(System.nanoTime()))
            onBack()
        } catch (e: CancellationException) {
            // 取消：从当前跟手位置平滑退回 0，主内容让位同速回位。
            onBackProgress(null)
            backSettleJob?.cancel()
            val start = backProgress
            backSettleJob = backSettleScope.launch {
                if (start <= 0.0005f) {
                    backProgress = 0f
                    return@launch
                }
                animate(
                    initialValue = start,
                    targetValue = 0f,
                    animationSpec = tween(backMotionDuration.ms, easing = FastOutSlowInEasing)
                ) { value, _ -> backProgress = value }
                backProgress = 0f
            }
        }
    }

    // 主页被子页盖住 → 让位（同 CardStack 规格：左移 + 压暗，320ms 同速）。
    // 子页返回手势联动：子页拉住返回时主页实时回位（c = 1 − p）+ 变亮，语义与覆盖层栈的
    // gestureCover 一致（复用 [coverTargetFor]：手势中 snap、松手 tween 320ms）。
    var subBackProgress by remember { mutableStateOf<Float?>(null) }
    // 子页手势松手的动量（冻结进度 + 松手速度）：松手回传后供子页退场滑出按剩余距离衔接；
    // 打开新分类时清空，非手势关闭读不到就是默认规格。
    var subBackMomentum by remember { mutableStateOf<BackMomentum?>(null) }
    val mainCover = animateFloatAsState(
        targetValue = coverTargetFor(
            gestureCover = openCategory?.let { 1f - (subBackProgress ?: 0f) },
            covered = openCategory != null
        ),
        animationSpec = if (subBackProgress != null) {
            snap()
        } else {
            tween(backMotionDuration.ms, easing = FastOutSlowInEasing)
        },
        label = "settingsMainCover"
    )

    Box(
        Modifier
            .fillMaxSize()
            // 右滑（跟手/退场）为正，被上层盖住的让位为负（左移）。作用于整层（含子页）。
            .graphicsLayer {
                val p = backProgress.coerceIn(0f, 1f)
                val state = backPageState(backMotionStyle, p)
                translationX = state.translationFraction * screenWidthPx - coverAnim.value * coverShiftPx
                scaleX = state.scale
                scaleY = state.scale
                val cornerPx = state.cornerRadiusDp * backMotionDensity.density
                when {
                    state.clipLeftFraction > 0.0005f -> {
                        shape = backCurtainClipShape(state.clipLeftFraction)
                        clip = true
                    }
                    cornerPx > 0.5f && p > 0.0005f -> {
                        shape = RoundedCornerShape(cornerPx)
                        clip = true
                    }
                    else -> clip = false
                }
            }
            // .clip 必须写在 .background 之前（背景画在裁切之外不会被裁）。
            .clip(pageShape)
            .background(MaterialTheme.colorScheme.background)
            // 被上层盖住时压暗整层（在 clip 之内，跟圆角一起裁；绘制期读 coverAnim）。
            .drawWithContent {
                drawContent()
                if (coverAnim.value > 0.01f) {
                    drawRect(Color.Black.copy(alpha = coverDimAlpha * coverAnim.value))
                }
            }
    ) {
        // 栈底黑垫观感：主页让位左移时，右侧露出的缝是黑色（与覆盖层栈一致）。
        // 主页自身背景不透明，静止时黑垫完全被盖住，零开销。
        Box(Modifier.fillMaxSize().background(Color.Black))
        // —— 主页：分类入口列表（被子页盖住时让位） ——
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { translationX = -mainCover.value * coverShiftPx }
                // 让位时压暗主页（绘制期读 mainCover，零重组）。
                .drawWithContent {
                    drawContent()
                    if (mainCover.value > 0.01f) {
                        drawRect(Color.Black.copy(alpha = coverDimAlpha * mainCover.value))
                    }
                },
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = { Text(tr("设置", "Settings"), style = MaterialTheme.typography.titleLarge) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("返回", "Back"))
                        }
                    }
                )
            }
        ) { innerPadding ->
            // 会话 token 明文降级提示：状态由 IwaraSession 维护（唯一 token 来源），只读订阅。
            val sessionTokenDegraded by IwaraSession.tokenStorageDegraded.collectAsStateWithLifecycle()
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // AndroidKeyStore 不可用时会话 token 只能明文落盘：这是安全相关的可见提示，
                // 不能只留在诊断日志里。
                if (sessionTokenDegraded) {
                    item(key = "token-storage-degraded") {
                        AppEntryCard(
                            title = tr("会话安全提示", "Session security notice"),
                            subtitle = tr(
                                "系统密钥库不可用，登录状态以未加密方式保存在本设备；建议只在受信任设备上保持登录。",
                                "The system keystore is unavailable, so your login state is stored unencrypted on this device. Stay signed in only on trusted devices."
                            ),
                            icon = Icons.Filled.Info
                        )
                    }
                }
                // 一条目一卡（AppEntryCard，「我的」页同款），大卡内分隔线与行距空白取消。
                items(SettingsCategory.entries) { category ->
                    AppEntryCard(
                        title = category.title,
                        icon = category.icon,
                        onClick = {
                            subBackMomentum = null
                            // 每次点开都是新的子页状态：退场途中重点同一分类也不残留冻结位移。
                            categoryToken++
                            openCategory = category
                        }
                    )
                }
            }
        }

        // —— 二级分类子页：整页横滑盖上来（只滑不淡，淡入会透出底页让位的边） ——
        // 退场规格与外层宿主同款：手势松手 → 只补"可见剩余距离"（子页内冻住的跟手位移与这里叠加），
        // 时长按剩余距离 / 松手速度缩放、LinearOutSlowIn 快出慢停；非手势关闭保持 320ms。
        AnimatedVisibility(
            visibleState = subVisible,
            enter = slideInHorizontally(tween(320)) { it },
            exit = run {
                val m = subBackMomentum
                if (m != null && m.velocityFrac > 0f && m.progress < 1f) {
                    slideOutHorizontally(
                        tween(
                            backExitDurationMs(
                                (1f - m.progress) * screenWidthPx,
                                m.velocityFrac * screenWidthPx,
                                backMotionDuration
                            ),
                            easing = backMotionCurve.easing()
                        )
                    ) { it - (m.progress * screenWidthPx).roundToInt() }
                } else {
                    slideOutHorizontally(tween(backMotionDuration.ms)) { it }
                }
            }
        ) {
            (openCategory ?: lastCategory)?.let { category ->
                // key 带每次打开的自增号：退场途中重新打开时重建整页（backProgress 从 0 开始）。
                key(category, categoryToken) {
                    CategoryPage(
                        category = category,
                        vm = vm,
                        updateVm = updateVm,
                        onBack = { openCategory = null },
                        onPickFolder = onPickFolder,
                        onPickDownloadFolder = onPickDownloadFolder,
                        language = language,
                        onLanguageChange = onLanguageChange,
                        onShowOnboarding = onShowOnboarding,
                        backEnabled = backEnabled && openCategory != null,
                        // 圆角自适应用：子页进出场动画中裁物理圆角（读 subVisible.isIdle，
                        // 只在动画起止两个布尔翻转点重组）。
                        animating = !subVisible.isIdle,
                        // 手势进度上抛 → 主页 mainCover 实时联动回位。
                        onBackProgress = { subBackProgress = it },
                        // 手势松手动量上抛 → 子页退场滑出带动量衔接。
                        onBackReleased = { progress, velocity ->
                            subBackMomentum = BackMomentum(progress, velocity)
                        }
                    )
                }
            }
        }
    }
}
