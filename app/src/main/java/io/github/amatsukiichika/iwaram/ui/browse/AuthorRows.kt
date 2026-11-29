package io.github.amatsukiichika.iwaram.ui.browse

import io.github.amatsukiichika.iwaram.data.IwaraVideoItem
import io.github.amatsukiichika.iwaram.data.VideoEntity

/** 「视频」栏来源筛选：默认的「全部」是在线列表，「本地」只列本地视频。 */
internal const val SOURCE_ALL = "all"
internal const val SOURCE_LOCAL = "local"

/**
 * 作者页「视频」栏的一行：本地实体或在线条目。
 *
 * 放在这里（`internal`）是为了让筛选逻辑能被单测直接覆盖。
 */
internal sealed class AuthorVideoRow {
    abstract val key: String

    data class LocalV(val video: VideoEntity) : AuthorVideoRow() {
        override val key get() = "L:${video.localUri}"
    }

    data class OnlineV(val item: IwaraVideoItem) : AuthorVideoRow() {
        override val key get() = "O:${item.id ?: item.hashCode()}"
    }
}

/**
 * 当前来源筛选对应的行。
 *
 * 「全部」是一条在线列表；纯本地作者（本地库「未指定」桶等）没有在线标识，
 * [onlineAvailable] 为 false，此时回退到本地列表，否则这类作者一进页就是空的。
 */
internal fun authorRowsFor(
    source: String,
    online: List<IwaraVideoItem>,
    local: List<VideoEntity>,
    onlineAvailable: Boolean
): List<AuthorVideoRow> = when (source) {
    SOURCE_LOCAL -> local.map { AuthorVideoRow.LocalV(it) }
    else -> if (onlineAvailable) online.map { AuthorVideoRow.OnlineV(it) }
    else local.map { AuthorVideoRow.LocalV(it) }
}
