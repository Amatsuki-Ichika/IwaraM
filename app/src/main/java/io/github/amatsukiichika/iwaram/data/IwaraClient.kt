package io.github.amatsukiichika.iwaram.data

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import io.github.amatsukiichika.iwaram.i18n.AppLanguage
import io.github.amatsukiichika.iwaram.i18n.tr
import okhttp3.Interceptor
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * Iwara 唯一的 HTTP 客户端（浏览/登录/互动/本地元数据补全共用）：
 * - 基址 2026 年起为 apiq.iwara.tv，api.iwara.tv 作回退；连接失败自动切换并重试一次；
 * - 公共请求头（Referer/Origin/X-Site/浏览器 UA）与 Bearer 鉴权由拦截器注入；
 * - 401 时由 Authenticator 同步刷新 access token 并重试一次。
 */
object IwaraClient {

    const val SITE_URL = "https://www.iwara.tv"
    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    /**
     * API 主域 apiq.iwara.tv，备用域 api.iwara.tv
     * （后者部分路由异常：like 返 200 不入库、search 单数 type 500）。
     */
    private const val BASE_PRIMARY = "https://apiq.iwara.tv/"
    private const val BASE_SECONDARY = "https://api.iwara.tv/"

    /**
     * 订阅流（`GET /videos?subscribed=true`）固定使用的基址 = **api.iwara.tv**。
     *
     * 不直接用 [activeBase]：`subscribed` 在 apiq.iwara.tv 上被**静默忽略**
     * （不过滤、不报错，返回全站最新）→「订阅」分段会退化成"所有最新视频"。
     * 单测 `IwaraSubscriptionContractTest` 盯着它，别再被粘性切换带回去。
     */
    internal val subscriptionBase: String get() = BASE_SECONDARY

    /** 粘性切到备用域超过该时长后，下一次调用自动尝试切回主域（瞬时 DNS 故障不该让整场会话滞留备用域）。 */
    private const val PRIMARY_RETRY_MS = 10 * 60 * 1000L

    @Volatile
    private var usePrimary = true

    @Volatile
    private var switchedToSecondaryAt = 0L

    val activeBase: String get() = if (usePrimary) BASE_PRIMARY else BASE_SECONDARY

    /* ---------- 图片 / 封面 URL 模板 ---------- */

    fun thumbnailUrl(fileId: String?): String? =
        fileId?.takeIf { it.isNotBlank() }
            ?.let { "https://files.iwara.tv/image/thumbnail/$it/thumbnail-00.jpg" }

    /**
     * 三个 image/avatar URL 构造函数统一用提前返回 + 局部不可空变量的写法，
     * 避免 `ref!!.id` 这类只看签名无法判断非空性的形态。
     */
    fun avatarUrl(ref: IwaraFileRef?): String? {
        val id = ref?.id?.takeIf { it.isNotBlank() } ?: return null
        val name = ref.name?.takeIf { it.isNotBlank() } ?: return null
        return "https://i.iwara.tv/image/avatar/$id/$name"
    }

    fun imageOriginalUrl(ref: IwaraFileRef?): String? {
        val id = ref?.id?.takeIf { it.isNotBlank() } ?: return null
        val name = ref.name?.takeIf { it.isNotBlank() } ?: return null
        return "https://i.iwara.tv/image/original/$id/$name"
    }

    fun imageThumbnailUrl(ref: IwaraFileRef?): String? {
        val id = ref?.id?.takeIf { it.isNotBlank() } ?: return null
        val name = ref.name?.takeIf { it.isNotBlank() } ?: return null
        return "https://i.iwara.tv/image/thumbnail/$id/$name"
    }

    /* ---------- OkHttp ---------- */

