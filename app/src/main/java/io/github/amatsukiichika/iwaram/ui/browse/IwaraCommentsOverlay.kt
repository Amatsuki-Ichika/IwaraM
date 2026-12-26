package io.github.amatsukiichika.iwaram.ui.browse

import io.github.amatsukiichika.iwaram.ui.components.pressClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import io.github.amatsukiichika.iwaram.ui.components.PressIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import io.github.amatsukiichika.iwaram.ui.components.PressTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.amatsukiichika.iwaram.data.IwaraComment
import io.github.amatsukiichika.iwaram.i18n.tr
import io.github.amatsukiichika.iwaram.i18n.trCount
import io.github.amatsukiichika.iwaram.ui.FastScrollbarBasic
import io.github.amatsukiichika.iwaram.ui.components.debugAwareErrorText

/* ---------- 评论覆盖层与面板（原 IwaraOverlays.kt 评论区块） ---------- */
/* ---------- 评论 ---------- */

@Composable
fun CommentsOverlay(
    type: String,
    targetId: String,
    title: String,
    cvm: IwaraClientViewModel,
    actions: IwaraNavActions,
    onClose: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        OverlayTopBar(title = tr("评论 · $title", "Comments · $title"), onBack = onClose)
        // 面板本体与播放页评论 tab 共用（唯一实现）；
        //   键盘只推面板，顶栏不被顶起。
        CommentsPanel(type, targetId, title, cvm, actions, modifier = Modifier.fillMaxSize())
    }
}

/**
 * 评论面板：列表 + 错误/重试 + 回复提示 + 输入行。
 * **独立评论页（图片/帖子/两个动作面板入口）与播放页「评论」tab 的唯一共用实现**，
 * 评论状态按 (type, targetId) 分槽，多个常驻面板互不覆盖。
 * [modifier] 由调用方给尺寸（独立页与播放页 tab 都是 fillMaxSize）。
 */
