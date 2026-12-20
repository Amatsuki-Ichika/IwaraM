package io.github.amatsukiichika.iwaram.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.amatsukiichika.iwaram.LocalAppRepository
import io.github.amatsukiichika.iwaram.data.PLAYER_SIDE_INSET_MAX_DP
import io.github.amatsukiichika.iwaram.i18n.LanguageMode
import io.github.amatsukiichika.iwaram.i18n.tr
import io.github.amatsukiichika.iwaram.ui.components.AnchorMenu
import io.github.amatsukiichika.iwaram.ui.components.AnchorMenuItem
import io.github.amatsukiichika.iwaram.ui.components.AppEntryCard
import io.github.amatsukiichika.iwaram.ui.components.AppSlider
import io.github.amatsukiichika.iwaram.ui.components.GlassMode
import io.github.amatsukiichika.iwaram.ui.components.PillSegment
import io.github.amatsukiichika.iwaram.ui.components.PillSelector
import io.github.amatsukiichika.iwaram.ui.theme.THEME_COLOR_OPTIONS
import io.github.amatsukiichika.iwaram.ui.theme.resolveDarkTheme
import kotlin.math.roundToInt

/* ---------- 各分类页内容（原 SettingsScreen.kt 内容区块，一设置项一张 AppEntryCard） ---------- */
private enum class ThemeOption(
    private val labelZh: String,
    private val labelEn: String,
    val value: String
) {
    SYSTEM("跟随系统", "System", "system"),
    LIGHT("浅色", "Light", "light"),
    DARK("深色", "Dark", "dark");

    /** 当前界面语言下的选项名（组合期求值，切语言立即生效）。 */
    val label: String get() = tr(labelZh, labelEn)
}

private enum class OrientationOption(
    private val labelZh: String,
    private val labelEn: String,
    val value: String
) {
    AUTO("自动", "Auto", "auto"),
    SMART("智能识别", "Smart", "smart"),
    LANDSCAPE("横向", "Landscape", "landscape"),
    PORTRAIT("竖向", "Portrait", "portrait");

    /** 当前界面语言下的选项名（组合期求值，切语言立即生效）。 */
    val label: String get() = tr(labelZh, labelEn)
}

/** 在线分辨率选项：值为 API 档位名（Source 精确匹配；数字档缺失时回退最高可用档）。 */
private val QUALITY_OPTIONS = listOf(
    "Source" to "Source",
    "1080p" to "1080",
    "720p" to "720",
    "540p" to "540",
    "480p" to "480",
    "360p" to "360"
)

/**
 * 设置页的集合区块标题（唯一实现）。
 *
 * 用于"同一页里把设置分成几组"（通用页的外观 / 内容分级；播放页的默认 / 超分）——
 * 不占一层页面，只是一个小标题 + 其下卡片。
 */
@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    // 区块标题与卡片组之间 8dp（原 12dp，随设置页整体收紧）。
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp, top = 2.dp)
        )
        content()
    }
}

/* ---------- 各分类页内容（一设置项一张 AppEntryCard） ---------- */

