package io.github.amatsukiichika.iwaram.ui.browse

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import io.github.amatsukiichika.iwaram.DownloadService
import io.github.amatsukiichika.iwaram.IwaraApp
import io.github.amatsukiichika.iwaram.data.IwaraAccount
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
import io.github.amatsukiichika.iwaram.i18n.tr
import io.github.amatsukiichika.iwaram.ui.DiagLog
import io.github.amatsukiichika.iwaram.ui.QualityOption
import io.github.amatsukiichika.iwaram.ui.components.SearchFocusEvent
import io.github.amatsukiichika.iwaram.ui.components.SearchPhase
import io.github.amatsukiichika.iwaram.ui.components.reduceSearchPhase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

/** Iwara 客户端模块的统一 ViewModel：会话、信息流分页、互动、播放解析、下载。 */
class IwaraClientViewModel(internal val app: IwaraApp) : ViewModel() {

    internal val repo = app.repository

    internal val gson = Gson()
    internal val playlistsCacheType = object : TypeToken<List<IwaraPlaylist>>() {}.type

    /* ---------- 会话 ---------- */
    data class SessionState(
        val loggedIn: Boolean = false,
        val checking: Boolean = true,
        val busy: Boolean = false,
        val username: String = "",
        val userId: String = "",
        val avatarUrl: String? = null,
        val message: String? = null
    )

    internal val _session = MutableStateFlow(SessionState())
    val session: StateFlow<SessionState> = _session.asStateFlow()

    /**
     * 账号代际：每次账号级状态清空（登出、会话失效、换号登录）自增。
     *
     * 网络请求返回时若代际已变，结果属于上一个账号，必须丢弃，不能写回 [_session]、
     * 播放列表或 IwaraSession 的持久化身份（见 [accountResultIsStale]）。
     */
    internal val sessionEpoch = AtomicLong(0)

    /**
     * 本 ViewModel 注册到 [IwaraSession] 的监听器。
     *
     * 会话过期回调只有单槽（[IwaraSession.listener]），所以这里必须保存引用，
     * 在 [onCleared] 里按身份摘除：否则销毁后的 ViewModel 会被仓库线程一直持有
     * （直到下一个 ViewModel 覆盖它），既泄漏账号级状态又可能收到过期回调。
     */
    private val sessionListener = object : IwaraSession.Listener {
        override fun onSessionExpired() {
            // 先同步推进代际：网络线程上的 401 已经清掉凭证，任何在途 refreshSession /
            // loadPlaylists 都必须立刻变成过期结果，不能等 resetAccountScopedState 的协程。
            sessionEpoch.incrementAndGet()
            _session.value = _session.value.copy(
                loggedIn = false, checking = false, username = "", userId = "", avatarUrl = null,
                message = tr("登录已过期，请重新登录", "Your session has expired. Please sign in again")
            )
            // 过期与主动登出在数据层面是同一件事：凭证没了，账号级状态就必须清掉，
            // 否则用户换个账号重新登录，看到的还是上一个账号的列表。
            // 回调可能来自 OkHttp 线程（401 续期），用 viewModelScope 回到主线程再清
            // ——followStates/likeStates 是 Compose 快照状态，跨线程写不安全。
            viewModelScope.launch { resetAccountScopedState() }
        }
    }

    init {
        // 会话恢复已在 IwaraApp.onCreate（进程起点）完成，这里只注册 listener，
        // 不再依赖浏览 tab 的组合时序。
        IwaraSession.listener = sessionListener
        if (IwaraSession.isLoggedIn) {
            // 先用本地缓存立即显示（离线/弱网不空白转圈），再后台刷新远端资料。
            _session.value = SessionState(
                loggedIn = true,
                checking = true,
                username = IwaraSession.savedUsername().orEmpty(),
                userId = IwaraSession.savedUserId().orEmpty(),
                avatarUrl = IwaraSession.savedAvatarUrl()
            )
            viewModelScope.launch { refreshSession(loadRemote = true) }
        } else {
            _session.value = _session.value.copy(checking = false)
        }
    }

    override fun onCleared() {
        // 单槽监听器：只摘除自己注册的那个，避免误删之后新建 ViewModel 的监听器。
        if (IwaraSession.listener === sessionListener) IwaraSession.listener = null
        super.onCleared()
    }

