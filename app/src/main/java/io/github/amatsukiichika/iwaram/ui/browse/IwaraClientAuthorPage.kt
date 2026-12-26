package io.github.amatsukiichika.iwaram.ui.browse

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.reflect.TypeToken
import io.github.amatsukiichika.iwaram.DownloadService
import io.github.amatsukiichika.iwaram.IwaraApp
import io.github.amatsukiichika.iwaram.data.IwaraAccount
import io.github.amatsukiichika.iwaram.data.IwaraBrowseService
import io.github.amatsukiichika.iwaram.data.IwaraClient
import io.github.amatsukiichika.iwaram.data.IwaraComment
import io.github.amatsukiichika.iwaram.data.IwaraCommentBody
import io.github.amatsukiichika.iwaram.data.IwaraFollowEdge
import io.github.amatsukiichika.iwaram.data.IwaraImageItem
import io.github.amatsukiichika.iwaram.data.IwaraPlaylist
import io.github.amatsukiichika.iwaram.data.IwaraPlaylistBody
import io.github.amatsukiichika.iwaram.data.IwaraPostItem
import io.github.amatsukiichika.iwaram.data.IwaraProfileData
import io.github.amatsukiichika.iwaram.data.IwaraSession
import io.github.amatsukiichika.iwaram.data.IwaraSign
import io.github.amatsukiichika.iwaram.data.IwaraTag
import io.github.amatsukiichika.iwaram.data.IwaraVideoItem
import io.github.amatsukiichika.iwaram.data.VideoEntity
import io.github.amatsukiichika.iwaram.data.describeIwaraError
import io.github.amatsukiichika.iwaram.data.ensureIwaraSuccess
import io.github.amatsukiichika.iwaram.data.GlobalFilterHolder
import io.github.amatsukiichika.iwaram.data.parseIwaraDate
import io.github.amatsukiichika.iwaram.ui.DiagLog
import io.github.amatsukiichika.iwaram.ui.QualityOption
import java.util.WeakHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/* ---------- 作者页域（原 IwaraClientViewModel 方法，扩展函数形式） ---------- */

/* ---------- 作者页请求域：并发闸门 + 资料请求重试 ---------- */

/**
 * 作者页最多同时占用 2 条连接。
 *
 * 一次作者页会同时想发：资料 1 个 + 头部计数 3 个 + 关注打底一串 + 各分段分页。
 * OkHttp 每主机只复用 5 条连接，全并发会把连接池顶满、让分页在后面排队；
 * 限成 2 条后资料/计数不再和分段抢连接，最坏只是慢一轮。
 */
private val authorPageRequests = Semaphore(2)

/** 作者页网络请求统一入口：在并发闸门内走 [IwaraClient.call]（保留主/备域回退）。 */
private suspend fun <T> authorPageCall(block: suspend (IwaraBrowseService) -> T): T =
    authorPageRequests.withPermit { IwaraClient.call(block) }

/** 资料请求最多尝试次数：首次 + 可重试错误重试 1 次。 */
private const val PROFILE_MAX_ATTEMPTS = 2

/** 重试前等一小会儿：429/5xx 多是瞬时故障，立刻重试容易再撞同一状态。 */
private const val PROFILE_RETRY_DELAY_MS = 500L

/**
 * 拉作者资料：429 / 5xx 重试一次，其余错误（401/404 等）直接抛给调用方。
 * 判定逻辑 [retryableProfileError] 在 IwaraProfileTarget.kt（有单测）。
 */
private suspend fun IwaraClientViewModel.requestIwaraProfile(handle: String): IwaraProfileData {
    var attempt = 1
    while (true) {
        try {
            val json = authorPageCall { it.profileRaw(handle) }
            if (repo.debugDetails.value) {
                // 诊断：只在开发者模式输出字段名 / 类型 / 关系类字段，不含任何个人数据。
                diagnoseJsonStructure("profile", json).forEach { DiagLog.log("Follow", it) }
            }
            return IwaraClient.gson.fromJson(json, IwaraProfileData::class.java)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            if (attempt >= PROFILE_MAX_ATTEMPTS) throw t
            attempt++
            if (!retryableProfileError((t as? retrofit2.HttpException)?.code())) throw t
            delay(PROFILE_RETRY_DELAY_MS)
        }
    }
}

