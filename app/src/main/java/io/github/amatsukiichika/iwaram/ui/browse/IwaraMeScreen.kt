package io.github.amatsukiichika.iwaram.ui.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import io.github.amatsukiichika.iwaram.ui.components.TOP_BAR_CONTENT_HEIGHT
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import io.github.amatsukiichika.iwaram.ui.components.PressIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.amatsukiichika.iwaram.i18n.tr
import io.github.amatsukiichika.iwaram.ui.FastScrollbarBasic
import io.github.amatsukiichika.iwaram.ui.components.AppDialog
import io.github.amatsukiichika.iwaram.ui.components.AppEntryCard
import io.github.amatsukiichika.iwaram.ui.components.AvatarImage
import io.github.amatsukiichika.iwaram.ui.components.IwaraLoginForm
import io.github.amatsukiichika.iwaram.ui.components.IwaraLoginHero
import io.github.amatsukiichika.iwaram.ui.components.ReportMainContentScrollActivity

/** 底栏「我的」tab：登录 / 个人信息 / 播放列表 / 关注列表。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IwaraMeScreen(
    cvm: IwaraClientViewModel,
    actions: IwaraNavActions,
    /** 悬浮玻璃底栏高度 → 列表底部 contentPadding（内容穿到栏后，不露白块）。 */
    bottomPadding: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp(0f)
) {
    val session by cvm.session.collectAsStateWithLifecycle()
    // 顶栏已提升到 MainActivity（固定不随页面滑动），这里只负责内容。
    // App 顶栏现在是**覆盖层**、内容从它底下穿过 ⇒ 本页整块往下让出它的高度。
    Box(Modifier.fillMaxSize().padding(top = TOP_BAR_CONTENT_HEIGHT)) {
        when {
            // 有登录态（含离线缓存会话）直接渲染面板：不再被 checking 转圈挡住，
            // 关注等数据由卡片内/二级页懒加载（离线可看）。
            session.loggedIn -> LoggedInPanel(cvm, actions, session, bottomPadding)
            session.checking -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            else -> LoginForm(cvm, actions)
        }
    }
}

@Composable
private fun LoginForm(cvm: IwaraClientViewModel, actions: IwaraNavActions) {
    val session by cvm.session.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()
    // 滚动期间停录宿主的整屏背景（我的页在主内容录制子树里）。
    ReportMainContentScrollActivity { scrollState.isScrollInProgress }

    // imePadding：adjustNothing 下窗口不再随键盘压缩，靠 inset 让输入框浮在键盘上方。
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(scrollState)
            .imePadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        IwaraLoginHero(signedIn = false, avatarUrl = null, username = "")
        Spacer(Modifier.size(6.dp))
        Text(
            tr("登录 Iwara 账号", "Sign in to Iwara"),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center
        )
        Text(
            tr("登录后可订阅、收藏、点赞与评论。", "Subscribe, favorite, like and comment."),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp)
        )
        IwaraLoginForm(
            busy = session.busy,
            message = session.message,
            onSubmit = cvm::login,
            modifier = Modifier.padding(top = 18.dp)
        )
        Spacer(Modifier.size(20.dp))
        SettingsEntryRow(actions)
        Spacer(Modifier.size(24.dp))
    }
}

/**
 * 「设置」入口行：与收藏/播放列表入口同款卡片样式。
 * 卡片本体为公共组件 [AppEntryCard]（设置页一、三级同款）。
 */
@Composable
private fun SettingsEntryRow(actions: IwaraNavActions) {
    AppEntryCard(title = tr("设置", "Settings"), icon = Icons.Filled.Settings, onClick = { actions.openSettings() })
}

/**
 * 「我的」页已登录面板：个人资料卡 + 各入口。
 *
 * 退出登录收在头像那一行的最右边，只显示一个退出图标（破坏性操作不再占一整行）；
 * 点击先弹二次确认，确认后才真正退出。
 */
