package com.starisle.parent.data.models

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * 家长端绑定关系 DTO 解析与归一化测试
 *
 * 后端 ChildBindingResponse 使用 id 作为绑定 ID，且 studentNickname 允许为 null；
 * 这里覆盖“解析不抛异常 + bindingId 归一化正确”的行为。
 */
class ChildBindingNormalizationTest {

    private val adapter = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()
        .adapter(ChildBinding::class.java)

    /**
     * 后端真实响应形态：只有 id、不含 bindingId，昵称为 null。
     * 修复前 Moshi 会抛 JsonDataException，导致列表整体降级为示例数据。
     */
    @Test
    fun `backend dto without bindingId parses and normalizes to id`() {
        val json = """
            {
              "id": "b1",
              "parentId": "parent1",
              "studentId": "s1",
              "studentNickname": null,
              "studentAvatar": null,
              "bindType": "scan",
              "authorized": true,
              "authorizedAt": "2026-07-15T10:00:00",
              "latestMood": 2,
              "riskLevel": "yellow",
              "lastCheckinDate": "2026-07-15",
              "createdAt": "2026-07-01T10:00:00"
            }
        """.trimIndent()

        val parsed = adapter.fromJson(json)
        assertNotNull(parsed)

        val binding = parsed!!.normalized()
        assertEquals("b1", binding.bindingId)
        assertEquals("s1", binding.studentId)
        assertEquals(null, binding.studentNickname)
        assertEquals("未命名孩子", binding.displayName)
        assertEquals(Integer.valueOf(2), binding.latestMood)
        assertEquals("yellow", binding.riskLevel)
    }

    /**
     * 脱敏响应：最新心情、风险与打卡字段为 null，也应能正常解析。
     */
    @Test
    fun `masked dto keeps bindingId and nulls privacy fields`() {
        val json = """
            {
              "id": "b2",
              "parentId": "parent1",
              "studentId": "s2",
              "studentNickname": "小红",
              "authorized": false,
              "latestMood": null,
              "riskLevel": null,
              "lastCheckinDate": null,
              "createdAt": "2026-07-01T10:00:00"
            }
        """.trimIndent()

        val binding = adapter.fromJson(json)!!.normalized()
        assertEquals("b2", binding.bindingId)
        assertEquals("小红", binding.studentNickname)
        assertEquals(null, binding.latestMood)
        assertEquals(null, binding.riskLevel)
    }
}
