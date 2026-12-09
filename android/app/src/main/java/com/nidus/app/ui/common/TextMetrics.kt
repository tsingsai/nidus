package com.nidus.app.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp

/**
 * 一行正文(bodyLarge)实际有多高。
 *
 * 不能用 typography.bodyLarge.lineHeight —— 主题里没赋值,转 dp 是 0。
 * 气泡里的「展开 / 收起」胶囊要钉成这个高度,否则它会把那一行撑高,
 * 于是"有展开按钮的气泡"比别的气泡高,正面就不等高。
 */
@Composable
fun bodyLineHeight(): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = MaterialTheme.typography.bodyLarge
    return remember(measurer, density, style) {
        with(density) {
            measurer.measure(AnnotatedString("一"), style = style).size.height.toDp()
        }
    }
}
