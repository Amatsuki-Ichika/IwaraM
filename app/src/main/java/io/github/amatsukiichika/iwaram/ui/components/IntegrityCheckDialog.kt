package io.github.amatsukiichika.iwaram.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.github.amatsukiichika.iwaram.data.IntegrityVerdict
import io.github.amatsukiichika.iwaram.i18n.tr
import io.github.amatsukiichika.iwaram.ui.IntegrityCheckPhase
import io.github.amatsukiichika.iwaram.ui.IntegrityCheckState
import io.github.amatsukiichika.iwaram.ui.integrityResultMessage
import io.github.amatsukiichika.iwaram.ui.integrityResultTitle

/**
 * 本地文件完整性检查弹窗：确认 → 进度 → 结果，三态共用一个统一 [AppDialog]。
 *
 * 三态的图标与配色刻意不同：确认 = primary 盾牌、结果通过 = primary 对勾、
 * 损坏 = error 警示、无法确认 = 中性问号。标题在损坏态用 error 色。
 *
 * 统一弹窗设计去掉了长段说明：确认态标题写明「只读」、正文只放视频标题；
 * 运行态标题写明正在检查什么，进度条只做不确定进度（校验只读几个 box 头，没有可靠百分比，
 * 画假进度比不画更糟），也不再列三行阶段说明；结果态只保留必要的结果原因。
 * 检查期间点遮罩、按返回都不会关闭（避免"以为取消了其实文件还在读"）；只有「取消」会真正取消。
 */
@Composable
internal fun IntegrityCheckDialog(
    state: IntegrityCheckState?,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    onDismissResult: () -> Unit,
    onOpenDownloads: (() -> Unit)? = null
) {
    val current = state ?: return
    val phase = current.phase
    when (phase) {
        IntegrityCheckPhase.Confirming -> AppDialog(
            visible = true,
            onDismiss = onCancel,
            title = tr("检查文件完整性（只读）", "Check file integrity (read-only)"),
            text = current.target.title,
            icon = Icons.Filled.VerifiedUser,
            confirmText = tr("开始检查", "Start check"),
            onConfirm = onConfirm,
            dismissText = tr("取消", "Cancel")
        )

        IntegrityCheckPhase.Running -> AppDialog(
            visible = true,
            // 检查中点遮罩 / 按返回都不关闭：取消要显式点按钮，避免误触后 IO 还在跑。
            onDismiss = {},
            dismissOnOutside = false,
            title = tr("正在检查文件完整性…", "Checking file integrity…"),
            text = current.target.title,
            icon = Icons.Filled.VerifiedUser,
            content = { RunningContent() },
            confirmText = tr("取消", "Cancel"),
            // 唯一按钮是中性动作：幽灵按钮，不抢主色。
            confirmTint = MaterialTheme.colorScheme.onSurfaceVariant,
            onConfirm = onCancel
        )

        is IntegrityCheckPhase.Finished -> ResultDialog(
            verdict = phase.verdict,
            text = integrityResultMessage(phase.verdict, current.redownloadRequested),
            onDismissResult = onDismissResult,
            onOpenDownloads = onOpenDownloads
        )
    }
}

/** 检查中的内容区：只有一条不确定进度条（不再列阶段说明）。 */
@Composable
private fun RunningContent() {
    Column(Modifier.fillMaxWidth()) {
        LinearProgressIndicator(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(99.dp))
        )
        Spacer(Modifier.height(4.dp))
    }
}

/** 结果弹窗：通过 / 损坏 / 无法核对（读取失败或无下载记录），图标、配色与按钮数量都不同。 */
@Composable
private fun ResultDialog(
    verdict: IntegrityVerdict,
    text: String,
    onDismissResult: () -> Unit,
    onOpenDownloads: (() -> Unit)?
) {
    val colors = MaterialTheme.colorScheme
    when (verdict) {
        IntegrityVerdict.Ok -> AppDialog(
            visible = true,
            onDismiss = onDismissResult,
            title = integrityResultTitle(verdict),
            // 通过态标题即结论，不再复述校验细节。
            icon = Icons.Filled.CheckCircle,
            iconTint = colors.primary,
            confirmText = tr("好", "OK"),
            onConfirm = onDismissResult
        )

        is IntegrityVerdict.Broken -> {
            // 损坏态额外给一个「查看下载」：自动重下已入队，用户多半想去看进度。
            // 点它先关结果弹窗再走导航，避免弹窗和新页面同帧叠在一起。
            AppDialog(
                visible = true,
                onDismiss = onDismissResult,
                title = integrityResultTitle(verdict),
                // 保留一段短原因（坏在哪）与是否已自动重下，这是结果本身，不是操作说明。
                text = text,
                icon = Icons.Filled.ErrorOutline,
                iconTint = colors.error,
                titleTint = colors.error,
                confirmText = if (onOpenDownloads != null) {
                    tr("查看下载", "View downloads")
                } else {
                    tr("关闭", "Close")
                },
                confirmTint = if (onOpenDownloads != null) null else colors.onSurfaceVariant,
                onConfirm = {
                    onDismissResult()
                    onOpenDownloads?.invoke()
                },
                dismissText = if (onOpenDownloads != null) tr("关闭", "Close") else null
            )
        }

        IntegrityVerdict.Unknown, IntegrityVerdict.NoDownloadRecord -> AppDialog(
            visible = true,
            onDismiss = onDismissResult,
            title = integrityResultTitle(verdict),
            text = text,
            icon = Icons.Filled.HelpOutline,
            iconTint = colors.onSurfaceVariant,
            confirmText = tr("好", "OK"),
            onConfirm = onDismissResult
        )
    }
}
