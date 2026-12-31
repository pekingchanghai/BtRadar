package com.eric.btradar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eric.btradar.R
import com.eric.btradar.ui.theme.Bg
import com.eric.btradar.ui.theme.TextSecondary
import com.eric.btradar.ui.theme.TextTertiary

/** 隐私政策页（内容随语言切换） */
@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    PrivacyContent(onBack = onBack)
}

@Composable
fun PrivacyContent(onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .systemBarsPadding(),
    ) {
        TopBar(title = stringResource(R.string.privacy_title), onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 32.dp),
        ) {
            Text(
                text = stringResource(R.string.privacy_updated),
                color = TextTertiary,
                fontSize = 11.sp,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.privacy_body),
                color = TextSecondary,
                fontSize = 13.sp,
                lineHeight = 22.sp,
            )
        }
    }
}