/* ---------- 关注列表打底失败冷却 ---------- */

/** 打底失败记录：哪个账号、何时失败（按 ViewModel 实例隔离，换账号不受旧冷却影响）。 */
private data class FollowSeedFailure(val userId: String, val atMs: Long)

private val followSeedFailures = WeakHashMap<IwaraClientViewModel, FollowSeedFailure>()

/** 读失败时间；账号变了（userId 不同）当作没失败过。 */
private fun IwaraClientViewModel.followSeedFailureAt(userId: String): Long? =
    synchronized(followSeedFailures) {
        followSeedFailures[this]?.takeIf { it.userId == userId }?.atMs
    }

private fun IwaraClientViewModel.recordFollowSeedFailure(userId: String) {
    synchronized(followSeedFailures) {
        followSeedFailures[this] = FollowSeedFailure(userId, System.currentTimeMillis())
    }
}

private fun IwaraClientViewModel.clearFollowSeedFailure() {
    synchronized(followSeedFailures) { followSeedFailures.remove(this) }
}

/**
 * 关注/好友列表打底：最多翻 5 页「我关注了谁」记进 [IwaraClientViewModel.followStates]，
 * 并把好友作者记进 [IwaraClientViewModel.friendStates]（私密视频访问权）。
 *
 * 好友只认 iwara 的真实好友关系（`/user/{我}/friends`）。**不接受"互相关注"近似**：
 * 互关与好友是两套关系，用互关推断会把能播/不能播的私密视频都判错。
 * 并发调用只真正发一轮请求（single-flight）；失败后 5 分钟内不再重试
 * （[FOLLOW_SEED_RETRY_COOLDOWN_MS]），冷却过后自动允许重来 —— 失败不会把关注按钮永久卡死。
 */
internal suspend fun IwaraClientViewModel.ensureFollowStatesSeeded() {
    if (followSeeded && friendsSeeded) return
    followSeedMutex.withLock {
        // 等锁期间可能已经打底完成 / 刚失败进冷却：再判一次，保证并发只真正发一轮。
        if (followSeeded && friendsSeeded) return
        // 等锁期间也可能换了账号：代际先取、账号 id 后读——中途登出会让 id 变空，
        // 中途换号会让代际对不上，两条都不会把上一个账号的结果写进新会话。
        val epoch = sessionEpoch.get()
        val myId = _session.value.userId.takeIf { it.isNotBlank() } ?: return
        if (accountResultIsStale(epoch, sessionEpoch.get())) return
        // 先恢复本账号上次留下的待办（请求制的真实状态，重启不能丢）。
        hydratePendingFriendStates(myId)
        // 好友打底与关注列表相互独立：关注列表失败不能连带跳过好友判定。
        if (!friendsSeeded) seedFriendAccess(myId, epoch)
        if (!followSeeded &&
            followSeedRetryAllowed(followSeedFailureAt(myId), System.currentTimeMillis())
        ) {
            runCatching {
                for (page in 0 until IwaraClientViewModel.FOLLOW_SEED_MAX_PAGES) {
                    val edges: List<IwaraFollowEdge> = authorPageCall {
                        it.following(myId, page, IwaraClientViewModel.PAGE_LIMIT).results.orEmpty()
                    }
                    // 请求期间登出/换号：停止翻页，且不置 followSeeded（新账号要重拉自己的）。
                    if (accountResultIsStale(epoch, sessionEpoch.get())) return@runCatching
                    edges.mapNotNull { e -> e.asAccount()?.id }.forEach { id -> followStates[id] = true }
                    // 不满一页说明到底了（与 loadFollowing 的判定一致）。
                    if (edges.size < IwaraClientViewModel.PAGE_LIMIT) break
                }
                if (accountResultIsStale(epoch, sessionEpoch.get())) return@runCatching
                followSeeded = true
                clearFollowSeedFailure()
            }.onFailure {
                // 取消原样上抛：打底只是尽力而为，但不能把取消伪装成"打底失败"记进日志。
                if (it is CancellationException) throw it
                recordFollowSeedFailure(myId)
                DiagLog.log("Follow", "关注列表打底失败: ${it.message ?: it.javaClass.simpleName}")
            }
        }
    }
}