    /** 公共头：浏览器 UA + 站点来源；鉴权头在请求时注入当前 access token。 */
    private fun baseHeaders(): Interceptor = Interceptor { chain ->
        val req: Request = chain.request().newBuilder()
            .header("User-Agent", USER_AGENT)
            .header("Referer", "$SITE_URL/")
            .header("Origin", SITE_URL)
            // 上游均发纯主机名（不带 scheme），带 https:// 前缀可能被服务端忽略
            .header("X-Site", "www.iwara.tv")
            .header("Accept", "application/json")
            .build()
        chain.proceed(req)
    }

    private fun authHeaders(): Interceptor = Interceptor { chain ->
        // 启动恢复在 IO 线程进行：这里有界等待就绪（网络线程阻塞可接受），超时按无 token 继续。
        val token = IwaraSession.awaitAccessToken()
        val req = if (token.isNullOrBlank()) chain.request() else chain.request().newBuilder()
            .header("Authorization", "Bearer $token")
            .build()
        chain.proceed(req)
    }

    /**
     * 401 时同步刷新 access token 后重试一次；刷新失败或请求体不可重放则放行原 401。
     *
     * 把「本次请求用的 token」透传给 [IwaraSession.refreshBlocking]、与其锁合并后，
     * 并发 401 只会触发一次真正刷新；若刷新拿回的仍是同一个 token
     * （未登录 / 刷新失败 / token 被撤销），重试只会再撞一次 401，故直接放行。
     *
     * 重试前提是请求体可重放：401 表示服务端没有执行该请求，所以方法是否幂等不影响重试，
     * 但一次性（流式）请求体被消费后无法再次发送，此时重放只会抛异常或发出空 body。
     * 本客户端当前的调用方只用内存里的 JSON 字符串构造 body（可重放），此守卫是为未来
     * 流式上传留下的约束，不是现有路径的例外。
     */
    private fun refreshOn401(): Interceptor = Interceptor { chain ->
        val request = chain.request()
        val resp = chain.proceed(request)
        if (resp.code != HttpURLConnection.HTTP_UNAUTHORIZED) return@Interceptor resp
        // 请求没带鉴权头（未登录）时的 401 属于权限问题，刷新没有意义。
        val stale = request.header("Authorization")?.removePrefix("Bearer ")?.trim()
        if (stale.isNullOrBlank()) return@Interceptor resp
        // 一次性 body 无法重放：放行原 401，由调用方按普通失败处理。
        val body = request.body
        if (body != null && body.isOneShot()) return@Interceptor resp
        val fresh = IwaraSession.refreshBlocking(stale) ?: return@Interceptor resp
        if (fresh == stale) return@Interceptor resp
        resp.close()
        val retry = request.newBuilder()
            .header("Authorization", "Bearer $fresh")
            .build()
        chain.proceed(retry)
    }

