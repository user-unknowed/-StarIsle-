package com.starisle.student.util

import android.content.Context
import android.provider.Settings

/**
 * 设备级用户标识：无需登录，聊天 / 知识库 / 量表 / 社区 / 打卡统一使用。
 *
 * 取 [Settings.Secure.ANDROID_ID]，为空时回退固定 "anonymous"，结果内存缓存。
 */
object DeviceIdentity {

    private const val PREFIX = "android-"

    @Volatile
    private var cached: String? = null

    fun userId(context: Context): String {
        cached?.let { return it }
        val androidId = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ANDROID_ID,
        )
        val id = PREFIX + (androidId?.takeIf { it.isNotBlank() } ?: "anonymous")
        cached = id
        return id
    }
}