/**
 * 好友列表打底（私密视频访问权）：只认 `GET /user/{我}/friends`。
 *
 * 成功才置 [IwaraClientViewModel.friendsSeeded]：列表里的私密视频据此在**加载时**立即判断
 * "好友可播 / 非好友受限"，不必点进播放页等 403。端点不可用时保持未打底，
 * 封面不按"非好友"推断，避免把能播的私密视频误标 —— 互关不等于好友，不做近似。
 * 好友请求的「待办」边（带 pending 标记的）单独记进 [IwaraClientViewModel.pendingFriendStates]，
 * 不算好友、不授予私密视频访问权。
 *
 * 好友可能超过一页：按服务端 `count` 一直翻到末尾，最多
 * [IwaraClientViewModel.FRIEND_SEED_MAX_PAGES] 页。翻到上限仍未到底时
 * [IwaraClientViewModel.friendsComplete] 保持 false，未知作者不再按"非好友"锁定；
 * 已知好友仍然豁免 —— 宁可不标，也不把能播的视频标错。
 *
 * [epoch] 由 [ensureFollowStatesSeeded] 在持锁后捕获：网络期间登出/换号，整份结果丢弃。
 * 策略与取舍见 docs/decisions/0048-private-video-access-from-friends.md。
 */
private suspend fun IwaraClientViewModel.seedFriendAccess(myId: String, epoch: Long) {
    if (friendsSeeded) return
    if (System.currentTimeMillis() < friendSeedRetryAtMs) return
    val seed = try {
        fetchFriendSeed(myId)
    } catch (t: Throwable) {
        if (t is CancellationException) throw t
        // 端点不存在 / 网络失败都走这里：记录原因（诊断面板可查），冷却后重试。
        DiagLog.log("Follow", "好友列表打底失败: ${t.message ?: t.javaClass.simpleName}")
        friendSeedRetryAtMs = System.currentTimeMillis() + FOLLOW_SEED_RETRY_COOLDOWN_MS
        return
    }
    // 网络期间登出/换号：结果属于上一个账号，整份丢弃；新账号会重新打底。
    if (!applyFriendSeedResult(
            epoch,
            sessionEpoch.get(),
            seed.acceptedIds,
            seed.pendingIds,
            friendStates,
            pendingFriendStates
        )
    ) return
    friendsSeeded = true
    friendsComplete = seed.complete
    persistPendingFriendStates()
    // 只记数量与端点来源（不含任何账号 id / 用户名）：设备端排查待办识别用。
    DiagLog.log("Follow", "好友打底：已通过 ${seed.acceptedIds.size}，待办 ${seed.pendingIds.size}（待办来源=$pendingFriendSource）")
}

/**
 * 拉取「我的好友 + 待处理好友请求」整份列表（可能多页）。
 *
 * 每条边按 [friendEdgeState] 分成已通过 / 待办两组；服务端不返回状态字段时全部按已通过
 * （与旧行为一致）。`results` 缺失视为失败（抛错），不能当成"没有好友"。
 */
