package com.nidus.app.ui.common

import androidx.compose.ui.unit.dp

/**
 * 气泡的几何度量。
 *
 * **所有气泡共用的那一套数**。以前这些数字散在四个文件里,同一类东西有四种写法
 * (槽间隔 12 / 10 / 8 / 6),视觉上就对不齐。
 *
 * 这一轮只统一**几何**;字号和颜色等"排版"那一轮再动。
 */
object BubbleMetrics {
    /** 气泡内边距。四边统一 —— 记事、待办、纪念、回收站都用它。 */
    val PadH = 16.dp
    val PadV = 14.dp

    /** 圆角。 */
    val Corner = 14.dp

    /** 槽与槽之间的间隔。**一个数**,不再各处不同。 */
    val SlotGap = 10.dp

    /** 背面右端三个灰块。 */
    val BlockW = 16.dp
    val BlockH = 11.dp
    val BlockGap = 4.dp

    /** 「展开 / 收起」那个小胶囊的内边距。 */
    val ChipPadH = 10.dp
    val ChipPadV = 6.dp

    /** 小胶囊的圆角。 */
    val ChipCorner = 6.dp

    /** 两条分割线之间的缝隙(嵌标签的那条 + 普通那条)。 */
    val RuleGap = 3.dp

    /** 正面那一行元信息(时间 / 还剩多久 / 日期)和正文之间的距离。 */
    val MetaGap = 6.dp
}

/**
 * 页面的几何度量。
 *
 * 页头(标题 + 右侧操作)、列表的内边距都统一,不再一页一个样。
 */
object PageMetrics {
    /** 页头左右。 */
    val HeaderH = 20.dp
    /** 页头上下。 */
    val HeaderV = 14.dp
    /**
     * 页头的**最小高度**。
     *
     * 页头里有没有按钮,高度会差 20dp —— 按钮自带 40dp 最小高,纯文字没有。
     * 定一个下限,四个页面的分隔线才能落在同一条水平线上。
     */
    val HeaderMin = 48.dp

    /** 列表左右。 */
    val ListH = 20.dp
    /** 列表顶部。 */
    val ListTop = 10.dp
    /** 列表底部 —— 要给底部两个圆按钮让出位置。 */
    val ListBottom = 96.dp

    /** 条目之间。 */
    val ItemGap = 12.dp
    /** 同一组内部(比如纪念的同一天)。 */
    val GroupGap = 6.dp
}
