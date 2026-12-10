package io.github.amatsukiichika.iwaram.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URI

/**
 * 用系统浏览器打开链接，失败静默忽略（本应用只负责把地址交给系统）。
 *
 * 播放详情页的「网页」入口与作者页的「主页 ↗」入口共用这一份实现：以前两处各自内联，
 * 行为一旦分叉（例如漏加 NEW_TASK）就只有一处能生效。
 */
internal fun openInBrowser(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

/** 外嵌视频的来源平台（封面角标与无封面占位用）。 */
internal enum class EmbedPlatform(val label: String) {
    YOUTUBE("YouTube"),
    BILIBILI("Bilibili"),
    VIMEO("Vimeo"),

    /** 未收录的站点：标签用域名本身。 */
    OTHER("")
}

/** 平台识别结果；[label] 对 [EmbedPlatform.OTHER] 是归一化后的域名。 */
internal data class EmbedPlatformInfo(val platform: EmbedPlatform, val label: String)

/**
 * 外嵌地址归一化（纯函数，单测见 ExternalLinksTest）。
 *
 * - 协议相对地址（`//host/...`，API 偶发返回）补 `https:`；
 * - 缺协议的裸主机名补 `https://`，否则 `ACTION_VIEW` 解析不出对应应用。
 */
private fun normalizedExternalUrl(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    return when {
        trimmed.startsWith("//") -> "https:$trimmed"
        "://" in trimmed -> trimmed
        else -> "https://$trimmed"
    }
}

/** 小写、去掉 `www.` / `m.` 前缀的主机名；解析失败返回 null。 */
private fun hostOf(url: String): String? =
    runCatching { URI(url).host }.getOrNull()
        ?.lowercase()
        ?.removePrefix("www.")
        ?.removePrefix("m.")

/**
 * YouTube 视频 id：兼容 `/embed/<id>`、`/watch?v=<id>`、`/shorts/<id>`、`youtu.be/<id>`。
 * 封面缩略图与"跳到可播放地址"都靠它（纯函数，单测见 ExternalLinksTest）。
 */
internal fun youTubeVideoId(raw: String?): String? {
    val url = normalizedExternalUrl(raw) ?: return null
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    val host = hostOf(url) ?: return null
    if (host != "youtube.com" && host != "youtube-nocookie.com" && host != "youtu.be") return null
    val segments = uri.path.orEmpty().trim('/').split('/').filter { it.isNotBlank() }
    val first = segments.firstOrNull()
    val id = when {
        host == "youtu.be" -> first
        first == "embed" || first == "shorts" || first == "v" -> segments.getOrNull(1)
        else -> uri.rawQuery?.split('&')
            ?.firstOrNull { it.startsWith("v=") }
            ?.substringAfter("v=")
    }
    return id?.takeIf { it.isNotBlank() }
}

/**
 * 外嵌视频地址归一化（纯函数，单测见 ExternalLinksTest）。
 *
 * - 协议相对地址（`//host/...`）补 `https:`，裸主机名补 `https://`；
 * - YouTube 的 `/embed/<id>` 转成 `youtube.com/watch?v=<id>`：手机浏览器与 YouTube 应用
 *   都认这个地址，而 `/embed/` 交给外部应用通常只会打开一个残缺的嵌入页。
 * 其它外部站点（Bilibili 播放器页等）原样交给系统。
 */
internal fun externalEmbedUrl(raw: String?): String? {
    val url = normalizedExternalUrl(raw) ?: return null
    val youtubeId = youTubeVideoId(url) ?: return url
    return "https://www.youtube.com/watch?v=$youtubeId"
}

/**
 * 点开在线视频时应交给外部应用的地址（纯函数，单测见 ExternalLinksTest）。
 *
 * 本地已有副本时返回 null：卡片此时显示「本地」、不画外嵌角标，点开也必须播本地文件，
 * 不能因为列表数据带 embedUrl 就先跳去外部应用。
 */
internal fun externalPlayUrl(embedUrl: String?, hasLocalCopy: Boolean): String? =
    if (hasLocalCopy) null else externalEmbedUrl(embedUrl)

/**
 * 外嵌视频的封面地址：YouTube 可从视频 id 直接推导（`i.ytimg.com`），
 * 其它平台没有公开的推导规则，返回 null 由卡片画平台占位。
 */
internal fun embeddedThumbnailUrl(raw: String?): String? =
    youTubeVideoId(raw)?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }

/**
 * 识别外嵌地址属于哪个平台（纯函数，单测见 ExternalLinksTest）。
 * 未收录的站点返回 [EmbedPlatform.OTHER]，标签用域名，至少让用户知道会跳到哪。
 */
internal fun embedPlatformInfo(raw: String?): EmbedPlatformInfo? {
    val url = normalizedExternalUrl(raw) ?: return null
    val host = hostOf(url)?.takeIf { it.isNotBlank() } ?: return null
    fun belongs(domain: String) = host == domain || host.endsWith(".$domain")
    val platform = when {
        belongs("youtube.com") || belongs("youtube-nocookie.com") || host == "youtu.be" ->
            EmbedPlatform.YOUTUBE
        belongs("bilibili.com") || host == "b23.tv" -> EmbedPlatform.BILIBILI
        belongs("vimeo.com") -> EmbedPlatform.VIMEO
        else -> EmbedPlatform.OTHER
    }
    return EmbedPlatformInfo(platform, if (platform == EmbedPlatform.OTHER) host else platform.label)
}
