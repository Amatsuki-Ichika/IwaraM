package io.github.amatsukiichika.iwaram.ui.browse

import io.github.amatsukiichika.iwaram.ui.components.pressCombinedClickable
import io.github.amatsukiichika.iwaram.ui.components.pressClickable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import io.github.amatsukiichika.iwaram.data.IwaraAccount
import io.github.amatsukiichika.iwaram.data.IwaraClient
import io.github.amatsukiichika.iwaram.data.IwaraImageItem
import io.github.amatsukiichika.iwaram.data.IwaraPostItem
import io.github.amatsukiichika.iwaram.data.IwaraVideoItem
import io.github.amatsukiichika.iwaram.data.isEmbeddedVideo
import io.github.amatsukiichika.iwaram.data.looksBlockedPrivate
import io.github.amatsukiichika.iwaram.data.parseIwaraDate
import io.github.amatsukiichika.iwaram.i18n.tr
import io.github.amatsukiichika.iwaram.i18n.trCount
import io.github.amatsukiichika.iwaram.ui.VideoCardContent
import io.github.amatsukiichika.iwaram.ui.VideoCardModel
import io.github.amatsukiichika.iwaram.ui.components.CardDateLabel
import io.github.amatsukiichika.iwaram.ui.embeddedThumbnailUrl
import io.github.amatsukiichika.iwaram.ui.normalizeCardText

/** 在线视频卡片的标准接线（各信息流共用）：点击播放、长按动作面板、点作者就地筛选、点 tag 就地筛选。 */
@Composable
fun OnlineVideoCard(video: IwaraVideoItem, actions: IwaraNavActions) {
    VideoCardOnline(
        video = video,
        onClick = { actions.playVideo(video) },
        onLongClick = { actions.openVideoActions(video) },
        onAuthorClick = { video.user?.let { u -> actions.openAccountProfile(u) } },
        onTagClick = { actions.openTagVideos(it, true) }
    )
}

