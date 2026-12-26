package io.github.amatsukiichika.iwaram.ui

import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * 滚动条几何（纯数据 + 纯函数，单测见 `app/src/test/java/.../ui/ScrollGeometryTest.kt`）。
 *
 * 口径是**真实滚动像素**：内容由一行行 / 一条条离散的「格子」组成，滚动条显示的却是
 * 无极的连续位置 —— 这里把格子按真实布局（contentPadding、行距、通栏头、格子高度）
 * 排成内容坐标，再把「当前滚出像素 / 可滚动总像素」作为连续进度：
 *
 * - 进度 [scrollFraction] = 已滚出像素 ÷ (内容总高 − 视口高)：顶部恰为 0、底部恰为 1，
 *   行内滚动平滑移动，跨行 / 跨头边界不断档；
 * - 拇指长度 [thumbSpanFraction] = 视口高 ÷ 内容总高（夹取 0.05..1）；
 * - [seekTarget] 把进度换回「(条目下标, scrollOffset)」：与进度严格互逆，点按 / 拖到
 *   拇指任意位置，落点就是该位置对应的真实格子（含行内像素偏移）。
 *
 * 内容坐标（与 LazyLayout 的 `visibleItemsInfo.offset` 同口径）**不含 beforeContentPadding**：
 * 首项在静止时 offset = 0；视觉 y = beforeContentPadding + 内容坐标 − 已滚出像素。
 * `scrollToItem(index, offset)` / `requestScrollToItem(index, offset)` 的语义则是
 * `已滚出像素 = 内容坐标(index) + offset`（单测与 Robolectric 探针对照过）。
 */
internal data class ScrollGeometry(
    /** 视口高（主轴像素，含上下 contentPadding）。 */
    val viewportPx: Float,
    /** 内容总高（像素，含上下 contentPadding、通栏头、行间距）。 */
    val contentPx: Float,
    /** 当前已滚出像素（0..maxScrollPx）。 */
    val scrollPx: Float,
    /** 内容区起点在内容坐标里的位置（无头 = 0；有头 = 头高 + 头后行距）。 */
    val contentStartPx: Float,
    /** 格子步进（网格 = 行高 + 行距；列表 = 条目高 + 条距）。 */
    val pitchPx: Float,
    /** 通栏头条目数（0 = 无头）。 */
    val headerItemCount: Int,
    /** 通栏头总高（像素；无头 / 未量到 = 0）。 */
    val headerHeightPx: Float,
    /** 内容单位数（网格 = 内容行数；列表 = 内容条目数）。 */
    val contentUnits: Int,
    /** 每单位包含的条目数（网格 = 列数；列表 = 1）。 */
    val itemsPerUnit: Int
)

/** 还能滚动的像素总量（≤ 0 表示内容不足一屏）。 */
internal val ScrollGeometry.maxScrollPx: Float
    get() = (contentPx - viewportPx).coerceAtLeast(0f)

/** 连续滚动比例 0f..1f（真实滚动像素 / 可滚动像素）。 */
internal fun ScrollGeometry.scrollFraction(): Float {
    val range = maxScrollPx
    if (!(range > 0f)) return 0f
    return (scrollPx / range).coerceIn(0f, 1f)
}

/** 拇指长度占轨道比例 = 视口高 / 内容总高（下限 5% 保证可抓，上限 100%）。 */
internal fun ScrollGeometry.thumbSpanFraction(): Float =
    if (contentPx <= 0f) 1f else (viewportPx / contentPx).coerceIn(0.05f, 1f)

/**
 * 拖动比例 → (`目标条目下标`, `scrollOffset`)。
 *
 * 与 [scrollFraction] 严格互逆：`scrollToItem(index, offset)` 的落点像素是
 * `contentPos(index) + offset`，这里按同一套内容坐标反解出包含目标像素的那一格与其格内偏移；
 * 落在格间距里时以负偏移挂到下一格，由 Lazy 布局归一化到同一像素位置。
 */
internal fun ScrollGeometry.seekTarget(fraction: Float): Pair<Int, Int> {
    val range = maxScrollPx
    if (!(range > 0f)) return 0 to 0
    val target = fraction.coerceIn(0f, 1f) * range
    if (headerItemCount > 0 && headerHeightPx > 0f && target <= headerHeightPx) {
        return 0 to target.roundToInt().coerceAtLeast(0)
    }
    if (contentUnits <= 0) return 0 to target.roundToInt().coerceAtLeast(0)
    val pitch = pitchPx.coerceAtLeast(1f)
    val contentS = target - contentStartPx
    if (contentS < 0f) {
        // 通栏头与首行之间的行距：挂到首行（负偏移），落点仍是这个真实像素。
        return headerItemCount to contentS.roundToInt()
    }
    val unit = floor(contentS / pitch).toInt().coerceIn(0, contentUnits - 1)
    val offset = contentS - unit * pitch
    return (headerItemCount + unit * itemsPerUnit.coerceAtLeast(1)) to offset.roundToInt()
}

