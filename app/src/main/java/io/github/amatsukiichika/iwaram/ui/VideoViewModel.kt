package io.github.amatsukiichika.iwaram.ui

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.amatsukiichika.iwaram.IwaraApp
import io.github.amatsukiichika.iwaram.DownloadService
import io.github.amatsukiichika.iwaram.DownloadState
import io.github.amatsukiichika.iwaram.ScanService
import io.github.amatsukiichika.iwaram.ScanState
import io.github.amatsukiichika.iwaram.data.GlobalFilterHolder
import io.github.amatsukiichika.iwaram.data.TagEntity
import io.github.amatsukiichika.iwaram.data.VideoEntity
import io.github.amatsukiichika.iwaram.data.deleteLocalFile
import io.github.amatsukiichika.iwaram.data.deleteVideo
import io.github.amatsukiichika.iwaram.data.observeTags
import io.github.amatsukiichika.iwaram.data.observeVideos
import io.github.amatsukiichika.iwaram.data.filterBy
import io.github.amatsukiichika.iwaram.data.localVideoKeys
import io.github.amatsukiichika.iwaram.data.linkIwaraId
import io.github.amatsukiichika.iwaram.data.loadPendingDownloads
import io.github.amatsukiichika.iwaram.data.removePendingDownload
import io.github.amatsukiichika.iwaram.i18n.AppLanguage
import io.github.amatsukiichika.iwaram.i18n.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Iwara 客户端模块与本地库共用的本地视频 ViewModel：筛选、排序、导入、扫描、设置。 */
class VideoViewModel(private val app: IwaraApp) : ViewModel() {

    private val repo = app.repository

    private var rawVideos: List<VideoEntity> = emptyList()
    private var rawTags: List<TagEntity> = emptyList()
    private var mode = LibraryMode.ALL
    private var selectedAuthorId: String? = null
    /** 本地库选中的 tag（多选，**全都含**语义；空 = 没在按 tag 筛）。 */
    private var selectedTagIds: List<String> = emptyList()
    private var selectedTime: TimeBucket? = null
    private var selectedFolder: String? = null
    private var sortMode = SortMode.NEWEST
    private var showTags = repo.getShowTags()
    private var query = ""
    /** 手选的分级（持久化）；「默认 R18」开启时不影响它，只影响生效值。 */
    private var ratingFilter = repo.getLocalRating()
    private var defaultR18 = repo.getDefaultR18()
    private var showR18Tag = repo.getShowR18Tag()
    private var hideUnmatched = repo.getHideUnmatched()

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    /** 扫描进度（与 [UiState] 分离，见 [ScanProgress] 的注释）。 */
    private val _scanProgress = MutableStateFlow(ScanProgress())
    val scanProgress: StateFlow<ScanProgress> = _scanProgress.asStateFlow()

    /**
     * 卡片 R18 角标开关的**窄出口**（真源就是 [IwaraRepository.showR18Tag] 那条流）。
     *
     * 用途：`MainActivity` 最外层若为了拿 `showR18Tag` 一个布尔值而收集**整个 [UiState]**，
     * 每次视频列表变化都会重跑一次包裹整棵 UI 树的 `CompositionLocalProvider`。
     * 换成这条窄流之后，只有真正读该开关的地方会重组。
     */
    val showR18TagFlow: StateFlow<Boolean> = repo.showR18Tag

    /** 「显示标签」开关的窄出口（真源 [IwaraRepository.showTags]），设置页专用。 */
    val showTagsFlow: StateFlow<Boolean> = repo.showTags

    /** 「默认 R18」的窄出口（真源 [IwaraRepository.defaultR18]），设置页专用。 */
    val defaultR18Flow: StateFlow<Boolean> = repo.defaultR18

    /** 「隐藏未匹配的视频」的窄出口（真源 [IwaraRepository.hideUnmatched]），设置页专用。 */
    val hideUnmatchedFlow: StateFlow<Boolean> = repo.hideUnmatched

    /**
     * Debug 模式开关的**窄出口**（真源 [IwaraRepository.debugDetails]，不复制状态）。
     * 两个消费端：MainActivity 的 `LocalDebugDetails` 分发、设置页的开关行。
     */
    val debugDetailsFlow: StateFlow<Boolean> = repo.debugDetails


    /**
     * 重算代数号 —— 只在**主线程**自增（所有 setter / 收藏器都跑在主线程）。
     *
     * 计算体现在跑在 [Dispatchers.Default] 上，完成时只有"最新一代"允许写回 [_uiState]：
     * 否则快速连续触发（搜索逐键、扫描期间 DB 连续变化）时，先发后至的旧结果会把新列表覆盖掉，
     * 界面表现为"列表回退 / 闪烁"。
     *
     * **不变式（改这个类时务必守住）**：每一个会改变计算输入的字段，赋值之后**必须**调用
     * [recompute]。这条成立，则任何"读到了半新半旧字段"的计算都必然被更晚的一代取代并丢弃，
     * 所以不需要给那十几个字段逐个加同步。
     */
    @Volatile
    private var generation = 0L

    /** 搜索防抖任务（见 [setQuery]）。 */
    private var queryJob: Job? = null

    /**
     * 本地库已入库的 iwara 视频 id 集合 —— 在线卡片左上角「已下载」药丸勾的判据
     * （「本地库已有」即算已下载：扫描入库与 App 下载都写同一张表）。
     */
    private val _downloadedIwaraIds = MutableStateFlow<Set<String>>(emptySet())
    val downloadedIwaraIds: StateFlow<Set<String>> = _downloadedIwaraIds.asStateFlow()