/** 未登录占位（订阅/收藏/互动等功能）。 */
@Composable
fun LoginRequiredPanel(hint: String) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.Filled.Person,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp)
        )
        Spacer(Modifier.size(12.dp))
        Text(hint, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            tr("请先在「我的」页登录", "Sign in on the Me tab first"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/* ---------- 卡片 ---------- */

/**
 * 在线视频卡片：把 [IwaraVideoItem] 映射成 [VideoCardModel] 后交给 **同一个** [VideoCardContent] 渲染。
 *
 * 与本地卡片的差别只剩两处，都是**数据**层面的：
 * 1. 缩略图走 iwara 封面 URL；
 * 2. **显示**左上角「本地」标志 —— 当本地库已有该 iwaraId 时（判据 [LocalDownloadedIwaraIds]）。
 */
@Composable
fun VideoCardOnline(
    video: IwaraVideoItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onAuthorClick: () -> Unit = {},
    onTagClick: (String) -> Unit = {},
    showTags: Boolean = true
) {
    val downloaded = video.id != null && LocalDownloadedIwaraIds.current.contains(video.id)
    // 私密视频加载时立即判定：本人/好友可播 → 不提示；非好友 → 锁标。
    // 好友列表尚未打底时只采信"确认被拒 / 数据表明无封面无播放源"，避免误报。
    val privateBlocked = privateAccessBlocked(
        isPrivate = video.private == true,
        authorId = video.user?.id,
        confirmedBlocked = video.id?.let { LocalBlockedPrivateVideoIds.current[it] == true } == true,
        looksBlocked = video.looksBlockedPrivate,
        access = LocalPrivateAccess.current
    )
    VideoCardContent(
        model = VideoCardModel(
            // 外嵌常没有 iwara 封面：YouTube 从视频 id 推导真封面，其它平台交给卡片画平台占位。
            thumbnail = IwaraClient.thumbnailUrl(video.file?.id) ?: embeddedThumbnailUrl(video.embedUrl),
            title = normalizeCardText(video.title ?: tr("（无标题）", "(untitled)")),
            author = normalizeCardText(video.user?.name ?: video.user?.username.orEmpty()),
            tags = if (showTags) {
                video.tags.orEmpty().map { normalizeCardText(it.id) }.filter { it.isNotEmpty() }
            } else {
                emptyList()
            },
            rating = video.rating,
            showR18 = LocalShowR18Tag.current,
            showLocalBadge = downloaded,
            // 私密 / 外嵌角标：本地已下载的条目由 videoCoverBadges 自动隐藏。
            isPrivateBlocked = privateBlocked,
            embedUrl = if (video.isEmbeddedVideo) video.embedUrl else null,
            // 封面左下角日期胶囊（在线列表 DTO 自带 createdAt）。
            createdAtMs = parseIwaraDate(video.createdAt)
        ),
        onClick = onClick,
        onTagClick = onTagClick,
        onLongClick = onLongClick,
        // 拿不到作者对象时作者行不是可点组件。
        onAuthorClick = if (video.user != null) onAuthorClick else null,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
fun AuthorRow(user: IwaraAccount?, onClick: () -> Unit = {}) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.pressClickable(enabled = user != null, onClick = onClick)
    ) {
        // 有头像/无头像都占同一 18dp 槽位，避免同一排卡片作者行高度参差。
        val avatar = IwaraClient.avatarUrl(user?.avatar)
        if (avatar != null) {
            var avatarLoaded by remember(avatar) { mutableStateOf(false) }
            Box(Modifier.size(18.dp).clip(CircleShape)) {
                AsyncImage(
                    model = avatar,
                    contentDescription = null,
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop,
                    onSuccess = { avatarLoaded = true },
                    onError = { avatarLoaded = true }
                )
                // 头像到达前占同尺寸骨架圆（与作者行等高，不跳位）。
                if (!avatarLoaded) SkeletonBox(Modifier.matchParentSize(), CircleShape)
            }
        } else {
            Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Filled.Person,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.size(4.dp))
        Text(
            normalizeCardText(user?.name ?: user?.username).ifEmpty { tr("未知作者", "Unknown author") },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            minLines = 1,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StatText(icon: ImageVector, label: String, compact: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(if (compact) 11.dp else 12.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.size(if (compact) 2.dp else 3.dp))
        Text(
            label,
            style = if (compact) {
                MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 13.sp)
            } else {
                MaterialTheme.typography.labelSmall
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ImageCardOnline(
    image: IwaraImageItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    /** 作者名可点（就地按作者筛选），默认不响应以兼容旧调用点。 */
    onAuthorClick: () -> Unit = {}
) {
    Card(modifier = Modifier.fillMaxWidth().pressCombinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        Column {
            Box(
                Modifier.fillMaxWidth().aspectRatio(3f / 4f)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                // 封面字段是 thumbnail（回退 file），只读 file 会让图片板块整片白板。
                val thumb = IwaraClient.imageThumbnailUrl(image.thumbRef)
                if (thumb != null) {
                    // 图片未到达前先铺同尺寸骨架块，到达后淡入替换（无缝、不跳位）。
                    var coverLoaded by remember(thumb) { mutableStateOf(false) }
                    var coverFailed by remember(thumb) { mutableStateOf(false) }
                    val coverFade by animateFloatAsState(
                        targetValue = if (coverLoaded) 1f else 0f,
                        animationSpec = tween(180),
                        label = "imageCoverFade"
                    )
                    AsyncImage(
                        model = thumb,
                        contentDescription = image.title,
                        modifier = Modifier.fillMaxSize()
                            .graphicsLayer { alpha = coverFade },
                        contentScale = ContentScale.Crop,
                        onSuccess = { coverLoaded = true },
                        onError = { coverFailed = true }
                    )
                    if (!coverFailed && coverFade < 1f) {
                        SkeletonBox(
                            Modifier.matchParentSize().graphicsLayer { alpha = 1f - coverFade },
                            RoundedCornerShape(0.dp)
                        )
                    }
                }
                // 图集多图角标（numImages 缺失时用 files 数量兜底）
                val total = (image.numImages ?: 0).takeIf { it > 1 } ?: image.fileRefs.size.takeIf { it > 1 } ?: 0
                if (total > 0) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.55f),
                        contentColor = Color.White,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                    ) {
                        Text("$total " + trCount(total, "图", "image", "images"), fontSize = 10.sp, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp))
                    }
                }
                // 封面左下角时间：与视频卡共用 [CardDateLabel]（同字号、同柔边、同位置内缩）。
                CardDateLabel(
                    createdAtMs = parseIwaraDate(image.createdAt),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 8.dp, bottom = 4.dp)
                )
            }
            // 图片网格固定三列（与骨架同构）：文案区按紧凑字号排，整卡高度与骨架相近。
            Column(Modifier.padding(8.dp)) {
                Text(
                    normalizeCardText(image.title ?: tr("（无标题）", "(untitled)")),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    minLines = 1,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.size(4.dp))
                AuthorRow(image.user, onAuthorClick)
                // 与视频卡左下角一致，时间已画在封面左下角；统计行只留点赞 / 评论。
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(top = 6.dp)
                ) {
                    StatText(Icons.Filled.Star, formatCount(image.numLikes ?: 0), compact = true)
                    StatText(Icons.Filled.Person, formatCount(image.numComments ?: 0), compact = true)
                }
            }
        }
    }
}

@Composable
fun PostCard(
    post: IwaraPostItem,
    onClick: () -> Unit,
    /** 作者名可点（就地按作者筛选），默认不响应以兼容旧调用点。 */
    onAuthorClick: () -> Unit = {}
) {
    Card(modifier = Modifier.fillMaxWidth().pressClickable(onClick = onClick)) {
        Column(Modifier.padding(12.dp)) {
            // 固定槽位（标题两行 / 正文三行 / 统计一行），与 [SkeletonPostCard] 逐槽等高：
            // 骨架换成真实卡片时不跳高、不跳位。
            Text(
                normalizeCardText(post.title ?: tr("（无标题）", "(untitled)")),
                style = MaterialTheme.typography.titleSmall,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.size(6.dp))
            AuthorRow(post.user, onAuthorClick)
            Spacer(Modifier.size(6.dp))
            Text(
                post.body.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                minLines = 3,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                StatText(Icons.Filled.Star, formatCount(post.numLikes ?: 0))
                StatText(Icons.Filled.Person, formatCount(post.numComments ?: 0))
                timeAgoLabel(post.createdAt)?.let { StatText(Icons.Filled.Subscriptions, it) }
            }
        }
    }
}