    /**
     * 全 app 共享的连接池与调度器 —— 各客户端若各自养一套（连接池 / 线程池），
     * 空闲连接与线程会成倍起跳。各客户端的差异只在拦截器与超时。
     */
    internal val sharedConnectionPool = ConnectionPool(16, 5, TimeUnit.MINUTES)
    internal val sharedDispatcher = Dispatcher().apply {
        // 开播时同一屏会并行发：详情、清晰度、缩略图、播放分片、「下一集」预取（见 SignedUrlCache）。
        // 默认的 64/5 会让播放分片排在缩略图后面；32/8 给首帧留出并发余量，
        // 又不至于把站点当成爬虫打（预取本身限 1 个视频、缓存有上限）。
        maxRequests = 32
        maxRequestsPerHost = 8
    }

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            // JSON API 的整次调用上限（含重定向/读体）：防一次挂起的调用无限占住调度线程。
            // 流媒体（mediaHttp）与文件下载（fileHttp）绝不能加 —— callTimeout 覆盖整个读体过程。
            .callTimeout(30, TimeUnit.SECONDS)
            .connectionPool(sharedConnectionPool)
            .dispatcher(sharedDispatcher)
            .addInterceptor(baseHeaders())
            .addInterceptor(authHeaders())
            .addInterceptor(refreshOn401())
            .build()
    }

    /**
     * 文件服务器（files/CDN）专用客户端：带公共头但不带鉴权头——
     * 播放/下载地址本身已带签名，多余的 Bearer 头可能被 CDN 拒绝。
     */
    val fileHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .connectionPool(sharedConnectionPool)
            .dispatcher(sharedDispatcher)
            .addInterceptor(baseHeaders())
            .build()
    }

    /**
     * 播放器媒体请求专用客户端：与 [fileHttp] 同款浏览器头，但对 iwara 域名下带 expires
     * 参数的地址额外动态附加 X-Version 签名（算法与 [IwaraSign] 一致，防站点收紧校验）。
     * Accept-Encoding 固定 identity，避免 OkHttp 透明 gzip 让 Content-Length 与 Range 失配。
     */
    val mediaHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .connectionPool(sharedConnectionPool)
            .dispatcher(sharedDispatcher)
            .addInterceptor { chain ->
                val req = chain.request()
                val signed = if (req.url.host.endsWith("iwara.tv") &&
                    req.url.queryParameter("expires") != null
                ) {
                    req.newBuilder()
                        .header("X-Version", IwaraSign.xVersion(req.url.toString()))
                        .build()
                } else req
                val response = chain.proceed(signed)
                // 播放地址是短时效签名：CDN 拒绝说明手头这份已过期，就地淘汰缓存，
                // 播放页现有的 403/404/410 自动重试才会重新解析，而不是在原地重试死地址。
                if (response.code == 403 || response.code == 404 || response.code == 410) {
                    playbackSignedUrlCache.invalidateUrl(req.url.toString())
                }
                response
            }
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("User-Agent", USER_AGENT)
                    .header("Referer", "$SITE_URL/")
                    .header("Origin", SITE_URL)
                    .header("Accept-Encoding", "identity")
                    .build()
                chain.proceed(req)
            }
            .build()
    }

    /* ---------- Retrofit 服务 ---------- */

    private val services = java.util.concurrent.ConcurrentHashMap<String, IwaraBrowseService>()

    /**
     * 共享 Gson：额外注册 [NullSkippingListTypeAdapterFactory]，把坏响应数组里的 null 元素
     * 在反序列化时丢掉 —— 否则 `{"results":[null]}` 会变成含 null 的 `List<T>`，消费端直接 NPE。
     */
    internal val gson: Gson by lazy {
        GsonBuilder()
            .registerTypeAdapterFactory(NullSkippingListTypeAdapterFactory)
            .create()
    }

    private fun serviceFor(base: String): IwaraBrowseService = services.getOrPut(base) {
        Retrofit.Builder()
            .baseUrl(base)
            .client(http)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
            .create(IwaraBrowseService::class.java)
    }

    val api: IwaraBrowseService get() = serviceFor(activeBase)

    /**
     * 统一调用入口：连接类失败（DNS/连接拒绝/连接超时）时切换备用域名重试一次。
     * 网络调用一律走这里，不要直接持有 service。
     */
    suspend fun <T> call(block: suspend (IwaraBrowseService) -> T): T {
        // 备用域滞留超时回切主域；若主域仍不可达，本次调用的 catch 会再次切走。
        if (!usePrimary && System.currentTimeMillis() - switchedToSecondaryAt > PRIMARY_RETRY_MS) {
            synchronized(this) { usePrimary = true }
        }
        var retried = false
        while (true) {
            try {
                return block(api)
            } catch (e: IOException) {
                if (!isFailoverRetryable(e) || retried || !switchBase()) throw e
                retried = true
            }
        }
    }

    /**
     * 写操作（点赞/关注等）专用入口：固定走主域 apiq。
     * 备用域 api 的 like 路由返 200 却不入库（假成功），变更类请求绝不能被粘性切换带到备用域。
     */
    suspend fun <T> callPrimary(block: suspend (IwaraBrowseService) -> T): T =
        block(serviceFor(BASE_PRIMARY))

    /**
     * 订阅流专用调用：**必须始终打在 [subscriptionBase]（api.iwara.tv）**，不跟随 sticky 的主/备切换。
     *
     * `apiq.iwara.tv` 会**静默忽略** `?subscribed=true` 并返回**全站最新视频**（不报错），
     * 故订阅流钉死在 api.iwara.tv。网络类失败（DNS/连接拒绝/连接超时）也**原地重试同一个 base**
     * （吃瞬时抖动），仍失败就向上抛给订阅页显示"加载失败 · 重试" —— 宁可明着报错，
     * 也不静默把请求落到 apiq 拿到错的"全站最新"内容。
     */
    suspend fun <T> callSubscription(block: suspend (IwaraBrowseService) -> T): T =
        try {
            block(serviceFor(subscriptionBase))
        } catch (e: IOException) {
            if (!isFailoverRetryable(e)) throw e
            block(serviceFor(subscriptionBase))
        }

    @Synchronized
    private fun switchBase(): Boolean {
        usePrimary = !usePrimary
        if (!usePrimary) switchedToSecondaryAt = System.currentTimeMillis()
        return true
    }
}