private suspend fun IwaraClientViewModel.fetchFriendSeed(myId: String): FriendSeedResult {
    val allIds = LinkedHashSet<String>()
    val acceptedIds = LinkedHashSet<String>()
    val pendingIds = LinkedHashSet<String>()
    var complete = false
    val debugDiagnostics = repo.debugDetails.value
    for (page in 0 until IwaraClientViewModel.FRIEND_SEED_MAX_PAGES) {
        val json = authorPageCall {
            it.friends(myId, page, IwaraClientViewModel.PAGE_LIMIT)
        }
        if (page == 0 && debugDiagnostics) {
            // 诊断：好友页结构（只含字段名 / 类型 / 关系枚举值，不含个人数据）。
            diagnoseJsonStructure("friends", json).forEach { DiagLog.log("Follow", it) }
        }
        // 2xx 但结构不符（缺少 results）按失败处理：不能当成"没有好友"，
        // 否则每一支私密视频都会被判成非好友而锁上。
        val parsed = parseFriendPage(json, myId) ?: error("/friends response has no results")
        // 待办优先于已通过：同一条边被任何信号标成待办，就不当作已通过好友。
        val pagePending = parsed.pendingIds.toSet()
        acceptedIds.removeAll(pagePending)
        pendingIds.addAll(pagePending)
        for (id in parsed.acceptedIds) {
            if (id !in pendingIds) acceptedIds.add(id)
        }
        allIds.addAll(acceptedIds)
        allIds.addAll(pendingIds)
        if (friendPageReachedEnd(
                fetchedCount = allIds.size,
                pageSize = parsed.edgeCount,
                totalCount = parsed.totalCount,
                pageLimit = IwaraClientViewModel.PAGE_LIMIT
            )
        ) {
            complete = true
            break
        }
    }
    acceptedIds.removeAll(pendingIds)
    // 待处理好友请求若是独立端点：候选按顺序探测一次，命中后本会话复用。
    // 端点不存在 / 结构不符都静默跳过，不影响好友表；全部不可用时退回本地持久化的待办记录。
    // 只在开发者模式探测（未命中时把候选结果与结构写进日志，便于设备端确认真实端点）；
    // 正常模式不发这串推测性请求，本会话已确认的来源照旧复用。
    val source = pendingFriendSource
    if (source != PENDING_FRIEND_SOURCE_NONE && (debugDiagnostics || source >= 0)) {
        val candidates = if (source >= 0) listOf(source) else PENDING_FRIEND_CANDIDATES.indices.toList()
        var chosen = -1
        val extraPending = LinkedHashSet<String>()
        for (idx in candidates) {
            val probe = probePendingFriendEndpoint(myId, idx)
            if (debugDiagnostics) {
                DiagLog.log("Follow", "待办探测 ${PENDING_FRIEND_CANDIDATES[idx]} -> ${probe.status}")
                probe.structure.forEach { DiagLog.log("Follow", it) }
            }
            if (probe.ids != null) {
                if (chosen < 0) chosen = idx
                // 独立待办端点只补充「不在已通过好友表里」的 id：好友表是已通过的权威来源。
                extraPending.addAll(probe.ids.filterNot { it in acceptedIds })
            }
        }
        if (chosen >= 0) {
            pendingFriendSource = chosen
            pendingIds.addAll(extraPending)
            acceptedIds.removeAll(extraPending)
        } else if (source == PENDING_FRIEND_SOURCE_UNKNOWN) {
            pendingFriendSource = PENDING_FRIEND_SOURCE_NONE
        }
    }
    return FriendSeedResult(acceptedIds.toList(), pendingIds.toList(), complete)
}

/** 待处理好友请求的候选端点（诊断构建会全部探测并记录结果）。 */
private val PENDING_FRIEND_CANDIDATES = listOf(
    "user/{id}/friends/pending",
    "user/{id}/friends/requests",
    "user/{id}/friend-requests",
    "user/{id}/friends/outgoing",
    "user/{id}/friends/requested",
    "user/{id}/friendRequests",
    "user/{id}/pending-friends",
    "friends/requests"
)

private data class PendingProbeResult(
    val ids: List<String>?,
    val status: String,
    val structure: List<String>
)

/** 探测一个候选待办端点：解析出 id 列表（可能为空）或记录失败原因与响应结构。 */
private suspend fun IwaraClientViewModel.probePendingFriendEndpoint(
    myId: String,
    index: Int
): PendingProbeResult {
    return try {
        val json = authorPageCall {
            when (index) {
                0 -> it.pendingFriends(myId, 0, IwaraClientViewModel.PAGE_LIMIT)
                1 -> it.friendRequestsViaCollection(myId, 0, IwaraClientViewModel.PAGE_LIMIT)
                2 -> it.friendRequestsViaResource(myId, 0, IwaraClientViewModel.PAGE_LIMIT)
                3 -> it.pendingFriendsOutgoing(myId, 0, IwaraClientViewModel.PAGE_LIMIT)
                4 -> it.pendingFriendsRequested(myId, 0, IwaraClientViewModel.PAGE_LIMIT)
                5 -> it.friendRequestsCamel(myId, 0, IwaraClientViewModel.PAGE_LIMIT)
                6 -> it.pendingFriendsHyphen(myId, 0, IwaraClientViewModel.PAGE_LIMIT)
                else -> it.friendRequestsRoot(0, IwaraClientViewModel.PAGE_LIMIT)
            }
        }
        val ids = parsePendingFriendIds(json, myId)
        val structure = diagnoseJsonStructure("p$index", json)
        PendingProbeResult(
            ids = ids,
            status = if (ids != null) "ok n=${ids.size}" else "200-unparsed",
            structure = structure
        )
    } catch (t: Throwable) {
        if (t is CancellationException) throw t
        val code = (t as? retrofit2.HttpException)?.code()
        PendingProbeResult(
            ids = null,
            status = "err ${t.javaClass.simpleName}" + (code?.let { "($it)" } ?: ""),
            structure = emptyList()
        )
    }
}

