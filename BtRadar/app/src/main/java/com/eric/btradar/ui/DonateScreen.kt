package com.eric.btradar.ui

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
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

/**
 * 打赏页：微信 / 支付宝收款码。
 * 收款码图片位于 res/drawable-nodpi/donate_wechat.png 与 donate_alipay.png，
 * 发布前请替换为真实的收款码截图。
 */
@Composable
fun DonateScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val shareText = stringResource(
        R.string.about_share_text,
        AppConfig.DOWNLOAD_URL,
        AppConfig.MIRROR_URL,
    )
    DonateContent(
        onBack = onBack,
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
    )
}

/** 无状态内容（截图测试可直接传入 initialTab） */
@Composable
fun DonateContent(onBack: () -> Unit, initialTab: Int = 0, onShare: () -> Unit = {}) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .systemBarsPadding(),
    ) {
        TopBar(title = stringResource(R.string.donate_title), onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(12.dp))

            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Warn.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = AppIcons.Heart,
                    contentDescription = null,
                    tint = Warn,
                    modifier = Modifier.size(26.dp),
                )
            }

            Text(
                text = stringResource(R.string.donate_tagline),
                color = TextSecondary,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 10.dp, start = 6.dp, end = 6.dp),
            )

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PayTab(
                    label = stringResource(R.string.donate_tab_wechat),
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    modifier = Modifier.weight(1f),
                )
                PayTab(
                    label = stringResource(R.string.donate_tab_alipay),
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(12.dp))

            // 收款码卡片：白底，便于扫码
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = androidx.compose.ui.graphics.Color.White,
                border = BorderStroke(1.dp, Stroke.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 264.dp),
            ) {
                Image(
                    painter = painterResource(
                        if (tab == 0) R.drawable.donate_wechat else R.drawable.donate_alipay
                    ),
                    contentDescription = stringResource(
                        if (tab == 0) R.string.donate_qr_wechat_desc else R.string.donate_qr_alipay_desc
                    ),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .padding(10.dp),
                )
            }

            Text(
                text = stringResource(
                    if (tab == 0) R.string.donate_scan_wechat else R.string.donate_scan_alipay
                ),
                color = TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 10.dp),
            )
            Text(
                text = stringResource(R.string.donate_thanks),
                color = Warn,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 4.dp),
            )

            Spacer(Modifier.height(12.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Card,
                border = BorderStroke(1.dp, Stroke.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.donate_note),
                    color = TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }

            Spacer(Modifier.height(10.dp))

            // 打赏用途说明：让支持者知道钱花在哪
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Card,
                border = BorderStroke(1.dp, Stroke.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(
                        text = stringResource(R.string.donate_use_title),
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.donate_use_body),
                        color = TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // 不打赏也能帮忙：分享给朋友
            Text(
                text = stringResource(R.string.donate_share_tip),
                color = TextSecondary,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
            Spacer(Modifier.height(8.dp))
            Surface(
                onClick = onShare,
                shape = RoundedCornerShape(14.dp),
                color = Accent.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, Accent.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = AppIcons.Share,
                        contentDescription = null,
                        tint = Accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.donate_share_btn),
                        color = Accent,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun PayTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) Accent.copy(alpha = 0.14f) else Card,
        border = BorderStroke(
            1.dp,
            if (selected) Accent.copy(alpha = 0.6f) else Stroke.copy(alpha = 0.7f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(vertical = 11.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (selected) Accent else TextTertiary),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = label,
                color = if (selected) Accent else TextSecondary,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            )
        }
    }
}