/** 「通用」页 = 原「外观」+「内容分级」合并，页内两个集合区块。 */
@Composable
internal fun GeneralContent(
    vm: VideoViewModel,
    themeMode: String,
    themeColor: String,
    showTags: Boolean,
    defaultR18: Boolean,
    showR18Tag: Boolean,
    hideUnmatched: Boolean,
    language: LanguageMode,
    onLanguageChange: (LanguageMode) -> Unit,
    onInfo: (String, String) -> Unit
) {
    SettingsSection(tr("语言", "Language")) {
        AppEntryCard(title = tr("界面语言", "Interface language")) {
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
    SettingsSection(tr("外观", "Appearance")) {
        AppearanceContent(
            vm = vm,
            themeMode = themeMode,
            themeColor = themeColor,
            showTags = showTags
        )
    }
    SettingsSection(tr("本地库", "Local library")) {
        AppEntryCard(
            title = tr("隐藏未匹配 iwara ID 的视频", "Hide videos without an iwara ID"),
            trailing = { Switch(checked = hideUnmatched, onCheckedChange = vm::setHideUnmatched) }
        )
    }
    SettingsSection(tr("内容分级", "Content rating")) {
        ContentRatingContent(
            vm = vm,
            defaultR18 = defaultR18,
            showR18Tag = showR18Tag,
            onInfo = onInfo
        )
    }
    // 截图保护：状态归 IwaraRepository 的 StateFlow（与「下载自动继续」同一范式），UI 不直接读 prefs。
    val repo = LocalAppRepository.current
    val screenshotProtection by repo.screenshotProtection.collectAsStateWithLifecycle()
    SettingsSection(tr("隐私", "Privacy")) {
        AppEntryCard(
            title = tr("截图保护", "Protect screenshots"),
            subtitle = tr(
                "截屏、录屏与最近任务预览显示为黑屏",
                "Screenshots, recordings and the recent-apps preview are blank"
            ),
            trailing = { Switch(checked = screenshotProtection, onCheckedChange = repo::setScreenshotProtection) }
        )
    }
}

/** 「外观」区块 = 主题与显示 + 半透明材质（材质项已从开发者页移入）。 */
@Composable
private fun AppearanceContent(
    vm: VideoViewModel,
    themeMode: String,
    themeColor: String,
    showTags: Boolean
) {
    // 选项按钮已自明（浅色/深色/跟随系统），不再用副标题复述一遍。
    SettingsChoice(
        title = tr("主题模式", "Theme mode"),
        options = ThemeOption.entries.map { it.label to it.value },
        selected = themeMode,
        onSelect = vm::setThemeMode
    )
    AppEntryCard(
        title = tr("卡片显示标签", "Show tags on cards"),
        trailing = { Switch(checked = showTags, onCheckedChange = vm::setShowTags) }
    )
    // 强调色块本身自明，去掉"应用强调色，全局生效"这类复述。
    AppEntryCard(title = tr("主题色", "Theme color")) {
        // 色块按**解析后的应用主题**取色：强制浅色/深色时不再跟随系统（与 MainActivity 同一判据）。
        val darkTheme = resolveDarkTheme(themeMode, isSystemInDarkTheme())
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            THEME_COLOR_OPTIONS.forEach { opt ->
                val selected = themeColor == opt.value
                val colorName = tr(opt.label, opt.labelEn)
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(if (darkTheme) opt.dark else opt.light)
                        .then(
                            if (selected) Modifier.border(
                                width = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                                shape = CircleShape
                            ) else Modifier
                        )
                        .clickable { vm.setThemeColor(opt.value) }
                        .semantics { contentDescription = colorName },
                    contentAlignment = Alignment.Center
                ) {
                    if (selected) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = tr("已选中", "Selected"),
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
    // ---- 半透明材质（原在开发者页，已移入外观页）----
    // 先选「材质」档位、再调「材质不透明度」：档位决定材质系统开不开，不透明度只在开着时有意义，
    // 从上往下正好是"先定性、后定量"。底栏玻璃 / 所有角标胶囊 / 回顶按钮统一生效
    //（实现在 ui/components/GlassMaterial.kt，一处定义）。
    val glassMode = GlassMode.of(vm.glassModeFlow.collectAsStateWithLifecycle().value)
    // 当前档位由下方按钮高亮表达，副标题不再复述档位名。
    SettingsChoice(
        title = tr("材质", "Material"),
        options = GlassMode.entries.map { tr(it.label, it.labelEn) to it.ordinal },
        selected = glassMode.ordinal,
        onSelect = vm::setGlassMode
    )
    // 滑条右侧有实时百分比显示，副标题不再解释"0% = 完全透明"；作用范围保留列举。
    BarTuningCard(
        title = tr("材质不透明度", "Material opacity"),
        value = vm.glassOpacityFlow.collectAsStateWithLifecycle().value,
        onValueChange = vm::setGlassOpacity
    )
}

@Composable
private fun ContentRatingContent(
    vm: VideoViewModel,
    defaultR18: Boolean,
    showR18Tag: Boolean,
    onInfo: (String, String) -> Unit
) {
    AppEntryCard(
        title = tr("默认 R18", "Default R18"),
        // 开关的唯一效果就是"只显示 R18"，副标题原是标题的同义复述 → 删；
        // info 只留开关之外的行为变化（隐藏筛选/恢复手动筛选）。
        info = tr(
            "只显示 R18 内容，并隐藏分级筛选。",
            "Only R18 content is shown and the rating filter is hidden."
        ),
        onInfo = onInfo,
        trailing = { Switch(checked = defaultR18, onCheckedChange = vm::setDefaultR18) }
    )
    AppEntryCard(
        title = tr("显示 R18 标签", "Show R18 badge"),
        trailing = { Switch(checked = showR18Tag, onCheckedChange = vm::setShowR18Tag) }
    )
}

/** 播放页 = 两个集合区块：「默认」（播放页三项）与「超分」。 */
@Composable
internal fun PlaybackContent(
    vm: VideoViewModel,
    fsOrientation: String,
    qualityPref: String,
    downloadQualityPref: String,
    srEnabled: Boolean,
    srModel: String,
    debugDetails: Boolean,
    onInfo: (String, String) -> Unit,
    onShowModels: () -> Unit
) {
    SettingsSection(tr("默认", "Defaults")) {
        SettingsChoice(
            title = tr("全屏方向", "Fullscreen orientation"),
            options = OrientationOption.entries.map { it.label to it.value },
            selected = fsOrientation,
            onSelect = vm::setFsOrientation
        )
        // 全屏（横屏）控制条左右内缩：适配圆角屏 / 挖孔屏 / 不同系统手势边距。
        val sideInsetDp by vm.playerSideInsetFlow.collectAsStateWithLifecycle()
        BarTuningCard(
            title = tr("横屏控制条边距", "Landscape control margins"),
            subtitle = tr(
                "横屏全屏时按钮与屏幕左右边缘的距离；竖屏固定 16dp。圆角或挖孔屏可调大。",
                "Distance between the controls and the screen edges in landscape fullscreen; portrait stays at 16dp. Increase it on curved or cut-out screens."
            ),
            value = sideInsetDp / PLAYER_SIDE_INSET_MAX_DP,
            onValueChange = { vm.setPlayerSideInset(it * PLAYER_SIDE_INSET_MAX_DP) },
            display = { "${(it * PLAYER_SIDE_INSET_MAX_DP).roundToInt()} dp" }
        )
        SettingsChoice(
            title = tr("在线分辨率", "Online resolution"),
            options = QUALITY_OPTIONS,
            selected = qualityPref,
            onSelect = vm::setQualityPref
        )
        SettingsChoice(
            title = tr("下载分辨率", "Download resolution"),
            options = QUALITY_OPTIONS,
            selected = downloadQualityPref,
            onSelect = vm::setDownloadQualityPref
        )
    }
    // 原「超分」分类整体移入（不再单独占主页一格）。
    SettingsSection(tr("超分", "Super resolution")) {
        SuperResContent(
            vm = vm,
            srEnabled = srEnabled,
            srModel = srModel,
            debugDetails = debugDetails,
            onInfo = onInfo,
            onShowModels = onShowModels
        )
    }
}

@Composable
private fun SuperResContent(
    vm: VideoViewModel,
    srEnabled: Boolean,
    srModel: String,
    debugDetails: Boolean,
    onInfo: (String, String) -> Unit,
    onShowModels: () -> Unit
) {
    AppEntryCard(
        title = tr("默认启用超分", "Enable super resolution by default"),
        info = tr(
            "播放页打开时的默认状态；播放中可随时在超分菜单临时切换，不影响此默认值。",
            "Initial state when the player opens; you can switch it at any time in the super resolution menu without changing this default."
        ),
        onInfo = onInfo,
        trailing = { Switch(checked = srEnabled, onCheckedChange = vm::setSrEnabled) }
    )
    // 把每个方案的适用场景收进弹窗，菜单/chip 上只放模型名。
    //   ⓘ 是弹窗唯一入口，info 保留作引导；"按模型名选择"与 chip 自明 → 删。
    SettingsChoice(
        title = tr("超分方案", "Super resolution model"),
        info = tr("查看各方案的适用场景", "See when each model works best"),
        onInfo = { _, _ -> onShowModels() },
        options = SuperRes.modelsFor(debugDetails).map { SuperRes.label(it) to it },
        selected = srModel,
        onSelect = vm::setSrModel
    )
}

@Composable
internal fun StorageContent(
    vm: VideoViewModel,
    rootName: String,
    downloadRootName: String,
    onPickFolder: () -> Unit,
    onPickDownloadFolder: () -> Unit
) {
    // 下载自动继续：状态归 IwaraRepository 的 StateFlow 所有（同一份真源，不新造全局）。
    // 屏幕经 LocalAppRepository 取它——与 PlayerScreen、下载列表一致，不绕过仓库。
    // 注：SettingsCategoryPage 目前不往 StorageContent 传仓库/回调，用组合局部变量可避免
    //   改动它（本任务只允许改本文件与 IwaraSecondaryFeeds.kt）。
    val repo = LocalAppRepository.current
    val autoResumeDownloads by repo.autoResumeDownloads.collectAsStateWithLifecycle()
    AppEntryCard(
        title = tr("视频根目录（含子文件夹）", "Video root folder (includes subfolders)")
    ) {
        Text(
            text = rootName.ifBlank { tr("未设置", "Not set") },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onPickFolder) {
            Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(4.dp))
            Text(tr("重新选择文件夹", "Choose folder again"))
        }
    }
    AppEntryCard(
        title = tr("下载目录", "Download folder")
    ) {
        Text(
            text = downloadRootName.ifBlank { tr("默认（本地库文件夹）", "Default (library folder)") },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onPickDownloadFolder) {
                Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(4.dp))
                Text(tr("选择文件夹", "Choose folder"))
            }
            if (downloadRootName.isNotBlank()) {
                TextButton(onClick = { vm.setDownloadRoot(null) }) {
                    Text(tr("恢复默认", "Reset to default"))
                }
            }
        }
    }
    // 总开关：关掉后打开 App 不自动续跑排队/进行中的下载（暂停中的从不自动开始）。
    AppEntryCard(
        title = tr("下载自动继续（不含暂停）", "Auto-resume downloads (not paused)"),
        trailing = {
            Switch(checked = autoResumeDownloads, onCheckedChange = repo::setAutoResumeDownloads)
        }
    )
}

@Composable
internal fun DeveloperContent(
    vm: VideoViewModel,
    debugDetails: Boolean,
    onOpenDiagnostics: () -> Unit
) {
    // 它是总门控：页里除它以外的所有内容都只在开启后渲染（见下面的 if）。
    AppEntryCard(
        title = tr("开发者模式", "Developer mode"),
        trailing = { Switch(checked = debugDetails, onCheckedChange = vm::setDebugDetails) }
    )
    if (!debugDetails) return
    // 诊断入口：诊断日志常开记录，让任何页面复现的问题都能就地回看。
    AppEntryCard(
        title = tr("运行状态 / 日志", "Status / logs"),
        onClick = onOpenDiagnostics
    )

}


/** 材质/调参滑条行（语义 = 0 完全透明 / 100 完全不透明），拖动即生效。
 *  [display] 让显示文案可自定义 —— 有些量的单位不是百分比（如 dp）。 */
@Composable
private fun BarTuningCard(
    title: String,
    subtitle: String? = null,
    value: Float,
    onValueChange: (Float) -> Unit,
    display: (Float) -> String = { "${(it * 100).roundToInt()}%" }
) {
    AppEntryCard(
        title = title,
        subtitle = subtitle
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AppSlider(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f)
            )
            Text(
                display(value),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.width(52.dp)
            )
        }
    }
}

