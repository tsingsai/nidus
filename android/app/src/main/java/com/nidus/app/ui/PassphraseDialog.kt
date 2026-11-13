package com.nidus.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

private const val MIN_LENGTH = 8

/**
 * 设置导出文件的口令。
 *
 * 这个口令**只在这里短暂存在**,不落盘、不进剪贴板,用完即丢。
 * 输入框标记为密码类型,防输入法记录和截图。
 *
 * 必须输两遍:口令记错一个字符,文件就永远打不开了。
 */
@Composable
fun PassphraseDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }

    val tooShort = first.length < MIN_LENGTH
    val mismatch = second.isNotEmpty() && first != second
    val canConfirm = !tooShort && first == second && second.isNotEmpty()

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), tonalElevation = 3.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
            ) {
                Text(
                    text = "设置口令",
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.size(16.dp))

                OutlinedTextField(
                    value = first,
                    onValueChange = { first = it },
                    label = { Text("口令（至少 $MIN_LENGTH 位）") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    isError = tooShort && first.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(10.dp))
                OutlinedTextField(
                    value = second,
                    onValueChange = { second = it },
                    label = { Text("再输一次") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    isError = mismatch,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (mismatch) {
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = "两次输入不一致",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Spacer(Modifier.size(16.dp))
                Column(modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("取消")
                    }
                    TextButton(
                        onClick = { onConfirm(first) },
                        enabled = canConfirm,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("导出")
                    }
                }
            }
        }
    }
}
