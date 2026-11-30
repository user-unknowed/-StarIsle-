package com.starisle.student.ui.screens

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.starisle.student.data.api.ConnectionResult
import com.starisle.student.data.api.ServerConfig
import com.starisle.student.ui.compliance.FeedbackDialog
import com.starisle.student.ui.viewmodel.AiViewModel
import com.starisle.student.ui.viewmodel.ComplianceViewModel
import kotlinx.coroutines.launch

/**
 * 「我的」页面内容（供底部导航「我的」Tab 复用）。
 *
 * 保留 AI 服务地址配置与连通性测试（P0-2 的落点），
 * 所有入口均有真实响应，不留死按钮（P1-3）。
 */
@Composable
fun ProfileContent(
    modifier: Modifier = Modifier,
    navController: NavController? = null,
    viewModel: AiViewModel = hiltViewModel(),
    complianceViewModel: ComplianceViewModel = hiltViewModel(),
) {
    val serverUrl by viewModel.serverUrl.collectAsStateWithLifecycle()
    val consent by complianceViewModel.consent.collectAsStateWithLifecycle()
    val feedbackState by complianceViewModel.feedback.collectAsStateWithLifecycle()
    var showServerDialog by remember { mutableStateOf(false) }
    var showFeedback by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var draftUrl by remember { mutableStateOf(serverUrl) }
    var testing by remember { mutableStateOf(false) }
    var connectionResult by remember { mutableStateOf<ConnectionResult?>(null) }
    var infoDialog by remember { mutableStateOf<InfoDialogType?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 个人信息卡片
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.Person,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = Color(0xFF6C8CD5),
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("同学", fontSize = 18.sp, fontWeight = FontWeight.W600)
                        Spacer(Modifier.height(4.dp))
                        Text("星屿用户", fontSize = 14.sp, color = Color.Gray)
                    }
                    IconButton(onClick = { infoDialog = InfoDialogType.PRIVACY }) {
                        Icon(Icons.Filled.Edit, contentDescription = "查看账号说明")
                    }
                }
            }
        }

        // 帮助中心
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column {
                    ProfileRow(
                        icon = Icons.Filled.Security,
                        title = "隐私与安全",
                        subtitle = "数据收集与本地存储说明",
                        onClick = { infoDialog = InfoDialogType.PRIVACY },
                    )
                    ProfileRow(
                        icon = Icons.Filled.HelpOutline,
                        title = "危机资源",
                        subtitle = "心理援助热线",
                        onClick = { infoDialog = InfoDialogType.CRISIS },
                    )
                    ProfileRow(
                        icon = Icons.Filled.Book,
                        title = "使用指南",
                        subtitle = "如何使用星屿",
                        onClick = { infoDialog = InfoDialogType.GUIDE },
                    )
                }
            }
        }

        // 协议与举报（合规入口）
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column {
                    ProfileRow(
                        icon = Icons.Filled.Description,
                        title = "用户协议",
                        subtitle = "服务内容、能力边界与使用规范",
                        onClick = { navController?.navigate("legal/agreement") },
                    )
                    ProfileRow(
                        icon = Icons.Filled.PrivacyTip,
                        title = "隐私政策",
                        subtitle = "数据种类、保存期限与你的权利",
                        onClick = { navController?.navigate("legal/privacy") },
                    )
                    ProfileRow(
                        icon = Icons.Filled.ReportProblem,
                        title = "投诉举报",
                        subtitle = "15 个工作日内处理并反馈",
                        onClick = {
                            complianceViewModel.resetFeedback()
                            showFeedback = true
                        },
                    )
                }
            }
        }

        // 授权与数据
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column {
                    ProfileRow(
                        icon = Icons.Filled.LockReset,
                        title = if (consent.agreed) "撤回 AI 使用授权" else "AI 使用授权未开启",
                        subtitle = "撤回后需重新阅读并同意才能使用 AI",
                        onClick = {
                            if (consent.agreed) {
                                complianceViewModel.revokeConsent()
                                Toast.makeText(context, "已撤回，AI 功能需重新同意后使用", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "当前未授权 AI 功能", Toast.LENGTH_SHORT).show()
                            }
                        },
                    )
                    ProfileRow(
                        icon = Icons.Filled.DeleteOutline,
                        title = "清除我的聊天与打卡记录",
                        subtitle = "仅删除本机数据，不可恢复",
                        onClick = { showClearConfirm = true },
                    )
                }
            }
        }

        // 放松冥想
        item {
            ProfileEntryCard(
                icon = Icons.Filled.SelfImprovement,
                title = "放松冥想",
                subtitle = "考前放松 · 5 分钟呼吸练习",
                onClick = { navController?.navigate("explore") },
            )
        }

        // 支持一下（支付宝收款）
        item {
            ProfileEntryCard(
                icon = Icons.Filled.Favorite,
                title = "支持一下",
                subtitle = "用支付宝请小星喝杯奶茶",
                onClick = { navController?.navigate("support") },
            )
        }

        // 能力说明
        item {
            ProfileEntryCard(
                icon = Icons.Filled.Info,
                title = "关于小星与能力说明",
                subtitle = "小星能做什么、不能做什么",
                onClick = { infoDialog = InfoDialogType.BOUNDARY },
            )
        }

        // AI 服务地址配置
        item {
            ProfileEntryCard(
                icon = Icons.Filled.Cloud,
                title = "AI 服务地址",
                subtitle = serverUrl,
                onClick = {
                    draftUrl = serverUrl
                    showServerDialog = true
                },
            )
        }
    }

    if (showFeedback) {
        FeedbackDialog(
            submitting = feedbackState.submitting,
            receiptId = feedbackState.receiptId,
            error = feedbackState.error,
            onDismiss = {
                showFeedback = false
                complianceViewModel.resetFeedback()
            },
            onSubmit = { reason, detail ->
                complianceViewModel.submitFeedback(
                    targetType = "other",
                    targetId = "profile",
                    reason = reason,
                    detail = detail,
                )
            },
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("清除本机记录") },
            text = {
                Text("将删除本机全部聊天记录、心情打卡与会话信息，删除后无法恢复。是否继续？")
            },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirm = false
                    complianceViewModel.clearLocalData { count ->
                        Toast.makeText(
                            context,
                            if (count > 0) "已清除 $count 条本地记录" else "暂无本地记录",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }) { Text("确认删除") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("取消") }
            },
        )
    }

    if (showServerDialog) {
        AlertDialog(
            onDismissRequest = { showServerDialog = false },
            title = { Text("AI 服务地址") },
            text = {
                Column {
                    Text(
                        "填写运行本地模型服务的电脑地址，手机需与电脑处于同一局域网。",
                        fontSize = 12.sp,
                        color = Color.Gray,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = draftUrl,
                        onValueChange = {
                            draftUrl = it
                            connectionResult = null
                        },
                        singleLine = true,
                        label = { Text("如 http://192.168.31.122:8000/") },
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            enabled = !testing,
                            onClick = {
                                testing = true
                                connectionResult = null
                                scope.launch {
                                    connectionResult = ServerConfig.testConnection(draftUrl)
                                    testing = false
                                }
                            },
                        ) {
                            Text(if (testing) "测试中…" else "测试连通")
                        }
                        connectionResult?.let { result ->
                            val (label, color) = when (result) {
                                is ConnectionResult.Connected -> "可达 ${result.elapsedMs}ms" to Color(0xFF2E7D32)
                                is ConnectionResult.HttpError -> "HTTP ${result.code}" to Color(0xFFF57C00)
                                is ConnectionResult.Unreachable -> "不可达 ${result.detail.take(20)}" to Color(0xFFC62828)
                            }
                            Text(label, color = color, fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.updateServerUrl(draftUrl)
                    showServerDialog = false
                    connectionResult = null
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showServerDialog = false
                    connectionResult = null
                }) { Text("取消") }
            },
        )
    }

    infoDialog?.let { type ->
        AlertDialog(
            onDismissRequest = { infoDialog = null },
            title = { Text(type.title) },
            text = { Text(type.body, fontSize = 14.sp) },
            confirmButton = {
                TextButton(onClick = { infoDialog = null }) { Text("知道了") }
            },
        )
    }
}

