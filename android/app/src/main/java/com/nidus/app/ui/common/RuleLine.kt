package com.nidus.app.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

/**
 * 两条靠得很近的横线,**上面那条能把标签嵌进去**。
 *
 * 两个地方用:
 *   编辑记录 —— 每条之间的分割线,标签是到期时间 / 「已完成」
 *   纪念正面 —— 每条纪念之间,标签是「第 N 年」
 *
 * [label] 为空时就是两条普通横线,和"没有要嵌的信息"对应。
 */
@Composable
fun LabeledRule(
    label: String?,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        if (label == null) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HorizontalDivider(
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                Text(
                    text = label,
                    style = textStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                HorizontalDivider(
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        }
        Spacer(Modifier.size(BubbleMetrics.RuleGap))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
