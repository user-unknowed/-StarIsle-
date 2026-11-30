package com.starisle.student.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.starisle.student.theme.StarNightBlue
import com.starisle.student.ui.compliance.AiConsentGate
import com.starisle.student.ui.compliance.FeedbackDialog
import com.starisle.student.ui.compliance.UsageReminderDialog
import com.starisle.student.ui.viewmodel.ComplianceViewModel
import kotlinx.coroutines.delay

/**
 * AI 陪聊 Tab：内部「聊天 / 打卡」两个子 Tab（PRD chat_tab_screen）。
 *
 * 合规要素：
 * - AI 功能前置告知—同意（未同意不渲染任何 AI 入口）；
 * - 顶部固定 AI 生成内容提示；
 * - 举报入口与使用时长提醒。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiChatTab(navController: NavController?) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val titles = listOf("聊天", "打卡")

    val complianceVm: ComplianceViewModel = hiltViewModel()
    val consent by complianceVm.consent.collectAsStateWithLifecycle()
    val feedback by complianceVm.feedback.collectAsStateWithLifecycle()
    val reminder by complianceVm.reminder.collectAsStateWithLifecycle()
    var showFeedback by remember { mutableStateOf(false) }

    // 使用时长心跳（仅聊天子 Tab 计时）
    LaunchedEffect(consent.agreed, tab) {
        if (consent.agreed && tab == 0) {
            while (true) {
                delay(30_000)
                complianceVm.recordAiUsage()
            }
        }
    }

    AiConsentGate(
        consent = consent,
        onAgree = { complianceVm.grantConsent(it) },
        onOpenLegal = { type -> navController?.navigate("legal/$type") },
    ) {
        Scaffold(
            topBar = {
                Column {
                    TopAppBar(
                        title = { Text("星宝陪你") },
                        actions = {
                            IconButton(onClick = {
                                complianceVm.resetFeedback()
                                showFeedback = true
                            }) {
                                Icon(
                                    Icons.Filled.ReportProblem,
                                    contentDescription = "举报",
                                    tint = Color.White,
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = StarNightBlue,
                            titleContentColor = Color.White,
                        ),
                    )
                    TabRow(
                        selectedTabIndex = tab,
                        containerColor = Color.White,
                        contentColor = NavSelectedColor,
                    ) {
                        titles.forEachIndexed { index, title ->
                            Tab(
                                selected = tab == index,
                                onClick = { tab = index },
                                text = {
                                    Text(
                                        title,
                                        color = if (tab == index) NavSelectedColor else NavUnselectedColor,
                                    )
                                },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                if (tab == 0) {
                    ChatContent(modifier = Modifier.fillMaxSize())
                } else {
                    CheckInContent(
                        modifier = Modifier.fillMaxSize(),
                        navController = navController,
                    )
                }
            }
        }
    }

    if (showFeedback) {
        FeedbackDialog(
            submitting = feedback.submitting,
            receiptId = feedback.receiptId,
            error = feedback.error,
            onDismiss = {
                showFeedback = false
                complianceVm.resetFeedback()
            },
            onSubmit = { reason, detail ->
                complianceVm.submitFeedback(
                    targetType = "ai_reply",
                    targetId = null,
                    reason = reason,
                    detail = detail,
                )
            },
        )
    }

    reminder?.let {
        UsageReminderDialog(reminder = it, onDismiss = { complianceVm.dismissReminder() })
    }
}
