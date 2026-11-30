package com.starisle.student.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.starisle.student.data.api.PostItem
import com.starisle.student.theme.StarNightBlue
import com.starisle.student.ui.components.EmptyBox
import com.starisle.student.ui.components.ErrorBox
import com.starisle.student.ui.components.LoadingBox
import com.starisle.student.ui.viewmodel.CommunityViewModel
import com.starisle.student.util.DeviceIdentity

/** 紧急等级文案（与后端 URGENCY_LEVELS 一致） */
private val urgencyOptions = listOf(
    1 to "日常倾诉",
    2 to "需要倾听",
    3 to "希望得到建议",
    4 to "情绪压力较大",
    5 to "急需陪伴",
)

private fun parseColor(hex: String): Color = runCatching {
    Color(android.graphics.Color.parseColor(hex))
}.getOrDefault(Color(0xFF9E9E9E))

/**
 * 树人互助 Tab：帖子列表 + 发帖入口。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommunityTabScreen(navController: NavController?) {
    val viewModel: CommunityViewModel = hiltViewModel()
    val state by viewModel.list.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.loadPosts() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("树人互助") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = StarNightBlue,
                    titleContentColor = Color.White,
                ),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { navController?.navigate("create-post") },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("发帖") },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when {
                state.loading -> LoadingBox()
                state.error != null -> ErrorBox(state.error ?: "未知错误", onRetry = { viewModel.loadPosts() })
                state.posts.isEmpty() -> EmptyBox("还没有帖子，来说点什么吧")
                else -> LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.posts, key = { it.postId }) { post ->
                        PostCard(post) { navController?.navigate("post-detail/${post.postId}") }
                    }
                }
            }
        }
    }
}

@Composable
private fun PostCard(post: PostItem, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        onClick = onClick,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    post.urgencyName.ifBlank { "日常倾诉" },
                    fontSize = 11.sp,
                    color = parseColor(post.urgencyColor),
                    fontWeight = FontWeight.W600,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "${post.replyCount} 条回复",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(post.title, fontSize = 16.sp, fontWeight = FontWeight.W600)
            if (post.content.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    post.content,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    maxLines = 3,
                )
            }
        }
    }
}

/**
 * 帖子详情：正文 + 回复列表 + 回复输入。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostDetailScreen(
    postId: String,
    navController: NavController?,
    viewModel: CommunityViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val userId = remember { DeviceIdentity.userId(context) }
    val state by viewModel.detail.collectAsStateWithLifecycle()
    var input by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(postId) { viewModel.loadPost(postId, userId) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("帖子详情") },
                navigationIcon = {
                    IconButton(onClick = { navController?.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = StarNightBlue,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Box(modifier = Modifier.weight(1f)) {
                val post = state.post
                when {
                    state.loading -> LoadingBox()
                    state.error != null && post == null ->
                        ErrorBox(state.error ?: "未知错误", onRetry = { viewModel.loadPost(postId, userId) })
                    post == null -> EmptyBox("帖子不存在")
                    else -> LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item {
                            Column {
                                Text(
                                    post.urgencyName.ifBlank { "日常倾诉" },
                                    fontSize = 11.sp,
                                    color = parseColor(post.urgencyColor),
                                    fontWeight = FontWeight.W600,
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(post.title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(8.dp))
                                Text(post.content, fontSize = 15.sp, lineHeight = 23.sp)
                            }
                        }
                        item {
                            Text(
                                "回复（${post.replies.size}）",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.W600,
                            )
                        }
                        if (post.replies.isEmpty()) {
                            item { EmptyBox("还没有回复，来做第一个吧") }
                        } else {
                            items(post.replies, key = { it.replyId }) { reply ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            if (reply.userId == userId) "我" else "匿名同学",
                                            fontSize = 12.sp,
                                            color = NavSelectedColor,
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(reply.content, fontSize = 14.sp)
                                    }
                                }
                            }
                        }
                        if (state.error != null) {
                            item { Text(state.error ?: "", color = Color(0xFFC62828), fontSize = 12.sp) }
                        }
                    }
                }
            }

            ReplyBar(
                input = input,
                enabled = !state.submittingReply,
                onInputChange = { input = it },
                onSend = {
                    val text = input.trim()
                    if (text.isNotEmpty()) {
                        viewModel.reply(userId, postId, text)
                        input = ""
                    }
                },
            )
        }
    }
}

@Composable
private fun ReplyBar(
    input: String,
    enabled: Boolean,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = input,
            onValueChange = onInputChange,
            modifier = Modifier.weight(1f),
            placeholder = { Text("写下你的回应…") },
            shape = RoundedCornerShape(24.dp),
            maxLines = 4,
        )
        Spacer(Modifier.width(8.dp))
        IconButton(
            onClick = onSend,
            enabled = enabled,
            colors = androidx.compose.material3.IconButtonDefaults.iconButtonColors(
                containerColor = StarNightBlue,
                contentColor = Color.White,
            ),
        ) {
            Icon(Icons.Filled.Send, contentDescription = "发送")
        }
    }
}

/**
 * 发帖页：标题 / 正文 / 紧急等级 / 标签。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatePostScreen(
    navController: NavController?,
    viewModel: CommunityViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val userId = remember { DeviceIdentity.userId(context) }
    val state by viewModel.create.collectAsStateWithLifecycle()

    var title by rememberSaveable { mutableStateOf("") }
    var content by rememberSaveable { mutableStateOf("") }
    var tags by rememberSaveable { mutableStateOf("") }
    var urgency by rememberSaveable { mutableIntStateOf(1) }
    var menuOpen by remember { mutableStateOf(false) }
    var submitted by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.resetCreateState() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("发帖") },
                navigationIcon = {
                    IconButton(onClick = { navController?.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = StarNightBlue,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("标题") },
                    singleLine = true,
                )
            }
            item {
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    label = { Text("想说的话") },
                )
            }
            item {
                Column {
                    Text("紧急程度", fontSize = 13.sp, fontWeight = FontWeight.W500)
                    Spacer(Modifier.height(8.dp))
                    Box {
                        FilterChip(
                            selected = true,
                            onClick = { menuOpen = true },
                            label = {
                                Text(urgencyOptions.firstOrNull { it.first == urgency }?.second ?: "日常倾诉")
                            },
                        )
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            urgencyOptions.forEach { (level, name) ->
                                DropdownMenuItem(
                                    text = { Text(name) },
                                    onClick = {
                                        urgency = level
                                        menuOpen = false
                                    },
                                )
                            }
                        }
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = tags,
                    onValueChange = { tags = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("标签（用逗号分隔，选填）") },
                    singleLine = true,
                )
            }
            item {
                Button(
                    onClick = {
                        if (title.isBlank() || content.isBlank()) {
                            android.widget.Toast.makeText(context, "标题和内容不能为空", android.widget.Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        submitted = true
                        viewModel.createPost(
                            userId = userId,
                            title = title,
                            content = content,
                            tags = tags.split(",", "，").map { it.trim() }.filter { it.isNotEmpty() },
                            urgencyLevel = urgency,
                        ) { postId ->
                            android.widget.Toast.makeText(context, "发布成功", android.widget.Toast.LENGTH_SHORT).show()
                            navController?.popBackStack()
                            if (postId.isNotBlank()) {
                                navController?.navigate("post-detail/$postId")
                            }
                        }
                    },
                    enabled = !state.submitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NavSelectedColor),
                ) {
                    Text(if (state.submitting) "发布中…" else "发布", fontSize = 16.sp)
                }
                if (state.error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(state.error ?: "", color = Color(0xFFC62828), fontSize = 12.sp)
                }
            }
        }
    }
}
