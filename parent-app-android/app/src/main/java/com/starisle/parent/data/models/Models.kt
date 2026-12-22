package com.starisle.parent.data.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/**
 * 家长用户
 */
@JsonClass(generateAdapter = true)
data class ParentUser(
    val id: String,
    val username: String? = null,
    val nickname: String,
    val phone: String? = null,
    val avatar: String? = null,
    val signature: String? = null,
    val createdAt: String? = null
)

/**
 * 孩子绑定关系
 *
 * 注意：后端 ChildBindingResponse 的绑定 ID 字段名为 id，且 studentNickname 允许为空，
 * 因此 bindingId 必须带默认值、studentNickname 必须可空，否则 Moshi 解析会抛 JsonDataException
 * （缺少 bindingId、昵称为 null），导致整个列表降级为示例数据；
 * 解析后需调用 [normalized] 把 id 归一化到 bindingId。
 */
@JsonClass(generateAdapter = true)
data class ChildBinding(
    val bindingId: String = "",
    val studentId: String,
    val studentNickname: String? = null,
    val studentAvatar: String? = null,
    val authorized: Boolean = false,
    val createdAt: String,
    // parent-app 旧字段（兼容两种 store 字段命名）
    val parentId: String? = null,
    val bindType: String? = null,
    val latestMood: Int? = null,
    val riskLevel: String? = null,
    val lastCheckinDate: String? = null,
    @Json(name = "id") val legacyId: String? = null
) {
    /** 展示用昵称：后端允许昵称为空，避免 UI 直接渲染 null */
    val displayName: String
        get() = studentNickname?.takeIf { it.isNotBlank() } ?: "未命名孩子"
}

/**
 * 将后端绑定 DTO 归一化为前端模型：后端字段名为 id，前端统一使用 bindingId。
 *
 * 少了这一步，列表接口返回的每条绑定 bindingId 都是空串，
 * 家长点击授权/解绑时会拿空 ID 调接口，且 UI 侧无法区分真实数据与示例数据。
 *
 * @return 补齐 bindingId 的绑定关系
 */
fun ChildBinding.normalized(): ChildBinding =
    if (bindingId.isNotBlank()) this else copy(bindingId = legacyId.orEmpty())

/**
 * 心情记录（孩子）
 */
@JsonClass(generateAdapter = true)
data class MoodRecord(
    val id: String,
    val userId: String,
    val moodLevel: Int,
    val tags: List<String> = emptyList(),
    val checkinDate: String,
    val createdAt: String? = null
)

/**
 * 情绪趋势数据（家长端旧版）
 */
@JsonClass(generateAdapter = true)
data class MoodTrendData(
    val date: String,
    val moodLevel: Int,
    val tags: List<String> = emptyList()
)

/**
 * 情绪摘要（家长端旧版）
 */
@JsonClass(generateAdapter = true)
data class MoodSummary(
    val trend: String,
    val description: String,
    val aiSuggestion: String,
    val tagDistribution: Map<String, Int> = emptyMap(),
    val checkinCalendar: List<String> = emptyList()
)

/**
 * 紧急告警
 *
 * 注意：后端 EmergencyAlertResponse 的字段名为 id / riskLevel / description / triggeredAt，
 * 与前端模型的 alertId / level / reason / createdAt 不一致，因此这些字段必须可缺省，
 * 解析后需调用 [normalized] 归一化，否则真实告警会解析失败并被示例数据替代。
 */
@JsonClass(generateAdapter = true)
data class EmergencyAlert(
    val alertId: String = "",
    val studentId: String,
    val level: String = "",
    val reason: String = "",
    val createdAt: String = "",
    val confirmed: Boolean = false,
    val confirmedAt: String? = null,
    val status: String? = null,
    // 后端告警 DTO 字段
    @Json(name = "id") val legacyId: String? = null,
    @Json(name = "riskLevel") val rawLevel: String? = null,
    @Json(name = "description") val rawReason: String? = null,
    @Json(name = "triggeredAt") val rawCreatedAt: String? = null
)

/**
 * 将后端告警 DTO 归一化为前端模型。
 *
 * @return 补齐 alertId / level / reason / createdAt 的告警
 */
fun EmergencyAlert.normalized(): EmergencyAlert = copy(
    alertId = alertId.ifBlank { legacyId.orEmpty() },
    level = level.ifBlank { rawLevel.orEmpty() },
    reason = reason.ifBlank { rawReason.orEmpty() },
    createdAt = createdAt.ifBlank { rawCreatedAt.orEmpty() },
    confirmed = confirmed || status == "confirmed"
)

/**
 * 应急资源
 */
@JsonClass(generateAdapter = true)
data class EmergencyResource(
    val id: String? = null,
    val type: String,
    val title: String? = null,
    val name: String? = null,
    val content: String? = null,
    val contact: String? = null,
    val phone: String? = null,
    val address: String? = null,
    val distance: String? = null,
    val description: String? = null,
    val lat: Double? = null,
    val lng: Double? = null
)

/**
 * 知识库文章
 */
@JsonClass(generateAdapter = true)
data class KnowledgeArticle(
    val id: String,
    val title: String,
    val category: String,
    val summary: String,
    val content: String,
    val readTime: Int = 3,
    val createdAt: String? = null
)

/**
 * 聊天消息（与 AI 大星）
 */
@JsonClass(generateAdapter = true)
data class ChatMessage(
    val id: String,
    val userId: String,
    val content: String,
    val role: String, // user / assistant
    val timestamp: String,
    val riskLevel: String? = null
)

/**
 * 通知设置
 */
@JsonClass(generateAdapter = true)
data class NotificationSettings(
    val moodAlert: Boolean = true,
    val checkinReminder: Boolean = true,
    val checkinThreshold: Int = 7,
    val knowledgeUpdate: Boolean = false,
    val emergencyAlert: Boolean = true
)

/**
 * 登录响应
 *
 * 注意：/v1/parents/me 不返回 token（登录/注册才返回），因此 token 必须可空，
 * 否则 Moshi 在解析 /me 响应时会抛 JsonDataException。
 */
@JsonClass(generateAdapter = true)
data class ParentLoginResponse(
    val userId: String,
    val nickname: String,
    val phone: String? = null,
    val avatar: String? = null,
    val token: String? = null
)

/**
 * 统一响应壳层（与后端 { code, message, data } 对齐）
 */
@JsonClass(generateAdapter = true)
data class ApiEnvelope<T>(
    val code: Int? = null,
    val message: String? = null,
    val data: T? = null
)

/**
 * 风险检测请求
 */
@JsonClass(generateAdapter = true)
data class RiskDetectRequest(
    val userId: String,
    val content: String,
    val contentType: String? = null
)

@JsonClass(generateAdapter = true)
data class CrisisReportRequest(
    val userId: String,
    val riskLevel: String,
    val triggerType: String? = null
)
