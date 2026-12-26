package io.github.amatsukiichika.iwaram.ui

import io.github.amatsukiichika.iwaram.data.VideoEntity

/**
 * 本地库排序的纯函数集合：不依赖 ViewModel/数据库，输入输出确定，可单元测试。
 *
 * 排序输入统一是 [SortState]（字段 + 方向）；方向来自「每个字段各自记住的方向」。
 * 桶视图（作者 / 标签）对「发布时间 / 下载时间」没有条目含义，统一回退为名称升序；
 * 点赞排序的桶键是该桶全部视频的点赞总数（[AuthorBucket.likes] / [TagBucket.likes]）。
 */
object VideoSorter {

    /**
     * 名称排序的**分节主键**：`#` 档恒为 0，a-z 为 1..26。
     *
     * 直接按 `title.lowercase()` 排时，ASCII 数字/符号（"2020…"、"#…"）排在所有字母**前面**，
     * 中文/全角排在**后面**，两堆都被 `nameSection` 归进 "#"，于是滚动条出现两个不相连的 "#"
     * 标记。先按分节档位排、再按标题排，同一分节必然连续。
     */
    internal fun sectionRank(title: String): Int {
        val c = title.trim().firstOrNull()?.lowercaseChar() ?: return 0
        return if (c in 'a'..'z') c - 'a' + 1 else 0
    }

    /** 名称排序（升/降序共用一个比较器，保证分节连续）。 */
    internal fun <T> nameOrder(titleOf: (T) -> String, desc: Boolean): Comparator<T> =
        if (desc) {
            compareByDescending<T> { sectionRank(titleOf(it)) }.thenByDescending { titleOf(it).lowercase() }
        } else {
            compareBy({ sectionRank(titleOf(it)) }, { titleOf(it).lowercase() })
        }

    fun sortVideos(list: List<VideoEntity>, sort: SortState): List<VideoEntity> = when (sort.field) {
        // 发布时间：缺失（未匹配元数据）恒排末尾 —— 降序用 MIN、升序用 MAX 兜底。
        SortField.PUBLISH_TIME -> when (sort.direction()) {
            SortDirection.DESC -> list.sortedByDescending { it.createdAt ?: Long.MIN_VALUE }
            SortDirection.ASC -> list.sortedBy { it.createdAt ?: Long.MAX_VALUE }
        }
        // 下载时间 = 文件修改日期（fileModifiedAt，0 = 取不到，如部分 SAF provider 不上报）。
        //   两段式比较器：取得到修改日期的行按其排序，取不到的**恒垫底**、组内退回入库时刻
        //   addedAt 同方向排 —— 与发布时间的"缺失恒排末尾"同一纪律。
        //   禁止写成单键 `sortedBy { it.fileModifiedAt }`：升序时 0 值会置顶，
        //   正是"未匹配视频排在最顶部"的经典成因。
        SortField.DOWNLOAD_TIME -> when (sort.direction()) {
            SortDirection.DESC -> list.sortedWith(
                compareByDescending<VideoEntity> { it.fileModifiedAt > 0L }
                    .thenByDescending { if (it.fileModifiedAt > 0L) it.fileModifiedAt else it.addedAt }
            )
            SortDirection.ASC -> list.sortedWith(
                compareByDescending<VideoEntity> { it.fileModifiedAt > 0L }
                    .thenBy { if (it.fileModifiedAt > 0L) it.fileModifiedAt else it.addedAt }
            )
        }
        // 视频页的「播放量」：缺失（null）恒排末尾。
        SortField.COUNT -> when (sort.direction()) {
            SortDirection.DESC -> list.sortedByDescending { it.viewCount ?: -1 }
            SortDirection.ASC -> list.sortedBy { it.viewCount ?: Int.MAX_VALUE }
        }
        // 视频页的「点赞」：缺失（null）恒排末尾，规则与播放量一致。
        SortField.LIKES -> when (sort.direction()) {
            SortDirection.DESC -> list.sortedByDescending { it.likeCount ?: -1 }
            SortDirection.ASC -> list.sortedBy { it.likeCount ?: Int.MAX_VALUE }
        }
    }

    fun sortAuthorBuckets(list: List<AuthorBucket>, sort: SortState): List<AuthorBucket> = when (sort.field) {
        SortField.COUNT -> sortByCount(list, sort.direction()) { it.count.toLong() to it.name }
        SortField.LIKES -> sortByCount(list, sort.direction()) { it.likes to it.name }
        // 发布 / 下载时间对作者桶没有条目含义 → 名称升序。
        SortField.PUBLISH_TIME, SortField.DOWNLOAD_TIME ->
            list.sortedWith(nameOrder(AuthorBucket::name, desc = false))
    }

    fun sortTagBuckets(list: List<TagBucket>, sort: SortState): List<TagBucket> = when (sort.field) {
        SortField.COUNT -> sortByCount(list, sort.direction()) { it.count.toLong() to it.name }
        SortField.LIKES -> sortByCount(list, sort.direction()) { it.likes to it.name }
        SortField.PUBLISH_TIME, SortField.DOWNLOAD_TIME ->
            list.sortedWith(nameOrder(TagBucket::name, desc = false))
    }

    /** 数量 / 点赞排序的公共比较器：同数值按名称升序，保证结果稳定。 */
    private fun <T> sortByCount(
        list: List<T>,
        direction: SortDirection,
        keyOf: (T) -> Pair<Long, String>
    ): List<T> = when (direction) {
        SortDirection.DESC -> list.sortedWith(
            compareByDescending<T> { keyOf(it).first }.thenBy { keyOf(it).second.lowercase() }
        )
        SortDirection.ASC -> list.sortedWith(
            compareBy<T> { keyOf(it).first }.thenBy { keyOf(it).second.lowercase() }
        )
    }
}
