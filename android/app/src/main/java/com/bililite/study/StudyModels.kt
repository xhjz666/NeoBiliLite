package com.bililite.study

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update

// ============================================================================
// NeoBiliLite v3.7.3 — 原生「学习」工作台数据层
// 设计参照 CoursePilot（MIT）的课程 → 讲义 → 笔记/题目/记忆卡 结构，
// 用 Room 独立建库（study.db），不动原有数据表，升级无迁移风险。
// ============================================================================

@Entity(tableName = "study_course")
data class StudyCourse(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    /** bilibili | local | text */
    val source: String,
    val bvid: String = "",
    val cover: String = "",
    val author: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val lastOpenAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "study_lecture", indices = [Index("courseId")])
data class StudyLecture(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val courseId: Long,
    val title: String,
    val bvid: String = "",
    val cid: Long = 0,
    val durationSec: Int = 0,
    val localPath: String = "",
    val transcript: String = "",
    val transcriptAt: Long = 0,
    val summary: String = "",
    val notesMd: String = "",
    val chaptersJson: String = "[]",
    val mindmapMd: String = "",
    val aiAt: Long = 0,
    val progressMs: Long = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "study_question", indices = [Index("lectureId")])
data class StudyQuestion(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val lectureId: Long,
    val courseId: Long,
    /** single | multi | judge | fill | correct | short */
    val type: String,
    val stem: String,
    /** JSON 字符串数组；非选择题为 "[]" */
    val optionsJson: String = "[]",
    /** JSON 字符串/数组/布尔：与题型对应 */
    val answerJson: String = "",
    val explanation: String = "",
    val refMs: Long = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "study_card", indices = [Index("lectureId")])
data class StudyCard(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val lectureId: Long,
    val courseId: Long,
    val front: String,
    val back: String,
    val sourceMs: Long = 0,
    val stability: Double = 0.0,
    val difficulty: Double = 0.0,
    val intervalDays: Int = 0,
    val reps: Int = 0,
    val lapses: Int = 0,
    val lastReviewedAt: Long = 0,
    val dueAt: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "study_wrong", indices = [Index("questionId")])
data class StudyWrong(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val questionId: Long,
    val lectureId: Long,
    val userAnswer: String,
    val wrongCount: Int = 1,
    val lastWrongAt: Long = System.currentTimeMillis(),
    val resolved: Boolean = false
)

@Dao
interface StudyDao {
    // ---- 课程 ----
    @Insert suspend fun insertCourse(c: StudyCourse): Long
    @Update suspend fun updateCourse(c: StudyCourse)
    @Query("DELETE FROM study_course WHERE id = :id") suspend fun deleteCourse(id: Long)
    @Query("SELECT * FROM study_course ORDER BY lastOpenAt DESC") suspend fun courses(): List<StudyCourse>
    @Query("SELECT * FROM study_course WHERE id = :id") suspend fun course(id: Long): StudyCourse?

    // ---- 讲义 ----
    @Insert suspend fun insertLecture(l: StudyLecture): Long
    @Update suspend fun updateLecture(l: StudyLecture)
    @Query("SELECT * FROM study_lecture WHERE courseId = :courseId ORDER BY id ASC") suspend fun lectures(courseId: Long): List<StudyLecture>
    @Query("SELECT * FROM study_lecture WHERE id = :id") suspend fun lecture(id: Long): StudyLecture?
    @Query("DELETE FROM study_lecture WHERE courseId = :courseId") suspend fun deleteLecturesOf(courseId: Long)

    // ---- 题目 ----
    @Insert suspend fun insertQuestions(list: List<StudyQuestion>)
    @Query("SELECT * FROM study_question WHERE lectureId = :lectureId ORDER BY id ASC") suspend fun questions(lectureId: Long): List<StudyQuestion>
    @Query("SELECT * FROM study_question WHERE id = :id") suspend fun question(id: Long): StudyQuestion?
    @Query("DELETE FROM study_question WHERE lectureId = :lectureId") suspend fun deleteQuestions(lectureId: Long)

    // ---- 记忆卡 ----
    @Insert suspend fun insertCards(list: List<StudyCard>)
    @Insert suspend fun insertCard(card: StudyCard): Long
    @Update suspend fun updateCard(card: StudyCard)
    @Query("SELECT * FROM study_card WHERE lectureId = :lectureId ORDER BY id ASC") suspend fun cardsOfLecture(lectureId: Long): List<StudyCard>
    @Query("SELECT * FROM study_card WHERE id = :id") suspend fun card(id: Long): StudyCard?
    @Query("SELECT * FROM study_card WHERE dueAt <= :now ORDER BY dueAt ASC LIMIT :limit") suspend fun dueCards(now: Long, limit: Int): List<StudyCard>
    @Query("SELECT COUNT(*) FROM study_card WHERE dueAt <= :now") suspend fun countDue(now: Long): Int
    @Query("SELECT COUNT(*) FROM study_card") suspend fun countCards(): Int
    @Query("DELETE FROM study_card WHERE id = :id") suspend fun deleteCard(id: Long)

    // ---- 错题 ----
    @Insert suspend fun insertWrong(w: StudyWrong)
    @Update suspend fun updateWrong(w: StudyWrong)
    @Query("SELECT * FROM study_wrong WHERE questionId = :qid AND resolved = 0 ORDER BY lastWrongAt DESC LIMIT 1") suspend fun openWrong(qid: Long): StudyWrong?
    @Query("SELECT * FROM study_wrong WHERE resolved = 0 ORDER BY lastWrongAt DESC") suspend fun wrongs(): List<StudyWrong>
    @Query("SELECT COUNT(*) FROM study_wrong WHERE resolved = 0") suspend fun countWrong(): Int

    // ---- 统计 ----
    @Query("SELECT COUNT(*) FROM study_lecture") suspend fun countLectures(): Int
}

@Database(
    entities = [StudyCourse::class, StudyLecture::class, StudyQuestion::class, StudyCard::class, StudyWrong::class],
    version = 1, exportSchema = false
)
abstract class StudyDb : RoomDatabase() {
    abstract fun dao(): StudyDao

    companion object {
        @Volatile private var inst: StudyDb? = null
        fun get(ctx: Context): StudyDb =
            inst ?: synchronized(this) {
                inst ?: Room.databaseBuilder(ctx.applicationContext, StudyDb::class.java, "study.db")
                    .fallbackToDestructiveMigration()
                    .build().also { inst = it }
            }
    }
}