/**
 * [IwaraClient.call] / [IwaraClient.callSubscription] 允许换域（或原地）重试一次的网络失败集合：
 * DNS 解析失败、连接被拒绝、连接超时。
 *
 * 主域被静默丢包（防火墙黑洞）时不会立刻拒绝连接，而是在 connectTimeout(15s) 后抛
 * [SocketTimeoutException]；只认前两类会让整个会话都卡在不可达的主域上。读取超时（60s）
 * 晚于 callTimeout(30s)，连接建立后的超时不会以 SocketTimeoutException 先出现，所以这里的
 * SocketTimeoutException 实际只来自连接阶段 —— 请求还没发出，重试不会把变更执行两次。
 * 其余 IOException（TLS/协议/流中断等）不重试，避免重发可能已到达服务器的请求。
 */
internal fun isFailoverRetryable(t: Throwable): Boolean = when (t) {
    is UnknownHostException, is ConnectException, is SocketTimeoutException -> true
    else -> false
}

/* ---------- 端点定义 ---------- */
/* 变更类端点统一用 Response<ResponseBody> 接收：点赞/取消等空体成功响应是 204 No Content，
 * Retrofit 对 204/205 强制返回 null body，声明非空 ResponseBody 会在 suspend 桥接层直接抛
 * KotlinNullPointerException（"Response from … was null"，服务端其实已执行成功）；
 * 改拿 Response 后由调用方按 isSuccessful（含 204）判定。 */

interface IwaraBrowseService {

    /* 视频流 */

    @GET("videos")
    suspend fun videos(
        @Query("page") page: Int,
        @Query("limit") limit: Int,
        @Query("sort") sort: String?,
        @Query("rating") rating: String?,
        @Query("subscribed") subscribed: Boolean?,
        @Query("user") user: String?,
        @Query("tags") tags: String? = null
    ): IwaraPage<IwaraVideoItem>

    @GET("video/{id}")
    suspend fun video(@Path("id") id: String): IwaraVideoItem

    @GET("video/{id}/related")
    suspend fun relatedVideos(
        @Path("id") id: String,
        @Query("page") page: Int,
        @Query("limit") limit: Int
    ): IwaraPage<IwaraVideoItem>

    @POST("video/{id}/view")
    suspend fun reportView(@Path("id") id: String, @Body body: okhttp3.RequestBody): retrofit2.Response<ResponseBody>

    /* 图片与帖子 */

    @GET("images")
    suspend fun images(
        @Query("page") page: Int,
        @Query("limit") limit: Int,
        @Query("sort") sort: String?,
        @Query("rating") rating: String?,
        @Query("subscribed") subscribed: Boolean?,
        /** 作者 UUID（作者页的「图片」分段按作者过滤）。 */
        @Query("user") user: String? = null
    ): IwaraPage<IwaraImageItem>