/** 好友列表打底结果：已通过 id、待办 id、是否已完整翻到末尾。 */
private data class FriendSeedResult(
    val acceptedIds: List<String>,
    val pendingIds: List<String>,
    val complete: Boolean
)

/**
 * 这一页之后好友列表是否已经到底（纯函数，单测见 IwaraClientResponseTest）。
 *
 * 满页不等于到底：服务端给了总数就按总数判断，否则只有不满一页才算到底。
 * 翻到页数上限仍未到底时由调用方按"列表不完整"处理。
 */
internal fun friendPageReachedEnd(
    fetchedCount: Int,
    pageSize: Int,
    totalCount: Int?,
    pageLimit: Int
): Boolean = pageSize < pageLimit || (totalCount != null && fetchedCount >= totalCount)

/**
 * 把好友列表结果写进账号级状态；代际已变（登出/换号）时整份丢弃并返回 false。
 * 纯状态操作，单测见 AccountScopedStateResetTest。
 *
 * **不能 clear**：好友在 app 里只能加不能删，打底请求在途期间用户刚通过 [addFriend]
 * 写进来的待办不能被迟到的服务端快照抹掉（否则按钮跳回「添加好友」、私密视频重新上锁）。
 * 服务端明确返回「已通过」的 id 从待办里移除并记为好友；明确标为待办的 id 不算好友
 * （不授予私密视频访问权）。换号 / 登出时由 resetAccountScopedState 整份清空，
 * 代际校验已经挡住旧账号结果。
 */
internal fun applyFriendSeedResult(
    capturedEpoch: Long,
    currentEpoch: Long,
    acceptedIds: Collection<String>,
    pendingIds: Collection<String>,
    friendStates: MutableMap<String, Boolean>,
    pendingFriendStates: MutableMap<String, Boolean>
): Boolean {
    if (accountResultIsStale(capturedEpoch, currentEpoch)) return false
    acceptedIds.forEach { id ->
        friendStates[id] = true
        pendingFriendStates.remove(id)
    }
    pendingIds.forEach { id ->
        if (id !in acceptedIds) {
            friendStates.remove(id)
            pendingFriendStates[id] = true
        }
    }
    return true
}

/**
 * 打开作者页时刷新「待办」状态：作者在待办里就重拉一次好友表，看对方是否已通过。
 *
 * 打底每会话只跑一次（[IwaraClientViewModel.friendsSeeded]），不能反映本会话里对方后来的通过；
 * 这里只在该作者仍是待办时补拉，带 [FRIEND_REFRESH_COOLDOWN_MS] 冷却，失败不影响页面。
 */
internal suspend fun IwaraClientViewModel.refreshPendingFriendState(authorId: String) {
    ensureFollowStatesSeeded()
    if (pendingFriendStates[authorId] != true) return
    val now = System.currentTimeMillis()
    if (now - friendRefreshAtMs < FRIEND_REFRESH_COOLDOWN_MS) return
    val epoch = sessionEpoch.get()
    val myId = _session.value.userId.takeIf { it.isNotBlank() } ?: return
    if (accountResultIsStale(epoch, sessionEpoch.get())) return
    friendRefreshAtMs = now
    val seed = try {
        fetchFriendSeed(myId)
    } catch (t: Throwable) {
        if (t is CancellationException) throw t
        return
    }
    if (!applyFriendSeedResult(
            epoch,
            sessionEpoch.get(),
            seed.acceptedIds,
            seed.pendingIds,
            friendStates,
            pendingFriendStates
        )
    ) return
    friendsSeeded = true
    friendsComplete = seed.complete
    persistPendingFriendStates()
}

/** 待办刷新冷却：避免每次打开作者页都翻一整遍好友列表。 */
private const val FRIEND_REFRESH_COOLDOWN_MS = 20_000L

