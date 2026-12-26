package io.github.amatsukiichika.iwaram.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.amatsukiichika.iwaram.i18n.LanguageMode
import io.github.amatsukiichika.iwaram.i18n.tr
import io.github.amatsukiichika.iwaram.ui.OnboardingMotion.CtaKind
import io.github.amatsukiichika.iwaram.ui.browse.IwaraClientViewModel
import io.github.amatsukiichika.iwaram.ui.components.AppDialog
import io.github.amatsukiichika.iwaram.ui.components.AppIcon
import io.github.amatsukiichika.iwaram.ui.components.ICON_CORNER_RATIO
import io.github.amatsukiichika.iwaram.ui.components.IwaraAccountCard
import io.github.amatsukiichika.iwaram.ui.components.IwaraLoginForm
import io.github.amatsukiichika.iwaram.ui.components.IwaraLoginHero
import io.github.amatsukiichika.iwaram.ui.components.MotionText
import io.github.amatsukiichika.iwaram.ui.components.PillSegment
import io.github.amatsukiichika.iwaram.ui.components.PillSelector
import io.github.amatsukiichika.iwaram.ui.components.PressButton as Button
import io.github.amatsukiichika.iwaram.ui.components.PressTextButton as TextButton
import io.github.amatsukiichika.iwaram.ui.components.pressClickable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 首次使用引导：四步——欢迎（界面语言）→ 本地视频文件夹（可选）→ 登录 Iwara（可选）→ 确认并开始（18+ 声明）。
 *
 * 本组件只渲染调用方传入的状态，不访问仓库、服务或 Context，也不自行启动系统文件夹选择器：
 * [onPickLibrary] 由调用方用 ActivityResultContracts.OpenDocumentTree 启动，选择结果经 [libraryName] 回传；
 * 登录 / 退出走 [onLogin] / [onLogout]（接到 IwaraClientViewModel）；已登录态由 [session] 传入。
 * 两步可选步骤的底部主按钮在没选文件夹 / 未登录时显示「跳过」，选好 / 登录成功后流焦切成「下一步」；
 * 确认页勾选 18+ 声明后才能「开始使用」，点下后把当前页上方图标的屏幕矩形经 [onStartLaunch] 交给宿主：
 * 根层先把这块打包图标放大到屏幕中央（图标里的标志正好落成开屏标志），再接与冷启动完全相同的
 * 开屏动画（标志合入 → 播放三角孔放大进入主界面）；顶部「跳过」只在欢迎页出现，确认后同样走 [onStartLaunch]。
 *
 * @param language 当前界面语言；语言切换由调用方写入 AppLanguage 并回传新值。
 * @param libraryName 已选视频文件夹的显示名，null 表示尚未选择（可选步骤，仍可跳过）。
 * @param session Iwara 会话状态（loggedIn / busy / message / username / avatarUrl）。
 * @param onLanguageChange 选择语言时回调。
 * @param onPickLibrary 请求调用方打开系统文件夹选择器（视频文件夹）。
 * @param onLogin 提交账号密码登录。
 * @param onLogout 退出登录。
 * @param onStartLaunch 开始收尾：参数是当前页上方图标的屏幕矩形（收尾放大动画的起点），量不到时 icon 为 null。
 */