    @GET("image/{id}")
    suspend fun image(@Path("id") id: String): IwaraImageItem

    @GET("posts")
    suspend fun posts(
        @Query("page") page: Int,
        @Query("limit") limit: Int,
        @Query("sort") sort: String?,
        @Query("rating") rating: String?
    ): IwaraPage<IwaraPostItem>

    @GET("post/{id}")
    suspend fun post(@Path("id") id: String): IwaraPostItem

    /* 搜索 */

    @GET("search")
    suspend fun searchVideos(
        @Query("query") query: String,
        @Query("type") type: String,
        @Query("page") page: Int,
        @Query("limit") limit: Int,
        @Query("sort") sort: String?,
        @Query("rating") rating: String?
    ): IwaraPage<IwaraVideoItem>

    /** tag 联想（GET /tags?filter=前缀）：id 即 slug，可直接喂给 videos 的 tags 参数。 */
    @GET("tags")
    suspend fun tags(
        @Query("filter") filter: String,
        @Query("limit") limit: Int
    ): IwaraPage<IwaraTag>

    @GET("search")
    suspend fun searchImages(
        @Query("query") query: String,
        @Query("type") type: String,
        @Query("page") page: Int,
        @Query("limit") limit: Int,
        @Query("sort") sort: String?,
        @Query("rating") rating: String?
    ): IwaraPage<IwaraImageItem>

    /* 评论 */

    @GET("{type}/{id}/comments")
    suspend fun comments(
        @Path("type") type: String,
        @Path("id") id: String,
        @Query("page") page: Int,
        @Query("limit") limit: Int,
        @Query("parent") parent: String?
    ): IwaraPage<IwaraComment>

    @POST("{type}/{id}/comments")
    suspend fun postComment(
        @Path("type") type: String,
        @Path("id") id: String,
        @Body body: IwaraCommentBody
    ): retrofit2.Response<ResponseBody>

    @PUT("comment/{id}")
    suspend fun updateComment(@Path("id") id: String, @Body body: IwaraCommentBody): retrofit2.Response<ResponseBody>

    @DELETE("comment/{id}")
    suspend fun deleteComment(@Path("id") id: String): retrofit2.Response<ResponseBody>

    /* 点赞 / 收藏（同端点）；成功码 POST=201、DELETE=204 */

    @POST("{type}/{id}/like")
    suspend fun like(@Path("type") type: String, @Path("id") id: String): retrofit2.Response<ResponseBody>

    @DELETE("{type}/{id}/like")
    suspend fun unlike(@Path("type") type: String, @Path("id") id: String): retrofit2.Response<ResponseBody>

    @GET("favorites/videos")
    suspend fun favoriteVideos(
        @Query("page") page: Int,
        @Query("limit") limit: Int
    ): IwaraPage<IwaraFavVideoEdge>

    @GET("favorites/images")
    suspend fun favoriteImages(
        @Query("page") page: Int,
        @Query("limit") limit: Int
    ): IwaraPage<IwaraFavImageEdge>

    /* 账号与关系 */

    @GET("user")
    suspend fun me(): IwaraProfileData

    @GET("profile/{username}")
    suspend fun profile(@Path("username") username: String): IwaraProfileData

    /** 与 [profile] 同一端点的原始 JSON（诊断好友关系字段用；不输出任何个人数据）。 */
    @GET("profile/{username}")
    suspend fun profileRaw(@Path("username") username: String): com.google.gson.JsonElement

    @GET("user/{id}/following")
    suspend fun following(
        @Path("id") id: String,
        @Query("page") page: Int,
        @Query("limit") limit: Int
    ): IwaraPage<IwaraFollowEdge>