/**
 * 作者页「资料 + 关注打底」。
 *
 * [target] 是归一后的作者参数（见 [iwaraProfileTargetOf]）：只有 UUID 时不打 /profile，
 * 直接回调 null（页面用 UUID 拉内容）；只有 handle 时打一次资料（429/5xx 自动重试 1 次）。
 *
 * 打底与资料请求**互不依赖**：资料 404 / 网络失败时打底照常跑，关注按钮不会永久显示
 * 「关注」；资料成功后等打底结束再写这一条 uid，避免已关注先闪成未关注。
 */
fun IwaraClientViewModel.loadProfile(
    target: IwaraProfileTarget,
    scope: CoroutineScope? = null,
    onDone: (IwaraProfileData?, String?) -> Unit
) {
    (scope ?: viewModelScope).launch {
        // 关注态写回属于账号级状态：资料/打底期间换号，结果不能落进新会话。
        val epoch = sessionEpoch.get()
        if (target.unavailable) {
            onDone(null, null)
            return@launch
        }
        // 打底是全页共享状态：挂到 viewModelScope，关掉页面也让它跑完。
        val seed = viewModelScope.launch { ensureFollowStatesSeeded() }
        val handle = target.handle
        if (handle == null) {
            // 只有 UUID：不用查资料；页面用 contentId 拉内容，打底在后台补齐关注态。
            target.uid?.let { id ->
                writeIfCurrentAccount(epoch) { followStates[id] = followStates[id] ?: false }
                viewModelScope.launch { refreshPendingFriendState(id) }
            }
            onDone(null, null)
            return@launch
        }
        try {
            val profile = requestIwaraProfile(handle)
            seed.join()
            (profile.uid ?: target.uid)?.let { id ->
                writeIfCurrentAccount(epoch) { followStates[id] = followStates[id] ?: false }
                viewModelScope.launch { refreshPendingFriendState(id) }
            }
            onDone(profile, null)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            onDone(null, describeIwaraError(t))
        }
    }
}

/**
 * 兼容旧调用点（只给 @handle）：按 [iwaraProfileTargetOf] 归一后走上面的重载。
 * 空 handle ⇒ 目标不可用，直接回调 null，不再白发一次请求。
 */
fun IwaraClientViewModel.loadProfile(username: String, scope: CoroutineScope? = null, onDone: (IwaraProfileData?, String?) -> Unit) {
    loadProfile(iwaraProfileTargetOf(username, userId = null), scope, onDone)
}

    /**
     * 作者页「视频」分段：首选 `GET /videos?user=<作者 UUID>`（yt-dlp `IwaraUserIE` 使用的路径，
     * 与作者页同款），失败回退 `GET /user/{id}/content/video`。
     *
     * `content/video` 实际返回 404，故仅作回退；主路径是 `videos?user=`。
     */
fun IwaraClientViewModel.loadUserVideos(
        userId: String,
        page: Int,
        sort: String = "date",
        scope: CoroutineScope? = null,
        onDone: (List<IwaraVideoItem>, Boolean, String?) -> Unit
    ) {
        (scope ?: viewModelScope).launch {
            try {
                val items = try {
                    authorPageCall {
                        it.videos(page, IwaraClientViewModel.PAGE_LIMIT, sort, _rating.value, null, userId).results.orEmpty()
                    }
                } catch (e: Throwable) {
                    if (e is CancellationException) throw e
                    authorPageCall {
                        it.userContent(userId, "video", page, IwaraClientViewModel.PAGE_LIMIT, sort).results.orEmpty()
                    }
                }
                onDone(items, items.size < IwaraClientViewModel.PAGE_LIMIT, null)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                onDone(emptyList(), true, describeIwaraError(t))
            }
        }
    }

