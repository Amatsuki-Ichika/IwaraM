package io.github.amatsukiichika.iwaram.ui.browse

import io.github.amatsukiichika.iwaram.ui.components.PressSurface
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Schedule
import io.github.amatsukiichika.iwaram.ui.components.PressButton as Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import io.github.amatsukiichika.iwaram.ui.components.PressTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import io.github.amatsukiichika.iwaram.data.GlobalFilterHolder
import io.github.amatsukiichika.iwaram.data.IwaraAccount
import io.github.amatsukiichika.iwaram.data.IwaraClient
import io.github.amatsukiichika.iwaram.data.IwaraImageItem
import io.github.amatsukiichika.iwaram.data.IwaraPostItem
import io.github.amatsukiichika.iwaram.data.IwaraProfileData
import io.github.amatsukiichika.iwaram.data.IwaraVideoItem
import io.github.amatsukiichika.iwaram.data.VideoEntity
import io.github.amatsukiichika.iwaram.data.filterBy
import io.github.amatsukiichika.iwaram.data.localVideoKeys
import io.github.amatsukiichika.iwaram.data.videoKeys
import io.github.amatsukiichika.iwaram.i18n.tr
import io.github.amatsukiichika.iwaram.ui.DiagLog
import io.github.amatsukiichika.iwaram.ui.openInBrowser
import io.github.amatsukiichika.iwaram.ui.components.ScrollToTopButton
import io.github.amatsukiichika.iwaram.ui.components.animateScrollToTop
import io.github.amatsukiichika.iwaram.ui.components.scrollToTopBottomPadding
import io.github.amatsukiichika.iwaram.ui.components.scrollToTopBottomPaddingOverlaid
import io.github.amatsukiichika.iwaram.ui.components.debugAwareErrorText
import io.github.amatsukiichika.iwaram.ui.components.glassScrollBackdropSource
import io.github.amatsukiichika.iwaram.ui.components.rememberGlassScrollBackdrop
import kotlin.math.roundToInt
import io.github.amatsukiichika.iwaram.ui.VideoCard
import io.github.amatsukiichika.iwaram.ui.VideoViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * 作者页：离线优先，顶栏固定 + 吸顶的药丸分段栏 + 跟着内容滚的作者信息。
 *
 * 作者信息是网格的**通栏首 item**，药丸栏 + 来源 / 排序行是**覆盖在内容视口上的吸顶块（全页唯一一份渲染）**：
 * 只有滚到最顶部才连同作者信息完整显示；作者信息滚出后本块锁定在顶端、下方只随内容动。
 * 滚动条轨道顶端与视频卡片区域上边缘（吸顶块下沿）对齐，并随它上下同步移动。
 * 整页零形变：`LocalOverscrollConfiguration provides null` 关掉顶部拉伸（见内容区注释）。
 *
 * 作者标识统一用 [iwaraProfileTargetOf] 归一（[IwaraProfileTarget]）：handle 用来解析资料、
 * UUID 用来拉内容；「关注」把 handle 塞进 userId、username 为空等零散入口都收敛成同一个 target，
 * 不会再发出必然失败的 `/profile/{UUID}` / `?user=<handle>` 请求。target 不可用（两者皆无）时
 * 一个在线请求都不发，页内直接占位。
 *
 * 同一个页面既服务在线作者（有 UUID），也服务纯本地作者（本地库里没匹配到 iwara 的「未指定」桶），
 * 后者不发网络请求即可进入。「视频」栏下本地条目首帧就渲染（零网络、点开即本地播放），
 * 在线数据返回后按 `iwaraId` 去重、其余以 `animateItem()` 淡入补在后面。
 *
 * 端点：资料 `GET /profile/{username}`、作品 `GET /videos?user=<uuid>`（回退 `content/video`）、
 * `GET /images?user=`、帖子 `GET /posts?user=`（回退 `content/post`）、`GET /user/{id}/following|followers`。
 */

internal enum class ProfileSegment(val labelZh: String, val labelEn: String) {
    VIDEOS("视频", "Videos"),
    IMAGES("图片", "Images"),
    POSTS("帖子", "Posts");

    val label: String get() = tr(labelZh, labelEn)
}

/** 「视频」栏来源筛选选项（默认「全部」= 在线列表）。 */
internal val SOURCE_FILTERS = listOf(
    SortOption(SOURCE_ALL, "全部", "All"),
    SortOption(SOURCE_LOCAL, "本地", "Local")
)

/**
 * 作者页「在线内容能不能用」的状态。
 *
 * - [LOADING]：归一 target 需要先解析资料（有 handle 没 UUID）、资料还没回来 → 转圈；
 * - [READY]：拿到 UUID → 正常拉取；
 * - [FAILED]：解析失败（非致命）→ 显示"在线内容加载失败 · 重试"，不再无限转圈；
 * - [UNAVAILABLE]：target 没有任何可用标识（纯本地「未指定」桶），或资料回来却没带 UUID
 *   → 一个在线请求都不发，页内占位（信息不完整 / 无法获取在线内容）。
 *
 * 关键：资料"还没解析完"必须与"解析失败"区分开 —— 否则解析失败后会永远停在转圈。
 */
private enum class OnlineState { LOADING, READY, FAILED, UNAVAILABLE }