    /** 粉丝列表（作者页「粉丝」分段；GET /user/{id}/followers）。 */
    @GET("user/{id}/followers")
    suspend fun followers(
        @Path("id") id: String,
        @Query("page") page: Int,
        @Query("limit") limit: Int
    ): IwaraPage<IwaraFollowEdge>

    /**
     * 好友列表（GET /user/{id}/friends）。私密视频只对好友开放，播放前据此判断权限。
     * 返回原始 JSON：好友边是否处于「待办」（待对方通过）没有公开文档，由
     * [io.github.amatsukiichika.iwaram.ui.browse.parseFriendPage] 在原始结构上做启发式识别。
     * 服务端未提供该端点时调用方保持未打底，不让播放链路依赖它。
     */
    @GET("user/{id}/friends")
    suspend fun friends(
        @Path("id") id: String,
        @Query("page") page: Int,
        @Query("limit") limit: Int
    ): com.google.gson.JsonObject

    /**
     * 待处理好友请求（对方尚未通过）的候选端点：iwara 未公开该接口文档，开发者模式下打底时
     * 按顺序探测，命中一个后本会话固定使用它；正常模式不探测（避免每次冷启白发一串 404），
     * 待办状态来自 `/friends` 页解析与本地持久化记录。
     */
    @GET("user/{id}/friends/pending")
    suspend fun pendingFriends(
        @Path("id") id: String,
        @Query("page") page: Int,
        @Query("limit") limit: Int
    ): com.google.gson.JsonElement

    @GET("user/{id}/friends/requests")
    suspend fun friendRequestsViaCollection(
        @Path("id") id: String,
        @Query("page") page: Int,
        @Query("limit") limit: Int
    ): com.google.gson.JsonElement

    @GET("user/{id}/friend-requests")
    suspend fun friendRequestsViaResource(
        @Path("id") id: String,
        @Query("page") page: Int,
        @Query("limit") limit: Int
    ): com.google.gson.JsonElement

    @GET("user/{id}/friends/outgoing")
    suspend fun pendingFriendsOutgoing(
        @Path("id") id: String,
        @Query("page") page: Int,
        @Query("limit") limit: Int
    ): com.google.gson.JsonElement

    @GET("user/{id}/friends/requested")
    suspend fun pendingFriendsRequested(
        @Path("id") id: String,
        @Query("page") page: Int,
        @Query("limit") limit: Int
    ): com.google.gson.JsonElement

    @GET("user/{id}/friendRequests")
    suspend fun friendRequestsCamel(
        @Path("id") id: String,
        @Query("page") page: Int,
        @Query("limit") limit: Int
    ): com.google.gson.JsonElement

    @GET("user/{id}/pending-friends")
    suspend fun pendingFriendsHyphen(
        @Path("id") id: String,
        @Query("page") page: Int,
        @Query("limit") limit: Int
    ): com.google.gson.JsonElement

    @GET("friends/requests")
    suspend fun friendRequestsRoot(
        @Query("page") page: Int,
        @Query("limit") limit: Int
    ): com.google.gson.JsonElement

    @POST("user/{id}/followers")
    suspend fun follow(@Path("id") id: String): retrofit2.Response<ResponseBody>

    @DELETE("user/{id}/followers")
    suspend fun unfollow(@Path("id") id: String): retrofit2.Response<ResponseBody>

    /**
     * 发起好友请求（POST /user/{id}/friends）：iwara 原生是请求制，成功后只写入待办状态
     * （不直接成为好友，对方通过前不解锁私密视频；见 IwaraClientSocial）。
     * 不支持删除好友（界面在成为好友后按钮置灰不可点）。
     */
    @POST("user/{id}/friends")
    suspend fun addFriend(@Path("id") id: String): retrofit2.Response<ResponseBody>

    @GET("user/{id}/content/{type}")
    suspend fun userContent(
        @Path("id") id: String,
        @Path("type") type: String,
        @Query("page") page: Int,
        @Query("limit") limit: Int,
        @Query("sort") sort: String?
    ): IwaraPage<IwaraVideoItem>