fun IwaraClientViewModel.loadFollowing(
        userId: String,
        page: Int,
        scope: CoroutineScope? = null,
        onDone: (List<IwaraAccount>, Boolean, String?) -> Unit
    ) {
        (scope ?: viewModelScope).launch {
            try {
                val edges: List<IwaraFollowEdge> = authorPageCall {
                    it.following(userId, page, IwaraClientViewModel.PAGE_LIMIT).results.orEmpty()
                }
                // 兼容多种响应形态：包装字段（user/follower）或扁平对象。
                val accounts = edges.mapNotNull { it.asAccount() }
                onDone(accounts, edges.size < IwaraClientViewModel.PAGE_LIMIT, null)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                onDone(emptyList(), true, describeIwaraError(t))
            }
        }
    }

    /* ---------- 作者页各分段 ---------- */

    /** 作者页「图片」分段：GET /images?user=<作者 UUID>。 */
fun IwaraClientViewModel.loadUserImages(
        userId: String,
        page: Int,
        sort: String,
        scope: CoroutineScope? = null,
        onDone: (List<IwaraImageItem>, Boolean, String?) -> Unit
    ) {
        (scope ?: viewModelScope).launch {
            try {
                val items = authorPageCall {
                    it.images(page, IwaraClientViewModel.PAGE_LIMIT, sort, _rating.value, null, userId).results.orEmpty()
                }
                onDone(items, items.size < IwaraClientViewModel.PAGE_LIMIT, null)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                onDone(emptyList(), true, describeIwaraError(t))
            }
        }
    }

    /**
     * 作者页「帖子」分段：首选 `GET /posts?user=<作者 UUID>`（与视频/图片同为 `?user=` 家族），
     * 失败自动回退 `GET /user/{id}/content/post`；两者都失败则由调用方显示空态。
     */
fun IwaraClientViewModel.loadUserPosts(
        userId: String,
        page: Int,
        sort: String,
        scope: CoroutineScope? = null,
        onDone: (List<IwaraPostItem>, Boolean, String?) -> Unit
    ) {
        (scope ?: viewModelScope).launch {
            try {
                val items = try {
                    authorPageCall {
                        it.postsByUser(userId, page, IwaraClientViewModel.PAGE_LIMIT, sort, _rating.value).results.orEmpty()
                    }
                } catch (e: Throwable) {
                    if (e is CancellationException) throw e
                    authorPageCall {
                        it.userContentPosts(userId, "post", page, IwaraClientViewModel.PAGE_LIMIT, sort).results.orEmpty()
                    }
                }
                onDone(items, items.size < IwaraClientViewModel.PAGE_LIMIT, null)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                onDone(emptyList(), true, describeIwaraError(t))
            }
        }
    }

    /** 作者页「粉丝」分段：GET /user/{id}/followers。 */
fun IwaraClientViewModel.loadUserFollowers(
        userId: String,
        page: Int,
        scope: CoroutineScope? = null,
        onDone: (List<IwaraAccount>, Boolean, String?) -> Unit
    ) {
        (scope ?: viewModelScope).launch {
            try {
                val edges: List<IwaraFollowEdge> = authorPageCall {
                    it.followers(userId, page, IwaraClientViewModel.PAGE_LIMIT).results.orEmpty()
                }
                val accounts = edges.mapNotNull { it.asAccount() }
                onDone(accounts, edges.size < IwaraClientViewModel.PAGE_LIMIT, null)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                onDone(emptyList(), true, describeIwaraError(t))
            }
        }
    }

    /**
     * 作者页头部的「关注 / 粉丝 / 视频」计数。
     *
     * `GET /profile/{username}` 常常不返回计数字段，因此用各分页端点的 `IwaraPage.count` 兜底：
     * `limit = 1` 只取一条，代价极小。任一项失败 → 该项为 null，UI 显示「—」且不可点。
     *
     * 三项**串行**：每项各占一条连接位，并发会和资料 / 打底抢连接；每一项失败都静默
     * （该项 null），不向页面报错 —— 计数拿不到不影响看内容。
     */
fun IwaraClientViewModel.loadUserCounts(userId: String, scope: CoroutineScope? = null, onDone: (IwaraRelationCounts) -> Unit) {
        (scope ?: viewModelScope).launch {
            suspend fun one(block: suspend (IwaraBrowseService) -> Int?): Int? =
                try {
                    authorPageCall { block(it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    null
                }
            val follows = one { it.following(userId, 0, 1).count }
            val followers = one { it.followers(userId, 0, 1).count }
            val videos = one { it.videos(0, 1, null, _rating.value, null, userId).count }
            onDone(IwaraRelationCounts(follows, followers, videos))
        }
    }