@Composable
internal fun OnboardingScreen(
    language: LanguageMode,
    libraryName: String?,
    session: IwaraClientViewModel.SessionState,
    onLanguageChange: (LanguageMode) -> Unit,
    onPickLibrary: () -> Unit,
    onLogin: (email: String, password: String) -> Unit,
    onLogout: () -> Unit,
    onStartLaunch: (OnboardingMotion.RevealStart) -> Unit
) {
    var page by rememberSaveable { mutableIntStateOf(OnboardingMotion.PAGE_WELCOME) }
    var adultConfirmed by rememberSaveable { mutableStateOf(false) }
    var showSkipConfirm by rememberSaveable { mutableStateOf(false) }
    var launching by remember { mutableStateOf(false) }

    // 页面切换（A 推入流焦）：transition 以线性时间轴走完整段，逐帧换算在 OnboardingMotion 与 PageLayer。
    var outgoingPage by remember { mutableStateOf<Int?>(null) }
    var direction by remember { mutableIntStateOf(1) }
    val transition = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val totalMs = OnboardingMotion.transitionDurationMs(4).toFloat()
    // 翻页进行中的记忆槽（只写不观察）：在协程真正启动前就挡住第二次导航（连点 / 返回键连按）。
    val navigating = remember { booleanArrayOf(false) }
    // 每页各自的滚动位置（普通 Map 记忆槽）：离场页与进场页用同一个 ScrollState，离场时不会跳回顶部。
    val scrollStates = remember { mutableMapOf<Int, ScrollState>() }

    fun scrollStateFor(pageIndex: Int): ScrollState = scrollStates.getOrPut(pageIndex) { ScrollState(0) }

    fun navigate(next: Int) {
        if (launching || navigating[0] || next !in 0 until OnboardingMotion.PAGE_COUNT || next == page ||
            transition.isRunning || outgoingPage != null
        ) {
            return
        }
        navigating[0] = true
        scope.launch {
            try {
                transition.snapTo(0f)
                val previous = page
                direction = if (next > previous) 1 else -1
                outgoingPage = previous
                page = next
                transition.animateTo(1f, tween(totalMs.toInt(), easing = LinearEasing))
                outgoingPage = null
            } finally {
                navigating[0] = false
            }
        }
    }

    // 当前页上方图标的布局坐标（记忆槽，只写不观察）：收尾时在屏幕上量出它的矩形交给根层放大。
    val heroCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val heroPlaced: (LayoutCoordinates) -> Unit = { heroCoords[0] = it }

    fun startLaunch() {
        // 翻页途中不接：此时图标还带着页面图层的位移 / 缩放，量到的不是落位后的矩形。
        if (launching || navigating[0]) return
        launching = true
        // 现取根坐标矩形：LayoutCoordinates 指向活节点，此时翻页已结束、图层变换是恒等，得到的就是落位矩形。
        val bounds = heroCoords[0]?.boundsInRoot()
        onStartLaunch(
            OnboardingMotion.RevealStart(
                icon = bounds?.let {
                    OnboardingMotion.IconBox(it.left, it.top, it.width, it.height)
                }
            )
        )
    }

    BackHandler(enabled = page > 0 && !launching) {
        if (!transition.isRunning && outgoingPage == null) navigate(page - 1)
    }

    val ctaKind = OnboardingMotion.ctaKind(page, libraryName != null, session.loggedIn)
    val ctaEnabled = OnboardingMotion.ctaEnabled(page, adultConfirmed)
    // 文案流焦方向：普通数组当记忆槽（只写不观察），只在文案 / 页面变化的那次组合里更新。
    val lastCta = remember { intArrayOf(ctaKind.ordinal, page) }
    val ctaDirection = remember { intArrayOf(1) }
    if (lastCta[0] != ctaKind.ordinal || lastCta[1] != page) {
        ctaDirection[0] = OnboardingMotion.ctaFlowDirection(ctaKind, page - lastCta[1])
        lastCta[0] = ctaKind.ordinal
        lastCta[1] = page
    }
    val nudge = remember { Animatable(0f) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            OnboardingTopChrome(
                showSkip = OnboardingMotion.showTopSkip(page) && !launching,
                onSkip = { showSkipConfirm = true }
            )
            OnboardingStepper(page = page)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(top = 8.dp)
                    .clipToBounds()
            ) {
                val dir = direction
                val out = outgoingPage
                if (out != null) {
                    key(out) {
                        PageLayer(
                            incoming = false,
                            direction = dir,
                            transition = transition,
                            totalMs = totalMs,
                            modifier = Modifier.zIndex(if (dir > 0) 2f else 4f)
                        ) {
                            OnboardingPageContent(
                                pageIndex = out,
                                language = language,
                                libraryName = libraryName,
                                session = session,
                                adultConfirmed = adultConfirmed,
                                transition = transition,
                                totalMs = totalMs,
                                nudge = nudge,
                                heroHidden = launching,
                                // 离场页保持落位状态：子项不再重播入场错峰，沿用离开前的滚动位置，只做整页退场。
                                settled = true,
                                scrollState = scrollStateFor(out),
                                onHeroPlaced = heroPlaced,
                                onLanguageChange = onLanguageChange,
                                onPickLibrary = onPickLibrary,
                                onLogin = onLogin,
                                onLogout = onLogout,
                                onToggleAdult = { adultConfirmed = !adultConfirmed }
                            )
                        }
                    }
                }
                key(page) {
                    PageLayer(
                        incoming = true,
                        direction = dir,
                        transition = transition,
                        totalMs = totalMs,
                        modifier = Modifier.zIndex(if (dir > 0) 4f else 2f)
                    ) {
                        OnboardingPageContent(
                            pageIndex = page,
                            language = language,
                            libraryName = libraryName,
                            session = session,
                            adultConfirmed = adultConfirmed,
                            transition = transition,
                            totalMs = totalMs,
                            nudge = nudge,
                            heroHidden = launching,
                            settled = false,
                            scrollState = scrollStateFor(page),
                            onHeroPlaced = heroPlaced,
                            onLanguageChange = onLanguageChange,
                            onPickLibrary = onPickLibrary,
                            onLogin = onLogin,
                            onLogout = onLogout,
                            onToggleAdult = { adultConfirmed = !adultConfirmed }
                        )
                    }
                }
            }
            OnboardingDock(
                page = page,
                ctaKind = ctaKind,
                ctaDirection = ctaDirection[0],
                ctaEnabled = ctaEnabled,
                onBack = { navigate(page - 1) },
                onCta = {
                    if (launching) return@OnboardingDock
                    when {
                        page < OnboardingMotion.PAGE_CONFIRM -> navigate(page + 1)
                        adultConfirmed -> startLaunch()
                        else -> scope.launch {
                            nudge.snapTo(0f)
                            nudge.animateTo(
                                1f,
                                tween(560, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f))
                            )
                        }
                    }
                }
            )
        }
    }

    // 跳过引导前也要过 18+ 声明：对话框确认后走与「开始使用」相同的收尾（欢迎页上方图标放大到中央，再接开屏动画）。
    if (showSkipConfirm) {
        AppDialog(
            visible = true,
            onDismiss = { showSkipConfirm = false },
            title = tr("内容仅限 18 岁以上", "Content is for ages 18+"),
            icon = Icons.Filled.Warning,
            confirmText = tr("我已满 18 岁", "I am 18 or older"),
            onConfirm = {
                showSkipConfirm = false
                startLaunch()
            },
            dismissText = tr("返回", "Back")
        )
    }
}

