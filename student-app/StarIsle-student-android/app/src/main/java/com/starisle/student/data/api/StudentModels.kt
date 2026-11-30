package com.starisle.student.data.api

import com.squareup.moshi.Json

/**
 * 学生端业务接口模型（知识库 / 量表 / 树人互助 / 打卡）。
 *
 * 统一使用 Moshi 反射适配器（KotlinJsonAdapterFactory），
 * 所有字段都给默认值，避免后端字段缺失时抛异常。
 */

// ===== 知识库 =====

data class KnowledgeSearchRequest(
    val query: String,
    @Json(name = "top_k") val topK: Int = 5,
    val category: String? = null,
)

data class KnowledgeItem(
    val id: String = "",
    val title: String = "",
    val source: String = "",
    val category: String = "",
    @Json(name = "content_preview") val contentPreview: String = "",
    val tags: List<String> = emptyList(),
    val score: Double = 0.0,
)

data class KnowledgeSearchResponse(
    val query: String = "",
    @Json(name = "total_results") val totalResults: Int = 0,
    val results: List<KnowledgeItem> = emptyList(),
)

data class KnowledgeRecommendResponse(
    val recommendations: List<KnowledgeItem> = emptyList(),
    @Json(name = "memory_used") val memoryUsed: Boolean = false,
)

data class KnowledgeDoc(
    val id: String = "",
    val title: String = "",
    val source: String = "",
    val category: String = "",
    val content: String = "",
    val tags: List<String> = emptyList(),
)

// ===== 量表 =====

data class AssessmentItem(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    @Json(name = "question_count") val questionCount: Int = 0,
)

data class AssessmentListResponse(
    val assessments: List<AssessmentItem> = emptyList(),
)

data class AssessmentQuestion(
    val id: Int = 0,
    val text: String = "",
)

data class AssessmentOption(
    val value: Int = 0,
    val label: String = "",
)

data class AssessmentDetail(
    val id: String = "",
    val name: String = "",
    @Json(name = "full_name") val fullName: String = "",
    val description: String = "",
    val instructions: String = "",
    val questions: List<AssessmentQuestion> = emptyList(),
    val options: List<AssessmentOption> = emptyList(),
)

data class AssessmentAnswer(
    @Json(name = "question_id") val questionId: Int,
    val value: Int,
)

data class AssessmentSubmitRequest(
    @Json(name = "user_id") val userId: String,
    @Json(name = "assessment_id") val assessmentId: String,
    val answers: List<AssessmentAnswer>,
)

data class AssessmentResult(
    @Json(name = "assessment_id") val assessmentId: String = "",
    @Json(name = "assessment_name") val assessmentName: String = "",
    @Json(name = "total_score") val totalScore: Int = 0,
    @Json(name = "max_score") val maxScore: Int = 0,
    val level: String = "",
    val focus: String = "",
    val suggestion: String = "",
    @Json(name = "needs_crisis_intervention") val needsCrisisIntervention: Boolean = false,
    @Json(name = "submitted_at") val submittedAt: String = "",
)

// ===== 树人互助 =====

data class PostItem(
    @Json(name = "post_id") val postId: String = "",
    @Json(name = "user_id") val userId: String = "",
    val title: String = "",
    val content: String = "",
    val tags: List<String> = emptyList(),
    @Json(name = "urgency_level") val urgencyLevel: Int = 1,
    @Json(name = "urgency_name") val urgencyName: String = "",
    @Json(name = "urgency_color") val urgencyColor: String = "#9E9E9E",
    @Json(name = "reply_count") val replyCount: Int = 0,
    val status: String = "",
    @Json(name = "created_at") val createdAt: String = "",
)

data class PostListResponse(
    val posts: List<PostItem> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    @Json(name = "page_size") val pageSize: Int = 20,
)

data class ReplyItem(
    @Json(name = "reply_id") val replyId: String = "",
    @Json(name = "user_id") val userId: String = "",
    val content: String = "",
    @Json(name = "created_at") val createdAt: String = "",
)

data class PostDetail(
    @Json(name = "post_id") val postId: String = "",
    @Json(name = "user_id") val userId: String = "",
    val title: String = "",
    val content: String = "",
    val tags: List<String> = emptyList(),
    @Json(name = "urgency_level") val urgencyLevel: Int = 1,
    @Json(name = "urgency_name") val urgencyName: String = "",
    @Json(name = "urgency_color") val urgencyColor: String = "#9E9E9E",
    @Json(name = "reply_count") val replyCount: Int = 0,
    val status: String = "",
    @Json(name = "created_at") val createdAt: String = "",
    val replies: List<ReplyItem> = emptyList(),
)

data class CreatePostRequest(
    @Json(name = "user_id") val userId: String,
    val title: String,
    val content: String,
    val tags: List<String> = emptyList(),
    @Json(name = "urgency_level") val urgencyLevel: Int = 1,
)

data class ReplyRequest(
    @Json(name = "user_id") val userId: String,
    val content: String,
)

data class HelperStatus(
    @Json(name = "helper_status") val helperStatus: String = "none",
)

// ===== 心情打卡 =====

data class MoodCheckInRequest(
    @Json(name = "user_id") val userId: String,
    val mood: String,
    val intensity: Int = 5,
    val note: String = "",
)

data class MoodHistoryItem(
    val mood: String = "",
    val intensity: Int = 0,
    val note: String = "",
    @Json(name = "recorded_at") val recordedAt: String = "",
)

data class MoodHistoryResponse(
    val history: List<MoodHistoryItem> = emptyList(),
)

// ===== 投诉举报（合规：生成式AI办法第十五条） =====

data class FeedbackRequest(
    @Json(name = "user_id") val userId: String = "",
    @Json(name = "target_type") val targetType: String = "ai_reply",
    @Json(name = "target_id") val targetId: String? = null,
    val reason: String = "",
    val detail: String? = null,
    val contact: String? = null,
)

data class FeedbackResponse(
    @Json(name = "receipt_id") val receiptId: String = "",
    val status: String = "",
    @Json(name = "sla_workdays") val slaWorkdays: Int = 15,
    val message: String = "",
)

// ===== 支持一下（支付宝收款：订单码支付 alipay.trade.precreate） =====

data class SupportPrecreateRequest(
    @Json(name = "user_id") val userId: String,
    val amount: Double,
    val note: String = "",
)

data class SupportQueryRequest(
    @Json(name = "out_trade_no") val outTradeNo: String,
)

data class SupportOrder(
    @Json(name = "out_trade_no") val outTradeNo: String = "",
    @Json(name = "qr_code") val qrCode: String = "",
    val amount: Double = 0.0,
    val status: String = "WAIT_BUYER_PAY",
    @Json(name = "trade_no") val tradeNo: String? = null,
    @Json(name = "paid_at") val paidAt: String? = null,
)
