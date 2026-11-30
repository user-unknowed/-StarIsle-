package com.starisle.student.ui.screens

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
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
import com.starisle.student.data.db.entity.MoodRecord
import com.starisle.student.theme.WarmOrange
import com.starisle.student.ui.viewmodel.HomeViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 心情档位（严格对应 Flutter chat_tab_screen 的 7 档表情）。
 */
private data class MoodOption(val emoji: String, val label: String, val value: Int)

private val moodOptions = listOf(
    MoodOption("😄", "开心", 1),
    MoodOption("😊", "平静", 2),
    MoodOption("😐", "一般", 3),
    MoodOption("😔", "低落", 4),
    MoodOption("😢", "难过", 5),
    MoodOption("😰", "紧张", 6),
    MoodOption("😡", "生气", 7),
)

private val accentBlue = Color(0xFF6C8CD5)

/**
 * 情绪打卡内容（供 AI 陪聊 Tab 的「打卡」子页复用）。
 *
 * 打卡写入 Room，晴雨表与最近打卡从 Room 读取（离线可见）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CheckInContent(
    modifier: Modifier = Modifier,
    navController: NavController? = null,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val records by viewModel.moods.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    var intensity by rememberSaveable { mutableFloatStateOf(5f) }
    var note by rememberSaveable { mutableStateOf("") }
    var submitting by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text("今天的心情怎么样？", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text("如实选择就好，没有对错之分～", fontSize = 13.sp, color = Color.Gray)
        Spacer(Modifier.height(16.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            moodOptions.forEach { mood ->
                val isSelected = selected == mood.value
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clickable { selected = mood.value }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(52.dp),
                    ) {
                        Text(mood.emoji, fontSize = 30.sp)
                    }
                    Text(
                        mood.label,
                        fontSize = 12.sp,
                        color = if (isSelected) accentBlue else MaterialTheme.colorScheme.onSurface,
                        fontWeight = if (isSelected) FontWeight.W600 else FontWeight.Normal,
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        Text("这种感觉有多强烈？", fontSize = 14.sp, fontWeight = FontWeight.W500)
        Slider(
            value = intensity,
            onValueChange = { intensity = it },
            valueRange = 1f..10f,
            steps = 8,
            colors = SliderDefaults.colors(
                thumbColor = accentBlue,
                activeTrackColor = accentBlue,
            ),
        )
        Text("强度：${intensity.toInt()}", fontSize = 12.sp, color = Color.Gray)

        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("想说点什么？（选填）") },
            maxLines = 3,
            shape = RoundedCornerShape(12.dp),
        )

        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                val value = selected
                if (value == null) {
                    Toast.makeText(context, "先选一个今天的心情吧～", Toast.LENGTH_SHORT).show()
                    return@Button
                }
                submitting = true
                keyboard?.hide()
                scope.launch {
                    runCatching { viewModel.checkIn(value, note) }
                        .onSuccess {
                            Toast.makeText(context, "打卡成功！星宝陪着你", Toast.LENGTH_SHORT).show()
                            note = ""
                            selected = null
                        }
                        .onFailure {
                            Toast.makeText(context, "打卡失败，请稍后再试", Toast.LENGTH_SHORT).show()
                        }
                    submitting = false
                }
            },
            enabled = !submitting,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accentBlue),
        ) {
            Text("完成打卡", fontSize = 16.sp)
        }

        Spacer(Modifier.height(24.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("情绪晴雨表", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                val recent = records.take(7)
                if (recent.isEmpty()) {
                    Text("暂无心情历史数据", fontSize = 13.sp, color = Color.Gray)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        recent.forEach { record ->
                            Text(
                                emojiOf(record.moodValue),
                                fontSize = 24.sp,
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("最近打卡", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                if (records.isEmpty()) {
                    Text("还没有打卡记录，开始你的第一次吧～", fontSize = 13.sp, color = Color.Gray)
                } else {
                    records.take(7).forEach { record ->
                        RecentRecordRow(record)
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            onClick = { navController?.navigate("ai-tools") },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.SelfImprovement, contentDescription = null, tint = WarmOrange)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("考前放松")
                    Text("5分钟冥想", fontSize = 12.sp, color = Color.Gray)
                }
                Icon(Icons.Filled.PlayCircle, contentDescription = null)
            }
        }
    }
}

@Composable
private fun RecentRecordRow(record: MoodRecord) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(emojiOf(record.moodValue), fontSize = 20.sp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(labelOf(record.moodValue), fontSize = 14.sp, fontWeight = FontWeight.W500)
            record.moodNote?.let { note ->
                Text(note, fontSize = 12.sp, color = Color.Gray)
            }
        }
        Text(
            formatTime(record.recordedAt),
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
        )
    }
}

private fun emojiOf(value: Int): String =
    moodOptions.firstOrNull { it.value == value }?.emoji ?: "😊"

private fun labelOf(value: Int): String =
    moodOptions.firstOrNull { it.value == value }?.label ?: "一般"

private fun formatTime(timestamp: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))