/* ============================================================
 * 顶部：品牌 + 跳过（仅欢迎页）
 * ============================================================ */

@Composable
private fun OnboardingTopChrome(
    showSkip: Boolean,
    onSkip: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .padding(start = 22.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(modifier = Modifier.height(24.dp), corner = 24.dp * ICON_CORNER_RATIO)
            Spacer(Modifier.width(8.dp))
            Text(
                text = "IwaraM",
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                ),
                color = cs.onSurface
            )
        }
        Spacer(Modifier.weight(1f))
        val alpha by animateFloatAsState(
            targetValue = if (showSkip) 1f else 0f,
            animationSpec = tween(200),
            label = "topSkipAlpha"
        )
        val shiftY by animateFloatAsState(
            targetValue = if (showSkip) 0f else -4f,
            animationSpec = tween(250, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
            label = "topSkipShift"
        )
        // 触控高度 48dp（视觉仍是一行短文字，胶囊只是按下形变与无障碍点击区）。
        Box(
            modifier = Modifier
                .height(48.dp)
                .graphicsLayer {
                    this.alpha = alpha
                    translationY = shiftY.dp.toPx()
                }
                .clip(RoundedCornerShape(24.dp))
                .then(if (showSkip) Modifier.pressClickable(onClick = onSkip) else Modifier)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = tr("跳过", "Skip"),
                color = cs.primary,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
            )
        }
    }
}

/* ============================================================
 * 分段进度条：4 段，当前段 460ms 从左填满，返回时 240ms 收缩
 * ============================================================ */

@Composable
private fun OnboardingStepper(page: Int) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp)
            .padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        repeat(OnboardingMotion.PAGE_COUNT) { index ->
            val target = OnboardingMotion.stepperTarget(index, page)
            val fill by animateFloatAsState(
                targetValue = target,
                animationSpec = if (target == 1f) {
                    tween(OnboardingMotion.STEP_FILL_MS, easing = OnboardingMotion.StepFillEase)
                } else {
                    tween(OnboardingMotion.STEP_SHRINK_MS, easing = OnboardingMotion.StepShrinkEase)
                },
                label = "stepFill$index"
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(cs.onSurface.copy(alpha = 0.12f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = fill
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        }
                        .background(cs.primary, RoundedCornerShape(2.dp))
                )
            }
        }
    }
}

/* ============================================================
 * 页面层：推入流焦（整页位移 / 缩放 / 模糊 + 子项错峰）
 * ============================================================ */

@Composable
private fun PageLayer(
    incoming: Boolean,
    direction: Int,
    transition: Animatable<Float, AnimationVector1D>,
    totalMs: Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .graphicsLayer {
                val elapsed = transition.value * totalMs
                if (incoming) {
                    val f = OnboardingMotion.pageInFrame(elapsed, direction)
                    alpha = f.alpha
                    translationX = f.offsetXDp.dp.toPx()
                    scaleX = f.scale
                    scaleY = f.scale
                    if (Build.VERSION.SDK_INT >= 31) {
                        val r = f.blurDp.dp.toPx()
                        renderEffect = if (r > 0.05f) BlurEffect(r, r, TileMode.Clamp) else null
                    }
                } else {
                    val f = OnboardingMotion.pageOutFrame(elapsed, direction)
                    alpha = f.alpha
                    translationX = f.offsetXDp.dp.toPx()
                    scaleX = f.scale
                    scaleY = f.scale
                    if (Build.VERSION.SDK_INT >= 31) {
                        val r = f.blurDp.dp.toPx()
                        renderEffect = if (r > 0.05f) BlurEffect(r, r, TileMode.Clamp) else null
                    }
                }
            }
    ) {
        content()
    }
}

@Composable
private fun StaggerChild(
    index: Int,
    transition: Animatable<Float, AnimationVector1D>,
    totalMs: Float,
    modifier: Modifier = Modifier,
    settled: Boolean = false,
    content: @Composable () -> Unit
) {
    Box(
        // 离场页（settled）不读错峰帧：保持落位样式，只交给整页的退场图层。
        modifier = if (settled) {
            modifier
        } else {
            modifier.graphicsLayer {
                val frame = OnboardingMotion.childFrame(transition.value * totalMs, index)
                alpha = frame.alpha
                translationY = frame.offsetYDp.dp.toPx()
            }
        }
    ) {
        content()
    }
}

/* ============================================================
 * 页面内容（四页共用同一套子项错峰）
 * ============================================================ */

