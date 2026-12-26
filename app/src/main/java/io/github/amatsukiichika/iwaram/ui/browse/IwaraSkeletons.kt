package io.github.amatsukiichika.iwaram.ui.browse

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.amatsukiichika.iwaram.ui.VideoCardSpec
import kotlinx.coroutines.delay

/*
 * Iwara 各板块的骨架屏与「骨架 → 真实卡片」无缝替换（预览 08 已选 A · 同构浅扫 + 同位替换）。
 *
 * - 骨架块与真实卡片同构：视频卡 16:9 封面 + 三行文案（复用 VideoCardSpec 的间距与最小高度），
 *   图片卡 3:4 封面 + 标题/作者/统计，帖子卡单列，账号/评论/播放列表/历史行各有同构单行；
 * - 微光：10% 白色斜扫，1.4s 线性循环；整屏只跑一份动画（宿主层 rememberInfiniteTransition，
 *   进度以 State 形式下发，骨架块在 drawBehind 里读 —— 不触发重组）；系统关闭动画时退化为静态底块；
 * - 替换：骨架与真实卡片 / 行逐槽等高，数据到达后原地换成真实内容，不做整卡淡入 / 缩放 / 位移
 *   （见 [SkeletonRevealItem]）。
 */

/** 骨架微光进度：整屏共享一份状态，绘制期读取。 */
internal class SkeletonShift(val state: State<Float>, val animated: Boolean)

internal val LocalSkeletonShift = compositionLocalOf<SkeletonShift?> { null }

private val SkeletonBaseDark = Color(0xFF252932)

/** 一组骨架配色：底块色 + 微光带颜色。 */
internal data class SkeletonPalette(val base: Color, val shine: Color)

/**
 * 按明暗主题派生的骨架配色（纯函数，可单测）。
 * 深色保持原样：#252932 底 + 10% 白色微光；
 * 浅色不能沿用深色底：底块取卡片色（surfaceContainerHighest）向 onSurface 压 12% 的浅灰，
 * 微光带提亮到 55% 白，在浅色卡片上仍有清楚的扫光层次。
 */
internal fun skeletonPalette(dark: Boolean, cardColor: Color, onSurface: Color): SkeletonPalette =
    if (dark) {
        SkeletonPalette(SkeletonBaseDark, Color.White.copy(alpha = 0.10f))
    } else {
        SkeletonPalette(
            lerp(cardColor, onSurface, 0.12f),
            Color.White.copy(alpha = 0.55f)
        )
    }

@Composable
private fun rememberSkeletonPalette(): SkeletonPalette {
    val cs = MaterialTheme.colorScheme
    val dark = cs.background.luminance() < 0.5f
    return remember(dark, cs.surfaceContainerHighest, cs.onSurface) {
        skeletonPalette(dark, cs.surfaceContainerHighest, cs.onSurface)
    }
}

/**
 * 包裹一组骨架块：整组共用一份 1.4s 循环微光；关闭系统动画时只画静态底块。
 *
 * **包裹结构必须恒定**：本组件常包在真实列表外面，而 [enabled] 会随 loading 反复翻转
 * （开始/结束翻页）。若关闭时直接走另一条不带 [CompositionLocalProvider] 的 `Box { content() }`
 * 分支，Composition 会把整个子树（LazyGrid 与其中所有卡片）拆掉重建 —— 卡片的加载状态全部重置、
 * 封面重新走一遍骨架淡入，看起来就是"一加载卡片就闪一下"。所以无论 [enabled] 与否都走同一个
 * Provider + Box 调用点，只把内部持有的微光状态换成 null。
 */
@Composable
fun SkeletonShimmerHost(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val reduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    val shift: State<Float>? = if (enabled && !reduceMotion) {
        val transition = rememberInfiniteTransition(label = "skeletonShimmer")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
            label = "skeletonShift"
        )
    } else {
        null
    }
    // 非动画态下不向子树提供任何微光状态：SkeletonBox 读到 null 就画静态底块。
    val holder = remember(shift, reduceMotion) {
        if (shift != null && !reduceMotion) SkeletonShift(shift, true) else null
    }
    CompositionLocalProvider(LocalSkeletonShift provides holder) {
        Box(modifier) { content() }
    }
}