    /**
     * 作者页「帖子」分段首选端点（与 content/video 同族）。服务端不支持 content/post 时抛错，
     * 由调用方回退 [postsByUser]。
     */
    @GET("user/{id}/content/{type}")
    suspend fun userContentPosts(
        @Path("id") id: String,
        @Path("type") type: String,
        @Query("page") page: Int,
        @Query("limit") limit: Int,
        @Query("sort") sort: String?
    ): IwaraPage<IwaraPostItem>

    /** 作者页「帖子」分段回退端点：GET /posts?user=<作者 UUID>。 */
    @GET("posts")
    suspend fun postsByUser(
        @Query("user") user: String,
        @Query("page") page: Int,
        @Query("limit") limit: Int,
        @Query("sort") sort: String?,
        @Query("rating") rating: String?
    ): IwaraPage<IwaraPostItem>

    /* 播放列表 */

    @GET("playlists")
    suspend fun playlists(
        @Query("user") user: String?,
        @Query("page") page: Int,
        @Query("limit") limit: Int
    ): IwaraPage<IwaraPlaylist>

    @POST("playlists")
    suspend fun createPlaylist(@Body body: IwaraPlaylistBody): IwaraPlaylist

    @GET("playlist/{id}")
    suspend fun playlist(@Path("id") id: String): IwaraPlaylist

    @DELETE("playlist/{id}")
    suspend fun deletePlaylist(@Path("id") id: String): retrofit2.Response<ResponseBody>

    @POST("playlist/{playlistId}/{videoId}")
    suspend fun addToPlaylist(
        @Path("playlistId") playlistId: String,
        @Path("videoId") videoId: String
    ): retrofit2.Response<ResponseBody>

    @DELETE("playlist/{playlistId}/{videoId}")
    suspend fun removeFromPlaylist(
        @Path("playlistId") playlistId: String,
        @Path("videoId") videoId: String
    ): retrofit2.Response<ResponseBody>
}

/** 变更类端点收到非 2xx 时抛出；message 尽量带出服务端 JSON 的 message 字段，便于设备端定位。 */
class IwaraServerException(code: Int, serverMessage: String?) :
    RuntimeException(
        tr("服务器错误（HTTP $code）", "Server error (HTTP $code)") +
            (serverMessage?.takeIf { it.isNotBlank() }?.let { tr("：$it", ": $it") } ?: "")
    )

/** 从错误响应体中提取服务端 message 的匹配式（形如 {"message":"..."}）。提为常量复用，避免每次新建。 */
private val SERVER_MESSAGE_REGEX = Regex("\"message\"\\s*:\\s*\"([^\"]+)\"")

/** 从错误响应体中提取服务端 message（形如 {"message":"..."}；读不出就返回 null）。 */
private fun serverMessageOf(body: String?): String? = body
    ?.let { SERVER_MESSAGE_REGEX.find(it)?.groupValues?.get(1) }

/** 校验变更类响应（Response<ResponseBody>）：非 2xx 抛 [IwaraServerException]，204 空体视为成功。 */
fun retrofit2.Response<ResponseBody>.ensureIwaraSuccess() {
    if (isSuccessful) return
    val msg = runCatching { errorBody()?.string() }.getOrNull().let(::serverMessageOf)
    throw IwaraServerException(code(), msg)
}