@Composable
private fun OnboardingPageContent(
    pageIndex: Int,
    language: LanguageMode,
    libraryName: String?,
    session: IwaraClientViewModel.SessionState,
    adultConfirmed: Boolean,
    transition: Animatable<Float, AnimationVector1D>,
    totalMs: Float,
    nudge: Animatable<Float, AnimationVector1D>,
    heroHidden: Boolean,
    settled: Boolean,
    scrollState: ScrollState,
    onHeroPlaced: (LayoutCoordinates) -> Unit,
    onLanguageChange: (LanguageMode) -> Unit,
    onPickLibrary: () -> Unit,
    onLogin: (email: String, password: String) -> Unit,
    onLogout: () -> Unit,
    onToggleAdult: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 22.dp)
            .padding(top = 6.dp, bottom = 16.dp)
    ) {
        when (pageIndex) {
            OnboardingMotion.PAGE_WELCOME -> {
                StaggerChild(0, transition, totalMs, settled = settled) {
                    WelcomeHero(hidden = heroHidden, settled = settled, onIconPlaced = onHeroPlaced)
                }
                StaggerChild(1, transition, totalMs, Modifier.padding(top = 12.dp), settled = settled) {
                    PageHeading(title = tr("欢迎使用 IwaraM", "Welcome to IwaraM"))
                }
                StaggerChild(2, transition, totalMs, Modifier.padding(top = 22.dp), settled = settled) {
                    LanguageCard(language = language, onLanguageChange = onLanguageChange)
                }
            }

            OnboardingMotion.PAGE_FOLDER -> {
                StaggerChild(0, transition, totalMs, settled = settled) {
                    FolderFanHero(libraryName = libraryName, settled = settled)
                }
                StaggerChild(1, transition, totalMs, Modifier.padding(top = 18.dp), settled = settled) {
                    PageHeading(
                        title = tr("选择本地文件夹", "Choose your local folder"),
                        subtitle = tr(
                            "文件只在本机扫描，不会上传。",
                            "Files are scanned on this device only; nothing is uploaded."
                        )
                    )
                }
                StaggerChild(2, transition, totalMs, Modifier.padding(top = 16.dp), settled = settled) {
                    FolderPickCard(libraryName = libraryName, onPickLibrary = onPickLibrary)
                }
            }

            OnboardingMotion.PAGE_LOGIN -> {
                StaggerChild(0, transition, totalMs, settled = settled) {
                    LoginHeroArea(session = session, settled = settled)
                }
                StaggerChild(1, transition, totalMs, Modifier.padding(top = 18.dp), settled = settled) {
                    PageHeading(
                        title = tr("登录 Iwara", "Sign in to Iwara"),
                        subtitle = tr(
                            "登录后可订阅、收藏、点赞与评论。",
                            "Subscribe, favorite, like and comment."
                        )
                    )
                }
                StaggerChild(2, transition, totalMs, Modifier.padding(top = 16.dp), settled = settled) {
                    LoginOrAccount(session = session, onLogin = onLogin, onLogout = onLogout)
                }
            }

            else -> {
                StaggerChild(0, transition, totalMs, settled = settled) {
                    DoneHero(hidden = heroHidden, settled = settled, onIconPlaced = onHeroPlaced)
                }
                StaggerChild(1, transition, totalMs, Modifier.padding(top = 18.dp), settled = settled) {
                    PageHeading(title = tr("确认并开始", "Confirm and start"))
                }
                StaggerChild(2, transition, totalMs, Modifier.padding(top = 16.dp), settled = settled) {
                    SummaryCard(language = language, libraryName = libraryName, session = session)
                }
                StaggerChild(3, transition, totalMs, Modifier.padding(top = 12.dp), settled = settled) {
                    AdultConfirmCard(
                        checked = adultConfirmed,
                        onCheckedChange = { onToggleAdult() },
                        nudge = nudge
                    )
                }
            }
        }
    }
}

@Composable
private fun PageHeading(title: String, subtitle: String? = null) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        MotionText(
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 24.sp,
                lineHeight = 30.sp
            ),
            color = cs.onSurface,
            align = Alignment.CenterStart
        )
        if (subtitle != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant
            )
        }
    }
}

/* ============================================================
 * 第 0 页：欢迎图标 + 语言卡
 * ============================================================ */

