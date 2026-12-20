package com.bililite.ainotes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v2.0 — Agent 找课的纯逻辑单测。
 * 只测不依赖 Android 运行时/网络的部分：JSON 容错、HTML 清洗、关键词、时长解析、排序。
 * 运行：`./gradlew :app:testDebugUnitTest --tests com.bililite.ainotes.AgentFindCourseTest`
 */
class AgentFindCourseTest {

    @Test
    fun `parsePlan 解析标准 JSON`() {
        val raw = """{"subject":"高等数学","explain":"泰勒展开是用多项式逼近函数。","keywords":["泰勒展开 直观","泰勒公式 网课"]}"""
        val plan = AgentEngine.parsePlan(raw, "泰勒展开听不懂")
        assertEquals("高等数学", plan.subject)
        assertTrue(plan.explanation.contains("多项式"))
        assertEquals(listOf("泰勒展开 直观", "泰勒公式 网课"), plan.keywords)
        assertFalse(plan.fallback)
    }

    @Test
    fun `parsePlan 容忍 markdown 代码围栏与前后废话`() {
        val raw = """
            好的，下面是结果：
            ```json
            {"subject":"线性代数","explain":"特征值描述线性变换的伸缩。","keywords":["特征值 几何意义"]}
            ```
            希望有帮助。
        """.trimIndent()
        val plan = AgentEngine.parsePlan(raw, "特征值")
        assertEquals("线性代数", plan.subject)
        assertEquals(listOf("特征值 几何意义"), plan.keywords)
    }

    @Test
    fun `parsePlan 关键词写成字符串也能拆开`() {
        val raw = """{"subject":"物理","keywords":"电磁感应, 楞次定律"}"""
        val plan = AgentEngine.parsePlan(raw, "电磁感应")
        assertTrue(plan.keywords.contains("电磁感应"))
        assertTrue(plan.keywords.contains("楞次定律"))
    }

    @Test
    fun `parsePlan 完全跑偏时回退用户原文`() {
        val plan = AgentEngine.parsePlan("抱歉，我无法回答这个问题。", "泰勒展开 听不懂")
        assertTrue(plan.fallback)
        assertTrue(plan.keywords.isNotEmpty())
        assertTrue(plan.keywords.first().contains("泰勒展开"))
        assertEquals("学习视频", plan.subject)
    }

    @Test
    fun `stripHtml 去掉 B 站搜索高亮标签与实体`() {
        val raw = """<em class="keyword">泰勒</em>展开 &quot;直观&quot; &amp; 证明"""
        assertEquals("""泰勒展开 "直观" & 证明""", AgentEngine.stripHtml(raw))
    }

    @Test
    fun `sanitizeKeyword 去标点并压缩空白`() {
        assertEquals("泰勒展开 直观理解", AgentEngine.sanitizeKeyword("  泰勒展开，直观理解！！ "))
        assertEquals("线代 特征值", AgentEngine.sanitizeKeyword("线代/特征值"))
    }

    @Test
    fun `parseDuration 支持分秒与时分秒`() {
        assertEquals(754, AgentEngine.parseDuration("12:34"))
        assertEquals(3723, AgentEngine.parseDuration("1:02:03"))
        assertEquals(0, AgentEngine.parseDuration(""))
        assertEquals(0, AgentEngine.parseDuration("abc"))
    }

    @Test
    fun `rank 标题命中的视频排在前面`() {
        val a = com.bililite.data.Video(
            id = 1, bvid = "BV1aa411c7aa", upId = "1", title = "随便聊聊大学生活",
            durationSec = 100, playCount = 9_000_000
        )
        val b = com.bililite.data.Video(
            id = 2, bvid = "BV1bb411c7bb", upId = "2", title = "泰勒展开 直观理解 高等数学",
            durationSec = 100, playCount = 1000
        )
        val ranked = AgentEngine.rank(listOf(a, b), listOf("泰勒展开 直观"))
        assertEquals("BV1bb411c7bb", ranked.first().bvid)
    }
}
