package io.github.amatsukiichika.iwaram.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.amatsukiichika.iwaram.data.VideoEntity
import io.github.amatsukiichika.iwaram.i18n.tr
import io.github.amatsukiichika.iwaram.ui.components.SheetGroup
import io.github.amatsukiichika.iwaram.ui.components.SheetRow

/**
 * 本地视频动作面板的内容：两组装在 [SheetGroup] 里的单行动作。
 *
 * 统一抽屉设计：行内没有副标题小字，后果直接写进标题（「从库中移除（保留文件）」
 * 「彻底删除（含文件）」）；危险动作统一危险色。外层由 [io.github.amatsukiichika.iwaram.ui.components.AppBottomSheet]
 * 承载（独立窗口、把手、单行标题 + 关闭按钮、滚动与遮罩），这里只画内容，所以左右各留 8dp。
 *
 * 只负责"选哪件事"，不在这里做任何删除：确认弹窗与执行都在宿主
 * （[LocalVideoActionsDialogs]），避免面板自身持有会随关闭丢失的删除状态。
 */
@Composable
internal fun LocalVideoActionsSheet(
    video: VideoEntity,
    onManualLink: () -> Unit,
    onRemoveFromLibrary: () -> Unit,
    onPermanentDelete: () -> Unit,
    /** 「检查文件完整性」；null = 该行置灰（宿主没有入口或视频尚未匹配 iwara ID）。 */
    onCheckIntegrity: (() -> Unit)? = null
) {
    val linked = !video.iwaraId.isNullOrBlank()
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SheetGroup {
            SheetRow(
                icon = Icons.Outlined.Link,
                title = if (linked) {
                    tr("更改 iwara ID", "Change iwara ID")
                } else {
                    tr("匹配 iwara ID", "Match iwara ID")
                },
                showChevron = true,
                onClick = onManualLink
            )
            // 未匹配 iwara ID 时无法定位下载记录：保留整行但置灰，匹配后恢复。
            SheetRow(
                icon = Icons.Filled.CheckCircle,
                title = tr("检查文件完整性", "Check file integrity"),
                showChevron = true,
                enabled = onCheckIntegrity != null && linked,
                onClick = { onCheckIntegrity?.invoke() }
            )
        }
        SheetGroup {
            SheetRow(
                icon = Icons.Outlined.RemoveCircleOutline,
                title = tr("从库中移除（保留文件）", "Remove from library (keep file)"),
                danger = true,
                showChevron = true,
                onClick = onRemoveFromLibrary
            )
            SheetRow(
                icon = Icons.Filled.DeleteForever,
                title = tr("彻底删除（含文件）", "Delete permanently (including file)"),
                danger = true,
                showChevron = true,
                onClick = onPermanentDelete
            )
        }
    }
}