/** 作者页覆盖层：流媒体式布局，离线优先（本地视频先出现，在线数据到了再叠上去）。 */
@Composable
@OptIn(ExperimentalFoundationApi::class)
@Suppress("DEPRECATION", "DEPRECATION_ERROR")
fun ProfileOverlay(
    username: String,
    cvm: IwaraClientViewModel,
    actions: IwaraNavActions,
    onClose: () -> Unit,
    /** 作者 UUID：拿不到 handle 时兜底，作品/关注/粉丝都能直接用 UUID 拉。 */
    userId: String? = null,
    /** 昵称：资料尚未解析出来时先显示它，避免 header 空一截。 */
    displayName: String? = null,
    /**
     * 本地库的作者分组键（`VideoEntity.authorId`，未匹配时 `VideoViewModel.UNKNOWN_AUTHOR_KEY`）。
     * 有值 → 「视频」栏先渲染该作者的本地视频；null → 按解析出来的 UUID 再补一份本地分组键。
     */
    localAuthorKey: String? = null,
    /** 本地作者的显示名（在线资料拉不到时 header 用它，例如「未指定」）。 */
    localAuthorName: String? = null,
    /** 本地库 ViewModel（读 `allVideos` 做离线优先的本地视频）；外部渲染时会传。 */
    vm: VideoViewModel
) {
    val session by cvm.session.collectAsStateWithLifecycle()

    var profile by remember { mutableStateOf<IwaraProfileData?>(null) }
    var profileError by remember { mutableStateOf<String?>(null) }
    // 关注/取关失败的提示 —— 失败不能静默，否则 UI 无任何反馈。
    var followError by remember { mutableStateOf<String?>(null) }
    var segment by remember { mutableStateOf(ProfileSegment.VIDEOS) }
    var sort by remember { mutableStateOf("date") }
    // 「视频」栏内容来源筛选 —— 全部（默认，在线列表）/ 本地。
    var sourceFilter by remember { mutableStateOf(SOURCE_ALL) }

    var videos by remember { mutableStateOf(PagedState<IwaraVideoItem>()) }
    var images by remember { mutableStateOf(PagedState<IwaraImageItem>()) }
    var posts by remember { mutableStateOf(PagedState<IwaraPostItem>()) }
    // 各分段的请求代际：force 刷新（排序切换）必须能取代在途请求 —— 旧请求的响应晚到时
    //   按代际丢弃，否则旧排序的结果会覆盖新排序、后续翻页再把两种顺序拼在一起。
    var videosGeneration by remember { mutableIntStateOf(0) }
    var imagesGeneration by remember { mutableIntStateOf(0) }
    var postsGeneration by remember { mutableIntStateOf(0) }
    /** 头部计数的兜底来源（`/profile` 不返回计数时用各分页端点的 `count`）。 */
    var fetchedCounts by remember { mutableStateOf(IwaraRelationCounts()) }

    // ---- 归一作者标识（同一作者从关注、信息流、播放页进入都得到同一个 target）----
    // 入口参数本来是零散拼的：username 可能是 handle 也可能是空串，userId 可能是 UUID
    //   也可能塞的是 handle（关注入口就有这种形态）。旧逻辑会拿 handle 当 UUID 拉内容（恒空）
    //   或对空 handle 打请求（必败）。归一后只认 target：handle 解析资料、uid 拉内容。
    val target = remember(username, userId) { iwaraProfileTargetOf(username, userId) }
    /** P1 判定：target 连一个可用于请求的标识都没有（致命）→ 不发在线请求、页内占位而不是重试。 */
    val targetFatal = profileFailureIsFatal(target)
    /** 页内占位文案：target 不可用 = 信息不完整；资料回来却没 UUID = 拿不到在线内容。 */
    val unavailableText = if (targetFatal) {
        tr("该用户信息不完整", "User information is incomplete")
    } else {
        tr("无法获取该作者的在线内容", "Can't load this author's online content")
    }

    // ---- 本地视频：订阅本地库全量列表 → 按**键集合**过滤（固定"发布最新 → 最旧"）----
    // 本地分组键（VideoEntity.authorId）存的是 handle（匹配时取 resp.user?.username），
    //   而在线入口可能传 UUID —— 单键匹配会失配。改用键集合：入口键 + handle + UUID 任一命中，
    //   两个入口首帧都能出本地（在线入口靠 account.username=handle 立即命中，不等 profile）。
    val allLocal by vm.allVideos.collectAsStateWithLifecycle()
    val localKeys = remember(localAuthorKey, userId, username, profile) {
        buildSet {
            localAuthorKey?.takeIf { it.isNotBlank() }?.let { add(it) }
            userId?.takeIf { it.isNotBlank() }?.let { add(it) }
            username.takeIf { it.isNotBlank() }?.let { add(it) }
            profile?.uid?.takeIf { it.isNotBlank() }?.let { add(it) }
            profile?.handle?.takeIf { it.isNotBlank() }?.let { add(it) }
        }
    }
    // 过滤+排序挪到后台线程 —— 若在组合期对**全库**逐条过滤再排序，作者页开着时
    //   每次 DB 写（扫描/下载落库）都会在主线程重跑一趟。首帧先给空列表、一帧后补上
    //   （页面此时还在滑入动画里，肉眼无感）；重算期间保留旧值不闪。
    val localVideos by produceState(emptyList<VideoEntity>(), allLocal, localKeys) {
        value = withContext(Dispatchers.Default) {
            if (localKeys.isEmpty()) {
                emptyList()
            } else {
                allLocal.filter { (it.authorId ?: "") in localKeys }
                    .sortedByDescending { it.createdAt ?: it.addedAt }
            }
        }
    }

    // 内容 / 关注 / 关系键只认 UUID（target.uid 只收真 UUID）：`?user=<handle>` 恒空，
    //   旧逻辑在"userId 里是 handle"的入口会把内容请求打空。
    val uid = profile?.uid ?: target.uid
    val followingState = uid?.let { cvm.followStates[it] } ?: false
    /** 「未指定」桶：本地没匹配到 iwara，不存在在线内容（提示文案与非未匹配情况不同）。 */
    val unmatchedLocal = localAuthorKey == VideoViewModel.UNKNOWN_AUTHOR_KEY
    /** 是否已是好友（只认好友列表里对方已通过的关系；待办与互关都不算好友）。 */
    val isFriend = uid?.let { cvm.friendStates[it] == true } ?: false
    /** 好友请求已发出、对方尚未通过（「待办」）。 */
    val friendPending = uid?.let { cvm.pendingFriendStates[it] == true } ?: false

    /** 解析失败的"重试"计数：进 [LaunchedEffect] 的 key，点重试就重新拉一次资料。 */
    var profileRetry by remember { mutableStateOf(0) }

    // ---- 吸顶药丸栏 + 回顶 ----
    // 头部拆两块：作者信息是网格的**通栏首项**（后面跟等高的吸顶块占位）；药丸栏 + 排序行是
    //   **覆盖在内容视口上的吸顶块**。只有滚到最顶才和作者信息一起完整显示；作者信息滚出后
    //   药丸栏锁在顶端、下方只随内容动；上滑回到顶才把作者信息带回来。
    //   位移 = max(0, 作者信息实测高 − 已滚出像素)。
    val videosGridState = rememberLazyGridState()
    val imagesGridState = rememberLazyGridState()
    val postsGridState = rememberLazyGridState()
    val activeGridState = when (segment) {
        ProfileSegment.VIDEOS -> videosGridState
        ProfileSegment.IMAGES -> imagesGridState
        ProfileSegment.POSTS -> postsGridState
    }
    val scope = rememberCoroutineScope()
    /** 作者信息（含顶部 12dp 内缩）的实测高：精简顶栏切换与吸顶块下沉行程都用它。 */
    var headerHeightPx by remember { mutableIntStateOf(0) }
    /** 吸顶块（药丸栏 + 来源 / 排序行）的实测高；网格首项的等高占位块按它撑。 */
    var stickyHeightPx by remember { mutableIntStateOf(0) }
    /** 当前分段的"已滚出像素"：首项还是作者信息块时取它的滚动偏移，首项已换成卡片即视为滚到底。 */
    // key 必须带上 activeGridState：无 key 的 remember 会把首次组合的网格（永远是视频）
    //   永久捕获，切到图片/帖子后读的还是视频网格的偏移（精简标题不出现）。
    val scrolledPx by remember(activeGridState) {
        derivedStateOf {
            val st = activeGridState
            if (st.firstVisibleItemIndex == 0) st.firstVisibleItemScrollOffset else Int.MAX_VALUE
        }
    }
    /** 作者信息是否已完全滚出 → 顶栏切精简模式、吸顶块锁定。 */
    // 与 scrolledPx 同样按 activeGridState 重新创建：否则 lambda 捕获的是首次组合的
    //   scrolledPx 委托对象，切段后仍读旧网格的偏移。
    val headerScrolled by remember(activeGridState) {
        derivedStateOf { headerHeightPx > 0 && scrolledPx >= headerHeightPx }
    }
    /** 吸顶块的垂直位移：0 = 触顶锁定；也用于滚动条顶端同步卡在视频卡片上边缘。 */
    val stickyOffsetPx by remember(activeGridState) {
        derivedStateOf { (headerHeightPx - scrolledPx).coerceAtLeast(0) }
    }

    // 关注请求的忙碌态：大按钮与精简顶栏的小按钮共用同一条 toggle 通路，任一处发起两处都转圈。
    var followBusy by remember { mutableStateOf(false) }
    // 好友按钮：只能添加、不能删除（已是好友时按钮置灰不可点）。
    var friendBusy by remember(uid) { mutableStateOf(false) }
    var friendError by remember(uid) { mutableStateOf<String?>(null) }
    val followAccount = profile?.asAccount() ?: IwaraAccount(
        id = uid ?: userId,
        username = profile?.handle ?: target.handle,
        name = displayName ?: localAuthorName
    )

    // ---- 各分段加载器（uid 到位后才能拉）----
    // 必须定义在 [authorHeader] **之前** —— 头部里的排序 chip 会调它们，
    //   而 Kotlin 的局部函数不支持前向引用（放后面 = Unresolved reference 'loadVideos'）。
    fun loadVideos(force: Boolean) {
        val id = uid ?: return
        val st = videos
        // 非 force 只挡"同一页的重复请求"与"已到底"。
        //   force（排序切换）必须能取代在途请求：若被 loading 拦掉，旧排序的响应会晚到，
        //   列表停在旧顺序、chip 却已显示新排序（后续翻页还会把两种顺序拼在一起）。
        if (!force && (st.loading || st.end)) return
        // 首拉页码：若写 `if (force) 0 else page + 1`，则 [PagedState.page] 初值 0 会算出 1，
        //   首拉请求第 1 页、第 0 页（最新一批）永远拿不到（FeedPager 的 page 初值是 -1，
        //   同一算式首拉得 0 才对）。注意"未加载过"不能只看 items 是否为空：加载失败时 items 也是空的。
        val next = if (force || !st.loaded) 0 else st.page + 1
        // 代际标记：被更新的 force 刷新取代后，旧请求晚到的回调按代际丢弃（同 FeedPager 的 generation）。
        val gen = ++videosGeneration
        videos = st.copy(loading = true, error = null)
        cvm.loadUserVideos(id, next, sort, scope = scope) { list, end, err ->
            if (gen != videosGeneration) return@loadUserVideos
            val (merged, added) =
                if (force) list to list.size
                else appendDistinct(videos.items, list, OnlineIdentity::video)
            videos = videos.copy(
                items = merged,
                page = next,
                // 整页都是重复项 = 偏移分页在页边界重叠；按"到底"处理，避免空转请求。
                end = end || (!force && added == 0),
                loading = false, loaded = true, error = err
            )
        }
    }

    fun loadImages(force: Boolean) {
        val id = uid ?: return
        val st = images
        // 守卫同 loadVideos：force 可取代在途请求（去掉"已加载过就不翻页"那一项 —— 它让翻页永远失败）。
        if (!force && (st.loading || st.end)) return
        // 首拉必须 page 0（同 loadVideos 的说明：page 初值 0 + `page + 1` 会漏掉第一页）。
        val next = if (force || !st.loaded) 0 else st.page + 1
        val gen = ++imagesGeneration
        images = st.copy(loading = true, error = null)
        cvm.loadUserImages(id, next, sort, scope = scope) { list, end, err ->
            if (gen != imagesGeneration) return@loadUserImages
            val (merged, added) =
                if (force) list to list.size
                else appendDistinct(images.items, list, OnlineIdentity::image)
            images = images.copy(
                items = merged,
                page = next,
                end = end || (!force && added == 0),
                loading = false, loaded = true, error = err
            )
        }
    }

    fun loadPosts(force: Boolean) {
        val id = uid ?: return
        val st = posts
        // 守卫同 loadVideos：force 可取代在途请求（去掉"已加载过就不翻页"那一项 —— 它让翻页永远失败）。
        if (!force && (st.loading || st.end)) return
        // 首拉必须 page 0（同 loadVideos 的说明：page 初值 0 + `page + 1` 会漏掉第一页）。
        val next = if (force || !st.loaded) 0 else st.page + 1
        val gen = ++postsGeneration
        posts = st.copy(loading = true, error = null)
        cvm.loadUserPosts(id, next, sort, scope = scope) { list, end, err ->
            if (gen != postsGeneration) return@loadUserPosts
            val (merged, added) =
                if (force) list to list.size
                else appendDistinct(posts.items, list, OnlineIdentity::post)
            posts = posts.copy(
                items = merged,
                page = next,
                end = end || (!force && added == 0),
                loading = false, loaded = true, error = err
            )
        }
    }

    /**
     * 资料拉取失败后的重试：先清掉错误（页面回到"加载中"骨架），再自增重试键重发一次资料请求。
     * 致命失败（target 没有任何可用标识）不调用它 —— 重试也构造不出请求。
     */
    fun retryProfile() {
        profileError = null
        profileRetry += 1
    }

    // 在线可用性（见 [OnlineState] 的说明）。全部按归一 target 判断，不再看零散的 username/userId：
    //   有 UUID → 直接可用；致命失败 / 资料回来仍没 UUID → 不可用；
    //   有 handle 没 UUID（needsProfileLookup）→ 必须先解析资料；解析失败 → FAILED（给重试）。
    // 放在 authorHeader 之前：头部骨架判据（资料解析中）要读它。
    val onlineState = when {
        uid != null -> OnlineState.READY
        targetFatal || profile != null -> OnlineState.UNAVAILABLE
        profileError != null -> OnlineState.FAILED
        target.needsProfileLookup -> OnlineState.LOADING
        else -> OnlineState.UNAVAILABLE
    }

    // 作者信息（**不含**分段栏/筛选 —— 那两个在吸顶块 ProfileStickyBar 里）。
    // 作为通栏首 item 放进各分段网格；horizontal padding 缩到 4dp，加上网格的 12dp contentPadding
    // 正好回到原 16dp 观感；顶部 12dp 由 measuredHeader 补（网格 contentPadding 顶部已归零，
    // 为的是让"吸顶位移 = H − 已滚出"是干净的线性关系）。
    val authorHeader: @Composable () -> Unit = {
        // 资料解析中：头部先铺同构骨架（头像 / 名称 / 统计 / 关注按钮），资料到达后换成真实头部。
        if (profile == null && profileError == null && onlineState == OnlineState.LOADING) {
            SkeletonShimmerHost { SkeletonProfileHeader() }
        } else {
        // 「主页 ↗」入口的浏览器跳转用。
        val browserContext = androidx.compose.ui.platform.LocalContext.current
        // 归一后的展示名 / handle：资料还没回来时用入口兜底，最后才是「未知作者」。
        val display = profile?.displayName ?: displayName ?: localAuthorName
            ?: target.handle ?: tr("未知作者", "Unknown author")
        val handle = profile?.handle ?: target.handle
        Column {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AccountAvatar(followAccount, 64)
                Spacer(Modifier.size(14.dp))
                Column(Modifier.weight(1f)) {
                    // 名称 / handle 与「主页 ↗」同一行：计数行因此占满整列宽度（英文 Following /
                    // Followers / Videos 更长，右侧再占一块会把「Videos 2」挤成一字一行）。
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                display,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            handle?.let { h ->
                                Text(
                                    "@$h",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        // 「主页 ↗」浏览器入口放在**作者页**头部右侧。
                        // 有 handle/username 才显示；本地作者（只有 localAuthorKey）没有个人页链接，不显示。
                        handle?.let { h ->
                            Spacer(Modifier.size(8.dp))
                            PressSurface(
                                onClick = { openInBrowser(browserContext, "https://www.iwara.tv/profile/$h") },
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                                contentColor = MaterialTheme.colorScheme.primary
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(tr("主页", "Profile"), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                    // 关注 / 粉丝 / 视频 三个计数就在这里。
                    //   拿不到数字 → 显示「—」占位，且**不可点、不给反馈**。
                    CountRow(
                        counts = IwaraRelationCounts(
                            follows = profile?.followsTotal ?: fetchedCounts.follows,
                            followers = profile?.followersTotal ?: fetchedCounts.followers,
                            videos = profile?.videoTotal ?: fetchedCounts.videos
                        ),
                        onOpenFollowing = { uid?.let { actions.openRelations(it, RelationKind.FOLLOWING) } },
                        onOpenFollowers = { uid?.let { actions.openRelations(it, RelationKind.FOLLOWERS) } }
                    )
                }
            }

            // 简介支持「展开 / 收起」，「展开」两个字贴在省略号「…」右边。
            //   长简介才出现按钮，短简介不留白。
            profile?.bio?.takeIf { it.isNotBlank() }?.let { ExpandableBio(it) }

            // 关注 / 好友按钮行：登录后、且不是自己才显示。
            // 关注按钮点击后按钮内转圈 + 变灰不可再点；「已关注」用另一套配色。
            // 好友按钮三态：未加好友 → 「添加好友」（人 + 加号，主色实心）；
            //   请求已发待通过 → 「待办」（两个人 + 右下角小钟表，浅底灰字置灰）；
            //   已是好友 → 「好友」（两个人，浅底灰字置灰；本页不支持删除好友）。
            if (session.loggedIn && uid != null && uid != session.userId) {
                val authorId = uid
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (followBusy) return@Button
                            followBusy = true
                            cvm.toggleFollow(authorId, followingState, scope = scope) { _, err ->
                                followBusy = false
                                // 失败不静默 —— 存进 followError 在按钮下方提示
                                //（人话/技术细节按 debug 开关在渲染处取轨）；成功时 err 为 null 顺带清掉旧提示。
                                followError = err
                            }
                        },
                        enabled = !followBusy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (followingState) {
                                MaterialTheme.colorScheme.surfaceVariant
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            contentColor = if (followingState) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onPrimary
                            }
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (followBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.size(10.dp))
                        }
                        AnimatedContent(
                            targetState = followingState,
                            transitionSpec = {
                                (fadeIn(tween(200)) + scaleIn(initialScale = 0.9f)) togetherWith fadeOut(tween(120))
                            },
                            label = "followLabel"
                        ) { followed ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    if (followed) Icons.Filled.Check else Icons.Filled.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.size(6.dp))
                                Text(if (followed) tr("已关注", "Following") else tr("关注", "Follow"))
                            }
                        }
                    }

                    if (isFriend) {
                        Button(
                            onClick = {},
                            enabled = false,
                            colors = ButtonDefaults.buttonColors(
                                disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            // 两个人图标（已是好友，不可删除；不再叠对勾角标）。
                            Icon(
                                Icons.Filled.Group,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.size(8.dp))
                            Text(tr("好友", "Friends"))
                        }
                    } else if (friendPending) {
                        Button(
                            onClick = {},
                            enabled = false,
                            colors = ButtonDefaults.buttonColors(
                                disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            // 两个人图标 + 右下角小钟表：请求已发出，等待对方通过（待办，不可重复点）。
                            Box(Modifier.size(20.dp)) {
                                Icon(
                                    Icons.Filled.Group,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp).align(Alignment.Center)
                                )
                                Surface(
                                    modifier = Modifier.align(Alignment.BottomEnd).size(11.dp),
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ) {
                                    Icon(
                                        Icons.Filled.Schedule,
                                        contentDescription = null,
                                        modifier = Modifier.padding(1.5.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.size(8.dp))
                            Text(tr("待办", "Pending"))
                        }
                    } else {
                        // 与关注按钮同配色：未加好友 = 主色实心，已加好友 = 浅底灰字（见上面的 isFriend 分支）。
                        Button(
                            onClick = {
                                if (friendBusy) return@Button
                                friendBusy = true
                                cvm.addFriend(authorId, scope = scope) { err ->
                                    friendBusy = false
                                    friendError = err
                                }
                            },
                            enabled = !friendBusy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (friendBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(
                                    Icons.Filled.PersonAdd,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.size(8.dp))
                            Text(tr("添加好友", "Add friend"))
                        }
                    }
                }
            }

            // 关注 / 好友失败提示。
            followError?.let {
                Text(
                    debugAwareErrorText(it),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
            }
            friendError?.let {
                Text(
                    debugAwareErrorText(it),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
            }

            // 资料解析失败（非致命）：页内给错误 + 「重试」按钮，不能只留一行字让用户无路可走。
            //   致命失败（target 没有任何可用标识）不提示错误，改由下面的「信息不完整」占位说明。
            profileError?.takeIf { !targetFatal }?.let { err ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        debugAwareErrorText(err),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { retryProfile() }) { Text(tr("重试", "Retry")) }
                }
            }
            // target 没有任何可用标识（纯本地「未指定」桶）：页内直接说明，不发请求、不给重试。
            if (targetFatal) {
                Text(
                    unavailableText,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
            }
        }
        }
    }

    /** 作者信息（含顶部 12dp 内缩）+ 实测高 —— 也是精简顶栏切换的阈值。 */
    val measuredHeader: @Composable () -> Unit = {
        Box(
            Modifier
                .onSizeChanged { headerHeightPx = it.height }
                .padding(top = 12.dp)
        ) { authorHeader() }
    }

    // 分段切换：保持当前的"已吸顶"状态 —— 已经吸顶的新分段也停在吸顶位置（作者信息保持隐藏、
    //   内容从第 1 条开始），屏幕不跳；没吸顶的照旧回到顶部。
    val onProfileSegment: (Int) -> Unit = { idx ->
        val next = ProfileSegment.entries.getOrNull(idx)
        if (next != null && next != segment) {
            val stuck = headerScrolled
            val h = headerHeightPx
            val target = when (next) {
                ProfileSegment.VIDEOS -> videosGridState
                ProfileSegment.IMAGES -> imagesGridState
                ProfileSegment.POSTS -> postsGridState
            }
            segment = next
            if (h > 0) scope.launch { target.scrollToItem(0, if (stuck) h else 0) }
        }
    }
    val onProfileSource: (String) -> Unit = { sourceFilter = it }
    val onProfileSort: (String) -> Unit = { picked ->
        sort = picked
        when (segment) {
            ProfileSegment.VIDEOS -> loadVideos(force = true)
            ProfileSegment.IMAGES -> loadImages(force = true)
            else -> loadPosts(force = true)
        }
    }

    // 网格的通栏首 item：作者信息 + **等高的吸顶块占位**（静止时占位块正好是吸顶块的位置 ⇒
    // 布局与"没有吸顶"时逐像素一致，且不会出现两个药丸栏重影）。
    val headerItem: @Composable () -> Unit = {
        Column {
            measuredHeader()
            Spacer(Modifier.height(with(LocalDensity.current) { stickyHeightPx.toDp() }))
        }
    }

    // ---- 连续滚动条（视频 / 图片 / 帖子三段共用）----
    // 头是网格的通栏首项（作者信息 + 吸顶块等高占位）⇒ headerItemCount = 1；
    //   头高 = 作者信息实测高 + 吸顶块实测高（与首项逐像素一致，头滚出前后比例才连续）。
    // 轨道顶端 = 吸顶块下沿（视频卡片区域的上边缘）：吸顶块还在作者信息下方时随它同步上移，
    //   锁顶后停在吸顶块下沿，不再被吸顶层盖住，也不会错位到作者信息中间。
    val scrollbarTopPaddingPx: () -> Int = { stickyOffsetPx + stickyHeightPx }
    val scrollbarHeaderHeightPx: () -> Int = { headerHeightPx + stickyHeightPx }
    val scrollbarLabel = profile?.displayName ?: displayName ?: localAuthorName ?: target.handle
        ?: tr("作者主页", "Author profile")

    // ---- 作者页空白排查：关键节点记诊断日志（设置 › 开发者 › 诊断日志）----
    LaunchedEffect(Unit) {
        DiagLog.log(
            "Profile",
            // 只记"有没有"标识，不记 handle/uid/localKey 原文：诊断日志会被一键复制导出。
            "作者页组合：target(hasHandle=${target.handle != null},hasUid=${target.uid != null}," +
                "needsLookup=${target.needsProfileLookup}) localKey=${localAuthorKey != null} onlineState=$onlineState"
        )
    }
    LaunchedEffect(stickyHeightPx) {
        if (stickyHeightPx > 0) DiagLog.log("Profile", "吸顶块已量高 sticky=${stickyHeightPx}px → 网格门开")
    }
    LaunchedEffect(headerHeightPx) {
        if (headerHeightPx > 0) DiagLog.log("Profile", "作者信息已量高 header=${headerHeightPx}px → 吸顶块显形")
    }
    LaunchedEffect(profile, profileError) {
        DiagLog.log("Profile", "资料拉取结果：profile=${profile != null} error=${profileError != null}")
    }
    // 3 秒空白守卫：两个高度都没量到 = 页面确实停在"只有顶栏"状态，记一条快照。
    LaunchedEffect(Unit) {
        delay(3000)
        if (stickyHeightPx <= 0 || headerHeightPx <= 0) {
            DiagLog.log(
                "Profile",
                "空白守卫触发：sticky=$stickyHeightPx header=$headerHeightPx onlineState=$onlineState " +
                    "segment=$segment profileLoaded=${profile != null} hasError=${profileError != null}"
            )
        }
    }

    // ---- 资料 → 首段 ----
    // 只解析 target.handle（关注/信息流/播放页各入口的零散参数已归一）；
    //   只有 UUID 的 target 直接用 UUID 拉内容，不白发 /profile；不可用 target 一个请求都不发。
    // [profileRetry] 进 key：解析失败后点「重试」清掉错误会重新拉一次。
    LaunchedEffect(target, profileRetry) {
        if (target.handle == null) {
            // 纯 UUID / 不可用：不需要资料请求（P1 的 loadProfile 对这两种 target 也是直接回调 null）。
            profile = null
            profileError = null
            return@LaunchedEffect
        }
        cvm.loadProfile(target, scope = scope) { p, err ->
            profile = p
            profileError = err
        }
    }

    // 头部计数兜底：/profile 常常不返回计数字段，用 ?limit=1 读各分页端点的 count。
    LaunchedEffect(uid) {
        val id = uid ?: return@LaunchedEffect
        cvm.loadUserCounts(id, scope = scope) { fetchedCounts = it }
    }

    // 切换分段时按需首拉。
    LaunchedEffect(segment, uid) {
        when (segment) {
            ProfileSegment.VIDEOS -> loadVideos(force = false)
            ProfileSegment.IMAGES -> loadImages(force = false)
            ProfileSegment.POSTS -> loadPosts(force = false)
        }
    }

    Column(Modifier.fillMaxSize()) {
        // ---- 顶栏（固定）----
        // 精简模式：头部（作者信息 + 分段栏 + 筛选）整块滚出视口后，**标题槽**切成
        //   「小头像 + 名字」，交给 TopAppBar 自己排版 ⇒ 与普通模式的大标题、与返回键逐位对齐
        //   （自己叠一层 Row 手算内缩会横向纵向都对不上）。
        //   精简状态右上角不放小关注按钮 —— 作者信息块里已有一个大的，滚下去再冒一个纯属重复，
        //   actions 槽留空。
        val topName = profile?.displayName ?: displayName ?: localAuthorName
            ?: target.handle ?: tr("作者主页", "Author profile")
        OverlayTopBar(
            title = topName,
            onBack = onClose,
            titleContent = {
                // 精简标题的出现动画**只要淡入淡出** —— 若用 AnimatedContent 会连容器尺寸一起补间
                //   （大小标题高度不同 ⇒ 顶栏"微缩"、旧内容被裁剪）。现在两层叠放、只动 alpha，尺寸恒定。
                val compactAlpha by animateFloatAsState(
                    targetValue = if (headerScrolled) 1f else 0f,
                    animationSpec = tween(150),
                    label = "profileCompactTitle"
                )
                // 槽内不要 fillMaxSize —— M3 TopAppBar 的 title 槽自带垂直居中
                //   （titleVerticalArrangement = Center），槽内 fillMaxSize 会把标题顶到中部；
                //   改 fillMaxWidth 交还给槽自己居中。
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                    Text(
                        topName,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.alpha(1f - compactAlpha)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.alpha(compactAlpha)
                    ) {
                        AccountAvatar(followAccount, 32)
                        Spacer(Modifier.size(10.dp))
                        Text(
                            topName,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        )

        // ---- 内容区（各分段各自独立滚动；作者信息是网格首项，药丸栏 + 排序行是吸顶块）----
        // 切分段只换网格、头部原地不动（不做整块横向滑动，否则会把头部/分段栏一起推出去）。
        //
        // 顶部拉伸 = 整页零形变，做法是 `LocalOverscrollConfiguration provides null`：
        //   ① stretch / glow 只按 `Build.VERSION.SDK_INT >= 31` 选择（Android 12+ 恒为
        //      DrawStretchOverscrollModifier），**与 glowColor 无关**；
        //   ② `ScrollableDefaults.overscrollEffect()` 内部即
        //      `if (LocalOverscrollConfiguration.current == null) return NoOpOverscrollEffect`
        //      ⇒ 在作用域里 provide null 就能拿到真正的 no-op（拦差量、换 effect 都不行：
        //      `Modifier.overscroll()` 只是 `this then effect.getEffectModifier()`）。
        //   代价：这一层里所有滚动容器（视频/图片/帖子网格）连底部回弹也一起没了。
        CompositionLocalProvider(LocalOverscrollConfiguration provides null) {
            // 门 `if (stickyHeightPx > 0)` 只套网格块，**不能包住 ProfileStickyBar** ——
            //   它是全页唯一写 stickyHeightPx 的地方（onSizeChanged）；若把测量者关在自己测量值的门后面，
            //   stickyHeightPx 恒 0 ⇒ 网格永不组成 ⇒ 整页只剩顶栏（确定性死锁）。故 ProfileStickyBar
            //   提出来做 Box 的直属子节点（与 when 同级）。
            //
            // 关门的时机：网格首项里的"等高占位 Spacer"用的是吸顶块的实测高度，而吸顶块在网格**外面**、
            //   同一帧才量出来 ⇒ 第一帧 Spacer=0，卡片先画在简介的位置上，第二帧再带着 animateItem
            //   的位移动画滑下去。等吸顶块量完（一帧之后）再上网格即可。
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                if (stickyHeightPx > 0) {
                when (segment) {
                    ProfileSegment.VIDEOS -> AuthorVideosGrid(
                        localVideos = localVideos,
                        state = videos,
                        onlineState = onlineState,
                        sourceFilter = sourceFilter,
                        gridState = videosGridState,
                        header = headerItem,
                        actions = actions,
                        onLoadMore = { loadVideos(force = false) },
                        onRetry = { loadVideos(force = true) },
                        onRetryProfile = { retryProfile() },
                        scrollbarLabel = scrollbarLabel,
                        scrollbarTopPaddingPx = scrollbarTopPaddingPx,
                        scrollbarHeaderHeightPx = scrollbarHeaderHeightPx,
                        unavailableText = unavailableText
                    )

                    ProfileSegment.IMAGES -> when (onlineState) {
                        OnlineState.READY -> PagedGrid(
                            state = images,
                            // 与骨架一致：固定三列紧凑图卡。
                            columns = GridCells.Fixed(3),
                            emptyHint = tr("暂无图片", "No images yet"),
                            gridState = imagesGridState,
                            header = headerItem,
                            onLoadMore = { loadImages(force = false) },
                            onRetry = { loadImages(force = true) },
                            key = { it.id ?: it.hashCode().toString() },
                            scrollbarEmptyLabel = scrollbarLabel,
                            scrollbarTopPaddingPx = scrollbarTopPaddingPx,
                            scrollbarHeaderHeightPx = scrollbarHeaderHeightPx,
                            skeletonKind = FeedSkeletonKind.IMAGE,
                            revealKeyPrefix = "profileImages"
                        ) { image ->
                            ImageCardOnline(
                                image = image,
                                onClick = { actions.openImage(image) },
                                onLongClick = { actions.openImageActions(image) },
                                onAuthorClick = { image.user?.let { actions.openAccountProfile(it) } }
                            )
                        }
                        // 非 READY 时**头部照旧在最上面**（吸顶药丸栏恒在）——
                        //   否则分段栏一起消失，切到「图片」后就切不回「视频」。
                        OnlineState.LOADING -> SkeletonBelowHeader(
                            measuredHeader,
                            FeedSkeletonKind.IMAGE,
                            topPadding = with(LocalDensity.current) { stickyHeightPx.toDp() } + GRID_CARD_GAP
                        )
                        OnlineState.FAILED -> HeaderWithHint(measuredHeader) {
                            OnlineFailedHint { retryProfile() }
                        }
                        OnlineState.UNAVAILABLE -> HeaderWithHint(measuredHeader) {
                            if (targetFatal) {
                                // target 没有任何可用标识：说明「信息不完整」，不发请求也就没有重试。
                                TargetUnavailableHint(unmatchedLocal)
                            } else {
                                // 有 handle 但资料回来没带 UUID：拿不到在线内容，重试资料也没用。
                                OfflineHint(
                                    unmatchedLocal,
                                    offlineText = tr("无法获取该作者的在线内容", "Can't load this author's online content")
                                )
                            }
                        }
                    }

                    ProfileSegment.POSTS -> when (onlineState) {
                        OnlineState.READY -> PagedGrid(
                            state = posts,
                            columns = GridCells.Fixed(1),
                            emptyHint = tr("暂无帖子", "No posts yet"),
                            gridState = postsGridState,
                            header = headerItem,
                            onLoadMore = { loadPosts(force = false) },
                            onRetry = { loadPosts(force = true) },
                            key = { it.id ?: it.hashCode().toString() },
                            scrollbarEmptyLabel = scrollbarLabel,
                            scrollbarTopPaddingPx = scrollbarTopPaddingPx,
                            scrollbarHeaderHeightPx = scrollbarHeaderHeightPx,
                            skeletonKind = FeedSkeletonKind.POST,
                            revealKeyPrefix = "profilePosts"
                        ) { post ->
                            PostCard(
                                post = post,
                                onClick = { actions.openPost(post) },
                                onAuthorClick = { post.user?.let { actions.openAccountProfile(it) } }
                            )
                        }
                        // 非 READY 也保留头部（吸顶药丸栏恒在，同「图片」栏说明）。
                        OnlineState.LOADING -> SkeletonBelowHeader(
                            measuredHeader,
                            FeedSkeletonKind.POST,
                            topPadding = with(LocalDensity.current) { stickyHeightPx.toDp() } + GRID_CARD_GAP
                        )
                        OnlineState.FAILED -> HeaderWithHint(measuredHeader) {
                            OnlineFailedHint { retryProfile() }
                        }
                        OnlineState.UNAVAILABLE -> HeaderWithHint(measuredHeader) {
                            if (targetFatal) {
                                // target 没有任何可用标识：说明「信息不完整」，不发请求也就没有重试。
                                TargetUnavailableHint(unmatchedLocal)
                            } else {
                                // 有 handle 但资料回来没带 UUID：拿不到在线内容，重试资料也没用。
                                OfflineHint(
                                    unmatchedLocal,
                                    offlineText = tr("无法获取该作者的在线内容", "Can't load this author's online content")
                                )
                            }
                        }
                    }
                }
                } // ← if (stickyHeightPx > 0) 门只套网格块（ProfileStickyBar 在门外，防死锁）

                // ---- 吸顶块（全页唯一的一份药丸栏 + 两个小按钮）----
                // 位移 0 = 触顶锁定（内容从它下面滑过）；位移 = H 时正好压住网格首项里的等高占位块 ⇒
                //   静止时与"没有吸顶"的排版逐像素一致。位移在 layout 相位读，滚动时不触发重组。
                // 只有滚到最顶、作者信息还在时，本块才位于作者信息下方一起完整显示。
                ProfileStickyBar(
                    segment = segment,
                    sourceFilter = sourceFilter,
                    sort = sort,
                    onSegment = onProfileSegment,
                    onSourceFilter = onProfileSource,
                    onSort = onProfileSort,
                    onHeight = { stickyHeightPx = it },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        // H 还没测出来的那一帧（首帧）先别画：此时位移算出来是 0，会闪现在视口顶端。
                        .then(if (headerHeightPx > 0) Modifier else Modifier.alpha(0f))
                        .offset { IntOffset(0, stickyOffsetPx) }
                )
            }
        }
    }
}

/**
 * 作者页的全局筛选取键：本地行按 `tagsCsv`，在线行按 `tag.id`
 * （与本地库 / 其它在线列表用同一套规则，见 data/GlobalFilter.kt）。
 */
private fun authorRowKeys(row: AuthorVideoRow): Pair<String, List<String>?> = when (row) {
    is AuthorVideoRow.LocalV -> localVideoKeys(row.video)
    is AuthorVideoRow.OnlineV -> videoKeys(row.item)
}

/**
 * 作者页「视频」栏。
 *
 * 「全部」（默认）展示在线列表；纯本地作者没有在线标识时回退到本地，不会打开就是空页。
 * 「本地」只展示本地视频。所有行共用 `Modifier.animateItem()`。
 *
 * 头部（[header]）是**通栏首 item**：里面是"作者信息 + 等高的吸顶块占位"，所以整页只有一条滚动链；
 * 药丸栏 + 来源 / 排序行由页面层的吸顶块负责，网格里看不到它，也就不会重影。
 */
@Composable
private fun AuthorVideosGrid(
    localVideos: List<VideoEntity>,
    state: PagedState<IwaraVideoItem>,
    onlineState: OnlineState,
    sourceFilter: String,
    gridState: LazyGridState,
    header: @Composable () -> Unit,
    actions: IwaraNavActions,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    /** 解析资料失败后的重试。 */
    onRetryProfile: () -> Unit,
    /** 连续滚动条：拖动气泡文案（作者名）；null = 不画。 */
    scrollbarLabel: String?,
    /** 滚动条轨道顶端（= 吸顶块下沿 / 视频卡片区域上边缘，px；随其移动同步读取）。 */
    scrollbarTopPaddingPx: () -> Int,
    /** 通栏首项（作者信息 + 吸顶占位）总高（px），滚动条按它折算头高。 */
    scrollbarHeaderHeightPx: () -> Int,
    /** target 不可用（没有任何可用标识）时的占位文案。 */
    unavailableText: String
) {
    val onlineReady = onlineState == OnlineState.READY

    // ---- 来源筛选（纯函数在 AuthorRows.kt，有单测）----
    // 换列表挪到后台线程 —— 每次翻页不在主线程重排整份 rows。
    val rows by produceState(
        emptyList<AuthorVideoRow>(),
        sourceFilter,
        localVideos,
        state.items,
        onlineState
    ) {
        value = withContext(Dispatchers.Default) {
            authorRowsFor(
                source = sourceFilter,
                online = state.items,
                local = localVideos,
                onlineAvailable = onlineState != OnlineState.UNAVAILABLE
            )
        }
    }

    // 全局筛选器：作者页也是"内容列表" ⇒ 来源筛选之后再过最后一道。
    //   注意分工：`rows`（原始）继续负责"要不要继续拉下一页"的判据，
    //   `shownRows` 只负责渲染 —— 否则被筛空时翻页判据会误判。
    // 订阅列表消费端的防抖视图（打字期间不重算）。
    val filter by GlobalFilterHolder.listState.collectAsStateWithLifecycle()
    val shownRows = remember(rows, filter) { rows.filterBy(filter, ::authorRowKeys) }
    // LazyGrid 的 key 必须全列表唯一：页拼接已用 appendDistinct 去重，这里再兜一层，
    // 覆盖分页响应里仍可能出现的内容重复；重复 key 会让整个网格抛异常。
    val shownKeys = remember(shownRows) { uniqueLazyKeys(shownRows) { it.key } }

    val scope = rememberCoroutineScope()
    val showTop by remember {
        derivedStateOf { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0 }
    }

    // **滚动到底自动加载下一批** —— 与视频页 `InfiniteGrid` 同一套判据。
    //   底部「继续加载」按钮保留作**失败重试**的兜底，正常滚动用不到。
    //   注意：`state.loading/end` 是普通值（不是 State），所以必须当 remember 的 key；
    //   真正驱动重算的是 `gridState.layoutInfo`。
    val shouldLoadMore by remember(rows.size, state.loading, state.end, state.items.size, sourceFilter, onlineReady) {
        derivedStateOf {
            if (sourceFilter == SOURCE_LOCAL || !onlineReady) return@derivedStateOf false
            if (rows.isEmpty() || state.loading || state.end) return@derivedStateOf false
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf false
            last >= info.totalItemsCount - 4
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMore()
    }

    // 滚动期可冻结的内容级源：拖动时停录（长列表掉帧大头），回顶按钮采样上一帧。
    val scrollBackdrop = rememberGlassScrollBackdrop()
    // 拖滚动条不走手势滚动（走 requestScrollToItem），**不会**置 isScrollInProgress ⇒ 单独记「scrub 中」并入冻结判据。
    var scrollbarDragging by remember { mutableStateOf(false) }
    // 首屏骨架：资料打底阶段（onlineState = LOADING）或已有 UUID 直接拉视频的首屏（onlineReady 且
    // 第一页加载中、尚无任何行）都算。只认 onlineState 会让 UUID 作者页在第一页视频加载时退化成转圈。
    val firstLoadSkeleton = rows.isEmpty() && shownRows.isEmpty() && sourceFilter != SOURCE_LOCAL &&
        (onlineState == OnlineState.LOADING ||
            (onlineReady && state.loading && state.error == null))
    val skeletonActive = firstLoadSkeleton ||
        (onlineReady && sourceFilter != SOURCE_LOCAL && state.loading && shownRows.isNotEmpty())
    Box(Modifier.fillMaxSize()) {
        SkeletonShimmerHost(Modifier.fillMaxSize(), enabled = skeletonActive) {
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize().glassScrollBackdropSource(scrollBackdrop) { gridState.isScrollInProgress || scrollbarDragging },
            // 顶部不留 contentPadding —— 顶部 12dp 内缩由首项（通栏头部）自带。
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(GRID_CARD_GAP),
            verticalArrangement = Arrangement.spacedBy(GRID_CARD_GAP)
        ) {
            // 头部 = 通栏首 item（作者信息 + 按钮 + 药丸 + 排序行）：随内容一起滚走。
            item(span = { GridItemSpan(maxLineSpan) }, key = "__header__") { header() }

            if (shownRows.isEmpty()) {
                if (firstLoadSkeleton) {
                    // 首屏骨架：6 张同构视频卡（2 列 × 3 行），不再显示居中转圈。
                    items(count = 6, key = { "__sk_video_$it" }, contentType = { "skeleton" }) {
                        SkeletonVideoCard(Modifier.fillMaxWidth())
                    }
                } else {
                item(span = { GridItemSpan(maxLineSpan) }, key = "__placeholder__") {
                    // 懒布局子项的高度约束是无限的，占位要给固定高度才能居中。
                    Box(
                        Modifier.fillMaxWidth().height(280.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        // 有内容、但被全局筛选器筛掉了 —— 必须与"真的没有"分开说，
                        //   并且给一个「继续加载」（后面几页里可能有命中的内容）。
                        if (rows.isNotEmpty()) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    tr(
                                        "筛选后没有符合的内容（已隐藏 ${rows.size} 项）",
                                        "No content matches the filters (${rows.size} hidden)"
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (onlineReady && sourceFilter != SOURCE_LOCAL && !state.end) {
                                    TextButton(onClick = onLoadMore) { Text(tr("继续加载", "Load more")) }
                                }
                            }
                        } else {
                            when {
                                sourceFilter == SOURCE_LOCAL -> Text(
                                    tr("暂无本地视频", "No local videos yet"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                onlineState == OnlineState.LOADING -> SegmentLoading()
                                onlineState == OnlineState.FAILED -> OnlineFailedHint(onRetryProfile)
                                !onlineReady -> Text(
                                    // target 不可用（没有 UUID / 没有 handle）→ 不存在在线内容，别显示"重试"。
                                    unavailableText,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                else -> SegmentPlaceholder(state, tr("暂无视频", "No videos yet"), onRetry)
                            }
                        }
                    }
                }
                }
            } else {
                // 单一 items 块：当前筛选的行，全部带 animateItem —— 翻页时新行淡入。
                // animateItem 必须挂在 Lazy 条目根节点（经 SkeletonRevealItem 的 modifier 下发），
                // 包在内部 Box 上 LazyLayout 的 item animator 读不到。
                itemsIndexed(shownRows, key = { index, _ -> shownKeys[index] }) { index, row ->
                    SkeletonRevealItem(
                        key = "authorVideo:${shownKeys[index]}",
                        row = index / 2,
                        modifier = Modifier.animateItem()
                    ) {
                        when (row) {
                            is AuthorVideoRow.LocalV -> VideoCard(
                                video = row.video,
                                onClick = { actions.playLocalVideo(row.video) },
                                onLongClick = { actions.openLocalVideoActions(row.video) },
                                onTagClick = { actions.openTagVideos(it, false) },
                                showTags = true,
                                // 与在线条目共用同一个设置开关（组件内部还会再判 rating 是否真为 ecchi）。
                                showR18Tag = LocalShowR18Tag.current
                            )
                            is AuthorVideoRow.OnlineV -> OnlineVideoCard(row.item, actions)
                        }
                    }
                }

                // 翻页占位：底部追加 2 张同构视频骨架卡。
                if (onlineReady && sourceFilter != SOURCE_LOCAL && state.loading) {
                    items(count = 2, key = { "__sk_author_footer_$it" }, contentType = { "skeleton" }) {
                        SkeletonVideoCard(Modifier.fillMaxWidth())
                    }
                }
                // 纯本地作者（没有 UUID）不发在线请求 → 也就没有"加载更多"可言；「本地」筛选同理。
                if (onlineReady && sourceFilter != SOURCE_LOCAL) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "__footer__") {
                        PagedFooter(state, onLoadMore, onRetry)
                    }
                }
            }
        }
        }   // 骨架微光宿主到此结束

        // 连续滚动条：轨道顶端对齐视频卡片区域上边缘（吸顶块下沿）并随其移动；
        //   回到顶部按钮在它左下方（end=24dp），两者不重叠。
        ProfileGridScrollbar(
            state = gridState,
            topPaddingPx = scrollbarTopPaddingPx,
            headerHeightPx = scrollbarHeaderHeightPx,
            emptyLabel = scrollbarLabel,
            onDraggingChange = { scrollbarDragging = it },
            modifier = Modifier.align(Alignment.CenterEnd)
        )
        // 统一落点：与主页底栏同高（底栏块高 + 手势条 + 13dp），不再贴屏幕底。
        ScrollToTopButton(
            visible = showTop,
            onClick = { scope.launch { gridState.animateScrollToTop() } },
            bottomPadding = scrollToTopBottomPaddingOverlaid(),
            endPadding = 24.dp,
            backdrop = scrollBackdrop
        )
    }
}