    /**
     * 每个逻辑条目（key = [localSourceKey]）下的全部源文件，已按推荐播放顺序排好。
     *
     * 库列表只显示每组的第一份（[LocalSourceGroup.primary]），其余靠这里取：
     * 播放页切换源、删除某一份，都要用到。
     */
    private val _localSources = MutableStateFlow<Map<String, List<VideoEntity>>>(emptyMap())
    val localSources: StateFlow<Map<String, List<VideoEntity>>> = _localSources.asStateFlow()

    /** 这支视频的全部本地源文件（含它自己）；只有一份时就是它本身。 */
    fun localSourcesOf(video: VideoEntity): List<VideoEntity> =
        _localSources.value[localSourceKey(video)] ?: listOf(video)

    /**
     * 删除选中的源文件。
     *
     * [deleteFiles] **默认必须是 false**：只移除库条目，磁盘文件原样保留。真删文件是用户的
     * 显式选择，SAF 拒绝时要把原因报回去（[onDone] 非 null），不能静默吞掉。
     *
     * 删文件失败即中止：该行以及后面还没处理的源都保留。顺序必须是先删文件、后删行
     * （见 [executeLocalDeletion]）—— 反过来的话用户以为已经删掉，重新扫描又把文件收回来。
     */
    fun removeLocalSources(
        sources: List<VideoEntity>,
        deleteFiles: Boolean,
        onDone: (String?) -> Unit
    ) {
        if (sources.isEmpty()) { onDone(null); return }
        viewModelScope.launch {
            val error = withContext(Dispatchers.IO) {
                executeLocalDeletionBatch(
                    videos = sources,
                    deleteFiles = deleteFiles,
                    // 正在播放的那一份不能删：播放器还握着它的文件句柄。
                    playingLocalUri = LocalPlayback.currentUri,
                    deleteFile = { repo.deleteLocalFile(it.localUri) },
                    deleteRow = { repo.deleteVideo(it) }
                )
            }
            onDone(error)
        }
    }

    /**
     * **全部**本地视频（未经本地库当前筛选/搜索/排序处理）。
     * 作者二级页要用它按 [authorKeyOf] 分组，算出"该作者的本地视频"并保证离线可用；
     * 本地导入/扫描完成后这里会跟着 [recomputeInternal] 自动刷新。
     */
    private val _allVideos = MutableStateFlow<List<VideoEntity>>(emptyList())
    val allVideos: StateFlow<List<VideoEntity>> = _allVideos.asStateFlow()

    /**
     * 全局筛选器：本地库里**出现过的标签名**（`tagsCsv` 去重、按名排序）。
     *
     * 用途：筛选面板「标签 · 精确」模式的**联想候选** —— 精确匹配要求"与已存在的标签完全相等"，
     * 手打很容易错一个字就筛不出东西。在线那一侧的联想走上游 `GET /tags?filter=`。
     *
     * 随 [buildTagBuckets] 的那一趟遍历顺手收集（不额外遍历全库），只在内容真的变了才换实例。
     */
    private val _localTagNames = MutableStateFlow<List<String>>(emptyList())
    val localTagNames: StateFlow<List<String>> = _localTagNames.asStateFlow()

    // 以下设置全部直通 IwaraRepository 的单一真源流（窄出口模式，同上面的
    // showR18TagFlow 等）：本 VM 不再自持镜像副本，setter 只写仓库，广播由仓库负责。

    val fsOrientation: StateFlow<String> = repo.fullscreenOrientation

    val themeMode: StateFlow<String> = repo.themeMode

    /** 根目录显示名；空串 = 未导入（导入扫描时由仓库更新，此处经流自动刷新）。 */
    val rootName: StateFlow<String> = repo.rootName

    /** 自定义下载目录的显示名；空串 = 跟随管理器根目录（默认）。 */
    val downloadRootName: StateFlow<String> = repo.downloadRootName

    /** 在线播放的默认分辨率（偏好档；该档缺失时回退最高可用档）。 */
    val qualityPref: StateFlow<String> = repo.qualityPref

    /** 下载分辨率（独立于在线播放的默认分辨率；该档缺失时回退最高可用档）。 */
    val downloadQualityPref: StateFlow<String> = repo.downloadQuality

    /** 超分（Anime4K 风格）：默认启用开关。 */
    val srEnabled: StateFlow<Boolean> = repo.superResEnabled

    /** 超分模型档位；旧档位（自写锐化 A/B/C）在 init 里一次性迁移落库。 */
    val srModel: StateFlow<String> = repo.superResModel

    /** 应用主题色（THEME_COLOR_OPTIONS 的 value）。 */
    val themeColor: StateFlow<String> = repo.themeColor

    fun setFsOrientation(value: String) = repo.setFullscreenOrientation(value)

    fun setThemeMode(value: String) = repo.setThemeMode(value)

    fun setThemeColor(value: String) = repo.setThemeColor(value)

    fun setQualityPref(value: String) = repo.setQualityPref(value)

    fun setDownloadQualityPref(value: String) = repo.setDownloadQuality(value)

    fun setSrEnabled(value: Boolean) = repo.setSuperResEnabled(value)

    fun setSrModel(value: String) = repo.setSuperResModel(value)

    /**
     * 设置自定义下载目录；null = 恢复默认（跟随管理器根目录）。
     * 目录名用 DocumentFile 解析（SAF 树 URI 本身不可读），失败时存空名但仍保存 URI。
     * `DocumentFile.fromTreeUri(...).name` 是 SAF Binder IPC，放到 IO 线程
     * （设置页选择器回调在主线程，目录多时会卡一下）；URI 本身先同步落库，
     * 显示名经仓库的 downloadRootName 流广播回 UI。
     */
    fun setDownloadRoot(treeUri: Uri?) {
        if (treeUri == null) {
            repo.setDownloadRoot(null)
            repo.setDownloadRootName(null)
            return
        }
        repo.setDownloadRoot(treeUri.toString())
        viewModelScope.launch(Dispatchers.IO) {
            val name = runCatching {
                DocumentFile.fromTreeUri(app, treeUri)?.name
            }.getOrNull()
            repo.setDownloadRootName(name)
        }
    }

