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
        AppDialog(
            visible = true,
            onDismiss = onDismissRemove,
            title = tr("从库中移除？", "Remove from library?"),
            text = tr(
                "《${target.title}》的视频文件会保留，可重新扫描找回。",
                "The video file for \"${target.title}\" is kept and a rescan restores it."
            ),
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
        // 只删当前这一版：其它版本属于别的库行，这里明确告诉用户它们不受影响。
        val otherVersions = vm.localSourcesOf(target).size - 1
        val otherVersionsNote = if (otherVersions > 0) {
            "\n\n" + tr(
                "该视频还有 ${otherVersions} 个其它版本，不会被删除。",
                "The other ${otherVersions} version(s) of this video will not be deleted."
            )
        } else {
            ""
        }
        AppDialog(
            visible = true,
            onDismiss = onDismissDelete,
            title = tr("彻底删除？", "Delete permanently?"),
            text = tr(
                "《${target.title}》的本地文件与记录将被删除，无法恢复。",
                "The local file and record of \"${target.title}\" will be deleted; this cannot be undone."
            ) + otherVersionsNote,
            icon = Icons.Filled.DeleteOutline,
            iconTint = MaterialTheme.colorScheme.error,
            // 危险动作只做红色文字按钮，不做实心大按钮。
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
