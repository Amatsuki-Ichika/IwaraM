package io.github.amatsukiichika.iwaram.ui.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import io.github.amatsukiichika.iwaram.ui.components.PressOutlinedButton as OutlinedButton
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.amatsukiichika.iwaram.data.IwaraImageItem
import io.github.amatsukiichika.iwaram.data.IwaraVideoItem
import io.github.amatsukiichika.iwaram.i18n.tr
import io.github.amatsukiichika.iwaram.ui.components.AppBottomSheet
import io.github.amatsukiichika.iwaram.ui.components.LocalSheetController
import io.github.amatsukiichika.iwaram.ui.components.SheetGroup
import io.github.amatsukiichika.iwaram.ui.components.SheetRow

/* ---------- 动作面板（长按视频/图片） ---------- */

private enum class ActionsMode { MAIN, PICK_PLAYLIST }

@Composable
fun VideoActionsSheet(
    video: IwaraVideoItem,
    cvm: IwaraClientViewModel,
    actions: IwaraNavActions,
    onClose: () -> Unit,
    /** true = 跳过主菜单直达"加入播放列表"（播放页「收藏」按钮 = 网站"添加到"）。 */
    pickPlaylistDirectly: Boolean = false,
    /** 「检查文件完整性」；null = 不显示该行（只有已下载的视频才显示）。 */
    onCheckIntegrity: ((IwaraVideoItem) -> Unit)? = null
) {
    val pageScope = rememberCoroutineScope()
    val session by cvm.session.collectAsStateWithLifecycle()
    val liked = cvm.likeStates[cvm.likeKey("video", video.id ?: "")] ?: (video.liked == true)
    var mode by remember { mutableStateOf(if (pickPlaylistDirectly) ActionsMode.PICK_PLAYLIST else ActionsMode.MAIN) }
    // 直达播放列表模式时预载列表（主菜单路径是点击时才 loadPlaylists）。
    LaunchedEffect(pickPlaylistDirectly) { if (pickPlaylistDirectly) cvm.loadPlaylists() }
    var feedback by remember { mutableStateOf<String?>(null) }

    // 统一悬浮抽屉：标题 = 视频名 + 右上角关闭按钮；动作分组排列，没有副标题小字。
    AppBottomSheet(onDismiss = onClose, title = video.title ?: tr("视频", "Video")) {
        // 完整性检查会拉起居中弹窗：先播完抽屉退场动画再弹窗。
        val sheetController = LocalSheetController.current
        when (mode) {
            ActionsMode.MAIN -> {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .padding(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (feedback != null) {
                        Box(Modifier.padding(horizontal = 12.dp)) { FeedbackText(feedback) }
                    }
                    SheetGroup {
                        SheetRow(
                            icon = if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            title = if (liked) tr("取消收藏", "Unfavorite") else tr("收藏", "Favorite"),
                            trailingText = if (liked) tr("已赞", "Liked") else null,
                            onClick = {
                                val id = video.id ?: return@SheetRow
                                if (!session.loggedIn) {
                                    feedback = tr("请先登录后再收藏", "Sign in to favorite")
                                    return@SheetRow
                                }
                                cvm.toggleLike("video", id, liked, scope = pageScope) { ok, err ->
                                    feedback = when {
                                        ok == true -> tr("已收藏", "Favorited")
                                        ok == false -> tr("已取消收藏", "Unfavorited")
                                        else -> err
                                    }
                                }
                            }
                        )
                        SheetRow(
                            icon = Icons.Filled.Add,
                            title = tr("加入播放列表", "Add to playlist"),
                            showChevron = true,
                            onClick = {
                                if (!session.loggedIn) {
                                    feedback = tr("请先登录后使用播放列表", "Sign in to use playlists")
                                    return@SheetRow
                                }
                                cvm.loadPlaylists()
                                mode = ActionsMode.PICK_PLAYLIST
                            }
                        )
                        SheetRow(
                            icon = Icons.Filled.Download,
                            title = tr("下载", "Download"),
                            onClick = {
                                feedback = tr("已加入下载队列", "Added to the download queue")
                                cvm.downloadVideo(video) { err -> feedback = err }
                            }
                        )
                        // 只有已下载的视频才有本地文件可查；未下载时整行不出现。
                        if (onCheckIntegrity != null && video.id != null && LocalDownloadedIwaraIds.current.contains(video.id)) {
                            val openIntegrity = { onCheckIntegrity.invoke(video) }
                            SheetRow(
                                icon = Icons.Filled.CheckCircle,
                                title = tr("检查文件完整性", "Check file integrity"),
                                showChevron = true,
                                onClick = {
                                    if (sheetController != null) sheetController.closeThen(openIntegrity)
                                    else openIntegrity()
                                }
                            )
                        }
                    }
                    SheetGroup {
                        SheetRow(
                            icon = Icons.Filled.PlayArrow,
                            title = tr("播放", "Play"),
                            showChevron = true,
                            onClick = { actions.playVideo(video) }
                        )
                        SheetRow(
                            icon = Icons.Filled.TextFields,
                            title = tr("评论（${video.numComments ?: 0}）", "Comments (${video.numComments ?: 0})"),
                            showChevron = true,
                            onClick = {
                                video.id?.let { id -> actions.openComments("video", id, video.title ?: tr("视频", "Video")) }
                            }
                        )
                        if (video.user != null) {
                            SheetRow(
                                icon = Icons.Filled.Person,
                                title = tr("作者主页", "Author profile"),
                                showChevron = true,
                                onClick = { video.user?.let { actions.openAccountProfile(it) } }
                            )
                        }
                    }
                }
            }
            ActionsMode.PICK_PLAYLIST -> {
                val playlists by cvm.playlists.collectAsStateWithLifecycle()
                var newTitle by remember { mutableStateOf("") }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = newTitle,
                            onValueChange = { newTitle = it },
                            placeholder = { Text(tr("新播放列表标题", "New playlist title")) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            if (newTitle.isNotBlank()) {
                                cvm.createPlaylist(newTitle, scope = pageScope) { err -> feedback = err ?: tr("已创建", "Created") }
                                newTitle = ""
                            }
                        }) { Text(tr("创建", "Create")) }
                    }
                    Box(Modifier.padding(horizontal = 4.dp)) { FeedbackText(feedback) }
                    LazyRow(
                        contentPadding = PaddingValues(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(playlists.items, key = { it.id ?: "" }) { pl ->
                            OutlinedButton(onClick = {
                                val pid = pl.id ?: return@OutlinedButton
                                val vid = video.id ?: return@OutlinedButton
                                cvm.addToPlaylist(pid, vid, scope = pageScope) { err ->
                                    feedback = if (err == null) tr("已加入「${pl.title}」", "Added to ${pl.title}") else err
                                }
                            }) { Text(pl.title ?: tr("未命名", "Untitled")) }
                        }
                    }
                    if (playlists.loading) {
                        Box(Modifier.fillMaxWidth().padding(12.dp), Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        }
                    }
                    if (playlists.loaded && playlists.items.isEmpty()) {
                        Text(
                            tr("还没有播放列表，先在上面创建一个吧", "No playlists yet — create one above"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                    TextButton(
                        onClick = { mode = ActionsMode.MAIN },
                        modifier = Modifier.padding(top = 8.dp)
                    ) { Text(tr("返回", "Back")) }
                }
            }
        }
    }
}

@Composable
fun ImageActionsSheet(image: IwaraImageItem, cvm: IwaraClientViewModel, actions: IwaraNavActions, onClose: () -> Unit) {
    val pageScope = rememberCoroutineScope()
    val session by cvm.session.collectAsStateWithLifecycle()
    val liked = cvm.likeStates[cvm.likeKey("image", image.id ?: "")] ?: (image.liked == true)
    var feedback by remember { mutableStateOf<String?>(null) }

    // 同视频动作面板 —— 统一悬浮抽屉（标题 = 图片名 + 右上角关闭按钮）。
    AppBottomSheet(onDismiss = onClose, title = image.title ?: tr("图片", "Image")) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (feedback != null) {
                Box(Modifier.padding(horizontal = 12.dp)) { FeedbackText(feedback) }
            }
            SheetGroup {
                SheetRow(
                    icon = if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    title = if (liked) tr("取消收藏", "Unfavorite") else tr("收藏", "Favorite"),
                    trailingText = if (liked) tr("已赞", "Liked") else null,
                    onClick = {
                        val id = image.id ?: return@SheetRow
                        if (!session.loggedIn) {
                            feedback = tr("请先登录后再收藏", "Sign in to favorite")
                            return@SheetRow
                        }
                        cvm.toggleLike("image", id, liked, scope = pageScope) { ok, err ->
                            feedback = when {
                                ok == true -> tr("已收藏", "Favorited")
                                ok == false -> tr("已取消收藏", "Unfavorited")
                                else -> err
                            }
                        }
                    }
                )
                SheetRow(
                    icon = Icons.Filled.TextFields,
                    title = tr("评论（${image.numComments ?: 0}）", "Comments (${image.numComments ?: 0})"),
                    showChevron = true,
                    onClick = {
                        image.id?.let { id -> actions.openComments("image", id, image.title ?: tr("图片", "Image")) }
                    }
                )
                if (image.user != null) {
                    SheetRow(
                        icon = Icons.Filled.Person,
                        title = tr("作者主页", "Author profile"),
                        showChevron = true,
                        onClick = { image.user?.let { actions.openAccountProfile(it) } }
                    )
                }
            }
        }
    }
}