    /** 按 iwara id 查本地已入库的视频（下载或元数据关联过）；无则返回 null。 */
    fun findLocalByIwaraId(id: String?): VideoEntity? =
        id?.takeIf { it.isNotBlank() }?.let { wanted -> rawVideos.firstOrNull { it.iwaraId == wanted } }

    /** 观看历史：按 localUri 查本地已入库的视频（历史行点开时判断"文件还在不在库"）。 */
    fun findLocalByUri(uri: String?): VideoEntity? =
        uri?.takeIf { it.isNotBlank() }?.let { wanted -> rawVideos.firstOrNull { it.localUri == wanted } }

    init {
        // 旧超分档位（自写锐化 "A"/"B"/"C"）一次性迁移到成品算法档位并落回 prefs，
        // 之后 srModel 直接透传仓库的单一真源流，不再每读一次归一化。
        val rawSrModel = repo.getSuperResModel()
        val normalizedSrModel = SuperRes.normalize(rawSrModel)
        if (normalizedSrModel != rawSrModel) repo.setSuperResModel(normalizedSrModel)

        viewModelScope.launch {
            repo.observeVideos().collect { rows ->
                // 多源共存：表里一行一个文件，这里折成"一行一个视频"再往下走。
                // 折组只影响显示与默认播放哪一份，表结构不变（不需要 Room 迁移）；
                // 折错了最多显示不对，不会损坏用户数据。
                val groups = groupLocalSources(rows)
                val collapsed = groups.map { it.primary }
                _localSources.value = groups.associate { it.key to it.sources }
                rawVideos = collapsed
                // 作者二级页订阅的原始列表（不受本地库当前筛选影响）：随 DB 变化立刻反映。
                // 这一步必须写在重算体之外：重算跑在后台且可能被作废，
                //   而 _allVideos 的正确性只取决于 rawVideos，直接在这里赋值更准也更快。
                _allVideos.value = collapsed
                // 内容没变就不换实例 —— 这个 Set 通过 CompositionLocal 下发给**每张
                //   在线卡片**，换新实例会让所有可见卡片重新读一次并重组。DB 变化很频繁
                //   （扫描/下载期间尤甚），而"已下载 id 集合"其实很少真的变。
                val ids = collapsed.mapNotNull { v -> v.iwaraId?.takeIf { id -> id.isNotBlank() } }.toSet()
                if (ids != _downloadedIwaraIds.value) _downloadedIwaraIds.value = ids
                recompute()
            }
        }
        viewModelScope.launch {
            repo.observeTags().collect {
                rawTags = it.sortedBy { t -> t.name.lowercase() }
                recompute()
            }
        }
        viewModelScope.launch {
            ScanState.progress.collect { p ->
                _scanProgress.value = ScanProgress(
                    running = p != null,
                    label = p?.phase ?: "",
                    done = p?.done ?: 0,
                    total = p?.total ?: 0
                )
                // 这里**不调用 recompute()** —— 扫描进度与"库里有哪些视频"无关，
                //   否则每个进度 tick 都要重算一遍全库（最多 6 趟 filter + 排序 + 4 次 groupBy/sort），
                //   是"扫描/导入时掉帧"最直接的来源。进度走 _scanProgress 这条独立流。
            }
        }
        // 两个内容分级开关 + 显示标签 + 本地分级筛选，统一订阅 repo 的**单一真源** ——
        //   设置页改一处，本地库与在线页同时生效（两份内存副本互不通知时，在线页要重启 App 才生效）。
        //   这四个只是 recompute 的输入快照（后台线程读字段），不是对外暴露的第二份状态。
        viewModelScope.launch {
            repo.defaultR18.collect { v ->
                if (v != defaultR18) {
                    defaultR18 = v
                    recompute()
                }
            }
        }
        viewModelScope.launch {
            repo.showR18Tag.collect { v ->
                if (v != showR18Tag) {
                    showR18Tag = v
                    recompute()
                }
            }
        }
        viewModelScope.launch {
            repo.showTags.collect { v ->
                if (v != showTags) {
                    showTags = v
                    recompute()
                }
            }
        }
        viewModelScope.launch {
            repo.localRating.collect { v ->
                if (v != ratingFilter) {
                    ratingFilter = v
                    generation++
                    _uiState.update { it.copy(ratingFilter = v) }
                    recompute()
                }
            }
        }
        viewModelScope.launch {
            repo.hideUnmatched.collect { v ->
                if (v != hideUnmatched) {
                    hideUnmatched = v
                    recompute()
                }
            }
        }
        // 全局筛选器：筛选状态一变就重算本地库列表 ——
        //   本地库与在线各页共用同一份状态，这里让"本地"这条通路跟上。
        //   丢掉首个发射（订阅时的当前值）：进程启动时它必然是默认态，而 DB 首拉紧接着就会算一遍。
        //   （即便丢掉也不会漏：buildFiltered() 每次都**现读** GlobalFilterHolder.value。）
        viewModelScope.launch {
            GlobalFilterHolder.listState.drop(1).collect { recompute() }
        }
    }

    /** 启动时不自动扫描：直接展示已缓存结果，是否更新由手动点击刷新/导入。 */
    fun onStart() {
        // 无操作：数据由 Room 观察自动加载，避免每次启动都触发后台检索。
    }

