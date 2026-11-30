package com.starisle.student.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starisle.student.data.db.MemoryDao
import com.starisle.student.data.db.entity.MoodRecord
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/**
 * 心情打卡 ViewModel：打卡写入 Room，晴雨表/最近打卡从 Room 读取。
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val memoryDao: MemoryDao,
) : ViewModel() {

    /** 全部心情记录（按时间倒序），UI 取最近 7 条渲染 */
    val moods: StateFlow<List<MoodRecord>> = memoryDao.observeMoodRecords()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 写入一条打卡记录（1-7 档） */
    suspend fun checkIn(moodValue: Int, note: String?) {
        val now = System.currentTimeMillis()
        memoryDao.insertMood(
            MoodRecord(
                id = UUID.randomUUID().toString(),
                moodValue = moodValue,
                moodNote = note?.takeIf { it.isNotBlank() },
                recordedAt = now,
                expiresAt = now + 90L * 24 * 60 * 60 * 1000,
            )
        )
    }

    /** 兼容旧调用：无副作用，仅用于触发一次读取 */
    fun refresh() {
        viewModelScope.launch { /* Room Flow 自动刷新 */ }
    }
}
