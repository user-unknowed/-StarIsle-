package com.starisle.parent.data.models

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 应急告警 DTO 解析与归一化测试
 *
 * 后端 EmergencyAlertResponse 使用 id / riskLevel / description / triggeredAt，
 * 前端模型使用 alertId / level / reason / createdAt，需在 API 边界完成映射，
 * 否则真实 crisis 告警会解析失败并被示例数据替代。
 */
class EmergencyAlertNormalizationTest {

    private val adapter = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()
        .adapter(EmergencyAlert::class.java)

    @Test
    fun `backend dto maps to frontend field names`() {
        val json = """
            {
              "id": "alert_9",
              "studentId": "s1",
              "parentId": "parent1",
              "riskLevel": "red",
              "status": "pending",
              "triggerSource": "mood",
              "description": "连续 3 天心情低落",
              "triggeredAt": "2026-07-15T10:00:00",
              "confirmedAt": null
            }
        """.trimIndent()

        val alert = adapter.fromJson(json)!!.normalized()
        assertEquals("alert_9", alert.alertId)
        assertEquals("red", alert.level)
        assertEquals("连续 3 天心情低落", alert.reason)
        assertEquals("2026-07-15T10:00:00", alert.createdAt)
        assertFalse(alert.confirmed)
    }

    @Test
    fun `confirmed status marks alert as confirmed`() {
        val json = """
            {
              "id": "alert_9",
              "studentId": "s1",
              "riskLevel": "red",
              "status": "confirmed",
              "description": "已处理",
              "triggeredAt": "2026-07-15T10:00:00",
              "confirmedAt": "2026-07-15T11:00:00"
            }
        """.trimIndent()

        val alert = adapter.fromJson(json)!!.normalized()
        assertTrue(alert.confirmed)
        assertEquals("2026-07-15T11:00:00", alert.confirmedAt)
    }
}