    fun importFolder(treeUri: Uri) {
        repo.setRoot(treeUri.toString())
        ScanService.start(app)
    }

    fun retryFetchMissing() {
        ScanService.start(app)
    }

    /** 刷新：重扫已保存根目录（找新文件）并补拉缺失元数据。 */
    fun refresh() {
        if (repo.getRoot() != null) {
            ScanService.start(app)
        }
    }

    /**
     * 语言切换后重算界面文案（月/日标签、分组名等缓存值），**不重新扫描**。
     * 由 MainActivity 在 [AppLanguage] 变更后调用；与一次普通筛选重算同价。
     */
    fun onLanguageChanged() {
        recompute()
    }

    /** 手动给某条视频指定 iwara ID。 */
    fun linkIwaraId(video: VideoEntity, id: String) {
        viewModelScope.launch {
            repo.linkIwaraId(video, id)
        }
    }

    /**
     * 仅从本地库移除该条目（不删除视频文件与封面）；重新扫描会把文件重新入库。
     * 与 [permanentlyDelete] 的唯一区别是碰不碰磁盘文件，确认弹窗也据此分两份文案。
     */
    fun removeFromLibrary(video: VideoEntity, onDone: (String?) -> Unit = {}) {
        viewModelScope.launch {
            val error = withContext(Dispatchers.IO) {
                // 清关联 + 删记录收进单个 Room 事务，原子生效。
                runCatching { repo.deleteVideo(video) }.exceptionOrNull()?.let(::deleteFailureMessage)
            }
            onDone(error)
        }
    }

    /**
     * 彻底删除一支本地视频：取消这条视频的待下载任务 → 删文件与封面 → 删库记录。
     *
     * 只删 [video] 这一份源文件，同组其它版本不受影响（版本列表见 [localSourcesOf]）。
     * 任一步失败都保留数据并把原因回报给 [onDone]（非 null 时给用户看）；
     * 成功后 [localSources] 随 observeVideos 自动刷新，不需要手动更新。
     *
     * 待下载任务的取消必须排在删行之前：先删记录的话，下载 worker 出队时会重新登记一条
     * "正在下载"，列表里就多出一条指向已删视频的僵尸任务。
     */
    fun permanentlyDelete(video: VideoEntity, onDone: (String?) -> Unit) {
        viewModelScope.launch {
            var error: String? = null
            withContext(Dispatchers.IO) {
                val plan = planLocalDeletion(
                    video = video,
                    deleteFiles = true,
                    playingLocalUri = LocalPlayback.currentUri
                )
                // 先判能否执行，再动下载任务：被播放守卫拒绝时不应该顺手取消别人的下载。
                if (plan is LocalDeletionPlan.Abort) {
                    error = plan.reason
                } else {
                    cancelPendingDownloadFor(video.iwaraId)
                    error = executeLocalDeletion(
                        plan = plan,
                        deleteFile = { repo.deleteLocalFile(it.localUri) },
                        deleteRow = { repo.deleteVideo(it) }
                    )
                }
            }
            onDone(error)
        }
    }

    /** 取消同一支视频的待下载任务，并清掉它可能留下的半成品。没有任务时也是幂等的。 */
    private suspend fun cancelPendingDownloadFor(iwaraId: String?) {
        val id = iwaraId?.takeIf { it.isNotBlank() } ?: return
        val pending = runCatching { repo.loadPendingDownloads() }.getOrDefault(emptyList())
            .firstOrNull { it.videoId == id }
        // 顺序不能反：先删下载记录的话，worker 出队会重新登记一条 running。
        DownloadService.cancel(id)
        pending?.docUri?.let { repo.deleteLocalFile(it) }
        repo.removePendingDownload(id)
        DownloadState.remove(id)
    }

    private fun deleteFailureMessage(t: Throwable): String =
        t.message ?: tr("删除失败，请重试", "Delete failed; please try again")

    fun setMode(m: LibraryMode) {
        mode = m
        recompute()
    }

    fun selectAuthor(id: String?) {
        selectedAuthorId = id
        selectedTagIds = emptyList()
        selectedTime = null
        selectedFolder = null
        if (id != null) mode = LibraryMode.ALL
        recompute()
    }

    /**
     * 多标签：点一个 tag = **追加**；再点同一个 = **取消**。
     *
     * 语义与在线检索一致 —— 选中多个时要求"**全都含**"（见 [buildFiltered]）。
     * 传 null 表示清空全部 tag 条件（保留给"清筛选"的调用点）。
     */
    fun selectTag(id: String?) {
        if (id == null) {
            selectedTagIds = emptyList()
        } else {
            selectedTagIds = if (selectedTagIds.any { it.equals(id, ignoreCase = true) }) {
                selectedTagIds.filterNot { it.equals(id, ignoreCase = true) }
            } else {
                selectedTagIds + id
            }
            mode = LibraryMode.ALL
        }
        selectedAuthorId = null
        selectedTime = null
        selectedFolder = null
        recompute()
    }

    fun selectTime(bucket: TimeBucket?) {
        selectedTime = bucket
        selectedAuthorId = null
        selectedTagIds = emptyList()
        selectedFolder = null
        if (bucket != null) mode = LibraryMode.ALL
        recompute()
    }

    fun selectFolder(key: String?) {
        selectedFolder = key
        selectedAuthorId = null
        selectedTagIds = emptyList()
        selectedTime = null
        if (key != null) mode = LibraryMode.ALL
        recompute()
    }

    fun clearFilter() {
        selectedAuthorId = null
        selectedTagIds = emptyList()
        selectedTime = null
        selectedFolder = null
        recompute()
    }