/** 入场放大：缩放 + 透明度一次到位（轻微过冲），子内容先画好再交给图层变换；[settled] 为离场副本直接停在终点。 */
@Composable
private fun PopIn(
    modifier: Modifier = Modifier,
    fromScale: Float = 0.86f,
    fromAlpha: Float = 0f,
    durationMs: Int = 460,
    delayMs: Int = 0,
    easing: Easing = OnboardingMotion.HeroPopEase,
    settled: Boolean = false,
    content: @Composable () -> Unit
) {
    val progress = remember { Animatable(if (settled) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (settled) return@LaunchedEffect
        if (delayMs > 0) delay(delayMs.toLong())
        progress.animateTo(1f, tween(durationMs, easing = easing))
    }
    Box(
        modifier = modifier.graphicsLayer {
            val p = progress.value
            alpha = fromAlpha + (1f - fromAlpha) * p
            val s = fromScale + (1f - fromScale) * p
            scaleX = s
            scaleY = s
        }
    ) {
        content()
    }
}

/** 欢迎页图标：84dp 打包图标（标志已按视觉重心摆好），弹出一次；收尾时隐藏（根层遮罩里同一位置的那份接替放大）。 */
@Composable
private fun WelcomeHero(
    hidden: Boolean,
    settled: Boolean,
    onIconPlaced: (LayoutCoordinates) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(206.dp)
            .graphicsLayer { alpha = if (hidden) 0f else 1f },
        contentAlignment = Alignment.Center
    ) {
        PopIn(
            fromScale = 0.8f,
            fromAlpha = 0f,
            durationMs = OnboardingMotion.HERO_POP_MS,
            easing = OnboardingMotion.HeroPopEase,
            settled = settled
        ) {
            AppIcon(
                modifier = Modifier
                    .height(84.dp)
                    // 只有当前页（非离场副本）登记图标坐标，离场页正在整页变换，量到的不是落位矩形。
                    .then(if (settled) Modifier else Modifier.onGloballyPositioned(onIconPlaced)),
                corner = 22.dp
            )
        }
    }
}

@Composable
private fun LanguageCard(language: LanguageMode, onLanguageChange: (LanguageMode) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            MotionText(
                text = tr("界面语言", "Interface language"),
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = cs.onSurface,
                align = Alignment.CenterStart
            )
            Spacer(Modifier.height(10.dp))
            PillSelector(
                segments = languageSegments(),
                selected = language,
                onSelect = onLanguageChange,
                modifier = Modifier.fillMaxWidth(),
                evenWeight = true,
                segmentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
            )
        }
    }
}

/* ============================================================
 * 第 1 页：文件夹扇出插画 + 视频文件夹卡
 * ============================================================ */

private val FAN_DURATIONS = listOf("03:12", "12:46", "05:08", "01:24")

/** 每张视频小卡的观看进度（卡片底部细进度条）。 */
private val FAN_PROGRESS = listOf(0.62f, 0.28f, 0.84f, 0.45f)