/** 把底层 IOException 转成可读的技术串（渲染出口再经 [friendlyIwaraError] 转人话）。 */
fun describeIwaraError(t: Throwable): String = when (t) {
    // 协程取消（页面关闭终止加载）不是错误 —— 调用方应先判此分支直接静默返回，
    // 这里给出中性文案兜底，避免"取消"被当成"网络错误"展示。
    is kotlinx.coroutines.CancellationException -> tr("已取消", "Cancelled")
    is IwaraSession.IwaraApiException -> t.message ?: tr("请求失败", "Request failed")
    is UnknownHostException, is ConnectException -> tr(
        "无法连接 Iwara 服务器，请检查网络或代理",
        "Cannot reach the Iwara server. Check your network or proxy"
    )
    is IOException -> tr(
        "网络异常：${t.message ?: t.javaClass.simpleName}",
        "Network error: ${t.message ?: t.javaClass.simpleName}"
    )
    is retrofit2.HttpException -> {
        val msg = runCatching { t.response()?.errorBody()?.string() }.getOrNull().let(::serverMessageOf)
        tr("服务器错误（HTTP ${t.code()}）", "Server error (HTTP ${t.code()})") +
            (msg?.let { tr("：$it", ": $it") } ?: "")
    }
    else -> t.message ?: t.javaClass.simpleName
}

/* ---------- Debug 模式开关：错误文案两轨制 ---------- */

/**
 * HTTP 状态码 → 人话短句（唯一映射点，单测 `IwaraErrorTextTest` 盯着）。
 * debug 开关关闭时用它替代「服务器错误（HTTP xxx）：英文 message」这类技术串。
 */
fun friendlyHttpError(code: Int): String = when (code) {
    401, 403 -> tr(
        "没有权限访问该内容（可能需要登录，或作者已设为私密）",
        "You do not have permission to view this content (it may require sign-in, or the author made it private)"
    )
    404, 410 -> tr("内容不存在或已被删除", "This content does not exist or has been deleted")
    429 -> tr("请求太频繁，请稍后再试", "Too many requests. Please try again later")
    in 500..599 -> tr(
        "Iwara 服务器开小差了，请稍后再试",
        "The Iwara server is having trouble. Please try again later"
    )
    else -> tr("请求失败，请稍后重试", "Request failed. Please try again later")
}

/**
 * 把 [describeIwaraError] 产出的技术串转成人话（**保守规则**：认不出的原样透传，
 * 已是人话的串（如「邮箱或密码错误」「会话已过期，请重新登录」）不受影响）。
 *
 * 设计取舍：生产侧（[describeIwaraError] 与各回调链/状态位）保持原样存**技术串**
 * （debug 开 = 与现状完全一致），只在渲染出口按开关转轨 —— 状态结构与回调签名零改动，
 * 回滚面最小。本函数是纯函数，映射规则全部有单测。
 */
fun friendlyIwaraError(detail: String): String = when {
    detail.startsWith("服务器错误（HTTP ") || detail.startsWith("Server error (HTTP ") ->
        Regex("HTTP (\\d{3})").find(detail)?.groupValues?.get(1)?.toIntOrNull()
            ?.let(::friendlyHttpError) ?: detail
    detail.startsWith("网络异常：") || detail.startsWith("Network error: ") -> tr(
        "网络连接异常，请检查网络后重试",
        "Network connection failed. Check your network and try again"
    )
    detail.startsWith("无法连接 Iwara 服务器") || detail.startsWith("Cannot reach the Iwara server") -> detail
    detail.startsWith("登录失败") || detail.startsWith("Login failed") -> tr(
        "登录失败，请稍后再试",
        "Login failed. Please try again later"
    )
    detail.startsWith("获取用户信息失败（HTTP ") || detail.startsWith("Failed to load account info (HTTP ") -> tr(
        "获取账号信息失败，请重新登录",
        "Could not load your account. Please sign in again"
    )
    // describeIwaraError 的 else 分支可能漏出纯英文技术串（异常 message / 类名）；
    // 含 CJK 的视为已人话透传；英文界面下英文本身就是人话，只隐藏异常类名这类技术串。
    detail.any { it.code >= 0x2E80 } -> detail
    AppLanguage.isEnglish && detail.isNotBlank() &&
        !detail.contains("Exception") && !detail.contains("constructor") -> detail
    else -> tr("操作失败，请稍后重试", "Operation failed. Please try again later")
}
