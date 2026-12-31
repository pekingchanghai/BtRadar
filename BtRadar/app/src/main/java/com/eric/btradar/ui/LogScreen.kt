package com.eric.btradar.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eric.btradar.R
import com.eric.btradar.ui.components.AppIcons
import com.eric.btradar.ui.theme.Accent
import com.eric.btradar.ui.theme.Bg
import com.eric.btradar.ui.theme.Card
import com.eric.btradar.ui.theme.OnAccent
import com.eric.btradar.ui.theme.Stroke
import com.eric.btradar.ui.theme.TextPrimary
import com.eric.btradar.ui.theme.TextSecondary
import com.eric.btradar.ui.theme.TextTertiary
import com.eric.btradar.util.DiagLog
import kotlinx.coroutines.delay

/** 诊断日志页（有状态容器）：读取 DiagLog，处理分享 / 复制 / 清空 */
@Composable
fun LogScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var logText by remember { mutableStateOf(DiagLog.snapshot()) }
    val shareTitle = stringResource(R.string.log_share_title)
    val copiedMsg = stringResource(R.string.log_copied)
    val clearedMsg = stringResource(R.string.log_cleared)

    // 停留在本页时每秒刷新一次（设备列表仍可能在轮询系统状态）
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            val latest = DiagLog.snapshot()
            if (latest != logText) logText = latest
        }
    }

    LogContent(
        logText = logText,
        onBack = onBack,
        onShare = {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, shareTitle)
                putExtra(Intent.EXTRA_TEXT, DiagLog.snapshot())
            }
            try {
                context.startActivity(Intent.createChooser(send, shareTitle))
            } catch (_: Exception) {
            }
        },
        onCopy = {
            try {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText(shareTitle, DiagLog.snapshot()))
                Toast.makeText(context, copiedMsg, Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
            }
        },
        onClear = {
            DiagLog.clear()
            logText = DiagLog.snapshot()
            Toast.makeText(context, clearedMsg, Toast.LENGTH_SHORT).show()
        },
    )
}

/** 无状态内容（截图测试可直接传入示例日志） */
@Composable
fun LogContent(
    logText: String,
    onBack: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onClear: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .systemBarsPadding(),
    ) {
        TopBar(title = stringResource(R.string.log_title), onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
        ) {
            Text(
                text = stringResource(R.string.log_hint),
                color = TextTertiary,
                fontSize = 11.sp,
                lineHeight = 17.sp,
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 10.dp),
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Card,
                border = BorderStroke(1.dp, Stroke.copy(alpha = 0.7f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                if (logText.isBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(18.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.log_empty),
                            color = TextTertiary,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                        )
                    }
                } else {
                    val scroll = rememberScrollState()
                    LaunchedEffect(logText) {
                        scroll.scrollTo(scroll.maxValue)
                    }
                    SelectionContainer {
                        Text(
                            text = logText,
                            color = TextSecondary,
                            fontSize = 10.sp,
                            lineHeight = 15.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(scroll)
                                .padding(12.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Button(
                onClick = onShare,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
            ) {
                Icon(imageVector = AppIcons.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(text = stringResource(R.string.log_share), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onCopy,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Stroke),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp),
                ) {
                    Text(text = stringResource(R.string.log_copy), fontSize = 14.sp)
                }
                OutlinedButton(
                    onClick = onClear,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Stroke),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextSecondary),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp),
                ) {
                    Text(text = stringResource(R.string.log_clear), fontSize = 14.sp)
                }
            }
        }
    }
}