@Composable
private fun FolderFanHero(libraryName: String?, modifier: Modifier = Modifier, settled: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    val selected = libraryName != null
    val badge = remember { Animatable(if (settled && selected) 1f else 0f) }
    val lift = remember { Animatable(0f) }
    var wasSelected by remember { mutableStateOf(selected) }
    LaunchedEffect(selected) {
        if (settled) return@LaunchedEffect
        if (selected) {
            badge.animateTo(
                1f,
                tween(OnboardingMotion.BADGE_POP_MS, easing = OnboardingMotion.BadgeReadyEase)
            )
            if (!wasSelected) {
                // 选好文件夹后文件夹轻抬一次（上移 6dp、放大 3%，再落回）
                lift.snapTo(0f)
                lift.animateTo(
                    1f,
                    keyframes {
                        durationMillis = OnboardingMotion.FOLDER_LIFT_MS
                        0f at 0
                        1f at 168
                        0f at OnboardingMotion.FOLDER_LIFT_MS
                    }
                )
            }
        } else {
            badge.snapTo(0f)
            lift.snapTo(0f)
        }
        wasSelected = selected
    }
    val folderPop = remember { Animatable(if (settled) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (settled) return@LaunchedEffect
        folderPop.animateTo(
            1f,
            tween(OnboardingMotion.FOLDER_POP_MS, easing = OnboardingMotion.FolderPopEase)
        )
    }

    Box(modifier.fillMaxWidth().height(212.dp)) {
        // 扇出的四张视频小卡（从文件夹口里按 55ms 错峰弹出）
        OnboardingMotion.FanSlots.forEachIndexed { index, slot ->
            FanCard(
                index = index,
                slot = slot,
                duration = FAN_DURATIONS[index],
                progressFraction = FAN_PROGRESS[index],
                settled = settled
            )
        }
        // 扁平文件夹：标签 + 背板（浅一档主色）+ 前面板（深一档主色），纯色块，无渐变 / 描边 / 投影
        val folderShape = RoundedCornerShape(12.dp)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 6.dp)
                .size(132.dp, 84.dp)
                .zIndex(5f)
                .graphicsLayer {
                    val p = folderPop.value
                    val s = 0.9f + 0.1f * p
                    val l = lift.value
                    scaleX = s * (1f + 0.03f * l)
                    scaleY = s * (1f + 0.03f * l)
                    translationY = 10.dp.toPx() * (1f - p) - 6.dp.toPx() * l
                    alpha = p
                }
        ) {
            Box(
                modifier = Modifier
                    .padding(start = 10.dp, top = 3.dp)
                    .size(48.dp, 20.dp)
                    .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                    .background(cs.primary.copy(alpha = 0.12f))
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(72.dp)
                    .clip(folderShape)
                    .background(cs.primary.copy(alpha = 0.12f))
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(60.dp)
                    .clip(folderShape)
                    .background(cs.primary.copy(alpha = 0.24f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Outlined.Folder,
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(30.dp)
                )
            }
            // 已选文件夹：右下角弹出一个 ✓ 角标
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 8.dp, y = 8.dp)
                    .graphicsLayer {
                        val b = badge.value
                        alpha = b.coerceIn(0f, 1f)
                        scaleX = b
                        scaleY = b
                    }
                    .size(26.dp)
                    .background(cs.primary, CircleShape)
                    .border(2.dp, cs.background, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = cs.onPrimary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun BoxScope.FanCard(
    index: Int,
    slot: OnboardingMotion.FanSlot,
    duration: String,
    progressFraction: Float,
    settled: Boolean
) {
    val cs = MaterialTheme.colorScheme
    val progress = remember { Animatable(if (settled) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (settled) return@LaunchedEffect
        delay((OnboardingMotion.FAN_START_DELAY_MS + index * OnboardingMotion.FAN_STAGGER_MS).toLong())
        progress.animateTo(1f, tween(OnboardingMotion.FAN_MS, easing = OnboardingMotion.FanEase))
    }
    // 每张卡一块纯色底（只用主题里派生出来的色，不写死色值）；扁平：无渐变、无描边、无投影。
    val base = cs.surfaceContainerHighest
    val fill = when (index % 4) {
        0 -> lerp(base, cs.primary, 0.22f)
        1 -> lerp(base, cs.secondary, 0.20f)
        2 -> lerp(base, cs.primary, 0.12f)
        else -> lerp(base, cs.onSurface, 0.08f)
    }
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = 58.dp)
            .size(86.dp, 54.dp)
            .zIndex(slot.zIndex)
            .graphicsLayer {
                val f = OnboardingMotion.fanFrame(slot, progress.value)
                translationX = f.offsetXDp.dp.toPx()
                translationY = f.offsetYDp.dp.toPx()
                rotationZ = f.rotationDeg
                scaleX = f.scale
                scaleY = f.scale
                alpha = f.alpha.coerceIn(0f, 1f)
            }
            .clip(shape)
            .background(fill)
    ) {
        // 中央播放三角（扁平：主色图标，不带圆底）
        Icon(
            Icons.Filled.PlayArrow,
            contentDescription = null,
            tint = cs.primary,
            modifier = Modifier
                .align(Alignment.Center)
                .size(22.dp)
        )
        // 右下角时长
        Text(
            text = duration,
            color = cs.onSurfaceVariant,
            fontSize = 8.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 5.dp, bottom = 6.dp)
        )
        // 底部观看进度细条（与分段进度条同一套颜色：浅底 + 主色）
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(3.dp)
                .background(cs.onSurface.copy(alpha = 0.12f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(cs.primary)
            )
        }
    }
}

@Composable
private fun FolderPickCard(libraryName: String?, onPickLibrary: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) {
            MotionText(
                text = tr("视频文件夹", "Video folder"),
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = cs.onSurface,
                align = Alignment.CenterStart
            )
            Spacer(Modifier.height(2.dp))
            MotionText(
                text = libraryName ?: tr("尚未选择", "Not chosen yet"),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                ),
                color = if (libraryName != null) cs.primary else cs.onSurface,
                align = Alignment.CenterStart
            )
            Spacer(Modifier.height(4.dp))
            TextButton(
                onClick = onPickLibrary,
                modifier = Modifier.offset(x = (-8).dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
            ) {
                Icon(
                    Icons.Filled.Folder,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                MotionText(
                    text = if (libraryName == null) {
                        tr("选择文件夹", "Choose folder")
                    } else {
                        tr("重新选择", "Change folder")
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = LocalContentColor.current,
                    animateWidth = true
                )
            }
        }
    }
}

/* ============================================================
 * 第 2 页：登录 Iwara（人形图标 + 共用登录组件）
 * ============================================================ */

@Composable
private fun LoginHeroArea(session: IwaraClientViewModel.SessionState, settled: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(172.dp),
        contentAlignment = Alignment.Center
    ) {
        PopIn(
            fromScale = 0.86f,
            fromAlpha = 0f,
            durationMs = 460,
            delayMs = 50,
            easing = CubicBezierEasing(0.2f, 1.06f, 0.3f, 1f),
            settled = settled
        ) {
            IwaraLoginHero(
                signedIn = session.loggedIn,
                avatarUrl = session.avatarUrl,
                username = session.username
            )
        }
    }
}

@Composable
private fun LoginOrAccount(
    session: IwaraClientViewModel.SessionState,
    onLogin: (email: String, password: String) -> Unit,
    onLogout: () -> Unit
) {
    AnimatedContent(
        targetState = session.loggedIn,
        transitionSpec = {
            (
                fadeIn(
                    tween(
                        durationMillis = 380,
                        delayMillis = 50,
                        easing = CubicBezierEasing(0.22f, 1.06f, 0.32f, 1f)
                    )
                ) + slideInVertically(
                    animationSpec = tween(
                        durationMillis = 380,
                        delayMillis = 50,
                        easing = CubicBezierEasing(0.22f, 1.06f, 0.32f, 1f)
                    ),
                    initialOffsetY = { it / 8 }
                )
                ) togetherWith fadeOut(tween(120))
        },
        label = "loginOrAccount"
    ) { signedIn ->
        if (signedIn) {
            IwaraAccountCard(
                username = session.username,
                avatarUrl = session.avatarUrl,
                onLogout = onLogout
            )
        } else {
            IwaraLoginForm(
                busy = session.busy,
                message = session.message,
                onSubmit = onLogin
            )
        }
    }
}

