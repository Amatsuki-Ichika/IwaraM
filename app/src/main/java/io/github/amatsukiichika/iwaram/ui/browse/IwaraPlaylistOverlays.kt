package io.github.amatsukiichika.iwaram.ui.browse

import io.github.amatsukiichika.iwaram.ui.components.pressClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import io.github.amatsukiichika.iwaram.ui.components.PressIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import io.github.amatsukiichika.iwaram.ui.components.PressTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.amatsukiichika.iwaram.data.GlobalFilterHolder
import io.github.amatsukiichika.iwaram.data.IwaraPlaylist
import io.github.amatsukiichika.iwaram.data.filterBy
import io.github.amatsukiichika.iwaram.data.videoKeys
import io.github.amatsukiichika.iwaram.i18n.tr
import io.github.amatsukiichika.iwaram.i18n.trCount
import io.github.amatsukiichika.iwaram.ui.FastScrollbarBasic
import io.github.amatsukiichika.iwaram.ui.components.AppDialog
import io.github.amatsukiichika.iwaram.ui.components.ScrollToTopButton
import io.github.amatsukiichika.iwaram.ui.components.animateScrollToTop
import io.github.amatsukiichika.iwaram.ui.components.scrollToTopBottomPadding
import io.github.amatsukiichika.iwaram.ui.components.scrollToTopBottomPaddingOverlaid
import io.github.amatsukiichika.iwaram.ui.components.debugAwareErrorText
import io.github.amatsukiichika.iwaram.ui.components.glassScrollBackdropSource
import io.github.amatsukiichika.iwaram.ui.components.rememberGlassScrollBackdrop
import kotlinx.coroutines.launch

/* ---------- 播放列表覆盖层与详情（原 IwaraOverlays.kt 播放列表区块） ---------- */
/** 播放列表覆盖层（从「我的」页进入）：顶栏带新建，整卡点击进详情。 */
@Composable
fun PlaylistsOverlay(cvm: IwaraClientViewModel, actions: IwaraNavActions, onClose: () -> Unit) {
    val pageScope = rememberCoroutineScope()
    val playlists by cvm.playlists.collectAsStateWithLifecycle()
    var showCreateDialog by remember { mutableStateOf(false) }
    // 新建失败的原因：对话框保持打开并就地显示，用户可改名重试。
    var createError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { cvm.loadPlaylists(force = !playlists.loaded) }

    Column(Modifier.fillMaxSize()) {
        OverlayTopBar(
            title = tr("我的播放列表", "My playlists"),
            onBack = onClose,
            trailing = {
                IconButton(onClick = {
                    createError = null
                    showCreateDialog = true
                }) {
                    Icon(Icons.Filled.Add, contentDescription = tr("新建播放列表", "New playlist"))
                }
            }
        )
        if (playlists.loading && playlists.items.isEmpty()) {
            // 首屏骨架：12 行同构播放列表占位（铺满整屏并多出一截，不再显示居中转圈）。
            SkeletonColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                spacing = 10.dp
            ) { repeat(12) { SkeletonPlaylistRow() } }
        }
        playlists.error?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = if (it.contains("缓存") || it.contains("cached content", true)) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                else MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }
        if (playlists.loaded && playlists.items.isEmpty() && !playlists.loading) {
            Text(
                tr("还没有播放列表", "No playlists yet"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )
        }
        if (!(playlists.loading && playlists.items.isEmpty())) {
        LazyColumn(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(playlists.items, key = { _, pl -> pl.id ?: pl.title ?: "" }) { index, pl ->
                SkeletonRevealItem(key = "playlist:${pl.id ?: pl.title}", row = index) {
                Card(
                    Modifier
                        .fillMaxWidth()
                        .pressClickable {
                            pl.id?.let { id -> actions.openPlaylist(id, pl.title ?: tr("播放列表", "Playlist")) }
                        }
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(pl.title ?: tr("（未命名）", "(untitled)"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${pl.numVideos ?: 0} " + trCount(pl.numVideos ?: 0, "个视频", "video", "videos"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                }
            }
        }
        }
    }

    if (showCreateDialog) {
        CreatePlaylistDialog(
            error = createError,
            onDismiss = { showCreateDialog = false },
            onCreate = { title ->
                // 只有成功才关闭对话框：失败留在原地显示原因，用户可以改名重试。
                // 旧实现无论成败都关门，失败看起来与成功一样。
                cvm.createPlaylist(title, scope = pageScope) { err ->
                    createError = err
                    if (err == null) showCreateDialog = false
                }
            }
        )
    }
}

@Composable
private fun CreatePlaylistDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit, error: String? = null) {
    var title by remember { mutableStateOf("") }
    AppDialog(
        visible = true,
        onDismiss = onDismiss,
        title = tr("新建播放列表", "New playlist"),
        icon = Icons.Filled.Add,
        confirmText = tr("创建", "Create"),
        onConfirm = { if (title.isNotBlank()) onCreate(title) },
        dismissText = tr("取消", "Cancel"),
        content = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(tr("标题", "Title")) },
                    singleLine = true
                )
                FeedbackText(error)
            }
        }
    )
}

