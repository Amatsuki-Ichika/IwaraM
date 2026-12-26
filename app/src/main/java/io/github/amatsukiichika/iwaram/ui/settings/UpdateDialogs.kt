package io.github.amatsukiichika.iwaram.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.amatsukiichika.iwaram.i18n.tr
import io.github.amatsukiichika.iwaram.ui.components.AppDialog
import kotlin.math.roundToInt

/** 发布说明在弹窗里最多展示的字符数（GitHub Release 正文可能很长）。 */
private const val RELEASE_NOTES_LIMIT = 400

/** 截断后的发布说明；空正文返回 null（不显示说明区）。 */
private fun releaseNotes(body: String): String? {
    val notes = body.trim()
    if (notes.isEmpty()) return null
    return if (notes.length > RELEASE_NOTES_LIMIT) notes.take(RELEASE_NOTES_LIMIT) + "…" else notes
}

/**
 * 应用内更新的全部弹窗（同一时刻至多一个）。
 *
 * 全部走统一居中弹窗 [AppDialog]：图标与标题同行、按钮统一胶囊（主色实心确认 / 幽灵取消 /
 * 中性动作），进度与状态写进标题（如「正在下载更新 62%」），不再另起长段说明。
 * 发布说明属于正文内容，仍保留在可滚动区域里。
 *
 * 由 [UpdateViewModel.state] 驱动：宿主只需把它挂在界面根部，不需要传 visible。
 * 弹窗的隐藏由 [UpdateViewModel.dismiss] 完成；[onDismiss] 只是额外通知宿主
 * （例如让宿主同步清除自己的遮罩状态），宿主无需再改任何更新状态。
 */
@Composable
fun UpdateDialogs(updateVm: UpdateViewModel, onDismiss: () -> Unit) {
    val state by updateVm.state.collectAsStateWithLifecycle()
    val close: () -> Unit = {
        updateVm.dismiss()
        onDismiss()
    }
    when (val current = state) {
        UpdateUiState.Idle, UpdateUiState.Checking -> Unit
        is UpdateUiState.UpToDate -> AppDialog(
            visible = true,
            onDismiss = close,
            title = tr("已是最新版本", "You are up to date"),
            text = tr("当前版本 " + current.currentVersion, "Current version " + current.currentVersion),
            icon = Icons.Filled.CheckCircle,
            confirmText = tr("好", "OK"),
            onConfirm = close
        )
        is UpdateUiState.Available -> {
            val release = current.release
            val notes = releaseNotes(release.body)
            AppDialog(
                visible = true,
                onDismiss = close,
                title = if (release.prerelease) {
                    tr("发现测试版 " + release.versionName, "Beta " + release.versionName + " available")
                } else {
                    tr("发现新版本 " + release.versionName, "Version " + release.versionName + " available")
                },
                icon = Icons.Filled.SystemUpdate,
                content = if (notes != null) {
                    {
                        Column(
                            Modifier
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(
                                notes,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    null
                },
                neutralText = tr("忽略此版本", "Ignore"),
                onNeutral = {
                    updateVm.ignoreCurrentVersion()
                    onDismiss()
                },
                dismissText = tr("稍后", "Later"),
                confirmText = tr("下载并安装", "Download and install"),
                onConfirm = { updateVm.downloadAndInstall() }
            )
        }
        is UpdateUiState.Downloading -> {
            val fraction = current.progress?.coerceIn(0f, 1f)
            val percent = fraction?.let { (it * 100).roundToInt() }
            AppDialog(
                visible = true,
                onDismiss = { },
                title = if (percent != null) {
                    tr("正在下载更新 $percent%", "Downloading update $percent%")
                } else {
                    tr("正在下载更新…", "Downloading update…")
                },
                icon = Icons.Filled.Download,
                content = {
                    if (fraction != null) {
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(99.dp))
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(99.dp))
                        )
                    }
                },
                confirmText = tr("取消下载", "Cancel download"),
                confirmTint = MaterialTheme.colorScheme.onSurfaceVariant,
                onConfirm = {
                    updateVm.cancelDownload()
                    onDismiss()
                }
            )
        }
        is UpdateUiState.ReadyToInstall -> AppDialog(
            visible = true,
            onDismiss = close,
            title = tr("安装包已下载", "Update downloaded"),
            icon = Icons.Filled.CheckCircle,
            dismissText = tr("关闭", "Close"),
            confirmText = tr("重新打开安装器", "Open installer again"),
            onConfirm = { updateVm.downloadAndInstall() }
        )
        is UpdateUiState.Failed -> AppDialog(
            visible = true,
            onDismiss = close,
            title = tr("更新未完成", "Update failed"),
            text = buildString {
                append(updateFailureText(current.kind))
                current.httpCode?.let { code ->
                    append("\nHTTP ")
                    append(code)
                }
            },
            icon = Icons.Filled.ErrorOutline,
            iconTint = MaterialTheme.colorScheme.error,
            titleTint = MaterialTheme.colorScheme.error,
            dismissText = tr("关闭", "Close"),
            confirmText = tr("重试", "Retry"),
            onConfirm = { updateVm.retry() }
        )
    }
}