    /**
     * 选中排序后的**标签回显**（立即生效，不触发列表重算）。
     *
     * 列表重排在菜单收回动画落定后由调用方触发 [commitSortMode]，这样后台结果写回不会
     * 卡进收回动画里掉帧、让每次收回时长看起来不一样。
     */
    fun previewSortMode(m: SortMode) {
        if (m == sortMode) return
        sortMode = m
        // 与 [setQuery] 同理：先作废在途重算，否则旧快照会把刚回显的标签盖回去。
        generation++
        _uiState.update { it.copy(sortMode = m) }
    }

    /** 收回动画结束后提交排序：重排列表并写回 [UiState]。 */
    fun commitSortMode() {
        recompute()
    }

    fun setSortMode(m: SortMode) {
        val changed = m != sortMode
        previewSortMode(m)
        if (changed) recompute()
    }

    /** 只写仓库真源，界面刷新由 init 里的订阅统一驱动。 */
    fun setShowTags(value: Boolean) {
        repo.setShowTags(value)
    }

    /**
     * 选中分级后的**标签回显**（立即生效，先写单一真源；列表重算留给 [commitRatingFilter]）。
     * 与 [previewSortMode] 同理：重算不能在菜单收回动画途中写回。
     */
    fun previewRatingFilter(value: String) {
        if (value != ratingFilter) {
            ratingFilter = value
            // 同 [previewSortMode]：作废在途重算，别让旧筛选/排序结果盖回标签。
            generation++
            _uiState.update { it.copy(ratingFilter = value) }
        }
        repo.setLocalRating(value)
    }

    /** 收回动画结束后提交分级筛选：按新分级重算列表并写回 [UiState]。 */
    fun commitRatingFilter() {
        recompute()
    }

    fun setRatingFilter(value: String) {
        val changed = value != ratingFilter
        previewRatingFilter(value)
        if (changed) recompute()
    }

    /** 清除分级筛选（返回键逐层清除用，不经过菜单收回，立即重算）。 */
    fun clearRatingFilter() {
        val changed = ratingFilter != "all"
        previewRatingFilter("all")
        if (changed) recompute()
    }

    /**
     * 默认 R18：隐藏分级筛选项并强制只看 R18（在线 + 本地一致）。
     * 只写 repo 的单一真源；内存字段由上面的订阅回调更新（在线页共用同一份）。
     */
    fun setDefaultR18(value: Boolean) {
        repo.setDefaultR18(value)
    }

    /** 卡片是否显示 R18 角标（独立开关）。同样只写单一真源。 */
    fun setShowR18Tag(value: Boolean) {
        repo.setShowR18Tag(value)
    }

    /**
     * 隐藏未匹配的本地视频（本地库主列表只藏，作者桶/作者页不受影响）。
     * 只写 repo 的单一真源；内存快照由 init 里的订阅更新后触发重算。
     */
    fun setHideUnmatched(value: Boolean) {
        repo.setHideUnmatched(value)
    }

    /** Debug 模式开关（开发者细节）。只写单一真源，UI 端经 [debugDetailsFlow] 生效。 */
    fun setDebugDetails(value: Boolean) {
        repo.setDebugDetails(value)
    }

    /* ---------- 半透明材质（外观页两根设置） ---------- */

    /** 材质不透明度窄出口（底栏与角标共用一份设置）。 */
    val glassOpacityFlow: StateFlow<Float> = repo.glassOpacity

    /** 播放页横屏控制条左右内缩（dp，设置 › 通用 的滑条）。 */
    val playerSideInsetFlow: StateFlow<Float> = repo.playerSideInset

    /** 材质方案窄出口（0 关=实心 / 1 半透明（默认）/ 2 液态玻璃）。 */
    val glassModeFlow: StateFlow<Int> = repo.glassMode

    fun setGlassOpacity(value: Float) {
        repo.setGlassOpacity(value)
    }

    fun setGlassMode(value: Int) {
        repo.setGlassMode(value)
    }

    fun setPlayerSideInset(value: Float) {
        repo.setPlayerSideInset(value)
    }

    /**
     * 搜索词：**立刻回显**（输入框不能滞后一个字），**防抖 250ms 后再重算**。
     *
     * 每敲一个键都立刻跑一遍全库重算时，连打 6 个字符就是 6 次
     * 「6 趟 filter + 排序 + 4 次 groupBy/sort」。防抖后只算最后那一次。
     */
    fun setQuery(q: String) {
        if (q == query) return
        query = q
        // 先作废"正在飞"的旧计算，再回显：否则旧计算可能在回显之后、代自增之前落地，
        // 用旧快照把刚敲的词覆盖回去。
        generation++
        // 立即回显：只换一个字段，不触发任何重算（输入框必须跟手）。
        //   update 是 CAS 读改写：与后台重算同时写时不会互相丢更新。
        _uiState.update { it.copy(query = q) }
        queryJob?.cancel()
        queryJob = viewModelScope.launch {
            delay(QUERY_DEBOUNCE_MS)
            recompute()
        }
    }

    /* ---------- 状态计算 ---------- */

