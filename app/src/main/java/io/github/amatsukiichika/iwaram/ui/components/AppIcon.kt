package io.github.amatsukiichika.iwaram.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.amatsukiichika.iwaram.R

/** 打包图标画布尺寸与白色标志（645×413 设计盒）在画布里的位置，与 res/drawable/app_icon.xml 一致（单测比对）。 */
internal const val ICON_CANVAS_WIDTH = 1050f
internal const val ICON_CANVAS_HEIGHT = 1034f
internal const val ICON_MARK_LEFT = 251f
internal const val ICON_MARK_TOP = 307f

/** 打包图标画布的宽高比。 */
internal const val ICON_ASPECT_RATIO = ICON_CANVAS_WIDTH / ICON_CANVAS_HEIGHT

/** 引导页图标的圆角与图标高度之比（84dp 图标 22dp 圆角）；收尾放大时按同一比例换算圆角。 */
internal const val ICON_CORNER_RATIO = 22f / 84f

/**
 * 打包图标（res/drawable/app_icon.xml）：黑底白色 |M▶ 标志，与桌面图标、系统启动图同一份几何。
 *
 * 标志在画布里的位置是按视觉重心摆好的（不按外框居中）：自己拿标志路径在黑块里居中会显得偏左，
 * 所以引导页的图标一律直接用打包的这份 drawable。
 *
 * 高度决定大小，宽度按画布比例等比；[corner] 是圆角半径。
 */
@Composable
internal fun AppIcon(
    modifier: Modifier = Modifier,
    corner: Dp = 22.dp
) {
    Image(
        painter = painterResource(R.drawable.app_icon),
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        modifier = modifier
            .aspectRatio(ICON_ASPECT_RATIO)
            .clip(RoundedCornerShape(corner))
    )
}