@Composable
private fun LoggedInPanel(
    cvm: IwaraClientViewModel,
    actions: IwaraNavActions,
    session: IwaraClientViewModel.SessionState,
    bottomPadding: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp(0f)
) {
    LaunchedEffect(Unit) {
        // 每次进入都尝试刷新资料（头像 URL 持久化在 prefs、启动已恢复；
        // 这里再拉一次 /user 保证头像/昵称与站点同步 —— 失败静默，离线沿用上次缓存）。
        cvm.refreshMe()
    }

    Box(Modifier.fillMaxSize()) {
    val meListState = rememberLazyListState()
    // 退出登录二次确认弹窗：只在点确认后才真正退出。
    var showLogoutConfirm by remember { mutableStateOf(false) }
    // 拖动滚动条不置 isScrollInProgress：单独记一份并进上报判据（与本地库页同一范式）。
    var scrollbarDragging by remember { mutableStateOf(false) }
    // 滚动期间停录宿主的整屏背景（我的页在主内容录制子树里）。
    ReportMainContentScrollActivity { meListState.isScrollInProgress || scrollbarDragging }
    LazyColumn(
        state = meListState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp + bottomPadding
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 个人信息卡片：身份信息 + 头像行最右侧的退出登录图标（点击弹二次确认）。
        item {
            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 头像统一走 [AvatarImage] —— 有头像显示真实头像，
                    // 无头像/离线显示打包的 iwara 默认头像。
                    AvatarImage(
                        url = session.avatarUrl,
                        size = 56.dp,
                        contentDescription = session.username
                    )
                    Spacer(Modifier.size(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(session.username.ifBlank { tr("已登录", "Signed in") }, style = MaterialTheme.typography.titleMedium)
                        Text(
                            tr("已登录 Iwara 账号", "Signed in to Iwara"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { showLogoutConfirm = true }) {
                        Icon(
                            Icons.AutoMirrored.Filled.Logout,
                            contentDescription = tr("退出登录", "Sign out"),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        // 账号操作入口：独立卡片，与「设置」同款；观看历史提到最前。
        item { AppEntryCard(title = tr("观看历史", "Watch history"), icon = Icons.Filled.History, onClick = { actions.openWatchHistory() }) }
        item { AppEntryCard(title = tr("我的关注", "Following"), icon = Icons.Filled.Group, onClick = { actions.openFollowing() }) }
        item { AppEntryCard(title = tr("我的收藏", "Favorites"), icon = Icons.Filled.Star, onClick = { actions.openFavorites() }) }
        item { AppEntryCard(title = tr("我的播放列表", "My playlists"), icon = Icons.Filled.VideoLibrary, onClick = { actions.openPlaylists() }) }
        item { AppEntryCard(title = tr("下载列表", "Downloads"), icon = Icons.Filled.Download, onClick = { actions.openDownloads() }) }

        // 设置入口（从顶栏齿轮移到这里，置于页面最底部）
        item {
            SettingsEntryRow(actions)
        }
    }
    // 右缘对齐（与其他页面一致）：不写 .align 会落进 Box 的 TopStart，轨道画在左边缘并抢走那里的拖动。
    FastScrollbarBasic(
        state = meListState,
        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
        onDraggingChange = { scrollbarDragging = it }
    )
    if (showLogoutConfirm) {
        // 统一居中弹窗：图标 + 标题同行，标题即说明，确认按钮危险色浅底胶囊。
        AppDialog(
            visible = true,
            onDismiss = { showLogoutConfirm = false },
            title = tr("退出登录？", "Sign out?"),
            icon = Icons.AutoMirrored.Filled.Logout,
            iconTint = MaterialTheme.colorScheme.error,
            confirmText = tr("退出登录", "Sign out"),
            confirmDestructive = true,
            onConfirm = {
                showLogoutConfirm = false
                cvm.logout()
            },
            dismissText = tr("取消", "Cancel")
        )
    }
    }
}