/* ============================================================
 * 第 3 页：确认并开始（图标 + 摘要 + 18+ 声明）
 * ============================================================ */

@Composable
private fun DoneHero(hidden: Boolean, settled: Boolean, onIconPlaced: (LayoutCoordinates) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tilePop = remember { Animatable(if (settled) 1f else 0f) }
    val badgePop = remember { Animatable(if (settled) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (settled) return@LaunchedEffect
        tilePop.animateTo(
            1f,
            tween(
                durationMillis = 480,
                delayMillis = 60,
                easing = OnboardingMotion.HeroPopEase
            )
        )
    }
    LaunchedEffect(Unit) {
        if (settled) return@LaunchedEffect
        delay(OnboardingMotion.BADGE_POP_DELAY_MS.toLong())
        badgePop.animateTo(
            1f,
            tween(OnboardingMotion.BADGE_POP_MS, easing = OnboardingMotion.BadgePopEase)
        )
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(150.dp)
            // 收尾时隐藏：根层遮罩里有一份同一位置的图标在放大，这里不先隐藏就会同时出现两个图标。
            .graphicsLayer { alpha = if (hidden) 0f else 1f },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier.graphicsLayer {
                val p = tilePop.value
                alpha = p.coerceIn(0f, 1f)
                val s = 0.72f + 0.28f * p
                scaleX = s
                scaleY = s
            }
        ) {
            AppIcon(
                modifier = Modifier
                    .height(84.dp)
                    // 只有当前页（非离场副本）登记图标坐标，离场页正在整页变换，量到的不是落位矩形。
                    .then(if (settled) Modifier else Modifier.onGloballyPositioned(onIconPlaced)),
                corner = 22.dp
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 6.dp, y = 6.dp)
                    .size(24.dp)
                    .graphicsLayer {
                        val p = badgePop.value
                        alpha = p.coerceIn(0f, 1f)
                        scaleX = p
                        scaleY = p
                    }
                    .background(cs.primary, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = cs.onPrimary,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

@Composable
private fun SummaryCard(
    language: LanguageMode,
    libraryName: String?,
    session: IwaraClientViewModel.SessionState
) {
    val cs = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerHighest)
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            SummaryRow(
                icon = Icons.Filled.Language,
                label = tr("界面语言", "Language"),
                value = languageName(language)
            )
            HorizontalDivider(color = cs.outlineVariant)
            SummaryRow(
                icon = Icons.Filled.Folder,
                label = tr("本地视频文件夹", "Local video folder"),
                value = libraryName ?: tr("未选择，稍后导入", "Not set, import later")
            )
            HorizontalDivider(color = cs.outlineVariant)
            SummaryRow(
                icon = Icons.Filled.Person,
                label = tr("Iwara 账号", "Iwara account"),
                value = if (session.loggedIn) {
                    session.username.ifBlank { tr("已登录", "Signed in") }
                } else {
                    tr("未登录", "Not signed in")
                }
            )
        }
    }
}

@Composable
private fun SummaryRow(icon: ImageVector, label: String, value: String) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = cs.primary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(10.dp))
        MotionText(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
            align = Alignment.CenterStart,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(10.dp))
        MotionText(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = cs.onSurface,
            align = Alignment.CenterEnd
        )
    }
}

@Composable
private fun AdultConfirmCard(
    checked: Boolean,
    onCheckedChange: () -> Unit,
    nudge: Animatable<Float, AnimationVector1D>,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val restBg = cs.surfaceContainerHighest
    val bg by animateColorAsState(
        targetValue = if (checked) lerp(restBg, cs.primary, 0.14f) else restBg,
        animationSpec = tween(200),
        label = "adultBg"
    )
    val checkP by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(260, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)),
        label = "adultCheck"
    )
    val ring = remember { Animatable(0f) }
    var wasChecked by remember { mutableStateOf(checked) }
    LaunchedEffect(checked) {
        if (checked && !wasChecked) {
            ring.snapTo(0f)
            ring.animateTo(1f, tween(460, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)))
        }
        wasChecked = checked
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                // 没勾选就点「开始使用」：卡片四周扩散一次提示环（不抖动）。
                val np = nudge.value
                if (np > 0f && np < 1f) {
                    val spread = 11.dp.toPx() * np
                    drawRoundRect(
                        color = cs.primary.copy(alpha = 0.35f * (1f - np)),
                        topLeft = Offset(-spread, -spread),
                        size = Size(size.width + spread * 2f, size.height + spread * 2f),
                        cornerRadius = CornerRadius(12.dp.toPx() + spread),
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .semantics { toggleableState = ToggleableState(checked) }
            .pressClickable(role = Role.Checkbox, onClick = onCheckedChange)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .drawBehind {
                        // 勾选瞬间一次扩散环
                        val rp = ring.value
                        if (rp > 0f && rp < 1f) {
                            val spread = 10.dp.toPx() * rp
                            drawRoundRect(
                                color = cs.primary.copy(alpha = 0.5f * (1f - rp)),
                                topLeft = Offset(-spread, -spread),
                                size = Size(size.width + spread * 2f, size.height + spread * 2f),
                                cornerRadius = CornerRadius(4.dp.toPx() + spread),
                                style = Stroke(width = 2.dp.toPx())
                            )
                        }
                    }
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (checked) cs.primary else Color.Transparent)
                    .border(2.dp, if (checked) cs.primary else cs.onSurfaceVariant, RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = cs.onPrimary,
                    modifier = Modifier
                        .size(14.dp)
                        .graphicsLayer {
                            alpha = checkP
                            val s = 0.4f + 0.6f * checkP
                            scaleX = s
                            scaleY = s
                        }
                )
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = tr("我已满 18 周岁", "I am 18 or older"),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                )
                Text(
                    text = tr(
                        "应用中可能包含成人内容，仅限成年人使用。",
                        "The app may contain adult content and is for adults only."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
            }
        }
    }
}