/** 单个骨架块：随主题取底块色 + 斜向微光；无宿主时按静态底块绘制。 */
@Composable
fun SkeletonBox(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(4.dp)) {
    val shift = LocalSkeletonShift.current
    val palette = rememberSkeletonPalette()
    Box(
        modifier
            .clip(shape)
            .drawBehind {
                drawRect(palette.base)
                if (shift == null || !shift.animated) return@drawBehind
                val s = shift.state.value
                val w = size.width
                val h = size.height
                // 高光带：从左上扫到右下，首尾都在块外（循环接缝处不可见）。
                val x = -w - h + s * (w + h) * 2f
                val brush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, palette.shine, Color.Transparent),
                    start = Offset(x, 0f),
                    end = Offset(x + (w + h) * 0.6f, h)
                )
                drawRect(brush = brush)
            }
    )
}

/** 骨架视频卡：16:9 封面 + 标题 / 作者 / 标签三行，与 [io.github.amatsukiichika.iwaram.ui.VideoCardContent] 逐槽等高。 */
@Composable
fun SkeletonVideoCard(modifier: Modifier = Modifier) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column {
            SkeletonBox(Modifier.fillMaxWidth().aspectRatio(16f / 9f), RoundedCornerShape(0.dp))
            Column(Modifier.padding(VideoCardSpec.contentPadding)) {
                // 标题槽 = 真实 bodyMedium 行高 20dp；骨架条在槽内垂直居中。
                Box(Modifier.fillMaxWidth().height(20.dp), contentAlignment = Alignment.CenterStart) {
                    SkeletonBox(Modifier.fillMaxWidth(0.82f).height(13.dp))
                }
                Spacer(Modifier.height(VideoCardSpec.gapTitleAuthor))
                Box(
                    Modifier.fillMaxWidth().heightIn(min = VideoCardSpec.authorRowMinHeight),
                    contentAlignment = Alignment.CenterStart
                ) { SkeletonBox(Modifier.fillMaxWidth(0.46f).height(10.dp)) }
                Spacer(Modifier.height(VideoCardSpec.gapAuthorTags))
                Box(
                    Modifier.fillMaxWidth().heightIn(min = VideoCardSpec.tagRowMinHeight),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SkeletonBox(Modifier.width(34.dp).height(11.dp), RoundedCornerShape(50))
                        SkeletonBox(Modifier.width(26.dp).height(11.dp), RoundedCornerShape(50))
                    }
                }
            }
        }
    }
}

/** 骨架图片卡：3:4 封面 + 标题 / 作者 / 统计行，与 [io.github.amatsukiichika.iwaram.ui.browse.ImageCardOnline] 逐槽等高。 */
@Composable
fun SkeletonImageCard(modifier: Modifier = Modifier) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column {
            SkeletonBox(Modifier.fillMaxWidth().aspectRatio(3f / 4f), RoundedCornerShape(0.dp))
            Column(Modifier.padding(8.dp)) {
                Box(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.CenterStart) {
                    SkeletonBox(Modifier.fillMaxWidth(0.8f).height(13.dp))
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    Modifier.fillMaxWidth().height(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SkeletonBox(Modifier.size(18.dp), CircleShape)
                    Spacer(Modifier.width(4.dp))
                    SkeletonBox(Modifier.width(56.dp).height(10.dp))
                }
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(13.dp), contentAlignment = Alignment.CenterStart) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        repeat(2) { SkeletonBox(Modifier.width(26.dp).height(9.dp)) }
                    }
                }
            }
        }
    }
}

/** 骨架帖子卡：两行标题 / 作者 / 三行正文 / 统计行，与固定槽位的 [io.github.amatsukiichika.iwaram.ui.browse.PostCard] 逐槽等高。 */
@Composable
fun SkeletonPostCard(modifier: Modifier = Modifier) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            // 标题槽：两行（titleSmall 20dp × 2）
            repeat(2) { i ->
                Box(Modifier.fillMaxWidth().height(20.dp), contentAlignment = Alignment.CenterStart) {
                    SkeletonBox(
                        Modifier.fillMaxWidth(if (i == 0) 0.72f else 0.48f).height(13.dp)
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.fillMaxWidth().height(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SkeletonBox(Modifier.size(18.dp), CircleShape)
                Spacer(Modifier.width(4.dp))
                SkeletonBox(Modifier.width(64.dp).height(10.dp))
            }
            Spacer(Modifier.height(6.dp))
            // 正文槽：三行（bodySmall 16dp × 3）
            val widths = floatArrayOf(1f, 0.86f, 0.64f)
            repeat(3) { i ->
                Box(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.CenterStart) {
                    SkeletonBox(Modifier.fillMaxWidth(widths[i]).height(10.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.CenterStart) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(3) { SkeletonBox(Modifier.width(26.dp).height(9.dp)) }
                }
            }
        }
    }
}

/** 骨架账号行（关注 / 粉丝 / 我的关注），与 [AccountListRow] 同为 60dp 高。 */
@Composable
fun SkeletonAccountRow(modifier: Modifier = Modifier) {
    Card(modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SkeletonBox(Modifier.size(40.dp), CircleShape)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Box(Modifier.fillMaxWidth().height(20.dp), contentAlignment = Alignment.CenterStart) {
                    SkeletonBox(Modifier.fillMaxWidth(0.5f).height(13.dp))
                }
                Box(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.CenterStart) {
                    SkeletonBox(Modifier.fillMaxWidth(0.32f).height(10.dp))
                }
            }
            SkeletonBox(Modifier.width(48.dp).height(26.dp), RoundedCornerShape(50))
        }
    }
}

