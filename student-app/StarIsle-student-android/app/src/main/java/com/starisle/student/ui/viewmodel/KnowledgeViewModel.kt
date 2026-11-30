package com.starisle.student.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starisle.student.data.api.AssessmentAnswer
import com.starisle.student.data.api.AssessmentDetail
import com.starisle.student.data.api.AssessmentItem
import com.starisle.student.data.api.AssessmentResult
import com.starisle.student.data.api.KnowledgeDoc
import com.starisle.student.data.api.KnowledgeItem
import com.starisle.student.data.repo.StudentRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ArticleListState(
    val loading: Boolean = false,
    val items: List<KnowledgeItem> = emptyList(),
    val error: String? = null,
    val query: String = "",
)

data class KnowledgeDocState(
    val loading: Boolean = false,
    val doc: KnowledgeDoc? = null,
    val error: String? = null,
)

data class AssessmentListState(
    val loading: Boolean = false,
    val items: List<AssessmentItem> = emptyList(),
    val error: String? = null,
)

data class AssessmentDetailState(
    val loading: Boolean = false,
    val detail: AssessmentDetail? = null,
    val submitting: Boolean = false,
    val result: AssessmentResult? = null,
    val error: String? = null,
)

/**
 * 知识库 ViewModel：文章搜索/推荐/详情 + 量表列表/详情/提交。
 */
@HiltViewModel
class KnowledgeViewModel @Inject constructor(
    private val repo: StudentRepository,
) : ViewModel() {

    private val _articles = MutableStateFlow(ArticleListState())
    val articles: StateFlow<ArticleListState> = _articles.asStateFlow()

    private val _doc = MutableStateFlow(KnowledgeDocState())
    val doc: StateFlow<KnowledgeDocState> = _doc.asStateFlow()

    private val _assessments = MutableStateFlow(AssessmentListState())
    val assessments: StateFlow<AssessmentListState> = _assessments.asStateFlow()

    private val _assessmentDetail = MutableStateFlow(AssessmentDetailState())
    val assessmentDetail: StateFlow<AssessmentDetailState> = _assessmentDetail.asStateFlow()

    /** 首次进入：加载个性化推荐 */
    fun loadRecommend(userId: String) {
        if (_articles.value.loading) return
        viewModelScope.launch {
            _articles.value = _articles.value.copy(loading = true, error = null)
            runCatching { repo.recommendKnowledge(userId) }
                .onSuccess { items ->
                    _articles.value = ArticleListState(
                        loading = false,
                        items = items,
                        query = _articles.value.query,
                    )
                }
                .onFailure { e ->
                    _articles.value = _articles.value.copy(
                        loading = false,
                        error = e.message ?: "加载失败",
                    )
                }
        }
    }

    /** 关键词搜索 */
    fun search(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        viewModelScope.launch {
            _articles.value = _articles.value.copy(loading = true, error = null, query = q)
            runCatching { repo.searchKnowledge(q) }
                .onSuccess { items ->
                    _articles.value = ArticleListState(loading = false, items = items, query = q)
                }
                .onFailure { e ->
                    _articles.value = _articles.value.copy(
                        loading = false,
                        error = e.message ?: "搜索失败",
                    )
                }
        }
    }

    fun loadDoc(docId: String) {
        viewModelScope.launch {
            _doc.value = KnowledgeDocState(loading = true)
            runCatching { repo.getKnowledge(docId) }
                .onSuccess { _doc.value = KnowledgeDocState(doc = it) }
                .onFailure { e -> _doc.value = KnowledgeDocState(error = e.message ?: "加载失败") }
        }
    }

    fun loadAssessments() {
        if (_assessments.value.loading || _assessments.value.items.isNotEmpty()) return
        viewModelScope.launch {
            _assessments.value = _assessments.value.copy(loading = true, error = null)
            runCatching { repo.listAssessments() }
                .onSuccess { _assessments.value = AssessmentListState(items = it) }
                .onFailure { e ->
                    _assessments.value = _assessments.value.copy(
                        loading = false,
                        error = e.message ?: "加载失败",
                    )
                }
        }
    }

    fun loadAssessment(id: String) {
        viewModelScope.launch {
            _assessmentDetail.value = AssessmentDetailState(loading = true)
            runCatching { repo.getAssessment(id) }
                .onSuccess { _assessmentDetail.value = AssessmentDetailState(detail = it) }
                .onFailure { e ->
                    _assessmentDetail.value = AssessmentDetailState(error = e.message ?: "加载失败")
                }
        }
    }

    fun submitAssessment(userId: String, assessmentId: String, answers: List<AssessmentAnswer>) {
        if (_assessmentDetail.value.submitting) return
        viewModelScope.launch {
            _assessmentDetail.value = _assessmentDetail.value.copy(submitting = true, error = null)
            runCatching { repo.submitAssessment(userId, assessmentId, answers) }
                .onSuccess { result ->
                    _assessmentDetail.value = _assessmentDetail.value.copy(
                        submitting = false,
                        result = result,
                    )
                }
                .onFailure { e ->
                    _assessmentDetail.value = _assessmentDetail.value.copy(
                        submitting = false,
                        error = e.message ?: "提交失败",
                    )
                }
        }
    }

    fun retryAssessment(id: String) = loadAssessment(id)
}