    /**
     * 请求一次重算：**输入字段变了就调它**（见 [generation] 处的不变式）。
     *
     * 计算体跑在 [Dispatchers.Default] 而非 `Dispatchers.Main.immediate`（`viewModelScope` 默认）。
     * 全库 filter/排序/分桶跑在主线程上会被这些高频路径触发：搜索逐键、DB 每次变化、以及
     * 每个扫描进度 tick —— 库越大越卡，扫描/搜索时掉帧。
     */
    private fun recompute() {
        val gen = ++generation
        viewModelScope.launch(Dispatchers.Default) {
            val next = try {
                computeState()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                // 单条坏数据不应导致崩溃循环：记录后沿用上一次的界面状态。
                android.util.Log.e("IwaraManager", "recompute failed", t)
                return@launch
            }
            // 只有最新一代允许写回：乱序完成不能让界面回退到旧列表。
            //   代数判断与写回缩进一次 update（CAS）：期间 setQuery 若改了词并递增代，
            //   重试时该判断会读到新代并原样保留当前状态，刚敲的词不会被旧快照盖掉。
            _uiState.update { current -> if (gen == generation) next else current }
        }
    }

    /** 纯计算：读当前字段产出下一份 [UiState]。由 [recompute] 丢到后台线程调用。 */
    private fun computeState(): UiState {
        val buckets = buckets()
        val filtered = buildFiltered()
        // 分类视图的桶列表也响应搜索词（见 filterBucket）——
        //   四个分类 tab 与「全部」视图共用同一份 query。分段标记必须跟着过滤后的列表走，
        //   否则滚动条下标与可见列表错位；activeFilterFor 仍用全量 authors（按 id 找当前筛选）。
        val folders = filterBucket(buckets.folders, query) { it.name }
        val authors = filterBucket(buckets.authors, query) { it.name }
        val times = filterBucket(buckets.times, query) { it.label }
        val tagBuckets = filterBucket(buckets.tagBuckets, query) { it.name }
        return UiState(
            videos = filtered.first,
            folders = folders,
            authors = authors,
            timeBuckets = times,
            tags = tagBuckets,
            mode = mode,
            activeFilter = activeFilterFor(authors, times),
            sortMode = sortMode,
            showTags = showTags,
            query = query,
            ratingFilter = ratingFilter,
            defaultR18 = defaultR18,
            showR18Tag = showR18Tag,
            hiddenByFilter = filtered.second,
            selectedTags = selectedTagIds,
            // 分段标记随 UiState 在后台线程算（见 UiState 字段注释）。
            videoMarkers = buildMarkers(filtered.first) { videoSection(it, sortMode) },
            folderMarkers = buildMarkers(folders) { bucketSection(it.name, it.count, sortMode) },
            authorMarkers = buildMarkers(authors) { bucketSection(it.name, it.count, sortMode) },
            timeMarkers = buildMarkers(times) { timeBucketSection(it, sortMode) }
        )
    }

    /** 当前筛选条件的展示文案（选中作者 / 时间桶 / 标签 / 文件夹四选一）。 */
    private fun activeFilterFor(
        authors: List<AuthorBucket>,
        times: List<TimeBucket>
    ): ActiveFilter? = when {
        selectedAuthorId != null -> {
            val a = authors.find { it.id == selectedAuthorId }
            ActiveFilter(a?.name ?: tr("作者", "Author"), LibraryMode.AUTHOR)
        }
        selectedTime != null -> {
            // 从本次重算的时间桶里取同 key 的新标签：切语言后旧 TimeBucket 仍带旧语言文案。
            val t = selectedTime!!
            ActiveFilter(times.find { it.key == t.key }?.label ?: t.label, LibraryMode.TIME)
        }
        // 多标签：多个 tag 拼成一条 chip 文案（清除时去掉全部 tag 条件）
        selectedTagIds.isNotEmpty() -> ActiveFilter(
            selectedTagIds.joinToString(" + "),
            LibraryMode.TAG
        )
        selectedFolder != null -> ActiveFilter(
            selectedFolder.takeIf { it != ROOT_FOLDER_KEY } ?: tr("（根目录）", "(Root)"),
            LibraryMode.FOLDER
        )
        else -> null
    }

    /**
     * 四个分类桶（作者 / 时间 / 文件夹 / 标签）的**记忆化快照**。
     *
     * 这四个计算**只依赖 `rawVideos` + `rawTags` + `sortMode` + 界面语言**，与搜索词和各类筛选
     * **完全无关**，但每敲一个键、每次 DB 变化、每次切换筛选都会把它们连同 `rawVideos` 的
     * 多次遍历一起重算一遍。这里按"输入换没换"缓存：失效判据用**引用相等**
     * （两个列表都是 DAO 整体替换的，`===` 就够，不需要 O(n) 的 equals）。
     */
    private class BucketSnapshot(
        val videos: List<VideoEntity>,
        val tags: List<TagEntity>,
        val sort: SortMode,
        /**
         * **解析后的语言**（[AppLanguage.isEnglish]），不是 LanguageMode：
         * SYSTEM 模式下设备语言变化时 mode 仍是 SYSTEM，只比 mode 会让快照带着旧语言存活整个会话。
         */
        val english: Boolean,
        val authors: List<AuthorBucket>,
        val times: List<TimeBucket>,
        val folders: List<FolderBucket>,
        val tagBuckets: List<TagBucket>
    )

    /** 只在后台计算线程读写（缓存跨线程可见性靠 @Volatile；并发重算互相写同一个值，无副作用）。 */
    @Volatile
    private var bucketSnapshot: BucketSnapshot? = null

    private fun buckets(): BucketSnapshot {
        val cached = bucketSnapshot
        if (cached != null &&
            cached.videos === rawVideos &&
            cached.tags === rawTags &&
            cached.sort == sortMode &&
            cached.english == AppLanguage.isEnglish
        ) {
            return cached
        }
        return BucketSnapshot(
            videos = rawVideos,
            tags = rawTags,
            sort = sortMode,
            english = AppLanguage.isEnglish,
            authors = buildAuthors(),
            times = buildTimeBuckets(),
            folders = buildFolders(),
            tagBuckets = buildTagBuckets()
        ).also { bucketSnapshot = it }
    }

