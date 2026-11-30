package com.starisle.student.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.starisle.student.data.api.ChatUiMessage
import com.starisle.student.theme.ErrorColor
import com.starisle.student.theme.StarNightBlue
import com.starisle.student.theme.WarmOrange
import com.starisle.student.ui.compliance.AI_SERVICE_NOTICE
import com.starisle.student.ui.compliance.AiGeneratedBadge
import com.starisle.student.ui.components.EmergencyHelpButton
import com.starisle.student.ui.viewmodel.AiViewModel
import com.starisle.student.util.DeviceIdentity

/**
 * 能力边界固定声明（与 Prompt / 训练数据语义统一，不可关闭）。
 */
const val CAPABILITY_DECLARATION =
    "小星只是一个陪你聊天的小工具，不是医生，也不能做诊断、开药或替你做决定。" +
        "小星能做的很有限，真的很难受时，请找心理老师、医生，或拨打热线 010-82951332。"

/**
 * 聊天内容（供 AI 陪聊 Tab 复用）。
 *
 * 单一 LazyColumn：空态作为 item 渲染，避免空/非空切换节点树导致的崩溃（P0-1）。
 */
@Composable
fun ChatContent(
    modifier: Modifier = Modifier,
    viewModel: AiViewModel = hiltViewModel(),
) {
    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val userId = remember { DeviceIdentity.userId(context) }

    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val isSending by viewModel.chatSending.collectAsStateWithLifecycle()

    LaunchedEffect(messages.size, isSending) {
        val target = messages.size - 1 + if (isSending) 1 else 0
        if (target >= 0) {
            runCatching { listState.animateScrollToItem(target) }
        }
    }

    fun send() {
        val text = input.trim()
        if (text.isEmpty() || isSending) return
        input = ""
        keyboard?.hide()
        viewModel.sendChatMessage(userId, text)
    }

    Column(modifier = modifier.fillMaxSize()) {
        CapabilityNoticeBar()

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (messages.isEmpty()) {
                item { TopicCard() }
            }
            items(messages, key = { it.id }) { msg ->
                if (msg.senderId == "system") {
                    ErrorBubble(message = msg, onRetry = { viewModel.retryLast() })
                } else {
                    MessageBubble(message = msg)
                }
            }
            if (isSending) {
                item { ThinkingBubble() }
            }
        }

        ChatInputBar(
            input = input,
            enabled = !isSending,
            onInputChange = { input = it },
            onSend = { send() },
        )
    }
}

@Composable
private fun CapabilityNoticeBar() {
    Surface(
        color = WarmOrange.copy(alpha = 0.12f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text(
                text = AI_SERVICE_NOTICE,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = CAPABILITY_DECLARATION,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "适用：在校学生日常情绪陪伴与心理科普；不用于医疗诊断、治疗或危机处置。",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
            )
        }
    }
}

@Composable
private fun ChatInputBar(
    input: String,
    enabled: Boolean,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EmergencyHelpButton()
        Spacer(Modifier.width(4.dp))
        OutlinedTextField(
            value = input,
            onValueChange = onInputChange,
            modifier = Modifier.weight(1f),
            placeholder = { Text("想跟小星说什么...") },
            shape = RoundedCornerShape(24.dp),
            maxLines = 5,
        )
        Spacer(Modifier.width(4.dp))
        IconButton(
            onClick = onSend,
            enabled = enabled,
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = StarNightBlue,
                contentColor = Color.White,
            ),
        ) {
            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "发送")
        }
    }
}

@Composable
private fun TopicCard() {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("来聊聊吧", fontSize = 18.sp, fontWeight = FontWeight.W600)
            Spacer(Modifier.height(8.dp))
            Text(
                "你可以告诉我今天发生了什么，或者你此刻的感受。",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            )
        }
    }
}

@Composable
private fun ThinkingBubble() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start,
    ) {
        Row(
            modifier = Modifier
                .background(WarmOrange.copy(alpha = 0.2f), RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 2.dp,
                color = WarmOrange,
            )
            Spacer(Modifier.width(8.dp))
            Text("小星正在思考…", color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun ErrorBubble(message: ChatUiMessage, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(ErrorColor.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .padding(12.dp),
    ) {
        Text(
            text = message.content,
            color = ErrorColor,
            fontSize = 13.sp,
        )
        TextButton(onClick = onRetry, modifier = Modifier.align(Alignment.End)) {
            Text("重试", color = StarNightBlue)
        }
    }
}

@Composable
private fun MessageBubble(message: ChatUiMessage) {
    val isUser = message.isUser
    val bubbleColor = if (isUser) StarNightBlue else WarmOrange.copy(alpha = 0.2f)
    val textColor = if (isUser) Color.White else MaterialTheme.colorScheme.onSurface

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 280.dp)
                .background(bubbleColor, shape = RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(
                text = message.senderName,
                fontSize = 12.sp,
                color = textColor.copy(alpha = 0.7f),
            )
            if (!isUser) {
                Spacer(Modifier.height(4.dp))
                AiGeneratedBadge()
            }
            Spacer(Modifier.height(4.dp))
            Text(text = message.content, color = textColor)
        }
    }
}
