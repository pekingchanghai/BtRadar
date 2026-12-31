package com.eric.btradar.ui

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eric.btradar.R
import com.eric.btradar.ui.components.AppIcons
import com.eric.btradar.ui.theme.Accent
import com.eric.btradar.ui.theme.Bg
import com.eric.btradar.ui.theme.Card
import com.eric.btradar.ui.theme.Stroke
import com.eric.btradar.ui.theme.TextPrimary
import com.eric.btradar.ui.theme.TextSecondary
import com.eric.btradar.ui.theme.TextTertiary
import com.eric.btradar.ui.theme.Warn
import com.eric.btradar.util.AppConfig
import com.eric.btradar.util.AppLocale

/** 关于页（有状态容器）：处理分享、语言切换弹窗 */
@Composable
fun AboutScreen(
    versionName: String,
    onBack: () -> Unit,
    onDonate: () -> Unit,
    onPrivacy: () -> Unit,
    onLogs: () -> Unit,
    onSelectLanguage: (String) -> Unit,
) {
    val context = LocalContext.current
    val languageTag = AppLocale.savedTag(context)
    val languageLabel = AppLocale.displayName(context, languageTag)
    var showLanguageDialog by rememberSaveable { mutableStateOf(false) }
    val shareText = stringResource(
        R.string.about_share_text,
        AppConfig.DOWNLOAD_URL,
        AppConfig.MIRROR_URL,
    )

    AboutContent(
        versionName = versionName,
        languageLabel = languageLabel,
        onBack = onBack,
        onDonate = onDonate,
        onShare = {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
            try {
                context.startActivity(Intent.createChooser(send, null))
            } catch (_: Exception) {
                // 没有可分享的应用时忽略
            }
        },
        onPrivacy = onPrivacy,
        onLogs = onLogs,
        onLanguage = { showLanguageDialog = true },
    )

    if (showLanguageDialog) {
        LanguageDialog(
            currentTag = languageTag,
            onSelect = { tag ->
                showLanguageDialog = false
                if (tag != languageTag) onSelectLanguage(tag)
            },
            onDismiss = { showLanguageDialog = false },
        )
    }
}

/** 关于页内容（无状态，可直接用于截图测试） */
@Composable
fun AboutContent(
    versionName: String,
    languageLabel: String,
    onBack: () -> Unit,
    onDonate: () -> Unit,
    onShare: () -> Unit,
    onPrivacy: () -> Unit,
    onLogs: () -> Unit,
    onLanguage: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .systemBarsPadding(),
    ) {
        TopBar(title = stringResource(R.string.about_title), onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(14.dp))

            // 应用徽标
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Card)
                    .padding(1.dp)
                    .clip(RoundedCornerShape(23.dp))
                    .background(Bg.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = AppIcons.Bluetooth,
                    contentDescription = null,
                    tint = Accent,
                    modifier = Modifier.size(38.dp),
                )
            }

            Text(
                text = stringResource(R.string.app_title),
                color = TextPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
                modifier = Modifier.padding(top = 14.dp),
            )
            Text(
                text = stringResource(R.string.about_version, versionName),
                color = TextTertiary,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                text = stringResource(R.string.about_tagline),
                color = TextSecondary,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 10.dp, start = 8.dp, end = 8.dp),
            )

            Spacer(Modifier.height(22.dp))

            // 开发者信息
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Card,
                border = BorderStroke(1.dp, Stroke.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "E",
                            color = Accent,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.about_dev_label),
                            color = TextTertiary,
                            fontSize = 11.sp,
                        )
                        Text(
                            text = stringResource(R.string.about_dev_name),
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            AboutGroup {
                AboutRow(
                    icon = AppIcons.Heart,
                    tint = Warn,
                    title = stringResource(R.string.about_donate_title),
                    subtitle = stringResource(R.string.about_donate_sub),
                    onClick = onDonate,
                )
                GroupDivider()
                AboutRow(
                    icon = AppIcons.Share,
                    tint = Accent,
                    title = stringResource(R.string.about_share_title),
                    subtitle = stringResource(R.string.about_share_sub),
                    onClick = onShare,
                )
            }

            Spacer(Modifier.height(12.dp))

            AboutGroup {
                AboutRow(
                    icon = AppIcons.Language,
                    tint = Accent,
                    title = stringResource(R.string.about_language_title),
                    subtitle = languageLabel,
                    onClick = onLanguage,
                )
                GroupDivider()
                AboutRow(
                    icon = AppIcons.Privacy,
                    tint = Accent,
                    title = stringResource(R.string.about_privacy_title),
                    subtitle = stringResource(R.string.about_privacy_sub),
                    onClick = onPrivacy,
                )
                GroupDivider()
                AboutRow(
                    icon = AppIcons.Logs,
                    tint = Accent,
                    title = stringResource(R.string.about_log_title),
                    subtitle = stringResource(R.string.about_log_sub),
                    onClick = onLogs,
                )
            }

            Text(
                text = stringResource(R.string.about_copyright),
                color = TextTertiary,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                letterSpacing = 0.3.sp,
                modifier = Modifier.padding(top = 22.dp),
            )
        }
    }
}

@Composable
internal fun TopBar(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 8.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = AppIcons.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
                tint = TextPrimary,
            )
        }
        Text(
            text = title,
            color = TextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun AboutGroup(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Card,
        border = BorderStroke(1.dp, Stroke.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column { content() }
    }
}

@Composable
private fun GroupDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 62.dp, end = 14.dp)
            .height(1.dp)
            .background(Stroke.copy(alpha = 0.55f)),
    )
}

@Composable
private fun AboutRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                color = TextTertiary,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Icon(
            imageVector = AppIcons.ChevronRight,
            contentDescription = null,
            tint = TextTertiary,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun LanguageDialog(
    currentTag: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Card,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = {
            Text(
                text = stringResource(R.string.language_title),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column {
                AppLocale.options.forEach { tag ->
                    val selected = tag == currentTag
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelect(tag) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { onSelect(tag) },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = Accent,
                                unselectedColor = TextTertiary,
                            ),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = AppLocale.displayName(context, tag),
                            color = if (selected) Accent else TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.cancel), color = TextSecondary)
            }
        },
    )
}