/** 骨架评论卡：与 [CommentItem] 同构（28dp 头像 / 名称两行 / 正文一行 / 操作行）。 */
@Composable
fun SkeletonCommentRow(modifier: Modifier = Modifier) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SkeletonBox(Modifier.size(28.dp), CircleShape)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Box(Modifier.fillMaxWidth().height(20.dp), contentAlignment = Alignment.CenterStart) {
                        SkeletonBox(Modifier.fillMaxWidth(0.34f).height(12.dp))
                    }
                    Box(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.CenterStart) {
                        SkeletonBox(Modifier.fillMaxWidth(0.2f).height(10.dp))
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth().height(20.dp), contentAlignment = Alignment.CenterStart) {
                SkeletonBox(Modifier.fillMaxWidth().height(10.dp))
            }
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.CenterStart) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    SkeletonBox(Modifier.width(28.dp).height(10.dp))
                    SkeletonBox(Modifier.width(56.dp).height(10.dp))
                }
            }
        }
    }
}

/** 骨架播放列表行：与真实播放列表卡同为 64dp 高（标题 24 + 计数 16 的文字槽）。 */
@Composable
fun SkeletonPlaylistRow(modifier: Modifier = Modifier) {
    Card(modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Box(Modifier.fillMaxWidth().height(24.dp), contentAlignment = Alignment.CenterStart) {
                    SkeletonBox(Modifier.fillMaxWidth(0.55f).height(13.dp))
                }
                Box(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.CenterStart) {
                    SkeletonBox(Modifier.fillMaxWidth(0.28f).height(10.dp))
                }
            }
            SkeletonBox(Modifier.size(20.dp), CircleShape)
        }
    }
}

/** 骨架观看历史行：左 140dp 16:9 缩略图 + 右三行（行高由缩略图决定，与真实行一致）。 */
@Composable
fun SkeletonHistoryRow(modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SkeletonBox(Modifier.width(140.dp).aspectRatio(16f / 9f), RoundedCornerShape(8.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Box(Modifier.fillMaxWidth().height(24.dp), contentAlignment = Alignment.CenterStart) {
                SkeletonBox(Modifier.fillMaxWidth(0.85f).height(13.dp))
            }
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth().height(20.dp), contentAlignment = Alignment.CenterStart) {
                SkeletonBox(Modifier.fillMaxWidth(0.45f).height(10.dp))
            }
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.CenterStart) {
                SkeletonBox(Modifier.fillMaxWidth(0.3f).height(10.dp))
            }
        }
    }
}

/** 骨架下载记录卡：与成功态下载记录卡同为 118dp 高（标题 24 / 信息 16 / 底部菜单 48）。 */
@Composable
fun SkeletonDownloadRow(modifier: Modifier = Modifier) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Box(Modifier.fillMaxWidth().height(24.dp), contentAlignment = Alignment.CenterStart) {
                SkeletonBox(Modifier.fillMaxWidth(0.62f).height(13.dp))
            }
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.CenterStart) {
                SkeletonBox(Modifier.fillMaxWidth(0.4f).height(10.dp))
            }
            Spacer(Modifier.height(2.dp))
            Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.CenterEnd) {
                SkeletonBox(Modifier.size(32.dp), CircleShape)
            }
        }
    }
}

/**
 * 作者页骨架头部：头像 + 名称 / 统计 + 关注 / 添加好友两个按钮。
 * 分段药丸与排序行是静态已知控件，加载期间直接显示真实条目（见 ProfileStickyBar），
 * 骨架不再重复画药丸占位。
 */