/**
 * 网格滚动条几何（纯函数直测）。
 *
 * @param headerVisible   通栏头当前是否可见（可见时用头偏移量直接算滚动像素，最精确）
 * @param headerTopOffsetPx 通栏头实测 offset（内容坐标，静止为 0）
 * @param firstContentRow 首个可见内容行的行号（0 = 首行内容，不含通栏头）
 * @param firstContentRowTopOffsetPx 该行实测 offset（内容坐标）
 * @param rowHeightPx     内容行高（像素；多列取行内最高）
 * @param spacingPx       主轴行距（`LazyGridLayoutInfo.mainAxisItemSpacing`）
 */
internal fun gridScrollGeometry(
    totalItems: Int,
    columns: Int,
    headerItemCount: Int,
    headerHeightPx: Int,
    headerVisible: Boolean,
    headerTopOffsetPx: Int,
    firstContentRow: Int,
    firstContentRowTopOffsetPx: Int,
    rowHeightPx: Int,
    spacingPx: Int,
    beforePaddingPx: Int,
    afterPaddingPx: Int,
    viewportPx: Int
): ScrollGeometry? {
    val cols = columns.coerceAtLeast(1)
    val headerCount = headerItemCount.coerceAtLeast(0)
    val contentItems = (totalItems - headerCount).coerceAtLeast(0)
    val contentRows = (contentItems + cols - 1) / cols
    if (contentRows <= 0 || rowHeightPx <= 0 || viewportPx <= 0) return null
    val rowH = rowHeightPx.toFloat()
    val spacing = spacingPx.coerceAtLeast(0).toFloat()
    val pitch = rowH + spacing
    val before = beforePaddingPx.coerceAtLeast(0).toFloat()
    val after = afterPaddingPx.coerceAtLeast(0).toFloat()
    val headerH = if (headerCount > 0) headerHeightPx.coerceAtLeast(0).toFloat() else 0f
    val hasHeader = headerCount > 0 && headerH > 0f
    val contentStart = if (hasHeader) headerH + spacing else 0f
    val contentPx = if (hasHeader) {
        before + headerH + contentRows * pitch + after
    } else {
        before + contentRows * pitch - spacing + after
    }
    val rawScroll = if (hasHeader && headerVisible) {
        -headerTopOffsetPx.toFloat()
    } else {
        contentStart + firstContentRow.coerceAtLeast(0) * pitch - firstContentRowTopOffsetPx
    }
    val range = (contentPx - viewportPx).coerceAtLeast(0f)
    return ScrollGeometry(
        viewportPx = viewportPx.toFloat(),
        contentPx = contentPx,
        scrollPx = rawScroll.coerceIn(0f, range),
        contentStartPx = contentStart,
        pitchPx = pitch,
        headerItemCount = headerCount,
        headerHeightPx = headerH,
        contentUnits = contentRows,
        itemsPerUnit = cols
    )
}

/**
 * 列表滚动条几何（纯函数直测）。单位 = 条目；[itemHeightPx] 取可见内容条目的平均高
 * （等高列表精确，可变高列表按可见窗口估算，仍保持连续、首尾对齐）。
 */
internal fun listScrollGeometry(
    totalItems: Int,
    headerItemCount: Int,
    headerHeightPx: Int,
    headerVisible: Boolean,
    headerTopOffsetPx: Int,
    firstContentIndex: Int,
    firstContentTopOffsetPx: Int,
    itemHeightPx: Int,
    spacingPx: Int,
    beforePaddingPx: Int,
    afterPaddingPx: Int,
    viewportPx: Int
): ScrollGeometry? {
    val headerCount = headerItemCount.coerceAtLeast(0)
    val contentUnits = totalItems - headerCount
    if (contentUnits <= 0 || itemHeightPx <= 0 || viewportPx <= 0) return null
    val unitH = itemHeightPx.toFloat()
    val spacing = spacingPx.coerceAtLeast(0).toFloat()
    val pitch = unitH + spacing
    val before = beforePaddingPx.coerceAtLeast(0).toFloat()
    val after = afterPaddingPx.coerceAtLeast(0).toFloat()
    val headerH = if (headerCount > 0) headerHeightPx.coerceAtLeast(0).toFloat() else 0f
    val hasHeader = headerCount > 0 && headerH > 0f
    val contentStart = if (hasHeader) headerH + spacing else 0f
    val contentPx = if (hasHeader) {
        before + headerH + contentUnits * pitch + after
    } else {
        before + contentUnits * pitch - spacing + after
    }
    val rawScroll = if (hasHeader && headerVisible) {
        -headerTopOffsetPx.toFloat()
    } else {
        contentStart + (firstContentIndex - headerCount).coerceAtLeast(0) * pitch - firstContentTopOffsetPx
    }
    val range = (contentPx - viewportPx).coerceAtLeast(0f)
    return ScrollGeometry(
        viewportPx = viewportPx.toFloat(),
        contentPx = contentPx,
        scrollPx = rawScroll.coerceIn(0f, range),
        contentStartPx = contentStart,
        pitchPx = pitch,
        headerItemCount = headerCount,
        headerHeightPx = headerH,
        contentUnits = contentUnits,
        itemsPerUnit = 1
    )
}
