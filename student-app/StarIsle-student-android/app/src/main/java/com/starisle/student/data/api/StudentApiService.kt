package com.starisle.student.data.api

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Url

/**
 * 学生端业务接口（知识库 / 量表 / 树人互助 / 心情打卡）。
 *
 * 全部使用 `@Url` 传入完整地址，由 [StudentRepository] 在每次请求时
 * 用 `ServerConfig.aiBaseUrl(context)` 拼接，支持应用内改地址即时生效。
 */
interface StudentApiService {

    // ===== 知识库 =====

    @POST
    suspend fun searchKnowledge(
        @Url url: String,
        @Body body: KnowledgeSearchRequest,
    ): KnowledgeSearchResponse

    @GET
    suspend fun getKnowledge(
        @Url url: String,
    ): KnowledgeDoc

    @GET
    suspend fun recommendKnowledge(
        @Url url: String,
    ): KnowledgeRecommendResponse

    // ===== 量表 =====

    @GET
    suspend fun listAssessments(
        @Url url: String,
    ): AssessmentListResponse

    @GET
    suspend fun getAssessment(
        @Url url: String,
    ): AssessmentDetail

    @POST
    suspend fun submitAssessment(
        @Url url: String,
        @Body body: AssessmentSubmitRequest,
    ): AssessmentResult

    // ===== 树人互助 =====

    @GET
    suspend fun listPosts(
        @Url url: String,
    ): PostListResponse

    @GET
    suspend fun getPost(
        @Url url: String,
    ): PostDetail

    @POST
    suspend fun createPost(
        @Url url: String,
        @Body body: CreatePostRequest,
    ): PostDetail

    @POST
    suspend fun replyPost(
        @Url url: String,
        @Body body: ReplyRequest,
    ): PostDetail

    @GET
    suspend fun helperStatus(
        @Url url: String,
    ): HelperStatus

    // ===== 心情打卡 =====

    @POST
    suspend fun checkInMood(
        @Url url: String,
        @Body body: MoodCheckInRequest,
    ): MoodHistoryItem

    @GET
    suspend fun moodHistory(
        @Url url: String,
    ): MoodHistoryResponse

    // ===== 投诉举报 =====

    @POST
    suspend fun sendFeedback(
        @Url url: String,
        @Body body: FeedbackRequest,
    ): FeedbackResponse

    // ===== 支持一下（支付宝收款） =====

    @POST
    suspend fun createSupportOrder(
        @Url url: String,
        @Body body: SupportPrecreateRequest,
    ): SupportOrder

    @POST
    suspend fun querySupportOrder(
        @Url url: String,
        @Body body: SupportQueryRequest,
    ): SupportOrder
}