    /**
     * 当前筛选条件下的最终列表 + 被任意一层（搜索 / 分类 / 全局筛选）隐藏的条数
     * （`first` = 列表，`second` = 隐藏数；见 [hiddenByFilterCount]）。
     *
     * 用 Pair 回传而不是写成员字段：本方法跑在后台计算线程、可能有两代并存在飞，
     * 成员字段会被后一代覆写，而 Pair 是这个调用的**局部结果**，天然不会有这个竞态。
     */
    private fun buildFiltered(): Pair<List<VideoEntity>, Int> {
        var list = rawVideos
        selectedAuthorId?.let { id -> list = list.filter { authorKeyOf(it) == id } }
        // 多标签：选中的每一个都要命中（**全都含**，与在线检索/网站一致）。
        if (selectedTagIds.isNotEmpty()) {
            val wanted = selectedTagIds
            list = list.filter { v -> wanted.all { hasTag(v, it) } }
        }
        selectedFolder?.let { k -> list = list.filter { topFolderKey(it) == k } }
        selectedTime?.let { b ->
            list = if (b.key == TIME_UNKNOWN_KEY) {
                list.filter { it.createdAt == null }
            } else {
                list.filter { v -> v.createdAt != null && v.createdAt in b.startEpochMs until b.endEpochMs }
            }
        }
        // 分级筛选：「默认 R18」开启时强制 ecchi；未匹配/未知分级的本地视频按 R18 归类。
        val ratingWanted = effectiveRatingFilter()
        if (ratingWanted != "all") {
            list = list.filter { localRatingOf(it) == ratingWanted }
        }
        if (query.isNotBlank()) {
            // 匹配规则收口到 matchesQuery —— 覆盖 fileName / authorId / iwaraId
            //   （未匹配元数据的视频卡片上显示的就是文件名；ID 类字段用于"拿 id 找片"场景）。
            list = list.filter { matchesQuery(it, query) }
        }
        // 全局筛选器：**最后一道**关卡 —— 无论上面筛成什么，最终列表都要过它。
        //   放在排序之前：先筛小再排，排序的开销也跟着降。取键统一走 `localVideoKeys`
        //   （名字 = 标题/文件名，标签 = tagsCsv），与在线各页共用同一套规则（见 data/GlobalFilter.kt）。
        val rawCount = rawVideos.size
        // 「隐藏未匹配的视频」：只藏 iwaraId 为空的（有 id 但元数据未拉到的是瞬态，不藏）。
        if (hideUnmatched) {
            list = list.filter { !it.iwaraId.isNullOrBlank() }
        }
        list = list.filterBy(GlobalFilterHolder.value, ::localVideoKeys)

        // 排序统一走 VideoSorter 纯函数（可单元测试）。
        // 「被藏掉的条数」按**原始库 → 最终列表**的总差值算：搜索词 / 分类筛选 / 隐藏未匹配 /
        //   全局筛选器任何一层藏掉的都计入（见 hiddenByFilterCount），空态才不会把"搜索无结果"
        //   误显示成"库里还没有视频，请导入"。
        return VideoSorter.sortVideos(list, sortMode) to hiddenByFilterCount(rawCount, list.size)
    }

    /** 取相对路径的第一段作为顶级文件夹，用于文件夹分类；根目录视频归入 ROOT_FOLDER_KEY。 */
    private fun topFolderKey(v: VideoEntity): String =
        v.relPath?.substringBefore('/')?.takeIf { it.isNotBlank() } ?: ROOT_FOLDER_KEY

    /** 文件夹分类：按顶级文件夹分组。 */
    private fun buildFolders(): List<FolderBucket> {
        val buckets = rawVideos.groupBy { topFolderKey(it) }
            .map { (k, vs) ->
                FolderBucket(
                    key = k,
                    name = k.takeIf { it != ROOT_FOLDER_KEY } ?: tr("（根目录）", "(Root)"),
                    count = vs.size
                )
            }
        return VideoSorter.sortFolderBuckets(buckets, sortMode)
    }

    /**
     * 作者分组：**未匹配到 iwara**（无 authorId）的本地视频也入组，统一归到「未指定」。
     * 若用 `filter { it.authorId != null }` 把它们整个滤掉，它们在「作者」分类里会完全看不到。
     */
    private fun buildAuthors(): List<AuthorBucket> {
        val list = rawVideos
            .groupBy { authorKeyOf(it) }
            .map { (key, vs) ->
                AuthorBucket(
                    id = key,
                    name = if (key == UNKNOWN_AUTHOR_KEY) UNKNOWN_AUTHOR_NAME
                    else vs.firstNotNullOfOrNull { v -> v.author?.takeIf { it.isNotBlank() } } ?: key,
                    count = vs.size
                )
            }
        return VideoSorter.sortAuthorBuckets(list, sortMode)
    }

    /** 分级的**生效值**：默认 R18 开启时恒为 ecchi，否则用手选值。 */
    private fun effectiveRatingFilter(): String = if (defaultR18) "ecchi" else ratingFilter

    /**
     * 一条本地视频的分级：显式 general 才算「一般」，其余（ecchi / 未知 / 未匹配到 iwara）
     * 一律按 R18 归类（无法匹配的本地视频归「未指定」、分级为 R18）。
     */
    private fun localRatingOf(v: VideoEntity): String =
        if (v.rating?.equals("general", true) == true) "general" else "ecchi"

    /** 作者分组键：无 authorId 的本地视频归到「未指定」桶。public 以便作者二级页共用。 */
    fun authorKeyOf(v: VideoEntity): String = LocalAuthorVideos.keyOf(v)

