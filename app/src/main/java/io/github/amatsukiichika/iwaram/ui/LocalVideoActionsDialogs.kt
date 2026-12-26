package io.github.amatsukiichika.iwaram.ui

import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import io.github.amatsukiichika.iwaram.data.VideoEntity
import io.github.amatsukiichika.iwaram.i18n.tr
import io.github.amatsukiichika.iwaram.ui.components.AppDialog

/**
 * 本地动作面板的二级确认：匹配 iwara ID / 从库中移除 / 彻底删除。
 *
 * 状态由调用方持有（面板关闭后宿主仍然在场），所以关面板再开确认框不会丢目标；
 * 三个确认框互斥显示，同一帧只有一层浮层。
 */
@Composable
internal fun LocalVideoActionsDialogs(
    linkTarget: VideoEntity?,
    pendingRemove: VideoEntity?,
    pendingDelete: VideoEntity?,
    vm: VideoViewModel,
    onDismissLink: () -> Unit,
    onDismissRemove: () -> Unit,
    onDismissDelete: () -> Unit,
    /**
     * 要删的正是正在播放的那一份文件时，先结束播放并关页（回到下层页面）。
     * 播放登记在关页时同步清空，删除守卫因此放行；不先关页就只能拒绝删除。
     */
    onClosePlayer: () -> Unit = {}
) {
    val context = LocalContext.current

    linkTarget?.let { target ->
        ManualLinkDialog(
            video = target,
            onDismiss = onDismissLink,
            onConfirm = { id ->
                vm.linkIwaraId(target, id)
                onDismissLink()
            },
            onRemove = { vm.removeFromLibrary(target) }
        )
    }

    pendingRemove?.let { target ->
        // 统一居中弹窗：后果直接写进标题（保留文件），不再另起一段说明。
        AppDialog(
            visible = true,
            onDismiss = onDismissRemove,
            title = tr("从库中移除（保留文件）？", "Remove from library (keep file)?"),
            icon = Icons.Outlined.RemoveCircleOutline,
            // 只是移除记录、文件还在，算可恢复操作：确认按钮保持主色，不用危险红。
            confirmText = tr("移除", "Remove"),
            onConfirm = {
                onDismissRemove()
                vm.removeFromLibrary(target) { error ->
                    if (error != null) Toast.makeText(context, error, Toast.LENGTH_LONG).show()
                }
            },
            dismissText = tr("取消", "Cancel")
        )
    }

    pendingDelete?.let { target ->
        // 统一居中弹窗：标题自解释（含文件、不可恢复），不再罗列其它版本说明。
        AppDialog(
            visible = true,
            onDismiss = onDismissDelete,
            title = tr("彻底删除（含文件）？", "Delete permanently (including file)?"),
            icon = Icons.Filled.DeleteOutline,
            iconTint = MaterialTheme.colorScheme.error,
            confirmText = tr("彻底删除", "Delete permanently"),
            onConfirm = {
                onDismissDelete()
                // 删正在播放的视频：先结束播放并关页，再删 —— 不再要求用户手动退出播放页。
                if (LocalPlayback.currentUri == target.localUri) onClosePlayer()
                vm.permanentlyDelete(target) { error ->
                    if (error != null) Toast.makeText(context, error, Toast.LENGTH_LONG).show()
                }
            },
            dismissText = tr("取消", "Cancel"),
            confirmDestructive = true
        )
    }
}
