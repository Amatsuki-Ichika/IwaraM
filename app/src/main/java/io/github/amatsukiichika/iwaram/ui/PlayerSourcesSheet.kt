package io.github.amatsukiichika.iwaram.ui

import io.github.amatsukiichika.iwaram.ui.components.pressClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import io.github.amatsukiichika.iwaram.ui.components.PressCheckbox as Checkbox
import androidx.compose.material3.MaterialTheme
import io.github.amatsukiichika.iwaram.ui.components.PressSwitch as Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.amatsukiichika.iwaram.data.VideoEntity
import io.github.amatsukiichika.iwaram.data.qualityLabel
import io.github.amatsukiichika.iwaram.i18n.tr
import io.github.amatsukiichika.iwaram.i18n.trCount
import io.github.amatsukiichika.iwaram.ui.components.AppBottomSheet
import io.github.amatsukiichika.iwaram.ui.components.AppPillButton
import io.github.amatsukiichika.iwaram.ui.components.LocalSheetController
import io.github.amatsukiichika.iwaram.ui.components.SheetGroup

/**
 * 源文件管理面板：选择要移除的源，明确告知会删什么。
 *
 * 统一走 [AppBottomSheet]（悬浮抽屉 + 单行标题 + 关闭按钮）：
 *  - 每行写明档位与文件名（内容本身，不是说明小字）；
 *  - 「同时删除磁盘文件」的后果直接写进那一行标题（保留则下次扫描会重新导入）；
 *  - 删除是不可逆的，所以保留两步（勾选 → 就地二次确认），确认按钮用危险色浅底胶囊。
 */
@Composable
internal fun PlayerSourcesSheet(
    sources: List<VideoEntity>,
    currentUri: String,
    onDismiss: () -> Unit,
    onDelete: (List<VideoEntity>, Boolean) -> Unit
) {
    var selected by remember(sources) { mutableStateOf(emptySet<String>()) }
    var deleteFiles by remember(sources) { mutableStateOf(false) }
    var confirming by remember(sources) { mutableStateOf(false) }
    val chosen = sources.filter { it.localUri in selected }
    val allSelected = sources.isNotEmpty() && chosen.size == sources.size
    val cs = MaterialTheme.colorScheme

    AppBottomSheet(
        onDismiss = onDismiss,
        title = tr("源文件（${sources.size}）", "Sources (${sources.size})")
    ) {
        // 删除等抽屉本身退场后再执行（与其它抽屉里的弹窗一致）：直接 setState 关抽屉会把退场动画闪掉。
        // 控制器由 AppBottomSheet 的内容层 provide，必须在内容 lambda 内读取。
        val sheetController = LocalSheetController.current
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SheetGroup {
                sources.forEach { source ->
                    val checked = source.localUri in selected
                    val playing = source.localUri == currentUri
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .pressClickable {
                                confirming = false
                                selected = if (checked) selected - source.localUri else selected + source.localUri
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = checked, onCheckedChange = null)
                        Spacer(Modifier.size(8.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    source.qualityLabel() ?: tr("本地", "Local"),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                                )
                                if (playing) {
                                    Spacer(Modifier.size(6.dp))
                                    Text(
                                        tr("当前播放", "Now playing"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.primary
                                    )
                                }
                            }
                            Text(
                                source.fileName,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            SheetGroup {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        tr(
                            "同时删除磁盘文件（保留则下次扫描会重新导入）",
                            "Also delete files on disk (kept files re-import on next scan)"
                        ),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.size(8.dp))
                    Switch(checked = deleteFiles, onCheckedChange = { deleteFiles = it })
                }
            }
            if (confirming) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        if (allSelected) {
                            tr("删除后视频会从本地库消失", "This video disappears from the library")
                        } else {
                            tr(
                                "确认删除 ${chosen.size} 项？",
                                "Delete ${chosen.size} " + trCount(chosen.size, "项", "item", "items") + "?"
                            )
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    AppPillButton(
                        text = tr("取消", "Cancel"),
                        color = cs.onSurfaceVariant,
                        onClick = { confirming = false }
                    )
                    AppPillButton(
                        text = tr("删除", "Delete"),
                        color = cs.error,
                        background = cs.error.copy(alpha = 0.16f),
                        enabled = chosen.isNotEmpty(),
                        onClick = {
                            val run = { onDelete(chosen, deleteFiles) }
                            if (sheetController != null) sheetController.closeThen(run) else run()
                        }
                    )
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppPillButton(
                        text = tr("取消", "Cancel"),
                        color = cs.onSurfaceVariant,
                        onClick = onDismiss
                    )
                    Spacer(Modifier.weight(1f))
                    AppPillButton(
                        text = if (chosen.isEmpty()) {
                            tr("删除选中项", "Delete selected")
                        } else {
                            tr("删除选中项 (${chosen.size})", "Delete selected (${chosen.size})")
                        },
                        color = cs.error,
                        background = cs.error.copy(alpha = 0.16f),
                        enabled = chosen.isNotEmpty(),
                        onClick = { confirming = true }
                    )
                }
            }
        }
    }
}
