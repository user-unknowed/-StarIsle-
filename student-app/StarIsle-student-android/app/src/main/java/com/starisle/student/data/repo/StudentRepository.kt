package com.starisle.student.data.repo

import android.content.Context
import com.starisle.student.data.api.AssessmentAnswer
import com.starisle.student.data.api.AssessmentDetail
import com.starisle.student.data.api.AssessmentItem
import com.starisle.student.data.api.AssessmentResult
import com.starisle.student.data.api.AssessmentSubmitRequest
import com.starisle.student.data.api.CreatePostRequest
import com.starisle.student.data.api.FeedbackRequest
import com.starisle.student.data.api.FeedbackResponse
import com.starisle.student.data.api.HelperStatus
import com.starisle.student.data.api.KnowledgeDoc
import com.starisle.student.data.api.KnowledgeItem
import com.starisle.student.data.api.KnowledgeSearchRequest
import com.starisle.student.data.api.MoodCheckInRequest
import com.starisle.student.data.api.PostDetail
import com.starisle.student.data.api.PostItem
import com.starisle.student.data.api.ReplyRequest
import com.starisle.student.data.api.ServerConfig
import com.starisle.student.data.api.StudentApiService
import com.starisle.student.data.api.SupportOrder
import com.starisle.student.data.api.SupportPrecreateRequest
import com.starisle.student.data.api.SupportQueryRequest

/**
 * 学生端业务仓储：每次请求用 [ServerConfig.aiBaseUrl] 拼完整地址。
 */
class StudentRepository(
    private val api: StudentApiService,
    private val context: Context,
) {
    private fun base(): String = ServerConfig.aiBaseUrl(context)

    // ===== 知识库 =====

    suspend fun searchKnowledge(query: String, topK: Int = 8): List<KnowledgeItem> =
        api.searchKnowledge(
            "${base()}knowledge/search",
            KnowledgeSearchRequest(query = query, topK = topK),
        ).results

    suspend fun getKnowledge(docId: String): KnowledgeDoc =
        api.getKnowledge("${base()}knowledge/$docId")

    suspend fun recommendKnowledge(userId: String): List<KnowledgeItem> =
        api.recommendKnowledge("${base()}knowledge/recommend/$userId").recommendations

    // ===== 量表 =====

    suspend fun listAssessments(): List<AssessmentItem> =
        api.listAssessments("${base()}assessments").assessments

    suspend fun getAssessment(id: String): AssessmentDetail =
        api.getAssessment("${base()}assessments/$id")

    suspend fun submitAssessment(
        userId: String,
        assessmentId: String,
        answers: List<AssessmentAnswer>,
    ): AssessmentResult =
        api.submitAssessment(
            "${base()}assessments/submit",
            AssessmentSubmitRequest(
                userId = userId,
                assessmentId = assessmentId,
                answers = answers,
            ),
        )

    // ===== 树人互助 =====

    suspend fun listPosts(page: Int = 1, pageSize: Int = 20): List<PostItem> =
        api.listPosts("${base()}community/posts?page=$page&page_size=$pageSize").posts

    suspend fun getPost(postId: String): PostDetail =
        api.getPost("${base()}community/posts/$postId")

    suspend fun createPost(
        userId: String,
        title: String,
        content: String,
        tags: List<String>,
        urgencyLevel: Int,
    ): PostDetail =
        api.createPost(
            "${base()}community/posts",
            CreatePostRequest(
                userId = userId,
                title = title,
                content = content,
                tags = tags,
                urgencyLevel = urgencyLevel,
            ),
        )

    suspend fun replyPost(userId: String, postId: String, content: String): PostDetail =
        api.replyPost(
            "${base()}community/posts/$postId/reply",
            ReplyRequest(userId = userId, content = content),
        )

    suspend fun helperStatus(userId: String): HelperStatus =
        api.helperStatus("${base()}user/helper/status/$userId")

    // ===== 心情打卡 =====

    suspend fun checkInMood(userId: String, mood: String, intensity: Int, note: String) =
        api.checkInMood(
            "${base()}mood/checkin",
            MoodCheckInRequest(userId = userId, mood = mood, intensity = intensity, note = note),
        )

    // ===== 投诉举报 =====

    suspend fun sendFeedback(
        userId: String,
        targetType: String,
        targetId: String?,
        reason: String,
        detail: String?,
        contact: String? = null,
    ): FeedbackResponse =
        api.sendFeedback(
            "${base()}feedback",
            FeedbackRequest(
                userId = userId,
                targetType = targetType,
                targetId = targetId,
                reason = reason,
                detail = detail,
                contact = contact,
            ),
        )

    // ===== 支持一下（支付宝收款） =====

    suspend fun createSupportOrder(userId: String, amount: Double): SupportOrder =
        api.createSupportOrder(
            "${base()}support/precreate",
            SupportPrecreateRequest(userId = userId, amount = amount),
        )

    suspend fun querySupportOrder(outTradeNo: String): SupportOrder =
        api.querySupportOrder(
            "${base()}support/query",
            SupportQueryRequest(outTradeNo = outTradeNo),
        )
}
