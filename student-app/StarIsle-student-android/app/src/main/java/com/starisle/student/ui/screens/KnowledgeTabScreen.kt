package com.starisle.student.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.navigation.NavController
import com.starisle.student.data.api.AssessmentAnswer
import com.starisle.student.data.api.KnowledgeItem
import com.starisle.student.theme.StarNightBlue
import com.starisle.student.ui.components.EmptyBox
import com.starisle.student.ui.components.ErrorBox
import com.starisle.student.ui.components.LoadingBox
import com.starisle.student.ui.viewmodel.KnowledgeViewModel
import com.starisle.student.util.DeviceIdentity

/**
 * 知识库 Tab：文章（搜索/推荐）+ 心理小测。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KnowledgeTabScreen(navController: NavController?) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val viewModel: KnowledgeViewModel = hiltViewModel()
    val context = LocalContext.current
    val userId = remember { DeviceIdentity.userId(context) }

    LaunchedEffect(Unit) { viewModel.loadRecommend(userId) }
    LaunchedEffect(tab) { if (tab == 1) viewModel.loadAssessments() }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("知识库") },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = StarNightBlue,
                        titleContentColor = Color.White,
                    ),
                )
                TabRow(
                    selectedTabIndex = tab,
                    containerColor = Color.White,
                    contentColor = NavSelectedColor,
                ) {
                    listOf("文章", "心理小测").forEachIndexed { index, title ->
                        Tab(
                            selected = tab == index,
                            onClick = { tab = index },
                            text = {
                                Text(
                                    title,
                                    color = if (tab == index) NavSelectedColor else NavUnselectedColor,
                                )
                            },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (tab == 0) {
                ArticleListContent(navController = navController, viewModel = viewModel)
            } else {
                AssessmentListContent(navController = navController, viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun ArticleListContent(
    navController: NavController?,
    viewModel: KnowledgeViewModel,
) {
    val state by viewModel.articles.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            placeholder = { Text("搜索：焦虑、失眠、人际关系…") },
            shape = RoundedCornerShape(24.dp),
            singleLine = true,
            trailingIcon = {
                IconButton(onClick = {
                    keyboard?.hide()
                    viewModel.search(query)
                }) {
                    Icon(Icons.Filled.Search, contentDescription = "搜索")
                }
            },
        )

        when {
            state.loading -> LoadingBox()
            state.error != null -> ErrorBox(state.error ?: "未知错误")
            state.items.isEmpty() -> EmptyBox("暂无内容，换个关键词试试")
            else -> LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.query.isBlank()) {
                    item {
                        Text(
                            "为你推荐",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.W600,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        )
                    }
                }
                items(state.items, key = { it.id }) { item ->
                    KnowledgeItemCard(item) {
                        navController?.navigate(
                            "knowledge-detail/${item.id}?title=${Uri.encode(item.title)}"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KnowledgeItemCard(item: KnowledgeItem, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        onClick = onClick,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(item.title, fontSize = 16.sp, fontWeight = FontWeight.W600)
            if (item.contentPreview.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    item.contentPreview,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    maxLines = 2,
                )
            }
            if (item.category.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(item.category, fontSize = 11.sp, color = NavSelectedColor)
            }
        }
    }
}

@Composable
private fun AssessmentListContent(
    navController: NavController?,
    viewModel: KnowledgeViewModel,
) {
    val state by viewModel.assessments.collectAsStateWithLifecycle()
    when {
        state.loading -> LoadingBox()
        state.error != null -> ErrorBox(state.error ?: "未知错误", onRetry = { viewModel.loadAssessments() })
        state.items.isEmpty() -> EmptyBox("暂无量表")
        else -> LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(state.items, key = { it.id }) { item ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    onClick = { navController?.navigate("assessment-detail/${item.id}") },
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(item.name, fontSize = 16.sp, fontWeight = FontWeight.W600)
                        if (item.description.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                item.description,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text("共 ${item.questionCount} 题", fontSize = 11.sp, color = NavSelectedColor)
                    }
                }
            }
        }
    }
}

/**
 * 知识库文章详情。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KnowledgeDetailScreen(
    docId: String,
    title: String,
    navController: NavController?,
    viewModel: KnowledgeViewModel = hiltViewModel(),
) {
    val state by viewModel.doc.collectAsStateWithLifecycle()
    LaunchedEffect(docId) { viewModel.loadDoc(docId) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title.ifBlank { "文章" }, maxLines = 1) },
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when {
                state.loading -> LoadingBox()
                state.error != null -> ErrorBox(state.error ?: "未知错误", onRetry = { viewModel.loadDoc(docId) })
                state.doc == null -> EmptyBox("内容不存在")
                else -> {
                    val doc = state.doc!!
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item {
                            Text(doc.title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            if (doc.source.isNotBlank() || doc.category.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    listOf(doc.category, doc.source).filter { it.isNotBlank() }.joinToString(" · "),
                                    fontSize = 12.sp,
                                    color = NavSelectedColor,
                                )
                            }
                        }
                        item {
                            Text(
                                doc.content,
                                fontSize = 15.sp,
                                lineHeight = 24.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 量表答题页。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AssessmentDetailScreen(
    assessmentId: String,
    navController: NavController?,
    viewModel: KnowledgeViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val userId = remember { DeviceIdentity.userId(context) }
    val state by viewModel.assessmentDetail.collectAsStateWithLifecycle()
    val answers = remember { mutableStateMapOf<Int, Int>() }

    LaunchedEffect(assessmentId) { viewModel.loadAssessment(assessmentId) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.detail?.name ?: "心理小测", maxLines = 1) },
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            val detail = state.detail
            val result = state.result
            when {
                state.loading -> LoadingBox()
                state.error != null && detail == null ->
                    ErrorBox(state.error ?: "未知错误", onRetry = { viewModel.retryAssessment(assessmentId) })
                detail == null -> EmptyBox("量表不存在")
                result != null -> AssessmentResultContent(
                    level = result.level,
                    totalScore = result.totalScore,
                    maxScore = result.maxScore,
                    focus = result.focus,
                    suggestion = result.suggestion,
                    needsCrisis = result.needsCrisisIntervention,
                )
                else -> LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        Column {
                            Text(detail.fullName.ifBlank { detail.name }, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            if (detail.instructions.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    detail.instructions,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                )
                            }
                        }
                    }
                    items(detail.questions) { question ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("${question.id}. ${question.text}", fontSize = 14.sp)
                                Spacer(Modifier.height(8.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    detail.options.forEach { option ->
                                        FilterChip(
                                            selected = answers[question.id] == option.value,
                                            onClick = { answers[question.id] = option.value },
                                            label = { Text(option.label, fontSize = 12.sp) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Button(
                            onClick = {
                                if (answers.size < detail.questions.size) {
                                    Toast.makeText(context, "还有题目没有作答", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                viewModel.submitAssessment(
                                    userId = userId,
                                    assessmentId = detail.id.ifBlank { assessmentId },
                                    answers = detail.questions.map {
                                        AssessmentAnswer(it.id, answers[it.id] ?: 0)
                                    },
                                )
                            },
                            enabled = !state.submitting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = NavSelectedColor),
                        ) {
                            Text(if (state.submitting) "提交中…" else "提交", fontSize = 16.sp)
                        }
                        (state.error)?.let { err ->
                            Spacer(Modifier.height(8.dp))
                            Text(err, color = Color(0xFFC62828), fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AssessmentResultContent(
    level: String,
    totalScore: Int,
    maxScore: Int,
    focus: String,
    suggestion: String,
    needsCrisis: Boolean,
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("测评结果", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text("得分：$totalScore / $maxScore", fontSize = 15.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(level, fontSize = 16.sp, fontWeight = FontWeight.W600, color = NavSelectedColor)
                }
            }
        }
        if (needsCrisis) {
            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("需要留意", fontWeight = FontWeight.Bold, color = Color(0xFFC62828))
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "你的情况可能需要更多支持，请尽快联系心理老师或拨打 010-82951332。",
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }
        if (focus.isNotBlank()) {
            item {
                Column {
                    Text("关注点", fontWeight = FontWeight.W600)
                    Spacer(Modifier.height(4.dp))
                    Text(focus, fontSize = 14.sp)
                }
            }
        }
        if (suggestion.isNotBlank()) {
            item {
                Column {
                    Text("建议", fontWeight = FontWeight.W600)
                    Spacer(Modifier.height(4.dp))
                    Text(suggestion, fontSize = 14.sp)
                }
            }
        }
        item {
            Text(
                "本测评仅用于自我了解，不能作为诊断依据。",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
            )
        }
    }
}
