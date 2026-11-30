package com.starisle.student.ui.compliance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.starisle.student.theme.StarNightBlue
import com.starisle.student.theme.WarmOrange
import com.starisle.student.ui.viewmodel.AiConsentState
import com.starisle.student.ui.viewmodel.UsageReminder
import com.starisle.student.ui.viewmodel.UsageReminderType

/**
 * AI 功能同意门：未同意时整块替换为告知页，不渲染任何 AI 输入/调用入口。
 */
@Composable
fun AiConsentGate(
    consent: AiConsentState,
    onAgree: (Boolean) -> Unit,
    onOpenLegal: (String) -> Unit,
    content: @Composable () -> Unit,
) {
    if (consent.agreed) content() else AiConsentScreen(onAgree = onAgree, onOpenLegal = onOpenLegal)
}

@Composable
private fun AiConsentScreen(
    onAgree: (Boolean) -> Unit,
    onOpenLegal: (String) -> Unit,
) {
    var readAgreed by rememberSaveable { mutableStateOf(false) }
    var guardianAgreed by rememberSaveable { mutableStateOf(false) }
    var showDecline by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("使用 AI 陪聊前请阅读", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(
            "星屿的 AI 陪聊与 AI 辅助工具由生成式人工智能提供。请先了解服务范围与你的权利。",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text(
                text = AI_CONSENT_SUMMARY,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                modifier = Modifier.padding(14.dp),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TextButton(onClick = { onOpenLegal("agreement") }) { Text("《用户协议》") }
            TextButton(onClick = { onOpenLegal("privacy") }) { Text("《隐私政策》") }
        }

        CheckRow(
            checked = readAgreed,
            onCheckedChange = { readAgreed = it },
            text = "我已阅读并同意《用户协议》与《隐私政策》",
        )
        CheckRow(
            checked = guardianAgreed,
            onCheckedChange = { guardianAgreed = it },
            text = "我已年满 14 周岁；或我未满 14 周岁但已取得监护人同意",
        )

        Spacer(Modifier.height(4.dp))

        Button(
            onClick = { onAgree(guardianAgreed) },
            enabled = readAgreed && guardianAgreed,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("同意并开始使用") }

        TextButton(
            onClick = { showDecline = true },
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) { Text("暂不使用 AI 功能") }

        Text(
            "不同意不影响你使用知识库、心理小测与树人互助。",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
        )
    }

    if (showDecline) {
        AlertDialog(
            onDismissRequest = { showDecline = false },
            title = { Text("暂不使用 AI") },
            text = {
                Text(
                    "你可以继续使用「知识库」「树人互助」与「我的」。\n" +
                        "想和小星聊天时，回到这里勾选同意即可开启。",
                )
            },
            confirmButton = {
                TextButton(onClick = { showDecline = false }) { Text("知道了") }
            },
        )
    }
}

@Composable
private fun CheckRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    text: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(text = text, fontSize = 13.sp)
    }
}

/**
 * 首次启动协议与隐私确认弹窗。
 *
 * 未勾选「我已阅读并同意」时确认按钮不可点；点「不同意」进入二次确认，
 * 确认后退出应用。弹窗不可通过返回键或点击外部关闭。
 */
@Composable
fun FirstLaunchConsentDialog(
    onAgree: () -> Unit,
    onOpenLegal: (String) -> Unit,
    onExit: () -> Unit,
) {
    var agreed by rememberSaveable { mutableStateOf(false) }
    var showExitConfirm by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { /* 必须明确选择 */ },
        title = { Text("用户协议与隐私政策", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = FIRST_LAUNCH_SUMMARY,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = Color(0xFF424242),
                )
                Spacer(Modifier.height(6.dp))
                Row {
                    TextButton(onClick = { onOpenLegal("agreement") }) {
                        Text("《用户协议》", fontSize = 12.sp)
                    }
                    TextButton(onClick = { onOpenLegal("privacy") }) {
                        Text("《隐私政策》", fontSize = 12.sp)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = agreed, onCheckedChange = { agreed = it })
                    Text(
                        text = "我已阅读并同意《用户协议》与《隐私政策》",
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onAgree, enabled = agreed) { Text("同意并继续") }
        },
        dismissButton = {
            TextButton(onClick = { showExitConfirm = true }) { Text("不同意") }
        },
    )

    if (showExitConfirm) {
        AlertDialog(
            onDismissRequest = { showExitConfirm = false },
            title = { Text("无法继续使用") },
            text = {
                Text("未同意《用户协议》与《隐私政策》时，星屿学生端无法提供 AI 对话、心情打卡与同伴互助等服务。")
            },
            confirmButton = {
                TextButton(onClick = onExit) { Text("退出应用") }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirm = false }) { Text("返回阅读") }
            },
        )
    }
}

