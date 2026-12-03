package io.github.amatsukiichika.iwaram.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.amatsukiichika.iwaram.data.VideoEntity
import io.github.amatsukiichika.iwaram.i18n.tr

/**
 * 本地视频动作面板：四个单行动作 + 取消。
 *
 * 单行动作是底部动作面板的常规做法：标题说明做什么，用户只需要选一个。副标题只在两个动作
 * 名称几乎相同、必须当场区分时才有价值；这里“移除 / 彻底删除”的后果由确认框说明，不再重复。
 *
 * 只负责"选哪件事"，不在这里做任何删除：确认弹窗与执行都在宿主
 * （[LocalVideoActionsDialogs]），避免面板自身持有会随关闭丢失的删除状态。
 *
 * 外面必须由 [io.github.amatsukiichika.iwaram.ui.components.AppBottomSheet] 承载：
 * 那个宿主提供独立窗口、把手、滚动和遮罩；本函数只画内容，所以左右留 10dp、底部留 6dp
 * （宿主内容区自己带系统栏 padding，自己再加大 padding 会把取消行顶到手势条上面）。
 *
 * 分组：关联/检查类操作在上，会动数据的操作在下（分隔线隔开），最后一组是红色不可恢复项 ——
 * 颜色是这一项唯一的危险提示，不能和其它行共用主色。
 */
@Composable
internal fun LocalVideoActionsSheet(
    video: VideoEntity,
    onManualLink: () -> Unit,
    onRemoveFromLibrary: () -> Unit,
    onPermanentDelete: () -> Unit,
    /** 「检查文件完整性」；null = 该行置灰（宿主没有入口或视频尚未匹配 iwara ID）。 */
    onCheckIntegrity: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val linked = !video.iwaraId.isNullOrBlank()
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .padding(bottom = 6.dp)
    ) {
        ActionSheetEntry(
            icon = Icons.Outlined.Link,
            title = if (linked) {
                tr("更改 iwara ID", "Change iwara ID")
            } else {
                tr("匹配 iwara ID", "Match iwara ID")
            },
            onClick = onManualLink
        )
        // 未匹配 iwara ID 时无法定位下载记录：保留整行但置灰，匹配后恢复。
        ActionSheetEntry(
            icon = Icons.Filled.CheckCircle,
            title = tr("检查文件完整性", "Check file integrity"),
            enabled = onCheckIntegrity != null && linked,
            onClick = { onCheckIntegrity?.invoke() }
        )
        // 分组线：上面是关联/检查类入口（检查本身只读），下面是会改库/删文件的操作。
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
        )
        ActionSheetEntry(
            icon = Icons.Outlined.RemoveCircleOutline,
            title = tr("从库中移除…", "Remove from library…"),
            onClick = onRemoveFromLibrary
        )
        ActionSheetEntry(
            icon = Icons.Filled.DeleteForever,
            title = tr("彻底删除…", "Delete permanently…"),
            danger = true,
            onClick = onPermanentDelete
        )
        // 取消行：居中、浅底，和上面的操作行区分开。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 6.dp, top = 8.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .clickable(onClick = onDismiss)
                .padding(vertical = 13.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = tr("取消", "Cancel"),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 一行动作：40dp 圆形图标底 + 单行标题；[enabled]=false 时整行降到 38% 透明度且不响应点击。 */
@Composable
private fun ActionSheetEntry(
    icon: ImageVector,
    title: String,
    danger: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val iconTint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    val iconBackground = if (danger) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val titleColor = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.38f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(iconBackground),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(14.dp))
        Text(
            text = title,
            fontSize = 14.5.sp,
            lineHeight = 19.5.sp,
            color = titleColor
        )
    }
}