    /**
     * 作者二级页「视频」栏的**本地部分**：按 [key]（= [authorKeyOf] 的分组键）过滤，
     * 并**固定按发布最新 → 最旧**排序 —— 这段排序不跟随本地库的排序设置。
     *
     * [source] 默认取 [allVideos]，便于单测直接喂数据。
     */
    fun localVideosOfAuthor(key: String, source: List<VideoEntity> = _allVideos.value): List<VideoEntity> =
        LocalAuthorVideos.of(source, key)

    /**
     * 播放页「相关推荐」的本地部分：同作者优先，空则回退同标签；
     * 均不含当前视频本身，按发布/入库时间倒序，最多 [max] 条。纯本地计算，无网络。
     */
    fun localRelatedOf(video: VideoEntity, max: Int = RELATED_VIDEO_MAX): List<VideoEntity> {
        val others = rawVideos.asSequence().filter { it.localUri != video.localUri }
        val sameAuthor = others
            .filter { authorKeyOf(it) == authorKeyOf(video) }
            .sortedByDescending { it.createdAt ?: it.addedAt }
            .take(max)
            .toList()
        if (sameAuthor.isNotEmpty()) return sameAuthor
        val wanted = video.tagsCsv?.split(",")?.filter { it.isNotBlank() }.orEmpty()
        if (wanted.isEmpty()) return emptyList()
        return others
            .filter { v -> wanted.any { hasTag(v, it) } }
            .sortedByDescending { it.createdAt ?: it.addedAt }
            .take(max)
            .toList()
    }

    private fun buildTagBuckets(): List<TagBucket> {
        // 单次遍历统计各标签出现次数，避免 O(标签 × 视频) 的重复拆分拖慢主线程（点击分类卡顿的主因）。
        val counts = HashMap<String, Int>()
        // 同一趟遍历顺手收「本地出现过的标签名」（按小写去重、保留原样大小写）——
        //   全局筛选面板「标签·精确」的联想候选要用它，这样零额外开销（见 [localTagNames]）。
        val names = HashMap<String, String>()
        for (v in rawVideos) {
            val csv = v.tagsCsv ?: continue
            for (raw in csv.split(",")) {
                if (raw.isBlank()) continue
                val key = raw.lowercase()
                counts[key] = (counts[key] ?: 0) + 1
                names.putIfAbsent(key, raw.trim())
            }
        }
        // 只在内容真的变了才换实例（它是一条独立流，换实例 = 订阅方重组一次）。
        val sorted = names.values.sortedBy { it.lowercase() }
        if (sorted != _localTagNames.value) _localTagNames.value = sorted
        val list = rawTags.map { t ->
            TagBucket(t.id, t.name, counts[t.id.lowercase()] ?: 0)
        }
        return VideoSorter.sortTagBuckets(list, sortMode)
    }

    private fun buildTimeBuckets(): List<TimeBucket> {
        val zone = ZoneId.systemDefault()
        val withDate = rawVideos.filter { it.createdAt != null }
        val dated = withDate.groupBy { v ->
            YearMonth.from(Instant.ofEpochMilli(v.createdAt!!).atZone(zone))
        }.map { (ym, vs) ->
            val start = ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val end = ym.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
            TimeBucket(
                key = ym.toString(),
                label = tr(
                    "${ym.year}年${ym.monthValue}月",
                    DateTimeFormatter.ofPattern("MMM yyyy", AppLanguage.locale).format(ym)
                ),
                startEpochMs = start,
                endEpochMs = end,
                count = vs.size
            )
        }

        val unknownCount = rawVideos.count { it.createdAt == null }
        val unknown = if (unknownCount > 0) {
            listOf(
                TimeBucket(
                    key = TIME_UNKNOWN_KEY,
                    label = tr("未识别时间", "Unknown date"),
                    startEpochMs = 0,
                    endEpochMs = 0,
                    count = unknownCount
                )
            )
        } else emptyList()

        return VideoSorter.sortTimeBuckets(dated, unknown, sortMode)
    }

    private fun hasTag(v: VideoEntity, tag: String): Boolean =
        v.tagsCsv?.split(",")?.any { it.equals(tag, true) } == true

    companion object {
        /** 搜索防抖窗口（毫秒）：输入框本身立刻回显，只把"重算"推迟到这里。 */
        private const val QUERY_DEBOUNCE_MS = 250L

        /** 播放页「相关推荐」本地部分的最大条数。 */
        private const val RELATED_VIDEO_MAX = 12

        private const val TIME_UNKNOWN_KEY = "__unknown__"
        private const val ROOT_FOLDER_KEY = "__root__"

        /** 无 authorId（未匹配到 iwara）的本地视频统一归到这个分组键。 */
        const val UNKNOWN_AUTHOR_KEY = "__unknown_author__"

        /** 上面那个分组的显示名（随界面语言变化，供 UI 与单测读取）。 */
        val UNKNOWN_AUTHOR_NAME: String get() = tr("未指定", "Unspecified")
    }
}

/**
 * 本地库空态的"被筛掉条数"：**原始库条数 − 当前可见条数**。
 *
 * 搜索词、作者/标签/文件夹/时间/分级筛选、隐藏未匹配、全局筛选器任何一层藏掉的都计入。
 * 只统计最后一道全局筛选会让"搜索没有结果"被误显示成"还没有视频，导入本地文件夹开始管理"
 * （连同导入按钮），用户会以为搜索坏了。原始库为空时结果恒为 0。
 */
internal fun hiddenByFilterCount(rawCount: Int, visibleCount: Int): Int =
    (rawCount - visibleCount).coerceAtLeast(0)