@Composable
internal fun AboutContent(onShowOnboarding: () -> Unit = {}) {
    // 版本号与更新入口由 UpdateContent（同一分类下的更新卡片）展示，这里不重复。
    AppEntryCard(
        title = tr("再次查看首次引导", "Show the first-run guide again"),
        onClick = onShowOnboarding
    )
}

/* ---------- 行组件 ---------- */

/**
 * 设置页选项控件的唯一分流：≤4 个选项用等距分段按钮，>4 个用下拉浮层。
 * 阈值规则是纯函数（[useSegmentedOptions]），单测见 SettingsOptionControlsTest。
 */
@Composable
private fun <T> SettingsChoice(
    title: String,
    options: List<Pair<String, T>>,
    selected: T,
    onSelect: (T) -> Unit,
    subtitle: String? = null,
    info: String? = null,
    onInfo: (String, String) -> Unit = { _, _ -> }
) {
    if (useSegmentedOptions(options.size)) {
        AppEntryCard(title = title, subtitle = subtitle, info = info, onInfo = onInfo) {
            PillSelector(
                segments = options.map { PillSegment(it.second, it.first) },
                selected = selected,
                onSelect = onSelect,
                modifier = Modifier.fillMaxWidth(),
                evenWeight = true,
                segmentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
            )
        }
    } else {
        SettingsDropdown(
            title = title,
            subtitle = subtitle,
            info = info,
            onInfo = onInfo,
            options = options,
            selected = selected,
            onSelect = onSelect
        )
    }
}