private enum class InfoDialogType(val title: String, val body: String) {
    PRIVACY(
        "隐私与安全",
        "星屿不会主动收集你的身份信息。聊天记录与心情打卡仅保存在本机 App 内，默认保留 30 天；" +
            "AI 对话内容会发送到你配置的本地模型服务用于生成回复。你可以随时清除 App 数据来删除全部本地记录。",
    ),
    CRISIS(
        "危机资源",
        "如果你正处在危险中，请优先联系身边可信任的人，并拨打：\n\n" +
            "· 全国 24 小时心理援助热线：010-82951332\n" +
            "· 青少年服务热线：12355\n" +
            "· 希望 24 热线：400-161-9995\n\n" +
            "如遇紧急生命危险，请立即拨打 120 或 110。",
    ),
    GUIDE(
        "使用指南",
        "1. AI 陪聊：在「聊天」里和小星说说今天发生的事；在「打卡」里记录心情。\n" +
            "2. 知识库：搜索心理知识，或做一份心理小测了解自己。\n" +
            "3. 树人互助：看看同龄人的分享，也可以匿名发帖求助。\n" +
            "4. 我的：可以修改 AI 服务地址、查看危机资源。",
    ),
    BOUNDARY(
        "关于小星与能力说明",
        CAPABILITY_DECLARATION + "\n\n" +
            "小星不能替代心理咨询师或医生，也不会对你的情况做诊断或下结论。",
    ),
}

@Composable
private fun ProfileEntryCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null)
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title)
                Text(subtitle, fontSize = 12.sp, color = Color.Gray)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}

@Composable
private fun ProfileRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null)
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title)
            if (subtitle != null) {
                Text(subtitle, fontSize = 12.sp, color = Color.Gray)
            }
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
    }
}
