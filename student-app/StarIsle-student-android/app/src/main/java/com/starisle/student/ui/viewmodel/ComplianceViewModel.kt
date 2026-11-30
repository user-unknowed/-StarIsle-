package com.starisle.student.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starisle.student.data.db.MemoryDao
import com.starisle.student.data.repo.StudentRepository
import com.starisle.student.util.DeviceIdentity
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

/** AI 功能告知—同意状态（个人信息保护法第17条 / 第31条） */
data class AiConsentState(
    val agreed: Boolean = false,
    val guardianAgreed: Boolean = false,
    val agreedAt: Long = 0L,
)

/** 举报提交状态 */
data class FeedbackUiState(
    val submitting: Boolean = false,
    val receiptId: String? = null,
    val error: String? = null,
)

/** 使用时长提醒类型（生成式AI办法第10条：防范未成年人过度依赖） */
enum class UsageReminderType { SESSION_30_MIN, DAILY_60_MIN }

data class UsageReminder(val type: UsageReminderType)

/**
 * 合规 ViewModel：AI 功能同意门、使用时长提醒、投诉举报、删除本地记录。
 */
@HiltViewModel
class ComplianceViewModel @Inject constructor(
    private val memoryDao: MemoryDao,
    private val studentRepository: StudentRepository,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {

    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _consent = MutableStateFlow(readConsent())
    val consent: StateFlow<AiConsentState> = _consent.asStateFlow()

    /** 首次启动是否已同意《用户协议》《隐私政策》 */
    private val _termsAgreed = MutableStateFlow(prefs.getBoolean(KEY_TERMS, false))
    val termsAgreed: StateFlow<Boolean> = _termsAgreed.asStateFlow()

    /** 首启协议同意（不涉及 AI 单独授权） */
    fun agreeTerms() {
        prefs.edit().putBoolean(KEY_TERMS, true).apply()
        _termsAgreed.value = true
    }

    private val _feedback = MutableStateFlow(FeedbackUiState())
    val feedback: StateFlow<FeedbackUiState> = _feedback.asStateFlow()

    private val _reminder = MutableStateFlow<UsageReminder?>(null)
    val reminder: StateFlow<UsageReminder?> = _reminder.asStateFlow()

    private fun readConsent(): AiConsentState = AiConsentState(
        agreed = prefs.getBoolean(KEY_AGREED, false),
        guardianAgreed = prefs.getBoolean(KEY_GUARDIAN, false),
        agreedAt = prefs.getLong(KEY_AGREED_AT, 0L),
    )

    /** 同意 AI 功能使用（guardianAgreed：未满14周岁已取得监护人同意） */
    fun grantConsent(guardianAgreed: Boolean) {
        val now = System.currentTimeMillis()
        prefs.edit()
            .putBoolean(KEY_AGREED, true)
            .putBoolean(KEY_GUARDIAN, guardianAgreed)
            .putLong(KEY_AGREED_AT, now)
            .apply()
        _consent.value = AiConsentState(agreed = true, guardianAgreed = guardianAgreed, agreedAt = now)
    }

    /** 撤回授权：AI 功能立即可见同意门，本地记录不受影响 */
    fun revokeConsent() {
        prefs.edit()
            .putBoolean(KEY_AGREED, false)
            .remove(KEY_AGREED_AT)
            .apply()
        _consent.value = readConsent()
    }

    /** 提交投诉举报，成功返回回执号 */
    fun submitFeedback(
        targetType: String,
        targetId: String?,
        reason: String,
        detail: String,
    ) {
        if (_feedback.value.submitting) return
        _feedback.value = FeedbackUiState(submitting = true)
        viewModelScope.launch {
            runCatching {
                studentRepository.sendFeedback(
                    userId = DeviceIdentity.userId(appContext),
                    targetType = targetType,
                    targetId = targetId,
                    reason = reason,
                    detail = detail.ifBlank { null },
                )
            }.onSuccess { resp ->
                _feedback.value = FeedbackUiState(
                    receiptId = resp.receiptId.ifBlank { "FB-已受理" },
                )
            }.onFailure { e ->
                _feedback.value = FeedbackUiState(error = e.message ?: "提交失败，请稍后重试")
            }
        }
    }

    fun resetFeedback() {
        _feedback.value = FeedbackUiState()
    }

    /** 删除本机聊天记录、心情打卡与会话信息 */
    fun clearLocalData(onDone: (Int) -> Unit = {}) {
        viewModelScope.launch {
            val total = withContext(Dispatchers.IO) {
                memoryDao.clearChatHistory() +
                    memoryDao.clearMood() +
                    memoryDao.clearChatSessions()
            }
            onDone(total)
        }
    }

    /**
     * AI 页面每 30 秒调用一次，累计单次与当日使用时长；
     * 跨阈值时各提醒一次（当日重置）。
     */
    fun recordAiUsage() {
        val now = System.currentTimeMillis()
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date(now))
        if (prefs.getString(KEY_USAGE_DAY, "") != day) {
            prefs.edit()
                .putString(KEY_USAGE_DAY, day)
                .putInt(KEY_USAGE_TODAY, 0)
                .putBoolean(KEY_DAILY_WARNED, false)
                .putInt(KEY_SESSION, 0)
                .putBoolean(KEY_SESSION_WARNED, false)
                .apply()
        }

        // 超过 5 分钟无心跳视为新会话
        var session = prefs.getInt(KEY_SESSION, 0)
        val lastTick = prefs.getLong(KEY_LAST_TICK, 0L)
        if (lastTick > 0L && now - lastTick > 5 * 60 * 1000L) {
            session = 0
            prefs.edit().putBoolean(KEY_SESSION_WARNED, false).apply()
        }
        session += TICK_SECONDS
        val todaySeconds = prefs.getInt(KEY_USAGE_TODAY, 0) + TICK_SECONDS
        prefs.edit()
            .putInt(KEY_SESSION, session)
            .putInt(KEY_USAGE_TODAY, todaySeconds)
            .putLong(KEY_LAST_TICK, now)
            .apply()

        if (session >= SESSION_LIMIT_SECONDS &&
            !prefs.getBoolean(KEY_SESSION_WARNED, false)
        ) {
            prefs.edit().putBoolean(KEY_SESSION_WARNED, true).apply()
            _reminder.value = UsageReminder(UsageReminderType.SESSION_30_MIN)
        }
        if (todaySeconds >= DAILY_LIMIT_SECONDS &&
            !prefs.getBoolean(KEY_DAILY_WARNED, false)
        ) {
            prefs.edit().putBoolean(KEY_DAILY_WARNED, true).apply()
            _reminder.value = UsageReminder(UsageReminderType.DAILY_60_MIN)
        }
    }

    fun dismissReminder() {
        _reminder.value = null
    }

    private companion object {
        const val PREFS = "starisle_compliance"
        const val KEY_AGREED = "ai_consent_v1"
        const val KEY_TERMS = "terms_agreed_v1"
        const val KEY_GUARDIAN = "guardian_consent_v1"
        const val KEY_AGREED_AT = "ai_consent_at"
        const val KEY_USAGE_DAY = "ai_usage_day"
        const val KEY_USAGE_TODAY = "ai_usage_seconds_today"
        const val KEY_SESSION = "ai_session_seconds"
        const val KEY_SESSION_WARNED = "ai_session_warned"
        const val KEY_DAILY_WARNED = "ai_daily_warned"
        const val KEY_LAST_TICK = "ai_last_tick_at"

        const val TICK_SECONDS = 30
        const val SESSION_LIMIT_SECONDS = 30 * 60
        const val DAILY_LIMIT_SECONDS = 60 * 60
    }
}
