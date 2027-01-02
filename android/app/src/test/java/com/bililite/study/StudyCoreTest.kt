package com.bililite.study

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v3.7.3：学习工作台核心算法与解析的自检（无需设备）。 */
class StudyCoreTest {
    private val day = Fsrs6.DAY_MS

    @Test
    fun fsrs6RetrievabilityAndIntervalMatchCurve() {
        // 目标保持率 0.9 时，满一个由稳定度反推的间隔，可提取概率应回到 0.9 附近
        val s = 2.3065
        val days = Fsrs6.intervalDays(s).toDouble()
        assertEquals(2.0, days, 1e-9)
        assertEquals(0.9, Fsrs6.retrievability(days, s), 0.02)
        // 巩固越久忘得越少
        assertTrue(Fsrs6.retrievability(1.0, 10.0) > Fsrs6.retrievability(1.0, 2.0))
    }

    @Test
    fun firstReviewUsesOfficialInitialStabilityAndDifficulty() {
        val t0 = 1_000_000_000_000L
        val fresh = StudyCard(id = 1, lectureId = 1, courseId = 1, front = "Q", back = "A")
        val good = Fsrs6.review(fresh, 3, t0)
        assertEquals(2.3065, good.stability, 1e-6)   // w[2]
        assertTrue(good.difficulty in 1.0..10.0)
        assertEquals(2, good.intervalDays)
        assertEquals(t0 + 2 * day, good.dueAt)
        assertEquals(1, good.reps)
        assertEquals(0, good.lapses)

        val again = Fsrs6.review(fresh, 1, t0)
        assertEquals(0.212, again.stability, 1e-6)   // w[0]
        assertEquals(t0 + 60_000L, again.dueAt)      // 重来：1 分钟后再来
        assertEquals(0, again.reps)
        assertEquals(1, again.lapses)
    }

    @Test
    fun hardIsShorterThanGoodIsShorterThanEasy() {
        val t0 = 1_000_000_000_000L
        val fresh = StudyCard(id = 1, lectureId = 1, courseId = 1, front = "Q", back = "A")
        val h = Fsrs6.review(fresh, 2, t0)
        val g = Fsrs6.review(fresh, 3, t0)
        val e = Fsrs6.review(fresh, 4, t0)
        assertTrue(h.dueAt < g.dueAt && g.dueAt < e.dueAt)
    }

    @Test
    fun reviewAfterElapsedDaysGrowsStabilityAndSchedulesPreview() {
        val t0 = 1_000_000_000_000L
        val card = StudyCard(
            id = 1, lectureId = 1, courseId = 1, front = "Q", back = "A",
            stability = 2.3065, difficulty = 5.0, intervalDays = 2,
            reps = 1, lapses = 0, lastReviewedAt = t0, dueAt = t0 + 2 * day
        )
        val preview = Fsrs6.previewIntervalsMs(card, t0 + 2 * day)
        assertEquals(4, preview.size)
        assertTrue(preview[0] <= 60_000L)
        assertTrue(preview[2] > preview[1] || preview[2] > 0)
        val reviewed = Fsrs6.review(card, 3, t0 + 2 * day)
        assertTrue(reviewed.stability > card.stability)
        assertEquals(2, reviewed.reps)
    }

    @Test
    fun transcriptNormalizationAndStampParsing() {
        val raw = "第一句\n第二句\n第三句"
        val norm = StudyPrompts.normalizeTranscript(raw)
        assertTrue(norm.startsWith("[00:00] 第一句"))
        assertTrue(norm.contains("[00:10] 第二句"))
        val stamped = "[01:13] 已经带时间\n[01:20] 第二行"
        assertEquals(stamped, StudyPrompts.normalizeTranscript(stamped))
        assertEquals(73L, StudyPrompts.parseStamp("[01:13]"))
        assertEquals(3661L, StudyPrompts.parseStamp("[01:01:01]"))
        assertEquals("01:13", StudyPrompts.fmtTime(73))
    }

    @Test
    fun biliSubtitleAndModelJsonParsing() {
        val sub = """{"body":[{"from":73.4,"to":80.0,"content":"你好"},{"from":81.0,"to":90.0,"content":"  "}]}"""
        assertEquals("[01:13] 你好", StudyRepo.parseBiliSubtitle(sub))
        val arr = StudyRepo.extractJsonArray("```json\n[{\"title\":\"一\",\"summary\":\"s\",\"start_ms\":0,\"end_ms\":5}]\n```")
        assertNotNull(arr)
        assertEquals(1, arr!!.length())
        assertNull(StudyRepo.extractJsonArray("不是 JSON"))
    }

    @Test
    fun questionAnswerDisplayHandlesAllTypes() {
        val multi = StudyQuestion(
            lectureId = 1, courseId = 1, type = "multi", stem = "s",
            optionsJson = """["A","B","C"]""", answerJson = """["A","C"]"""
        )
        assertEquals("A、C", StudyRepo.answerDisplay(multi))
        val judge = StudyQuestion(lectureId = 1, courseId = 1, type = "judge", stem = "s", answerJson = "false")
        assertEquals("错误", StudyRepo.answerDisplay(judge))
        val fill = StudyQuestion(lectureId = 1, courseId = 1, type = "fill", stem = "s", answerJson = """["答案 / 别称"]""")
        assertEquals("答案 / 别称", StudyRepo.answerDisplay(fill))
    }

    @Test
    fun chapterAndQuestionParsersTolerateFences() {
        val lec = StudyLecture(id = 7, courseId = 3, title = "t")
        val qs = StudyRepo.parseQuestions(lec, """```json
            [{"type":"single","stem":"题干","options":["A","B","C","D"],"answer":"B","explanation":"因为 B","ref_ms":12000},
             {"type":"judge","stem":"判断","answer":true}]
            ```""")
        assertEquals(2, qs.size)
        assertEquals("single", qs[0].type)
        assertEquals("""["B"]""", qs[0].answerJson)
        assertEquals("true", qs[1].answerJson)
        assertEquals(7L, qs[0].lectureId)
    }
}
