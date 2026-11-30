package com.starisle.student.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starisle.student.data.api.PostDetail
import com.starisle.student.data.api.PostItem
import com.starisle.student.data.repo.StudentRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CommunityListState(
    val loading: Boolean = false,
    val posts: List<PostItem> = emptyList(),
    val error: String? = null,
)

data class PostDetailState(
    val loading: Boolean = false,
    val post: PostDetail? = null,
    val helperStatus: String = "none",
    val submittingReply: Boolean = false,
    val error: String? = null,
)

data class CreatePostState(
    val submitting: Boolean = false,
    val error: String? = null,
    val createdPostId: String? = null,
)

/**
 * 树人互助 ViewModel：列表 / 详情 / 发帖 / 回复 / 帮帮者身份。
 */
@HiltViewModel
class CommunityViewModel @Inject constructor(
    private val repo: StudentRepository,
) : ViewModel() {

    private val _list = MutableStateFlow(CommunityListState())
    val list: StateFlow<CommunityListState> = _list.asStateFlow()

    private val _detail = MutableStateFlow(PostDetailState())
    val detail: StateFlow<PostDetailState> = _detail.asStateFlow()

    private val _create = MutableStateFlow(CreatePostState())
    val create: StateFlow<CreatePostState> = _create.asStateFlow()

    fun loadPosts() {
        if (_list.value.loading) return
        viewModelScope.launch {
            _list.value = _list.value.copy(loading = true, error = null)
            runCatching { repo.listPosts() }
                .onSuccess { _list.value = CommunityListState(posts = it) }
                .onFailure { e ->
                    _list.value = _list.value.copy(
                        loading = false,
                        error = e.message ?: "加载失败",
                    )
                }
        }
    }

    fun loadPost(postId: String, userId: String) {
        viewModelScope.launch {
            _detail.value = PostDetailState(loading = true)
            runCatching { repo.getPost(postId) }
                .onSuccess { post ->
                    _detail.value = PostDetailState(post = post)
                }
                .onFailure { e ->
                    _detail.value = PostDetailState(error = e.message ?: "加载失败")
                }
            // 帮帮者身份单独探测，失败不阻塞帖子展示
            runCatching { repo.helperStatus(userId) }
                .onSuccess { _detail.value = _detail.value.copy(helperStatus = it.helperStatus) }
        }
    }

    fun createPost(
        userId: String,
        title: String,
        content: String,
        tags: List<String>,
        urgencyLevel: Int,
        onSuccess: (String) -> Unit,
    ) {
        if (_create.value.submitting) return
        viewModelScope.launch {
            _create.value = CreatePostState(submitting = true)
            runCatching { repo.createPost(userId, title.trim(), content.trim(), tags, urgencyLevel) }
                .onSuccess { post ->
                    _create.value = CreatePostState(createdPostId = post.postId)
                    _list.value = _list.value.copy(posts = emptyList(), error = null)
                    loadPosts()
                    onSuccess(post.postId)
                }
                .onFailure { e ->
                    _create.value = CreatePostState(error = e.message ?: "发布失败")
                }
        }
    }

    fun reply(userId: String, postId: String, content: String) {
        if (_detail.value.submittingReply) return
        viewModelScope.launch {
            _detail.value = _detail.value.copy(submittingReply = true, error = null)
            runCatching { repo.replyPost(userId, postId, content.trim()) }
                .onSuccess { post ->
                    _detail.value = _detail.value.copy(submittingReply = false, post = post)
                }
                .onFailure { e ->
                    _detail.value = _detail.value.copy(
                        submittingReply = false,
                        error = e.message ?: "回复失败",
                    )
                }
        }
    }

    fun resetCreateState() {
        _create.value = CreatePostState()
    }
}
