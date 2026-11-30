package com.starisle.student.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starisle.student.data.api.ChatUiMessage
import com.starisle.student.data.api.LocalChatTurn
import com.starisle.student.data.db.MemoryDao
import com.starisle.student.data.db.entity.ChatHistory
import com.starisle.student.data.db.entity.ChatSession
import com.starisle.student.data.repo.AiRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/**
 * AI 状态（对应 Dart providers/ai_provider.dart 中的 AiState）。
 */
data class AiState(
    val isLoading: Boolean = false,
    val result: String? = null,
    val error: String? = null,
    val currentAction: String = "",
)

/**
 * AI ViewModel（对应 Dart AiStateNotifier）。
 *
 * 对话消息以 Room `chat_history` 为唯一数据源，实现：
 * - 会话持久化（12 小时无消息自动新开会话）；
 * - 错误气泡落库，并支持 `retryLast()` 重试最后一条用户消息；
 * - 危机关键词命中时先落一条热线提示，再交给模型共情。
 */
@HiltViewModel
class AiViewModel @Inject constructor(
    private val aiRepository: AiRepository,
    private val memoryDao: MemoryDao,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {

    private val prefs = appContext.getSharedPreferences("starisle_settings", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(AiState())
    val state: StateFlow<AiState> = _state.asStateFlow()

    private val _chatSending = MutableStateFlow(false)
    val chatSending: StateFlow<Boolean> = _chatSending.asStateFlow()

    private val _serverUrl = MutableStateFlow(aiRepository.localServerUrl())
    val serverUrl: StateFlow<String> = _serverUrl.asStateFlow()

    /** 当前会话 ID（12 小时内复用，超时新开） */
    private val sessionId: String = resolveSessionId()

    /** 聊天消息列表（Room → UI） */
    val messages: StateFlow<List<ChatUiMessage>> = memoryDao.observeChatHistory(sessionId)
        .map { rows ->
            rows.map { row ->
                ChatUiMessage(
                    id = row.id,
                    senderId = row.senderId,
                    senderName = row.senderName,
                    content = row.content,
                    sentAt = row.sentAt,
                    isUser = row.senderId == SENDER_ME,
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 对话上下文（最近 12 条，避免 prompt 过长拖慢本地推理） */
    private val history = mutableListOf<LocalChatTurn>()

    /** 最近一次用户输入，供 [retryLast] 复用 */
    private var lastUserText: String? = null

    init {
        viewModelScope.launch {
            val rows = memoryDao.observeChatHistory(sessionId).first()
            rows.filter { it.senderId == SENDER_ME || it.senderId == SENDER_XIAOXING }
                .forEach { row ->
                    history += LocalChatTurn(
                        role = if (row.senderId == SENDER_ME) "user" else "assistant",
                        content = row.content,
                    )
                }
            while (history.size > 12) history.removeAt(0)
            lastUserText = rows.lastOrNull { it.senderId == SENDER_ME }?.content
        }
    }

    /**
     * 向本地训练模型发送一条消息。
     *
     * @param userId 稳定的用户标识（客户端生成即可）
     * @param text   用户输入
     */
    fun sendChatMessage(userId: String, text: String) {
        sendToModel(userId, text, appendUserMessage = true)
    }

    /** 重试最后一条用户消息（不重复写入用户气泡） */
    fun retryLast() {
        val userId = com.starisle.student.util.DeviceIdentity.userId(appContext)
        val text = lastUserText ?: return
        sendToModel(userId, text, appendUserMessage = false)
    }

    private fun sendToModel(userId: String, raw: String, appendUserMessage: Boolean) {
        val text = raw.trim()
        if (text.isEmpty() || _chatSending.value) return

        viewModelScope.launch {
            _chatSending.value = true
            lastUserText = text
            prefs.edit().putLong(KEY_SESSION_LAST_ACTIVE, System.currentTimeMillis()).apply()
            val now = System.currentTimeMillis()

            if (appendUserMessage) {
                insertMessage(SENDER_ME, "我", text, now)
                touchSession(text, now)
                // 危机关键词：先给热线提示，再交由模型继续共情
                if (CRISIS_KEYWORDS.any { text.contains(it) }) {
                    insertMessage(
                        SENDER_XIAOXING,
                        "小星",
                        "我感受到了你的痛苦，你不是一个人。如果你需要立即帮助，" +
                            "请拨打心理援助热线 010-82951332（24 小时）。",
                        now,
                    )
                }
            }

            runCatching {
                aiRepository.chatWithLocalModel(
                    userId = userId,
                    message = text,
                    history = history.toList(),
                )
            }.onSuccess { resp ->
                history += LocalChatTurn(role = "user", content = text)
                history += LocalChatTurn(role = "assistant", content = resp.response)
                while (history.size > 12) history.removeAt(0)

                memoryDao.deleteSystemMessages(sessionId)
                insertMessage(SENDER_XIAOXING, "小星", resp.response, System.currentTimeMillis())
                touchSession(resp.response, System.currentTimeMillis())
            }.onFailure { e ->
                // 同一错误只保留一条气泡
                memoryDao.deleteSystemMessages(sessionId)
                insertMessage(
                    SENDER_SYSTEM,
                    "系统",
                    "小星暂时没能连上服务器，请检查手机与电脑是否在同一网络：${e.message ?: e}",
                    System.currentTimeMillis(),
                )
            }
            _chatSending.value = false
        }
    }

    private suspend fun insertMessage(
        senderId: String,
        senderName: String,
        content: String,
        sentAt: Long,
    ) {
        memoryDao.insertChatHistory(
            ChatHistory(
                id = UUID.randomUUID().toString(),
                sessionId = sessionId,
                senderId = senderId,
                senderName = senderName,
                content = content,
                sentAt = sentAt,
                expiresAt = sentAt + CHAT_TTL_MS,
            )
        )
    }

    private suspend fun touchSession(lastMessage: String, at: Long) {
        memoryDao.insertChatSession(
            ChatSession(
                id = sessionId,
                title = "和小星的对话",
                lastMessage = lastMessage.take(50),
                lastMessageAt = at,
                createdAt = at,
                expiresAt = at + CHAT_TTL_MS,
            )
        )
    }

    private fun resolveSessionId(): String {
        val now = System.currentTimeMillis()
        val saved = prefs.getString(KEY_SESSION_ID, null)
        val lastActive = prefs.getLong(KEY_SESSION_LAST_ACTIVE, 0L)
        return if (!saved.isNullOrBlank() && now - lastActive < SESSION_IDLE_MS) {
            saved
        } else {
            UUID.randomUUID().toString().also {
                prefs.edit()
                    .putString(KEY_SESSION_ID, it)
                    .putLong(KEY_SESSION_LAST_ACTIVE, now)
                    .apply()
            }
        }
    }

    /** 更新本地模型服务地址（下次请求即时生效） */
    fun updateServerUrl(url: String) {
        aiRepository.updateLocalServerUrl(url)
        _serverUrl.value = aiRepository.localServerUrl()
    }

    fun setApiKey(apiKey: String) {
        aiRepository.setApiKey(apiKey)
    }

    fun generateArticle(
        topic: String,
        style: String? = "professional",
        wordCount: Int? = 800,
        additionalRequirements: String? = null,
    ) {
        launchAction("generateArticle") {
            aiRepository.generateArticle(
                topic = topic,
                style = style,
                wordCount = wordCount,
                additionalRequirements = additionalRequirements,
            )
        }
    }

    fun summarizeContent(
        content: String,
        summaryLength: Int? = 200,
        summaryType: String? = "general",
    ) {
        launchAction("summarizeContent") {
            aiRepository.summarizeContent(
                content = content,
                summaryLength = summaryLength,
                summaryType = summaryType,
            )
        }
    }

    fun convertStyle(content: String, targetStyle: String) {
        launchAction("convertStyle") {
            aiRepository.convertStyle(
                content = content,
                targetStyle = targetStyle,
            )
        }
    }

    fun analyzeTopic(
        content: String,
        includeSentiment: Boolean = true,
        includeKeywords: Boolean = true,
        includeSuggestions: Boolean = true,
    ) {
        launchAction("analyzeTopic") {
            aiRepository.analyzeTopic(
                content = content,
                includeSentiment = includeSentiment,
                includeKeywords = includeKeywords,
                includeSuggestions = includeSuggestions,
            )
        }
    }

    fun clearResult() {
        _state.value = AiState()
    }

    private fun launchAction(actionName: String, block: suspend () -> String) {
        viewModelScope.launch {
            _state.value = _state.value.copy(
                isLoading = true,
                currentAction = actionName,
                error = null,
                result = null,
            )
            runCatching { block() }
                .onSuccess { result ->
                    _state.value = _state.value.copy(
                        isLoading = false,
                        result = result,
                    )
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        isLoading = false,
                        error = e.message ?: e.toString(),
                    )
                }
        }
    }

    companion object {
        private const val SENDER_ME = "me"
        private const val SENDER_XIAOXING = "xiaoxing"
        private const val SENDER_SYSTEM = "system"

        private const val KEY_SESSION_ID = "chat_session_id"
        private const val KEY_SESSION_LAST_ACTIVE = "chat_session_last_active"

        /** 12 小时内继续同一会话 */
        private const val SESSION_IDLE_MS = 12L * 60 * 60 * 1000

        /** 聊天记录保留 30 天 */
        private const val CHAT_TTL_MS = 30L * 24 * 60 * 60 * 1000

        private val CRISIS_KEYWORDS = listOf(
            "自杀", "想死", "活着没意思", "结束生命", "不想活了",
            "self-harm", "suicide", "kill myself",
        )
    }
}
