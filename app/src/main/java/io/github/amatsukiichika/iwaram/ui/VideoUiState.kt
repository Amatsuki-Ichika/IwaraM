package io.github.amatsukiichika.iwaram.ui

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.amatsukiichika.iwaram.IwaraApp
import io.github.amatsukiichika.iwaram.ScanService
import io.github.amatsukiichika.iwaram.ScanState
import io.github.amatsukiichika.iwaram.data.GlobalFilterHolder
import io.github.amatsukiichika.iwaram.data.TagEntity
import io.github.amatsukiichika.iwaram.data.VideoEntity
import io.github.amatsukiichika.iwaram.data.filterBy
import io.github.amatsukiichika.iwaram.data.localVideoKeys
import io.github.amatsukiichika.iwaram.i18n.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/* ---------- 本地库 UI 模型（原 VideoViewModel.kt 模型区块） ---------- */
/** 本地页的三个平级视图（原「文件夹」「时间」两个视图已移除）。 */
enum class LibraryMode { VIDEO, AUTHOR, TAG }

/** 排序字段（菜单四项，按菜单顺序）：发布时间、下载时间、播放量（视频页）/ 视频数（作者 / 标签页）、点赞。 */
enum class SortField { PUBLISH_TIME, DOWNLOAD_TIME, COUNT, LIKES }

enum class SortDirection { ASC, DESC }

fun SortDirection.opposite(): SortDirection = if (this == SortDirection.ASC) SortDirection.DESC else SortDirection.ASC

/**
 * 本地库排序状态：当前字段 + **每个字段各自记住的方向**。
 *
 * - 未记录方向的字段第一次选中为「最新 / 最多」（降序，[direction] 的兜底）；
 * - 默认「发布时间 新→旧（降序）」，与旧版默认「最新」一致；
 * - 同一项再次点选在升 / 降序之间切换（[choose]）。
 */
@Immutable
data class SortState(
    val field: SortField = SortField.PUBLISH_TIME,
    /** 只记录被选过的字段；缺省 = 还没选过（第一次选中为最新 / 最多 → 降序）。 */
    val directions: Map<SortField, SortDirection> = mapOf(SortField.PUBLISH_TIME to SortDirection.DESC)
) {
    /** 某字段生效的方向；没选过的字段恒为降序（「第一次选是最新 / 最多」）。 */
    fun direction(field: SortField = this.field): SortDirection =
        directions[field] ?: SortDirection.DESC

    /** 菜单里点一项：同一项再点切换方向；换到别的项则切过去并沿用 / 记录它自己的方向。 */
    fun choose(target: SortField): SortState = when (target) {
        field -> copy(directions = directions + (target to direction(target).opposite()))
        else -> copy(
            field = target,
            directions = directions + (target to direction(target))
        )
    }

    companion object {
        /** 初始状态：发布时间，新→旧（降序）。 */
        val DEFAULT = SortState()
    }
}

/** 作者分组桶：视频数 + 该作者全部本地视频的点赞总数（点赞排序用）。 */
data class AuthorBucket(val id: String, val name: String, val count: Int, val likes: Long = 0L)

/** 标签分组桶：视频数 + 带该标签的全部本地视频的点赞总数（点赞排序用）。 */
data class TagBucket(val id: String, val name: String, val count: Int, val likes: Long = 0L)

data class ActiveFilter(val label: String)

/**
 * 标 `@Immutable`：编译器对 5 个 `List` 字段只能判 unstable，而这份状态被本地库 / 设置页 /
 * 顶栏计数三处接收 —— 不标的话任何字段变化都会让它们全部重组。
 * 承诺成立前提：[VideoViewModel.computeState] 每次都构造**全新**列表、从不原地改动。
 */
@Immutable
data class UiState(
    val videos: List<VideoEntity> = emptyList(),
    val authors: List<AuthorBucket> = emptyList(),
    val tags: List<TagBucket> = emptyList(),
    val mode: LibraryMode = LibraryMode.VIDEO,
    val activeFilter: ActiveFilter? = null,
    val sort: SortState = SortState.DEFAULT,
    val showTags: Boolean = true,
    val query: String = "",
    /** 本地库分级筛选（all / general / ecchi）；「默认 R18」开启时它被强制为 ecchi 且 UI 隐藏。 */
    val ratingFilter: String = "all",
    /** 默认 R18：隐藏分级筛选项并强制只看 R18（在线 + 本地一致）。 */
    val defaultR18: Boolean = false,
    /** 卡片是否显示 R18 角标（独立开关）。 */
    val showR18Tag: Boolean = true,
    /**
     * 全局筛选器：被全局筛选器**隐藏掉**的条目数。
     * 用途：把"筛完是空的"与"库里本来就没有"这两种空态分开显示（否则会以为筛选器坏了）。
     */
    val hiddenByFilter: Int = 0,
    /** 本地库当前选中的 tag（多选；标签分类列表用它显示"已选中"状态）。 */
    val selectedTags: List<String> = emptyList(),
    /**
     * 分段索引标记，随 [UiState] 在**后台线程**算好（视频页：数量档位 / 月份 / 按天；
     * 作者页：首字母 / 数量档位 / 点赞档位）。读现成字段即可，主线程零计算。
     */
    val videoMarkers: List<SectionMarker> = emptyList(),
    val authorMarkers: List<SectionMarker> = emptyList()
)

/**
 * **扫描进度独立成流**（不在 [UiState] 里）。
 *
 * 扫描进度若和"视频列表"塞在同一个 data class 里，每个 tick 都要换掉**整个** [UiState]；
 * 而 `videos: List<VideoEntity>` 在 Compose 眼里是不稳定类型（接口类型必然不稳定）⇒
 * `VideoGrid` 无法跳过重组 ⇒ **扫描期间整个网格每个 tick 重组一遍**。
 *
 * 拆开后：进度只影响订阅了本流的那一行进度条，列表一点都不动。
 */
data class ScanProgress(
    val running: Boolean = false,
    val label: String = "",
    val done: Int = 0,
    val total: Int = 0
)

/**
 * 作者二级页「视频」栏**本地部分**的纯函数实现（单独抽出来是为了可单测）。
 *
 * - 分组键：`authorId` 为空/空白 → 「未指定」桶（与本地库「作者」分类的归组一致）；
 * - 排序：**固定**按发布最新 → 最旧（`createdAt` 缺失时退化用 `addedAt`），
 *   不跟随本地库的排序设置。
 */
object LocalAuthorVideos {

    fun keyOf(v: VideoEntity): String =
        v.authorId?.takeIf { it.isNotBlank() } ?: VideoViewModel.UNKNOWN_AUTHOR_KEY

    fun of(source: List<VideoEntity>, key: String): List<VideoEntity> =
        source.filter { keyOf(it) == key }.sortedByDescending { it.createdAt ?: it.addedAt }
}