@Composable
fun SkeletonProfileHeader(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        // 与真实作者信息行同为 80dp 高（64dp 头像 + 上下各 8dp）。
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SkeletonBox(Modifier.size(64.dp), CircleShape)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Box(Modifier.fillMaxWidth().height(24.dp), contentAlignment = Alignment.CenterStart) {
                    SkeletonBox(Modifier.fillMaxWidth(0.55f).height(16.dp))
                }
                Box(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.CenterStart) {
                    SkeletonBox(Modifier.fillMaxWidth(0.32f).height(11.dp))
                }
                Box(Modifier.fillMaxWidth().height(20.dp), contentAlignment = Alignment.CenterStart) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        repeat(3) { SkeletonBox(Modifier.width(44.dp).height(11.dp)) }
                    }
                }
            }
        }
        // 与真实按钮行同形同高：两枚 48dp 触摸高的等宽按钮（可见药丸 40dp + 上下各 6dp）。
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            repeat(2) {
                Box(Modifier.weight(1f).height(48.dp), contentAlignment = Alignment.Center) {
                    SkeletonBox(Modifier.fillMaxWidth().height(40.dp), RoundedCornerShape(50))
                }
            }
        }
    }
}

/** 骨架列表：重复同类骨架行（账号 / 评论 / 播放列表 / 历史按需选用）。 */
@Composable
fun SkeletonColumn(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(12.dp),
    spacing: Dp = 8.dp,
    content: @Composable () -> Unit
) {
    SkeletonShimmerHost(modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(spacing)
        ) { content() }
    }
}

/** 首屏骨架网格：按 [FeedSkeletonKind.firstCount] 铺满整屏并超出一屏以上（视频 12 / 图片 15 / 帖子 8）。 */
@Composable
fun SkeletonFeedGrid(kind: FeedSkeletonKind, topPadding: Dp = 0.dp, bottomPadding: Dp = 0.dp) {
    SkeletonShimmerHost(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(start = 12.dp, end = 12.dp, top = 12.dp + topPadding, bottom = 12.dp + bottomPadding),
            verticalArrangement = Arrangement.spacedBy(GRID_CARD_GAP)
        ) {
            val rows = kind.firstCount / kind.columns
            repeat(rows) {
                if (kind.columns == 1) {
                    SkeletonPostCard()
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(GRID_CARD_GAP)) {
                        repeat(kind.columns) { kind.SkeletonCard(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** 骨架卡片类型：决定首屏 / 翻页占位的形状与数量；首屏数量须铺满一页并有多余（避免短骨架露底）。 */
enum class FeedSkeletonKind(val columns: Int, val firstCount: Int, val footerCount: Int) {
    VIDEO(columns = 2, firstCount = 12, footerCount = 4),
    IMAGE(columns = 3, firstCount = 15, footerCount = 6),
    POST(columns = 1, firstCount = 8, footerCount = 2)
}

/** 作者页等「头部 + 骨架内容」场景：头部照常显示，下方铺同构骨架卡片。 */
@Composable
fun SkeletonBelowHeader(
    header: @Composable () -> Unit,
    kind: FeedSkeletonKind,
    /** 头部与首行骨架的间距（作者页传吸顶块等高 + 网格行距，和真实网格首行对齐）。 */
    topPadding: Dp = 12.dp
) {
    SkeletonShimmerHost(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            header()
            Column(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = topPadding),
                verticalArrangement = Arrangement.spacedBy(GRID_CARD_GAP)
            ) {
                val rows = kind.firstCount / kind.columns
                repeat(rows) {
                    if (kind.columns == 1) {
                        kind.SkeletonCard()
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(GRID_CARD_GAP)) {
                            repeat(kind.columns) { kind.SkeletonCard(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

/** 按类型画一张骨架卡片（视频 / 图片 / 帖子）。 */
@Composable
fun FeedSkeletonKind.SkeletonCard(modifier: Modifier = Modifier) {
    when (this) {
        FeedSkeletonKind.VIDEO -> SkeletonVideoCard(modifier)
        FeedSkeletonKind.IMAGE -> SkeletonImageCard(modifier)
        FeedSkeletonKind.POST -> SkeletonPostCard(modifier)
    }
}

/* ---------- 骨架 → 真实内容：无缝原位替换 ---------- */

/**
 * 真实条目的原位包装：不播任何整卡淡入 / 缩放 / 位移。
 *
 * 骨架与真实卡片 / 行逐槽等高，数据到达后直接在同位置换成真实内容（文字随即显示，
 * 封面与头像由各自组件先显示骨架块、图片加载好后淡入替换），因此不会整卡闪一下或跳位。
 * [key] / [row] 参数保留用于调用方标识条目（不再参与入场计时）。
 */
@Composable
fun SkeletonRevealItem(
    @Suppress("UNUSED_PARAMETER") key: String,
    @Suppress("UNUSED_PARAMETER") row: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(modifier) { content() }
}