@Composable
fun CommentsPanel(
    type: String,
    targetId: String,
    title: String,
    cvm: IwaraClientViewModel,
    actions: IwaraNavActions,
    modifier: Modifier = Modifier
) {
    val pageScope = rememberCoroutineScope()
    // 每个面板只读自己目标的状态：多个面板常驻组合时不会互相覆盖列表或发送目标。
    val state = cvm.commentsState(type, targetId)
    val session by cvm.session.collectAsStateWithLifecycle()
    var input by remember { mutableStateOf(TextFieldValue("")) }
    var actionError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(type, targetId) { cvm.openComments(type, targetId, title) }

    // 底部导航条让位 —— 输入行不贴手势条、不被屏幕圆角压住
    // （键盘弹出时 imePadding 照常叠加；播放页评论 tab 与独立页共用本面板）。
    Column(modifier.navigationBarsPadding().imePadding()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
        val commentsListState = rememberLazyListState()
        // 滚到接近底部自动拉下一页（与 InfiniteGrid 同一套判据）：评论状态本身按
        // (type, targetId) 分槽、页码/到底/错误都在里面，这里只负责触发。
        // 没有这段时列表永远停在第一页（PAGE_LIMIT = 32 条），热门作品的旧评论看不到。
        // state 是快照状态；items.size/loading/endReached/error 作为 remember key 驱动重算。
        val shouldLoadMore by remember(state.items.size, state.loading, state.endReached, state.error) {
            derivedStateOf {
                if (state.items.isEmpty() || state.loading || state.endReached || state.error != null) {
                    return@derivedStateOf false
                }
                val info = commentsListState.layoutInfo
                val last = info.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf false
                last >= info.totalItemsCount - 3
            }
        }
        LaunchedEffect(shouldLoadMore) {
            if (shouldLoadMore) cvm.loadMoreComments(type, targetId)
        }
        LazyColumn(
            state = commentsListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.items.isEmpty() && state.loading && state.error == null) {
                // 首屏骨架：12 行同构评论占位（与真实评论列表同为 10dp 行距，替换时不跳位）。
                item(key = "__sk_comments__") {
                    SkeletonShimmerHost(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            repeat(12) { SkeletonCommentRow() }
                        }
                    }
                }
            } else {
                itemsIndexed(state.items, key = { _, comment -> comment.id ?: comment.hashCode().toString() }) { index, comment ->
                    SkeletonRevealItem(key = "comment:${comment.id ?: comment.hashCode()}", row = index) {
                        CommentItem(
                            comment = comment,
                            isMine = comment.user?.id != null && comment.user?.id == session.userId,
                            onProfile = { comment.user?.let { u -> actions.openAccountProfile(u) } },
                            onReply = { cvm.setReplyTo(type, targetId, comment) },
                            onDelete = {
                                comment.id?.let { cid ->
                                    cvm.deleteComment(type, targetId, cid, scope = pageScope) { err -> actionError = err }
                                }
                            },
                            onLoadReplies = { onDone ->
                                cvm.loadReplies(comment, type, targetId, scope = pageScope) { replies, err ->
                                    actionError = err
                                    onDone(replies)
                                }
                            }
                        )
                    }
                }
            }
            if (state.loading && state.items.isNotEmpty()) {
                // 翻页占位：底部追加 3 行同构评论骨架（与真实行同为 10dp 行距，代替转圈）。
                item(key = "__sk_comments_footer__") {
                    SkeletonShimmerHost(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            repeat(3) { SkeletonCommentRow() }
                        }
                    }
                }
            }
            state.error?.let {
                item {
                    Column {
                        Text(
                            debugAwareErrorText(it), // 按 debug 开关取人话/技术串
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                        TextButton(onClick = { cvm.loadMoreComments(type, targetId, force = true) }) { Text(tr("重试", "Retry")) }
                    }
                }
            }
            if (!state.loading && state.items.isEmpty() && state.error == null) {
                item {
                    Text(
                        tr("还没有评论", "No comments yet"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
            }
            // 尾部状态行：手动翻页入口 + 到底提示。出错时不显示（由上面的错误行提供「重试」），
            // 避免失败后自动翻页与错误提示互相覆盖。
            if (state.items.isNotEmpty() && !state.loading && state.error == null) {
                item(key = "__footer__") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), Alignment.Center) {
                        if (state.endReached) {
                            Text(
                                tr("没有更多评论了", "No more comments"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            TextButton(onClick = { cvm.loadMoreComments(type, targetId) }) {
                                Text(tr("加载更多评论", "Load more comments"))
                            }
                        }
                    }
                }
            }
        }
        FastScrollbarBasic(state = commentsListState, modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }

        FeedbackText(actionError)

        // 回复目标提示
        state.replyTo?.let { reply ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.small)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    tr(
                        "回复 ${reply.user?.name ?: reply.user?.username ?: "…"}：${reply.body?.take(30) ?: ""}",
                        "Replying to ${reply.user?.name ?: reply.user?.username ?: "…"}: ${reply.body?.take(30) ?: ""}"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { cvm.setReplyTo(type, targetId, null) }, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = tr("取消回复", "Cancel reply"), modifier = Modifier.size(14.dp))
                }
            }
        }

        // 输入行：对齐全局输入语言 —— 胶囊形输入容器（与搜索条同款：主色 10% 底、
        // 主色光标、onSurfaceVariant 占位）+ 主色圆形发送键（与"关注"按钮同一套主色语言）。
        Row(
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
                    .padding(horizontal = 14.dp)
            ) {
                BasicTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f).padding(vertical = 10.dp),
                    textStyle = TextStyle(
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    decorationBox = { inner ->
                        Box {
                            if (input.text.isEmpty()) {
                                Text(
                                    if (state.replyTo != null) tr("回复…", "Reply…") else tr("发表评论…", "Write a comment…"),
                                    style = TextStyle(
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                )
                            }
                            inner()
                        }
                    }
                )
            }
            Spacer(Modifier.size(8.dp))
            val canSend = input.text.isNotBlank() && !state.sending
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .pressClickable(enabled = canSend) {
                        val text = input.text
                        input = TextFieldValue("")
                        cvm.sendComment(type, targetId, text, scope = pageScope) { err ->
                            if (err != null) {
                                actionError = err
                                input = TextFieldValue(text) // 发送失败，恢复输入
                            }
                        }
                    }
                    .clip(CircleShape)
                    .background(
                        if (canSend) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (state.sending) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = tr("发送", "Send"),
                        modifier = Modifier.size(18.dp),
                        tint = if (canSend) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun CommentItem(
    comment: IwaraComment,
    isMine: Boolean,
    onProfile: () -> Unit,
    onReply: () -> Unit,
    onDelete: () -> Unit,
    onLoadReplies: (onDone: (List<IwaraComment>) -> Unit) -> Unit
) {
    var replies by remember { mutableStateOf<List<IwaraComment>?>(null) }
    var loadingReplies by remember { mutableStateOf(false) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.pressClickable(onClick = onProfile)) {
                Avatar(comment.user, 28)
                Spacer(Modifier.size(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        comment.user?.name ?: comment.user?.username ?: tr("匿名", "Anonymous"),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    timeAgoLabel(comment.createdAt)?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (isMine) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Filled.Delete, contentDescription = tr("删除", "Delete"), modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Spacer(Modifier.size(6.dp))
            comment.body?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.size(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    tr("回复", "Reply"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.pressClickable(onClick = onReply)
                )
                val n = comment.numReplies ?: 0
                if (n > 0) {
                    Text(
                        if (replies == null) tr("查看 $n 条回复", "View $n " + trCount(n, "条回复", "reply", "replies")) else tr("收起回复", "Hide replies"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.pressClickable {
                            if (replies != null) {
                                replies = null
                            } else {
                                loadingReplies = true
                                onLoadReplies { list ->
                                    replies = list
                                    loadingReplies = false
                                }
                            }
                        }
                    )
                }
            }
            if (loadingReplies) {
                CircularProgressIndicator(modifier = Modifier.padding(top = 6.dp).size(16.dp), strokeWidth = 2.dp)
            }
            replies?.forEach { reply ->
                Row(Modifier.padding(top = 6.dp).padding(start = 20.dp)) {
                    Avatar(reply.user, 20)
                    Spacer(Modifier.size(6.dp))
                    Column {
                        Text(
                            reply.user?.name ?: reply.user?.username ?: tr("匿名", "Anonymous"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        reply.body?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
    }
}