    private suspend fun refreshSession(loadRemote: Boolean) {
        val epoch = sessionEpoch.get()
        val username = IwaraSession.savedUsername().orEmpty()
        val userId = IwaraSession.savedUserId().orEmpty()
        try {
            IwaraSession.ensureAccessToken()
            if (accountResultIsStale(epoch, sessionEpoch.get())) return
            var avatar: String? = IwaraSession.savedAvatarUrl()
            var name = username
            var id = userId
            // /profile/{username} 回退补头像时**必须**用 @handle（不能拿昵称去查，昵称可能带空格）。
            var handle = username
            if (loadRemote) {
                // GET /user 与 /profile/{username} 同族，真实响应是嵌套的 `{"user":{...}}`；
                // 按扁平字段反序列化会得到 id/username 全 null，导致 session.userId 恒空、
                // 关注页报"登录信息缺失"、收藏/播放列表/点赞一并失效。
                // 这里复用 IwaraProfileData 的嵌套访问器（同时兼容扁平响应）。
                val me: IwaraProfileData? = try {
                    IwaraClient.call { it.me() }
                } catch (e: Throwable) {
                    if (e is CancellationException) throw e
                    // 头像/登录信息回退本地缓存是预期行为，但失败要留痕（网络/权限问题归因）。
                    DiagLog.log("Browse", "拉取当前用户信息失败，回退本地缓存: ${e.javaClass.simpleName}")
                    null
                }
                if (accountResultIsStale(epoch, sessionEpoch.get())) return
                if (me != null) {
                    val account = me.asAccount()
                    // 展示名优先取昵称（与本地页"过滤：<昵称>"一致），handle 单独留作接口参数。
                    handle = account.username ?: handle
                    name = account.name ?: account.username ?: name
                    id = account.id ?: id
                    avatar = IwaraClient.avatarUrl(account.avatar)
                    // 把远端最新的账号标识写回，保证关注/评论/播放列表等需要 userId 的功能可用。
                    IwaraSession.saveUserInfo(name, id)
                }
                // /user 偶发带不回头像时回退个人主页端点补拉。
                // 登录兜底可能把邮箱存成 username，profile(邮箱) 必 404，跳过。
                if (avatar.isNullOrBlank() && handle.isNotBlank() && !handle.contains("@")) {
                    avatar = runCatching {
                        IwaraClient.avatarUrl(IwaraClient.call { it.profile(handle) }.avatarRef)
                    }.getOrNull()
                }
                if (accountResultIsStale(epoch, sessionEpoch.get())) return
                if (!avatar.isNullOrBlank()) IwaraSession.saveUserInfo(name, id, avatar)
            }
            if (accountResultIsStale(epoch, sessionEpoch.get())) return
            // 成功态写入前重新核对凭证：/user 请求期间会话可能已经过期（监听器清掉 token、
            // 写下「登录已过期」提示并推进代际）。此时只结束「检查中」，绝不写回 loggedIn=true /
            // message=null —— 否则过期提示被抹掉、登录表单被一个空身份顶住，用户无路可走。
            _session.update { current ->
                if (!IwaraSession.isLoggedIn) {
                    // 凭证没了就不能再显示已登录身份；message 原样保留（监听器写的过期提示）。
                    current.copy(
                        loggedIn = false,
                        checking = false,
                        username = "",
                        userId = "",
                        avatarUrl = null
                    )
                } else {
                    current.copy(
                        loggedIn = true,
                        checking = false,
                        username = name,
                        userId = id,
                        avatarUrl = avatar,
                        message = null
                    )
                }
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            if (accountResultIsStale(epoch, sessionEpoch.get())) return
            // 网络不可用等临时故障：保留已显示的缓存内容继续用；
            // token 彻底失效时 IwaraSession 会清空并回调 onSessionExpired 回到登录页。
            _session.value = _session.value.copy(checking = false, message = describeIwaraError(t))
        }
    }

    /** 「我的」页可见时补拉一次资料（头像缺失等场景的兜底刷新）。 */
    fun refreshMe() {
        viewModelScope.launch { refreshSession(loadRemote = true) }
    }

    fun login(email: String, password: String) {
        if (email.isBlank() || password.isBlank()) {
            _session.value = _session.value.copy(
                message = tr("请填写邮箱和密码", "Enter your email and password")
            )
            return
        }
        viewModelScope.launch {
            _session.value = _session.value.copy(busy = true, message = null)
            try {
                IwaraSession.login(email, password)
                // 换号登录：上一个账号的内存状态先清空，再刷新新账号的资料。
                resetAccountScopedState()
                refreshSession(loadRemote = true)
                // refreshSession 期间可能已被过期监听器清掉凭证：只有凭证仍在时才写回已登录，
                // 否则会把监听器刚写下的过期提示抹掉。
                _session.update { current ->
                    if (IwaraSession.isLoggedIn) current.copy(busy = false, loggedIn = true)
                    else current.copy(busy = false)
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _session.value = _session.value.copy(busy = false, message = describeIwaraError(t))
            }
        }
    }

    fun logout() {
        IwaraSession.logout()
        _session.value = SessionState(checking = false, loggedIn = false)
        resetAccountScopedState()
    }

    /**
     * 账号级内存状态的唯一清空出口。
     *
     * 这些槽位装的都是"上一个账号能看到什么"：订阅流、收藏分页器、播放列表、评论，
     * 以及关注/点赞的本地快照。漏清任意一个就会串号 —— A 登出后 B 登录，页面拿到的
     * 仍是 A 的列表，而分页器还会接着往后追加 B 的第 2 页。
     *
     * 刻意**不**清搜索词与筛选药丸：那是公开内容流的检索状态，与账号无关，
     * 退出登录不该让用户丢掉正在搜的东西。
     *
     * 调用点固定在 logout()、onSessionExpired()、login() 三处；新增账号级状态时
     * 必须同步加进这里，否则就是一个新的串号入口。
     */
    internal fun resetAccountScopedState() {
        // 先把代际推进一步：在途的账号级请求返回后据此丢弃结果。
        sessionEpoch.incrementAndGet()
        // 订阅流：数据不再可信，下次加载强制从第 0 页重拉。
        subscribedPager.reset()
        subscribedTrusted = false
        // 收藏分页器。
        favoriteVideosPager.reset()
        favoriteImagesPager.reset()
        // 播放列表（含断网兜底缓存的展示态）。
        _playlists.value = PlaylistsState()
        // 评论面板挂着目标作品与回复态，属于具体会话上下文。
        commentsByTarget.clear()
        // 关注/点赞的本地快照；打底标记一并复位，换账号后必须重新拉一次"我关注了谁"。
        followStates.clear()
        followSeeded = false
        likeStates.clear()
        blockedPrivateVideoIds.clear()
        friendStates.clear()
        pendingFriendStates.clear()
        friendsSeeded = false
        friendsComplete = false
        friendSeedRetryAtMs = 0L
        friendRefreshAtMs = 0L
        pendingFriendSource = PENDING_FRIEND_SOURCE_UNKNOWN
    }

    fun dismissSessionMessage() {
        _session.value = _session.value.copy(message = null)
    }

    /* ---------- 信息流通用状态 ----------
     * FeedState / 分页加载逻辑在 FeedPager.kt：7 条信息流统一走 FeedPager，
     * force 刷新会取消进行中的任务并从第 0 页重拉（顶栏刷新最高优先级）。 */

    /* ---------- 视频页顶部分段 ---------- */

    /** 视频页顶部分类（订阅/视频/图片/帖子）。提升到 VM：切 tab 不丢、顶栏刷新与播放页作者筛选可感知。 */
    var videoSegment by mutableStateOf(Segment.VIDEOS)
        private set

    fun selectVideoSegment(segment: Segment) {
        if (videoSegment == segment) return
        videoSegment = segment
        // 切段即清筛选，避免上一段的搜索/tag/作者过滤状态串进新段。
        clearSearch("切分段")
    }

    /* ---------- 视频流（首页） ---------- */

    private val videosPager = FeedPager<IwaraVideoItem>(viewModelScope, PAGE_LIMIT, OnlineIdentity::video, ::describeIwaraError)
    val videos: StateFlow<FeedState<IwaraVideoItem>> = videosPager.state

    /** 视频流排序：直通仓库单一真源流（窄出口，不自持镜像）。 */
    val videoSort: StateFlow<String> = repo.videoSort

    /**
     * 默认 R18（设置项）：开启后隐藏分级筛选并强制只看 R18。
     *
     * 直通仓库的单一真源（`repo.defaultR18`），不保留内存副本；
     * 否则设置页与 Iwara 页各持一份、互不通知，改动要重启 App 才生效。
     */
    val defaultR18: StateFlow<Boolean> = repo.defaultR18

    /**
     * **当前生效**的分级（所有请求统一用它）：默认 R18 开启时恒为 "ecchi"。
     * 这样各请求点无需感知设置项，关闭设置后自动回到手选值（仓库 [IwaraRepository.rating]）。
     */
    internal val _rating = MutableStateFlow(if (repo.defaultR18.value) "ecchi" else repo.rating.value)
    val rating: StateFlow<String> = _rating.asStateFlow()

    init {
        viewModelScope.launch {
            // StateFlow 首帧必为当前值，跳过；之后的每次变更重算生效分级并重拉当前流。
            repo.defaultR18.drop(1).collect {
                syncEffectiveRating()
                // 分级变化会影响所有按分级过滤的流 → 强制重拉当前可见的那条。
                refreshIwaraTab()
            }
        }
    }

    private fun syncEffectiveRating() {
        _rating.value = if (repo.defaultR18.value) "ecchi" else repo.rating.value
    }

    /** 只写单一真源，生效分级由上面的订阅回调更新（本地库共用同一份）。 */
    fun setDefaultR18(value: Boolean) {
        repo.setDefaultR18(value)
    }

    /**
     * 把一次在线列表/搜索请求的等效 URL 与结果条数写进诊断日志。
     *
     * 用于区分两类根因：
     * 1. URL 变了（分级 / 排序 / tag 被改过）⇒ 本地参数问题，可直接修；
     * 2. URL 相同但返回里少了某条 ⇒ 上游按账号态过滤，客户端只能补救。
     * 同时带上全局筛选器的开关状态，排除"被筛选器藏起来"的可能。
     *
     * [url] 在写入前经 [redactDiagUrl] 脱敏 —— 诊断日志可被一键复制导出，不能带用户搜索词/tag。
     */
    private fun logFeedRequest(label: String, url: String, items: List<IwaraVideoItem>) {
        val filter = GlobalFilterHolder.value
        DiagLog.log(
            "Iwara",
            "列表[$label] ${redactDiagUrl(url)} → ${items.size} 条 首条=${items.firstOrNull()?.id ?: "-"}" +
                " 全局筛选器=${if (filter.effective) "开" else "关"}"
        )
    }

    fun loadMoreVideos(force: Boolean = false) {
        videosPager.load(force) { page ->
            val sort = videoSort.value
            val rating = _rating.value
            val items = IwaraClient.call {
                it.videos(page, PAGE_LIMIT, sort, rating, null, null).results.orEmpty()
            }
            logFeedRequest("视频", "videos?page=$page&limit=$PAGE_LIMIT&sort=$sort&rating=$rating", items)
            items
        }
    }

    fun setVideoSort(sort: String) {
        if (sort == videoSort.value) return
        repo.setVideoSort(sort)
        loadMoreVideos(force = true)
    }

    fun setRating(rating: String) {
        if (rating == repo.rating.value) return
        repo.setRating(rating)
        syncEffectiveRating()
        loadMoreVideos(force = true)
        // 搜索结果覆盖在视频流之上：只重拉视频流时，搜索结果空态里点「改看全部内容」
        // 会表现为"提示消失但列表仍空"。有搜索/tag 筛选就把结果一并按新分级重拉；
        // 没有筛选时 retrySearch 是空操作，不额外发请求。
        if (_searchTags.value.isNotEmpty() || _searchQuery.value.isNotBlank()) retrySearch()
    }

    /* ---------- 订阅流 ---------- */

    // internal：账号切换测试要直接向分页器种数据（真实加载函数被登录门挡着，无法在单测里走通）。
    internal val subscribedPager = FeedPager<IwaraVideoItem>(viewModelScope, PAGE_LIMIT, OnlineIdentity::video, ::describeIwaraError)
    val subscribed: StateFlow<FeedState<IwaraVideoItem>> = subscribedPager.state

    /**
     * 当前订阅流数据是否是在有效凭证下取得的。
     * false ⇒ 下一次加载强制从第 0 页重拉（自愈），避免首批数据错误后一直往后翻页、
     * 把错内容留在列表里。
     */
    private var subscribedTrusted = false

    /**
     * 订阅流（`GET /videos?subscribed=true`）。
     *
     * 只检查 `_session.value.loggedIn`（本地存有 refresh token）不足以判断凭证有效：
     * 冷启动时 init 先同步置 loggedIn=true、再异步续期，恢复出来的是上次会话留下的
     * 过期凭证；`authHeaders()` 只注入不续期，`refreshOn401()` 仅在服务器回 401 时补救。
     * api.iwara.tv 对"凭证无效 + subscribed=true"会静默忽略该过滤并返回全站最新内容，
     * 且不报错 —— 表现为订阅页显示成普通视频流。
     *
     * 因此这里在凭证层拦截：拿不到有效凭证就不发请求、落错误态（面板提供「重试」），
     * 宁可明着报错也不静默返回错内容。
     *
     * 续期固定走 [IwaraClient.subscriptionBase]，避免凭证与请求打到不同服务端。
     */
    fun loadMoreSubscribed(force: Boolean = false) {
        if (!_session.value.loggedIn) {
            // 登出/会话失效后数据不再可信：下次登录必须重新拉一遍。
            subscribedTrusted = false
            return
        }
        // 自愈：上一批若不是在有效凭证下拿到的，一律视为不可信，强制从第 0 页重拉。
        subscribedPager.load(force || !subscribedTrusted) { page ->
            val token = try {
                IwaraSession.ensureAccessToken(base = IwaraClient.subscriptionBase)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                // 只有"续期这一步失败"会走到这里，两类要分开说：
                //  · 凭证被服务器拒绝（IwaraApiException）⇒ 换一句能对上账号状态的话；
                //  · 网络类失败 ⇒ 原样上抛，错误面板显示"网络异常，请检查网络"。
                throw if (t is IwaraSession.IwaraApiException) {
                    IwaraSession.IwaraApiException(
                        tr("登录已过期，请重新登录", "Your session has expired. Please sign in again")
                    )
                } else t
            }
            if (token.isNullOrBlank()) throw IwaraSession.IwaraApiException(
                tr("登录已过期，请重新登录", "Your session has expired. Please sign in again")
            )
            // 订阅流走 callSubscription（固定 api.iwara.tv）—— apiq 会静默忽略
            //   `subscribed=true` 并返回全站最新视频。
            //   订阅流固定按最新排序（订阅页不提供排序筛选），分级沿用视频页选择。
            val rating = _rating.value
            val items = IwaraClient.callSubscription {
                it.videos(page, PAGE_LIMIT, "date", rating, true, null).results.orEmpty()
            }
            subscribedTrusted = true
            logFeedRequest("订阅", "videos?page=$page&limit=$PAGE_LIMIT&sort=date&rating=$rating&subscribed=true", items)
            items
        }
    }

    /* ---------- 搜索 ---------- */

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    /**
     * 当前 tag 筛选是一组（多标签）。
     *
     * 语义与 iwara 网站一致：`/videos?tags=a,b` = 全都含（选两个标签只出两者都有的视频）。
     * 空列表 = 当前结果不是 tag 筛选（走关键词搜索 / 作者筛选 / 普通信息流）。
     */
    private val _searchTags = MutableStateFlow<List<String>>(emptyList())
    val searchTags: StateFlow<List<String>> = _searchTags.asStateFlow()

    /**
     * 搜索框的三态（收起 / 编辑中 / 展开无焦点）也放在 VM。
     *
     * 页面级 `remember` 会在切 tab、页面重建、动画期间重进时被重置，表现为搜索状态丢失；
     * 放到 VM 里，切 tab 再回来、旋转屏幕都保留「展开到哪儿、搜了什么、结果还在」。
     * 状态转移只由 SearchInteraction.kt 的 reduceSearchPhase 决定，这里只转发事件。
     */
    var searchPhase by mutableStateOf(SearchPhase.COLLAPSED)
        private set

    /** 兼容旧读点：展开 = 不是收起态（编辑中与结果态都算展开）。 */
    val searchExpanded: Boolean
        get() = searchPhase != SearchPhase.COLLAPSED

    var searchInput by mutableStateOf("")
        private set

    /** 点小球展开：只有从收起态展开才回填当前 query；在结果态点输入框不覆盖已输入文字。 */
    fun expandSearch() {
        if (searchPhase == SearchPhase.COLLAPSED) syncSearchInput()
        searchPhase = reduceSearchPhase(searchPhase, SearchFocusEvent.TapField)
    }

    /** 输入框打字（属性名与 setter 会撞 JVM 签名，所以这里用 update 前缀）。 */
    fun updateSearchInput(v: String) {
        searchInput = v
    }

    /** 焦点真的落到输入框（包括点已展开的框）。 */
    fun onSearchFocused() {
        searchPhase = reduceSearchPhase(searchPhase, SearchFocusEvent.FieldFocused)
    }

    /** 失焦：只收焦点，保留 query、结果与输入框（→ 展开无焦点）。 */
    fun defocusSearch() {
        searchPhase = reduceSearchPhase(searchPhase, SearchFocusEvent.FieldLostFocus)
    }

    /** 用户主动收起软键盘（IME 高度下降沿）：与失焦同一个归宿。 */
    fun onSearchImeClosed() {
        searchPhase = reduceSearchPhase(searchPhase, SearchFocusEvent.ImeHidden)
    }

    /** 键盘「搜索」键：提交后收起键盘、保留结果态。 */
    fun submitSearch() {
        searchPhase = reduceSearchPhase(searchPhase, SearchFocusEvent.Submit)
    }

    /** 切走主 tab：只去焦点，不收回小球（切回不会自动弹键盘）。 */
    fun onSearchTabSwitch() {
        searchPhase = reduceSearchPhase(searchPhase, SearchFocusEvent.TabSwitch)
    }

    /** 点了 tag 联想：结果已刷新，收起键盘让结果露出来。 */
    fun onSearchTagPick() {
        searchPhase = reduceSearchPhase(searchPhase, SearchFocusEvent.TagPick)
    }

    /** 点 ✕：清词、清结果、收成小球（清筛选本身由调用方 clearSearch 负责）。 */
    fun collapseSearch() {
        searchPhase = reduceSearchPhase(searchPhase, SearchFocusEvent.Clear)
        searchInput = ""
    }

    /**
     * 把当前生效的查询词回填到输入框。
     * 只由 [expandSearch] 在"从收起态展开"时调用一次（此时展示生效中的 `#a #b` 是合理引导）；
     * 展开态重建、切 tab 回来都不再回填 —— 那会冲掉用户还没提交的输入。
     * 点选联想 tag / 移除 tag 之后同样不回填：输入框只反映键盘输入，筛选状态由 TagFilterRow 表达。
     */
    fun syncSearchInput() {
        searchInput = _searchQuery.value
    }

    // 作者内容只走作者二级页：`loadProfile` + `loadUserVideos/Images/Posts`，
    // 不做"按作者就地筛选"。

    private val searchPager = FeedPager<IwaraVideoItem>(viewModelScope, PAGE_LIMIT, OnlineIdentity::video, ::describeIwaraError)
    val searchResults: StateFlow<FeedState<IwaraVideoItem>> = searchPager.state

    private val _tagSuggestions = MutableStateFlow<List<IwaraTag>>(emptyList())
    val tagSuggestions: StateFlow<List<IwaraTag>> = _tagSuggestions.asStateFlow()

    fun search(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        _searchQuery.value = q
        _searchTags.value = emptyList()
        _tagSuggestions.value = emptyList()
        searchPager.load(force = true) { page ->
            // type 必须用复数 videos：单数 video 服务端直接 HTTP 500（LoveIwara 同款修复）。
            val rating = _rating.value
            val items = IwaraClient.call {
                it.searchVideos(q, "videos", page, PAGE_LIMIT, "date", rating).results.orEmpty()
            }
            logFeedRequest(
                "搜索",
                // 搜索词是用户输入，不进日志（诊断日志会被一键复制导出）；只留端点与分页参数。
                "search?query=<已隐去>&type=videos&page=$page&limit=$PAGE_LIMIT&sort=date&rating=$rating",
                items
            )
            items
        }
    }

    /**
     * 按 tag 筛选（`GET /videos?tags=a,b`，多个 id 逗号分隔、全都含）。
     *
     * 多标签语义为追加 / 再点取消：
     * - [append] = true（默认）：tag 已在集合里就移除、不在就追加（卡片 tag chip 走这条）；
     * - [append] = false：替换成只有这一个 tag（用于从零开始筛一个 tag）。
     */
    fun searchByTag(tagId: String, force: Boolean = false, append: Boolean = true) {
        val t = tagId.trim()
        if (t.isEmpty()) return
        val current = _searchTags.value
        val next = when {
            !append -> listOf(t)
            current.any { it.equals(t, ignoreCase = true) } -> current.filterNot { it.equals(t, true) }
            else -> current + t
        }
        // 同集合就不重复拉（顶栏刷新等场景走 force=true 强制重拉）
        if (!force && next == current) return
        applyTagFilter(next)
    }

    /** 把一组 tag 落成当前筛选（含搜索框文案、作者筛选清空）。[tags] 为空 = 取消 tag 筛选。 */
    private fun applyTagFilter(tags: List<String>) {
        _searchTags.value = tags
        _tagSuggestions.value = emptyList()
        if (tags.isEmpty()) {
            // 取消全部 tag ⇒ 回到普通信息流（清空搜索框与结果）
            _searchQuery.value = ""
            searchPager.reset()
            return
        }
        // 搜索框显示 "#a #b"（多个空格分隔，与网站的写法一致）
        _searchQuery.value = tags.joinToString(" ") { "#$it" }
        val joined = tags.joinToString(",")
        searchPager.load(force = true) { page ->
            val sort = videoSort.value
            val rating = _rating.value
            val items = IwaraClient.call {
                it.videos(page, PAGE_LIMIT, sort, rating, null, null, joined).results.orEmpty()
            }
            // tag 名是用户输入，不进日志；只留个数帮助判断筛选规模。
            logFeedRequest("tag筛选", "videos?page=$page&limit=$PAGE_LIMIT&sort=$sort&rating=$rating&tags=<已隐去:${tags.size}个>", items)
            items
        }
    }

    /** 取消某个 tag（面板/过滤 chip 上的 ✕）。 */
    fun removeSearchTag(tagId: String) {
        val next = _searchTags.value.filterNot { it.equals(tagId.trim(), true) }
        if (next == _searchTags.value) return
        applyTagFilter(next)
    }

    fun loadMoreSearch() {
        if (_searchQuery.value.isBlank()) return
        val tags = _searchTags.value
        searchPager.load(force = false) { page ->
            val rating = _rating.value
            val sort = videoSort.value
            when {
                tags.isNotEmpty() -> {
                    val joined = tags.joinToString(",")
                    val items = IwaraClient.call {
                        it.videos(page, PAGE_LIMIT, sort, rating, null, null, joined).results.orEmpty()
                    }
                    // tag 名是用户输入，不进日志；只留个数帮助判断筛选规模。
                    logFeedRequest("tag筛选", "videos?page=$page&limit=$PAGE_LIMIT&sort=$sort&rating=$rating&tags=<已隐去:${tags.size}个>", items)
                    items
                }
                else -> {
                    val q = _searchQuery.value
                    val items = IwaraClient.call {
                        it.searchVideos(q, "videos", page, PAGE_LIMIT, "date", rating).results.orEmpty()
                    }
                    logFeedRequest(
                        "搜索",
                        // 同 search()：搜索词不进日志。
                        "search?query=<已隐去>&type=videos&page=$page&limit=$PAGE_LIMIT&sort=date&rating=$rating",
                        items
                    )
                    items
                }
            }
        }
    }

    /** 搜索结果出错后的重试：按当前模式（关键词 / tag / 作者）强制重新拉第一页。 */
    fun retrySearch() {
        when {
            // tag 筛选用"重新落一遍当前集合"（多标签时不能只传一个）
            _searchTags.value.isNotEmpty() -> applyTagFilter(_searchTags.value)
            else -> search(_searchQuery.value)
        }
    }

    /** 顶栏刷新（视频 tab）：有关键词/tag/作者筛选就重拉结果，否则重拉探索信息流。 */
    fun refreshCurrentFeed() {
        if (_searchTags.value.isNotEmpty() || _searchQuery.value.isNotBlank()) {
            retrySearch()
        } else {
            loadMoreVideos(force = true)
        }
    }

    /**
     * 顶栏刷新图标强制刷新整个 Iwara 页。
     *
     * 按当前分段分发，每个分段重拉自己那条流：只重拉视频流会导致停在
     * 「图片 / 帖子」分段时点刷新页面纹丝不动。
     */
    fun refreshIwaraTab() {
        // 搜索/tag/作者筛选结果覆盖在当前分段之上（且只可能出现在视频分段）→ 优先重拉它。
        if (videoSegment == Segment.VIDEOS &&
            (_searchTags.value.isNotEmpty() || _searchQuery.value.isNotBlank())
        ) {
            retrySearch()
            return
        }
        when (videoSegment) {
            Segment.SUBSCRIBED -> loadMoreSubscribed(force = true)
            Segment.IMAGES -> loadMoreImages(force = true)
            Segment.POSTS -> loadMorePosts(force = true)
            Segment.VIDEOS -> refreshCurrentFeed()
        }
    }

    /** tag 联想（GET /tags?filter=前缀）。失败静默：联想只是辅助。 */
    fun searchTagSuggestions(prefix: String) {
        val p = prefix.trim()
        if (p.isEmpty()) {
            _tagSuggestions.value = emptyList()
            return
        }
        viewModelScope.launch {
            runCatching { IwaraClient.call { it.tags(p, 10).results.orEmpty() } }
                .onSuccess { _tagSuggestions.value = it }
        }
    }

    /**
     * 全局筛选面板「标签 · 精确」的联想，独立于搜索框的 [tagSuggestions]。
     *
     * 面板与搜索框都会打字，若共用一条 StateFlow，面板输入会覆盖搜索行的联想结果。
     * 两条流各自独立、互不干扰；失败静默 —— 联想只是辅助，本地侧还有
     * `VideoViewModel.localTagNames` 兜底。
     */
    private val _filterTagSuggestions = MutableStateFlow<List<String>>(emptyList())
    val filterTagSuggestions: StateFlow<List<String>> = _filterTagSuggestions.asStateFlow()

    /** 按前缀取标签候选（GET /tags?filter=）；空前缀即清空。 */
    fun loadFilterTagSuggestions(prefix: String) {
        val p = prefix.trim()
        if (p.isEmpty()) {
            _filterTagSuggestions.value = emptyList()
            return
        }
        viewModelScope.launch {
            runCatching { IwaraClient.call { it.tags(p, 10).results.orEmpty() } }
                .onSuccess { list ->
                    val ids = list.mapNotNull { t -> t.id }.filter { it.isNotBlank() }
                    if (ids != _filterTagSuggestions.value) _filterTagSuggestions.value = ids
                }
        }
    }

    /**
     * 清空关键词 / tag 筛选。
     *
     * [reason] 会写进诊断日志 —— 筛选药丸偶发丢失时，可借日志确认是哪一步清的，
     * 而不必只凭现象推测。
     */
    fun clearSearch(reason: String = "未标注") {
        if (_searchTags.value.isNotEmpty() || _searchQuery.value.isNotBlank()) {
            // 只记 tag 数量，不记 tag 原文：诊断日志会被一键复制导出，tag 属于用户隐私。
            DiagLog.log("Filter", "清空筛选（原因：$reason）tags=${_searchTags.value.size} 个")
        }
        _searchQuery.value = ""
        _searchTags.value = emptyList()
        searchPager.reset()
        _tagSuggestions.value = emptyList()
    }

    /* ---------- 收藏 ---------- */

    // internal：同 subscribedPager —— 账号切换测试直接种数据，验证 resetAccountScopedState 覆盖收藏分页器。
    internal val favoriteVideosPager = FeedPager<IwaraVideoItem>(viewModelScope, PAGE_LIMIT, OnlineIdentity::video, ::describeIwaraError)
    val favoriteVideos: StateFlow<FeedState<IwaraVideoItem>> = favoriteVideosPager.state

    internal val favoriteImagesPager = FeedPager<IwaraImageItem>(viewModelScope, PAGE_LIMIT, OnlineIdentity::image, ::describeIwaraError)
    val favoriteImages: StateFlow<FeedState<IwaraImageItem>> = favoriteImagesPager.state

    fun loadMoreFavoriteVideos(force: Boolean = false) {
        if (!_session.value.loggedIn) return
        favoriteVideosPager.load(force) { page ->
            IwaraClient.call {
                it.favoriteVideos(page, PAGE_LIMIT).results.orEmpty().mapNotNull { e -> e.video }
            }
        }
    }

    fun loadMoreFavoriteImages(force: Boolean = false) {
        if (!_session.value.loggedIn) return
        favoriteImagesPager.load(force) { page ->
            IwaraClient.call {
                it.favoriteImages(page, PAGE_LIMIT).results.orEmpty().mapNotNull { e -> e.image }
            }
        }
    }

    /* ---------- 图片 / 帖子流 ---------- */

    private val imagesPager = FeedPager<IwaraImageItem>(viewModelScope, PAGE_LIMIT, OnlineIdentity::image, ::describeIwaraError)
    val images: StateFlow<FeedState<IwaraImageItem>> = imagesPager.state

    fun loadMoreImages(force: Boolean = false) {
        // 图片流与帖子流是登录后才能浏览的内容（页面首拉与顶栏刷新同一道门）：
        // 登出/未登录时一个请求都不发，否则未认证请求失败会把空态顶成错误。
        if (!_session.value.loggedIn) return
        imagesPager.load(force) { page ->
            IwaraClient.call {
                it.images(page, PAGE_LIMIT, videoSort.value, _rating.value, null).results.orEmpty()
            }
        }
    }

    private val postsPager = FeedPager<IwaraPostItem>(viewModelScope, PAGE_LIMIT, OnlineIdentity::post, ::describeIwaraError)
    val posts: StateFlow<FeedState<IwaraPostItem>> = postsPager.state

    fun loadMorePosts(force: Boolean = false) {
        // 同 loadMoreImages：帖子流同样需要登录，未登录时顶栏刷新不得发出未认证请求。
        if (!_session.value.loggedIn) return
        postsPager.load(force) { page ->
            IwaraClient.call {
                it.posts(page, PAGE_LIMIT, videoSort.value, _rating.value).results.orEmpty()
            }
        }
    }

    /* ---------- 点赞 / 关注 ---------- */

    /** "type:id" -> 是否已赞（交互后的本地快照，避免整页刷新）。 */
    val likeStates = mutableStateMapOf<String, Boolean>()

    /** 账号 id -> 是否已关注。 */
    val followStates = mutableStateMapOf<String, Boolean>()

    /**
     * 本次会话里**已确认无权限播放**的私密视频 id。
     *
     * 只收"解析/播放实际被 401/403 拒绝"或"详情明确无播放文件"的视频：好友可访问的私密视频
     * 解析成功、不进这里。封面据此决定是否显示「私密」锁标 —— 能播的视频永远不提示。
     * 换号/登出时清空（权限属于账号，不能跨账号沿用）。
     */
    val blockedPrivateVideoIds = mutableStateMapOf<String, Boolean>()

    /**
     * 我加为好友的作者 id（私密视频的访问权）。
     *
     * 只认 `/user/{我}/friends` 的真实好友关系（互关与好友是两套关系，不做近似）。
     * 列表加载时据此立即判断私密视频是否有权限，不需要点进播放页。
     * 只装**对方已通过**的好友；待办中的请求在 [pendingFriendStates]。
     */
    val friendStates = mutableStateMapOf<String, Boolean>()

    /**
     * 我发出的好友请求、对方尚未通过的作者 id（作者页按钮显示「待办」+ 时钟角标）。
     *
     * iwara 原生好友是请求制：`POST /user/{id}/friends` 成功只代表请求已发出，对方通过后
     * 才会出现在好友表里。待办不是好友，不授予私密视频访问权，也不能重复发送请求。
     */
    val pendingFriendStates = mutableStateMapOf<String, Boolean>()

    /** 好友列表是否已完成打底；false 时封面不按"非好友"推断，避免误报。 */
    var friendsSeeded by mutableStateOf(false)
        internal set

    /**
     * 好友列表是否**完整**翻到了末尾。
     *
     * false 表示只拿到前几页（或还没打底）：此时未知作者按"未知"处理，不显示锁标；
     * 已知好友仍然豁免。用途见 [privateAccessBlocked]。
     */
    var friendsComplete by mutableStateOf(false)
        internal set

    /** 好友打底失败后的冷却截止（毫秒），避免每次开页都重试。 */
    internal var friendSeedRetryAtMs = 0L

    /** 上一次为待办作者刷新好友表的时间（毫秒），用于刷新冷却。 */
    internal var friendRefreshAtMs = 0L

    /**
     * 待处理好友请求的端点来源：-1 = 尚未探测，-2 = 本会话候选端点都不可用，
     * 0..2 = 命中的候选端点下标（见 IwaraClientAuthorPage 的探测顺序）。
     */
    internal var pendingFriendSource = PENDING_FRIEND_SOURCE_UNKNOWN

    /**
     * 从账号级本地缓存恢复待办好友（跨重启保留；已通过的好友由好友表打底清掉）。
     * 待办是请求制的真实状态，不能因为重启就退回「添加好友」让人重复发请求。
     */
    internal fun hydratePendingFriendStates(myId: String) {
        if (myId.isBlank()) return
        app.repository.getPendingFriendIds(myId).forEach { id ->
            if (friendStates[id] != true) pendingFriendStates[id] = true
        }
    }

    /** 把当前待办好友写回账号级本地缓存（换号/未登录时不写）。 */
    internal fun persistPendingFriendStates() {
        val myId = _session.value.userId.takeIf { it.isNotBlank() } ?: return
        app.repository.setPendingFriendIds(myId, pendingFriendStates.filterValues { it }.keys.toSet())
    }

    /* ---------- 评论 ---------- */

    data class CommentsState(
        val type: String = "",
        val targetId: String = "",
        val title: String = "",
        val items: List<IwaraComment> = emptyList(),
        val page: Int = 0,
        val loading: Boolean = false,
        val endReached: Boolean = false,
        val error: String? = null,
        val sending: Boolean = false,
        val replyTo: IwaraComment? = null
    )

    /**
     * 评论状态按 (type, targetId) 分槽。
     *
     * 多个评论面板会同时常驻组合（覆盖层栈内所有页 + 播放页评论 tab），单一槽位会让
     * 后打开的面板覆盖先打开的面板：返回后显示的仍是别人目标的列表，发送也会发到别人目标。
     * 每个面板只读写自己键下的状态；账号切换时整体清空。
     */
    internal val commentsByTarget = mutableStateMapOf<String, CommentsState>()

    /** 取某个目标的评论状态；没有条目时返回只带目标标识的空态（面板可直接渲染）。 */
    internal fun commentsState(type: String, targetId: String): CommentsState =
        commentsByTarget[commentsKey(type, targetId)] ?: CommentsState(type = type, targetId = targetId)

    /* ---------- 播放列表 ---------- */

    data class PlaylistsState(
        val items: List<IwaraPlaylist> = emptyList(),
        val loading: Boolean = false,
        val loaded: Boolean = false,
        val error: String? = null
    )

    internal val _playlists = MutableStateFlow(PlaylistsState())
    val playlists: StateFlow<PlaylistsState> = _playlists.asStateFlow()

    /**
     * 关注状态打底。
     *
     * 只在本地写 `followStates[uid] = false` 而不向服务端校验，会把"已关注"始终显示成"关注"。
     * 因此会话内先拉一次自己的关注列表打底（分页拉，最多 [FOLLOW_SEED_MAX_PAGES] 页），
     * 之后 toggle 只在本地做增量。拉取失败不阻塞页面，仅记诊断日志，下次进页重试。
     */
    internal var followSeeded = false
    internal val followSeedMutex = Mutex()

    companion object {
        const val PAGE_LIMIT = 32

        /**
         * 「关注状态打底」最多翻几页（每页 [PAGE_LIMIT] 条）。
         * 5 页 = 最多 160 个关注；再多也不影响使用（没打底到的作者只是显示成未关注），
         * 但能避免关注上千人时进页要等一长串请求。
         */
        internal const val FOLLOW_SEED_MAX_PAGES = 5

        /**
         * 「好友列表打底」最多翻几页（每页 [PAGE_LIMIT] 条）。
         * 好友决定私密视频的访问权，漏掉一个就会把能播的视频误标成受限，所以比关注列表更宽；
         * 翻到上限仍未到底时按"列表不完整"处理（不按非好友锁定），见 `friendsComplete`。
         */
        internal const val FRIEND_SEED_MAX_PAGES = 20
    }
}

/**
 * 账号级请求返回时是否已经过期。
 *
 * 发起请求时记下 [IwaraClientViewModel.sessionEpoch]，返回后与当前代际比较；
 * 登出、换号或会话失效都会推进代际，过期结果必须整体丢弃（不写 UI、不写缓存、不写身份）。
 */
internal fun accountResultIsStale(capturedEpoch: Long, currentEpoch: Long): Boolean =
    capturedEpoch != currentEpoch

/**
 * 账号级状态写入守卫：代际已变（登出/换号）就不执行 [block]。
 *
 * 网络回调里所有"属于当前账号"的写入（关注、好友、私密受限标记）都必须过这一道，
 * 否则上一个账号的迟到结果会落进新会话（见 docs/decisions/0006-account-scoped-state.md）。
 */
internal inline fun IwaraClientViewModel.writeIfCurrentAccount(epoch: Long, block: () -> Unit) {
    if (!accountResultIsStale(epoch, sessionEpoch.get())) block()
}

/** 待办好友端点探测状态：未探测。 */
internal const val PENDING_FRIEND_SOURCE_UNKNOWN = -1
/** 待办好友端点探测状态：候选端点全部不可用。 */
internal const val PENDING_FRIEND_SOURCE_NONE = -2

/** 评论状态的槽位键：目标类型 + 目标 id。 */
internal fun commentsKey(type: String, targetId: String): String = "$type|$targetId"

/**
 * 诊断日志脱敏（纯函数）：抹掉 URL 中由用户或作者提供的取值。
 *
 * 诊断日志可被「一键复制」导出到聊天/工单里，搜索词、tag 与作者标识属于个人数据；
 * 保留端点与 `type/page/limit/sort/rating` 已足够定位一次请求，结果条数另行记录。
 * 见 DiagnosticsRedactionTest。
 */
internal fun redactDiagUrl(url: String): String =
    // 已经写成 `<已隐去…>` 的占位值原样保留（调用点可以自带「共 N 个」这类非原文摘要）。
    Regex("(?i)(query|tags|user|handle|uid|filter)=(?![<&\\s])[^&\\s]*").replace(url) { match ->
        "${match.groupValues[1]}=<已隐去>"
    }
