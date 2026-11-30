package com.starisle.student.ui.screens

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.starisle.student.theme.StarNightBlue
import com.starisle.student.theme.WarmOrange
import com.starisle.student.theme.WarmOrangeLight
import com.starisle.student.ui.compliance.FirstLaunchConsentDialog
import com.starisle.student.ui.viewmodel.ComplianceViewModel
import kotlinx.coroutines.delay

/**
 * 启动页（对应 Dart lib/screens/splash_screen.dart）。
 *
 * 行为：
 * 1. 显示品牌视觉；未同意《用户协议》《隐私政策》时展示不可关闭的首启弹窗，
 *    同意前不进入首页；
 * 2. 同意后延迟片刻进入首页（[onNavigateHome]）；
 * 3. 底部保留协议与政策入口。
 */
@Composable
fun SplashScreen(
    onNavigateHome: () -> Unit,
    onOpenLegal: (String) -> Unit,
    viewModel: ComplianceViewModel = hiltViewModel(),
) {
    val termsAgreed by viewModel.termsAgreed.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(termsAgreed) {
        // 首启未同意时不跳转，等待弹窗确认
        if (termsAgreed) {
            delay(1200)
            onNavigateHome()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StarNightBlue),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(24.dp),
        ) {
            // 品牌 Lottie 简化为图标（注释说明：原 Dart 使用 Lottie.asset('star_brand.json')）
            Box(
                modifier = Modifier
                    .size(200.dp)
                    .background(Color.Transparent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = WarmOrange,
                    modifier = Modifier.size(120.dp),
                )
            }

            Spacer(Modifier.height(24.dp))

            Text(
                text = "星屿",
                fontSize = 48.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = "StarIsle",
                fontSize = 20.sp,
                color = Color.White.copy(alpha = 0.7f),
            )

            Spacer(Modifier.height(32.dp))

            Text(
                text = "你的情绪星球，永远亮着灯",
                fontSize = 16.sp,
                color = Color.White,
            )

            Spacer(Modifier.height(48.dp))

            // 合规入口：协议与政策（不阻塞启动）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "查看协议与政策：",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.7f),
                )
                Text(
                    text = "《用户协议》",
                    fontSize = 12.sp,
                    color = WarmOrangeLight,
                    modifier = Modifier.clickable { onOpenLegal("agreement") },
                )
                Text(
                    text = "《隐私政策》",
                    fontSize = 12.sp,
                    color = WarmOrangeLight,
                    modifier = Modifier.clickable { onOpenLegal("privacy") },
                )
            }
        }
    }

    if (!termsAgreed) {
        FirstLaunchConsentDialog(
            onAgree = { viewModel.agreeTerms() },
            onOpenLegal = onOpenLegal,
            onExit = { (context as? Activity)?.finish() },
        )
    }
}
