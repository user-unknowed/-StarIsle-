package com.starisle.student.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.starisle.student.theme.StarNightBlue
import com.starisle.student.ui.viewmodel.SupportViewModel
import kotlinx.coroutines.delay

/** 预设支持金额档位（元） */
private val PRESET_AMOUNTS = listOf(6.66, 9.90, 18.80)

/** 单笔金额上下限，与后端一致 */
private const val MIN_AMOUNT = 0.01
private const val MAX_AMOUNT = 200.0

/** 轮询间隔与最长轮询时长（5 分钟） */
private const val POLL_INTERVAL_MS = 3000L
private const val MAX_POLL_TIMES = 100

/**
 * 「支持一下」页面：选金额 → 生成支付宝付款二维码 → 轮询支付状态 → 感谢页。
 *
 * 未成年人请在监护人知情同意下操作；理性支持，量力而行。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupportScreen(navController: NavController? = null, viewModel: SupportViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("支持一下") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = StarNightBlue,
                    titleContentColor = Color.White,
                ),
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            val order = state.order
            when {
                state.paid && order != null -> PaidContent(
                    orderNo = order.outTradeNo,
                    onBack = { navController?.popBackStack() },
                )

                order != null -> QrContent(
                    qrCode = order.qrCode,
                    amount = order.amount,
                    orderNo = order.outTradeNo,
                    error = state.error,
                    onRefresh = viewModel::refreshStatus,
                    onRestart = viewModel::reset,
                )

                else -> AmountContent(
                    generating = state.generating,
                    error = state.error,
                    onGenerate = viewModel::generate,
                )
            }
        }
    }
}

// ==================== 金额选择 ====================

@Composable
private fun AmountContent(
    generating: Boolean,
    error: String?,
    onGenerate: (Double) -> Unit,
) {
    var selected by remember { mutableStateOf(PRESET_AMOUNTS.first()) }
    var customText by remember { mutableStateOf("") }
    val amount = customText.toDoubleOrNull() ?: selected

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xFF6C8CD5).copy(alpha = 0.08f),
                ),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.Favorite,
                        contentDescription = null,
                        tint = Color(0xFFE91E63),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            "喜欢小星的陪伴吗？",
                            fontWeight = FontWeight.W600,
                            fontSize = 16.sp,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "你的支持会变成小星继续陪伴大家的动力～\n未成年人请在监护人知情同意下操作，理性支持、量力而行。",
                            fontSize = 12.sp,
                            color = Color.Gray,
                        )
                    }
                }
            }
        }

        item {
            Text("选择支持金额", fontWeight = FontWeight.W600, fontSize = 15.sp)
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PRESET_AMOUNTS.forEach { preset ->
                    FilterChip(
                        selected = customText.isBlank() && selected == preset,
                        onClick = {
                            customText = ""
                            selected = preset
                        },
                        label = { Text("¥$preset") },
                    )
                }
            }
        }

        item {
            OutlinedTextField(
                value = customText,
                onValueChange = { customText = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("自定义金额（0.01~200 元）") },
                singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal,
                ),
            )
        }

        item {
            if (error != null) {
                Text(error, color = Color(0xFFC62828), fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
            }
            Button(
                onClick = {
                    if (amount in MIN_AMOUNT..MAX_AMOUNT) onGenerate(amount)
                },
                enabled = !generating && amount in MIN_AMOUNT..MAX_AMOUNT,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                if (generating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = Color.White,
                    )
                } else {
                    Text("生成付款码", fontSize = 16.sp)
                }
            }
        }
    }
}

// ==================== 二维码展示 ====================

@Composable
private fun QrContent(
    qrCode: String,
    amount: Double,
    orderNo: String,
    error: String?,
    onRefresh: () -> Unit,
    onRestart: () -> Unit,
) {
    // 每 3 秒轮询一次支付状态，最长 5 分钟
    LaunchedEffect(orderNo) {
        repeat(MAX_POLL_TIMES) {
            delay(POLL_INTERVAL_MS)
            onRefresh()
        }
    }

    val qrBitmap = remember(qrCode) {
        generateQrBitmap(qrCode, sizePx = 640)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text(
                "用支付宝扫一扫付款",
                fontWeight = FontWeight.W600,
                fontSize = 16.sp,
            )
        }
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "支付宝付款二维码",
                        modifier = Modifier.size(240.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("¥${formatAmount(amount)}", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text("订单号 $orderNo", fontSize = 11.sp, color = Color.Gray)
                }
            }
        }
        item {
            Text(
                "支付中…请打开支付宝扫一扫上方二维码",
                fontSize = 13.sp,
                color = Color.Gray,
            )
        }
        item {
            if (error != null) {
                Text(error, color = Color(0xFFC62828), fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onRefresh) { Text("刷新支付状态") }
                OutlinedButton(onClick = onRestart) { Text("重新选择金额") }
            }
        }
    }
}

// ==================== 支付成功 ====================

@Composable
private fun PaidContent(orderNo: String, onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Filled.Favorite,
            contentDescription = null,
            tint = Color(0xFFE91E63),
            modifier = Modifier.size(72.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text("感谢支持！", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "小星收到你的心意啦，会继续努力陪伴每一位同学～",
            fontSize = 14.sp,
            color = Color.Gray,
        )
        Spacer(Modifier.height(8.dp))
        Text("订单号 $orderNo", fontSize = 11.sp, color = Color.Gray)
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onBack,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text("返回", fontSize = 16.sp)
        }
    }
}

// ==================== 工具 ====================

/** 用 ZXing 把码串渲染为位图 */
private fun generateQrBitmap(content: String, sizePx: Int): Bitmap {
    val hints = mapOf(
        EncodeHintType.CHARACTER_SET to "UTF-8",
        EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
        EncodeHintType.MARGIN to 1,
    )
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
    val pixels = IntArray(sizePx * sizePx)
    for (y in 0 until sizePx) {
        for (x in 0 until sizePx) {
            pixels[y * sizePx + x] =
                if (matrix.get(x, y)) Color.Black.toArgb() else Color.White.toArgb()
        }
    }
    return Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.ARGB_8888)
}

private fun formatAmount(amount: Double): String {
    val text = String.format(java.util.Locale.CHINA, "%.2f", amount)
    return if (text.endsWith(".00")) text.dropLast(3) else text
}