/** 选项数 ≤4 用等距按钮（4 个也算按钮）；5 个起收进下拉。 */
internal fun useSegmentedOptions(count: Int): Boolean = count in 2..4

/**
 * 下拉项和开关行同构：左侧标题（可带 ⓘ）不可点，右侧当前值 + 展开箭头才是触发区。
 * 菜单从这一小块文字/箭头的矩形长出来，不再从整行或一个圆开始。
 */
@Composable
private fun <T> SettingsDropdown(
    title: String,
    subtitle: String?,
    info: String?,
    onInfo: (String, String) -> Unit,
    options: List<Pair<String, T>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var anchor by remember { mutableStateOf(IntRect.Zero) }
    var triggerVisible by remember { mutableStateOf(true) }
    val noRipple = remember { MutableInteractionSource() }
    val currentLabel = options.firstOrNull { it.second == selected }?.first ?: selected.toString()
    val triggerBody: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // 值最多 120dp，把宽度留给标题：窄屏英文长标题宁可换行，也不被挤成一词一行。
            Text(
                currentLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 120.dp)
            )
            Spacer(Modifier.size(4.dp))
            Icon(
                Icons.Filled.ArrowDropDown,
                contentDescription = tr("展开选项", "Show options"),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    AppEntryCard(
        title = title,
        subtitle = subtitle,
        info = info,
        onInfo = onInfo,
        trailing = {
            Box(
                Modifier
                    .onGloballyPositioned { coords ->
                        val position = coords.positionInWindow()
                        val x = position.x.roundToInt()
                        val y = position.y.roundToInt()
                        anchor = IntRect(x, y, x + coords.size.width, y + coords.size.height)
                    }
                    .clickable(
                        interactionSource = noRipple,
                        indication = null
                    ) { expanded = true }
                    .alpha(if (triggerVisible) 1f else 0f)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                triggerBody()
                AnchorMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    anchor = anchor,
                    onTriggerVisibleChange = { triggerVisible = it },
                    triggerContent = {
                        Box(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                            triggerBody()
                        }
                    }
                ) {
                    options.forEach { (label, value) ->
                        AnchorMenuItem(
                            text = label,
                            selected = value == selected,
                            onClick = {
                                expanded = false
                                onSelect(value)
                            }
                        )
                    }
                }
            }
        }
    )
}


/** 界面语言分段：语言名按当前界面语言显示。 */
private fun languageSegments(): List<PillSegment<LanguageMode>> = listOf(
    PillSegment(LanguageMode.SYSTEM, tr("跟随系统", "System")),
    PillSegment(LanguageMode.ZH, tr("简体中文", "Chinese")),
    PillSegment(LanguageMode.EN, tr("English", "English"))
)