/* ============================================================
 * 底部操作栏：文字上一步（宽度动画）+ 实心主按钮（文案流焦 + 图标切换）
 * ============================================================ */

@Composable
private fun OnboardingDock(
    page: Int,
    ctaKind: CtaKind,
    ctaDirection: Int,
    ctaEnabled: Boolean,
    onBack: () -> Unit,
    onCta: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val showBack = page > 0
    val backAlpha by animateFloatAsState(
        targetValue = if (showBack) 1f else 0f,
        animationSpec = tween(200),
        label = "backAlpha"
    )
    val backMax by animateDpAsState(
        targetValue = if (showBack) 140.dp else 0.dp,
        animationSpec = tween(280, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
        label = "backMax"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 22.dp, end = 22.dp, top = 10.dp, bottom = 22.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(backMax)
                .height(48.dp)
                .clip(RoundedCornerShape(24.dp))
                .graphicsLayer {
                    alpha = backAlpha
                    translationX = (-8).dp.toPx() * (1f - backAlpha)
                }
        ) {
            Row(
                modifier = Modifier
                    .widthIn(min = 140.dp)
                    .height(48.dp)
                    .then(if (showBack) Modifier.pressClickable(onClick = onBack) else Modifier)
                    .padding(start = 6.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(2.dp))
                Text(
                    text = tr("上一步", "Back"),
                    color = cs.primary,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }
        Button(
            onClick = onCta,
            // 始终可点：确认页没勾 18+ 时点按在 onCta 里播一次提示环（不提交）；禁用态只用颜色表现。
            enabled = true,
            modifier = Modifier
                .weight(1f)
                .height(48.dp),
            contentPadding = PaddingValues(0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (ctaEnabled) cs.primary else cs.primary.copy(alpha = 0.38f),
                contentColor = if (ctaEnabled) cs.onPrimary else cs.onPrimary.copy(alpha = 0.38f)
            )
        ) {
            MotionText(
                text = when (ctaKind) {
                    CtaKind.NEXT -> tr("下一步", "Next")
                    CtaKind.SKIP -> tr("跳过", "Skip")
                    CtaKind.START -> tr("开始使用", "Get started")
                },
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = LocalContentColor.current,
                animateWidth = true,
                direction = ctaDirection
            )
            Spacer(Modifier.width(8.dp))
            AnimatedContent(
                targetState = ctaKind == CtaKind.START,
                transitionSpec = {
                    (fadeIn(
                        tween(
                            280,
                            easing = CubicBezierEasing(0.2f, 1.1f, 0.3f, 1f)
                        )
                    ) + scaleIn(
                        initialScale = 0.4f,
                        animationSpec = tween(
                            280,
                            easing = CubicBezierEasing(0.2f, 1.1f, 0.3f, 1f)
                        )
                    )) togetherWith fadeOut(tween(110))
                },
                label = "ctaIcon"
            ) { isStart ->
                Icon(
                    imageVector = if (isStart) {
                        Icons.Filled.PlayArrow
                    } else {
                        Icons.AutoMirrored.Filled.ArrowForward
                    },
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/* ============================================================
 * 文案助手
 * ============================================================ */

/** 语言分段：语言名按当前界面语言显示。 */
private fun languageSegments(): List<PillSegment<LanguageMode>> = listOf(
    PillSegment(LanguageMode.SYSTEM, tr("跟随系统", "System")),
    PillSegment(LanguageMode.ZH, tr("简体中文", "Chinese")),
    PillSegment(LanguageMode.EN, tr("English", "English"))
)

/** 语言在摘要中的显示名，与分段控制保持一致。 */
private fun languageName(mode: LanguageMode): String = when (mode) {
    LanguageMode.SYSTEM -> tr("跟随系统", "System")
    LanguageMode.ZH -> tr("简体中文", "Chinese")
    LanguageMode.EN -> tr("English", "English")
}