/**
 * 用户协议 / 隐私政策全文页（路由 legal/{type}）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LegalTextScreen(
    type: String,
    onBack: () -> Unit,
) {
    val isPrivacy = type == "privacy"
    val title = if (isPrivacy) "隐私政策" else "用户协议"
    val body = if (isPrivacy) PRIVACY_POLICY_FULL else USER_AGREEMENT_FULL

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = StarNightBlue,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Text(text = body, fontSize = 13.sp, lineHeight = 21.sp)
        }
    }
}

/**
 * 投诉举报弹窗（生成式AI办法第十五条）。
 */
@Composable
fun FeedbackDialog(
    submitting: Boolean,
    receiptId: String?,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (reason: String, detail: String) -> Unit,
) {
    var reason by rememberSaveable { mutableStateOf(FEEDBACK_REASONS.first()) }
    var detail by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        title = { Text("投诉举报") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                if (receiptId != null) {
                    Text("已受理，回执号：$receiptId", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(FEEDBACK_PROCESS_NOTE, fontSize = 12.sp)
                } else {
                    Text("请选择问题类型：", fontSize = 13.sp)
                    FEEDBACK_REASONS.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = reason == item,
                                onClick = { reason = item },
                            )
                            Text(item, fontSize = 13.sp)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = detail,
                        onValueChange = { if (it.length <= 500) detail = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("补充说明（选填）") },
                        minLines = 3,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(FEEDBACK_PROCESS_NOTE, fontSize = 12.sp)
                    if (error != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(error, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            if (receiptId != null) {
                TextButton(onClick = onDismiss) { Text("关闭") }
            } else {
                TextButton(
                    onClick = { onSubmit(reason, detail.trim()) },
                    enabled = !submitting,
                ) { Text(if (submitting) "提交中…" else "提交举报") }
            }
        },
        dismissButton = {
            if (receiptId == null) {
                TextButton(onClick = onDismiss, enabled = !submitting) { Text("取消") }
            }
        },
    )
}

/**
 * 使用时长提醒（防范未成年人过度依赖）。
 */
@Composable
fun UsageReminderDialog(
    reminder: UsageReminder,
    onDismiss: () -> Unit,
) {
    val isSession = reminder.type == UsageReminderType.SESSION_30_MIN
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isSession) "和小星聊了一会儿啦" else "今天聊得有点久") },
        text = {
            Text(
                if (isSession) {
                    "已经连续聊了约 30 分钟。要不要先放下手机，喝口水、走动一下，" +
                        "或者找身边的同学、家人说说话？\n\n" +
                        "如果情绪很重，请联系心理老师，或拨打 010-82951332。"
                } else {
                    "今天累计使用 AI 陪聊约 60 分钟。小星只是陪聊的小工具，" +
                        "真正能帮到你的是身边的人和专业的支持。\n\n" +
                        "建议明天再来，也可以先去「知识库」看看放松方法。"
                },
                fontSize = 14.sp,
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("我知道了") }
        },
    )
}

/** AI 生成内容的内联标识（文字周边显著提示） */
@Composable
fun AiGeneratedBadge() {
    Surface(
        color = WarmOrange.copy(alpha = 0.18f),
        shape = RoundedCornerShape(4.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = AI_GENERATED_TAG,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
            )
        }
    }
}

/** AI 页面顶部固定提示条 */
@Composable
fun AiNoticeBar(modifier: Modifier = Modifier) {
    Surface(
        color = WarmOrange.copy(alpha = 0.12f),
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = AI_SERVICE_NOTICE,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}