/* ---------- 播放列表详情 ---------- */

@Composable
fun PlaylistDetailOverlay(
    playlistId: String,
    title: String,
    cvm: IwaraClientViewModel,
    actions: IwaraNavActions,
    onClose: () -> Unit
) {
    val pageScope = rememberCoroutineScope()
    var playlist by remember { mutableStateOf<IwaraPlaylist?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(playlistId) {
        cvm.loadPlaylistDetail(playlistId, scope = pageScope) { p, err ->
            playlist = p
            error = err
        }
    }

    Column(Modifier.fillMaxSize()) {
        OverlayTopBar(
            title = title,
            onBack = onClose,
            trailing = {
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Filled.Delete, contentDescription = tr("删除播放列表", "Delete playlist"), tint = MaterialTheme.colorScheme.error)
                }
            }
        )
        error?.let {
            Text(
                debugAwareErrorText(it), // 按 debug 开关取人话/技术串
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(16.dp)
            )
        }
        val contents = playlist?.contents?.results.orEmpty()
        // 全局筛选器：播放列表内容也是"作品列表"，同样要过最后一道。
        //   空判断分两种：列表本身为空 / 被筛选器筛空（后者要把话说清楚，否则像 bug）。
        // 列表消费端订阅防抖视图。
        val filter by GlobalFilterHolder.listState.collectAsStateWithLifecycle()
        val shown = remember(contents, filter) { contents.filterBy(filter, ::videoKeys) }
        if (playlist != null && shown.isEmpty()) {
            Text(
                if (contents.isNotEmpty()) tr("筛选后没有符合的内容（已隐藏 ${contents.size} 项）", "No content matches the filters (${contents.size} hidden)")
                else tr("播放列表为空或暂无法获取", "The playlist is empty or temporarily unavailable"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
        val detailListState = rememberLazyListState()
        val detailScope = rememberCoroutineScope()
        // 滚动期可冻结的内容级源：拖动时停录（长列表掉帧大头），回顶按钮采样上一帧。
        val scrollBackdrop = rememberGlassScrollBackdrop()
        // 拖滚动条不走手势滚动（走 requestScrollToItem），**不会**置 isScrollInProgress ⇒ 单独记「scrub 中」并入冻结判据。
        var scrollbarDragging by remember { mutableStateOf(false) }
        if (playlist == null && error == null) {
            // 首屏骨架：播放列表详情加载中铺 4 张同构视频卡占位。
            SkeletonColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                spacing = 10.dp
            ) { repeat(4) { SkeletonVideoCard() } }
        } else {
        LazyColumn(
            state = detailListState,
            modifier = Modifier.fillMaxSize().glassScrollBackdropSource(scrollBackdrop) { detailListState.isScrollInProgress || scrollbarDragging },
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(shown, key = { _, video -> video.id ?: video.hashCode().toString() }) { index, video ->
                SkeletonRevealItem(key = "playlistDetail:${video.id ?: video.hashCode()}", row = index) {
                VideoCardOnline(
                    video = video,
                    onClick = { actions.playVideo(video) },
                    onLongClick = {
                        // 长按 = 从列表移除
                        video.id?.let { vid ->
                            cvm.removeFromPlaylist(playlistId, vid, scope = pageScope) { err ->
                                if (err == null) {
                                    cvm.loadPlaylistDetail(playlistId, scope = pageScope) { p, e ->
                                        playlist = p
                                        error = e
                                    }
                                }
                            }
                        }
                    },
                    onTagClick = { actions.openTagVideos(it, true) }
                )
                }
            }
        }
        }
        FastScrollbarBasic(
            state = detailListState,
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
            onDraggingChange = { scrollbarDragging = it }
        )
        // 统一落点：与主页底栏同高（底栏块高 + 手势条 + 13dp），不再贴屏幕底。
        ScrollToTopButton(
            visible = detailListState.firstVisibleItemIndex > 2,
            onClick = { detailScope.launch { detailListState.animateScrollToTop() } },
            bottomPadding = scrollToTopBottomPaddingOverlaid(),
            endPadding = 24.dp,
            backdrop = scrollBackdrop
        )
        }
    }

    if (confirmDelete) {
        // 统一居中弹窗：标题写出被删除的对象，不再另起正文行。
        AppDialog(
            visible = true,
            onDismiss = { confirmDelete = false },
            title = tr("删除播放列表「$title」？", "Delete playlist “$title”?"),
            icon = Icons.Filled.Delete,
            iconTint = MaterialTheme.colorScheme.error,
            confirmText = tr("删除", "Delete"),
            confirmDestructive = true,
            onConfirm = {
                confirmDelete = false
                // 只有删除成功才返回：失败留在详情页显示原因。
                // 旧实现无论成败都返回，列表里播放列表还在，看起来像 UI 没刷新。
                cvm.deletePlaylist(playlistId, scope = pageScope) { err ->
                    error = err
                    if (err == null) onClose()
                }
            },
            dismissText = tr("取消", "Cancel")
        )
    }
}
