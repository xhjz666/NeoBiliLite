// ============================================================================
// NeoBiliLite v3.5.3 — BiliLearn 后台生成任务
// ----------------------------------------------------------------------------
// 生成任务不再绑定在页面协程上：离开学习页、返回播放器、切到后台都会继续跑；
// 任务状态通过 StateFlow 暴露给底栏、浮层和通知，进度实时可见。
// 正在跑的任务会把输入暂存到 filesDir/learn_jobs，进程被回收后下次启动自动续跑。
// ============================================================================
package com.bililite.learn

import android.content.Context
import android.os.Build
import com.bililite.ainotes.AiClient
import com.bililite.ainotes.AiNotesStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class LearnJobInfo(
    val id: String = UUID.randomUUID().toString(),
    val bvid: String,
    val cid: Long,
    val title: String,
    val subject: String,
    /** running / done / failed */
    val status: String = "running",
    val stage: String = "准备字幕…",
    val progress: Float = 0f,
    val error: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val running: Boolean get() = status == "running"
}

object LearnJobManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _jobs = MutableStateFlow<List<LearnJobInfo>>(emptyList())
    val jobs: StateFlow<List<LearnJobInfo>> = _jobs.asStateFlow()

    /** 最近完成 / 失败提示用，UI 看完可清除。 */
    private val _finished = MutableStateFlow<LearnJobInfo?>(null)
    val finished: StateFlow<LearnJobInfo?> = _finished.asStateFlow()

    private fun jobDir(ctx: Context): File =
        File(ctx.applicationContext.filesDir, "learn_jobs").apply { if (!exists()) mkdirs() }

    private fun jobFile(ctx: Context, bvid: String): File = File(jobDir(ctx), "$bvid.json")

    fun runningFor(bvid: String): LearnJobInfo? =
        _jobs.value.firstOrNull { it.bvid == bvid && it.running }

    fun start(
        ctx: Context,
        bvid: String,
        cid: Long,
        title: String,
        subject: String,
        transcript: String,
        resume: Boolean = false,
    ): Boolean {
        val app = ctx.applicationContext
        if (_jobs.value.any { it.bvid == bvid && it.running }) return false
        if (transcript.isBlank()) return false
        if (!resume) {
            val payload = JSONObject()
                .put("bvid", bvid)
                .put("cid", cid)
                .put("title", title)
                .put("subject", subject)
                .put("transcript", transcript)
            runCatching {
                val tmp = File(jobDir(app), "$bvid.json.tmp")
                tmp.writeText(payload.toString(), Charsets.UTF_8)
                tmp.renameTo(jobFile(app, bvid))
            }
        }
        val info = LearnJobInfo(
            bvid = bvid, cid = cid, title = title, subject = subject,
            stage = "准备生成…", progress = 0.02f,
        )
        _jobs.update { list -> list.filterNot { it.bvid == bvid } + info }
        _finished.value = null
        LearnGenService.start(app)
        scope.launch {
            runJob(app, info, transcript)
        }
        return true
    }

    private suspend fun runJob(app: Context, info: LearnJobInfo, transcript: String) {
        fun update(progress: Float? = null, stage: String? = null) {
            _jobs.update { list ->
                list.map { j ->
                    if (j.id == info.id) j.copy(
                        stage = stage ?: j.stage,
                        progress = progress ?: j.progress,
                        updatedAt = System.currentTimeMillis(),
                    ) else j
                }
            }
        }
        try {
            val store = AiNotesStore(app)
            val client = AiClient(store)
            val result = LearnGenerator.generateNote(
                client = client,
                bvid = info.bvid,
                cid = info.cid,
                title = info.title,
                subject = info.subject,
                transcript = transcript,
                onStage = { s -> update(stage = s) },
                onProgress = { p ->
                    val clamped = ((p * 100).toInt() / 100f).coerceIn(0.02f, 0.99f)
                    update(progress = clamped)
                },
            )
            LearnStore.save(app, result)
            LearnNoteBridge.publishToAiNotes(app, result)
            runCatching { jobFile(app, info.bvid).delete() }
            val done = info.copy(status = "done", progress = 1f, stage = "已生成，点击查看",
                updatedAt = System.currentTimeMillis())
            _finished.value = done
            _jobs.update { list ->
                // 保留一小会儿完成态，方便界面触发刷新；随后由 UI/服务清理
                list.map { if (it.id == info.id) done else it }
            }
            scheduleCleanup(app, info.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            runCatching { jobFile(app, info.bvid).delete() }
            val failed = info.copy(
                status = "failed",
                stage = "生成失败",
                error = e.message ?: "请重试",
                updatedAt = System.currentTimeMillis(),
            )
            _finished.value = failed
            _jobs.update { list -> list.map { if (it.id == info.id) failed else it } }
            scheduleCleanup(app, info.id)
        }
    }

    private fun scheduleCleanup(app: Context, id: String) {
        scope.launch {
            kotlinx.coroutines.delay(4000)
            _jobs.update { list -> list.filterNot { it.id == id && !it.running } }
        }
    }

    /** 进程被回收后，下次启动把中断的任务续跑起来（从头生成，结果仍会落库）。 */
    fun resumePending(ctx: Context) {
        val app = ctx.applicationContext
        val files = jobDir(app).listFiles()?.filter { it.name.endsWith(".json") } ?: return
        files.forEach { f ->
            runCatching {
                val o = JSONObject(f.readText(Charsets.UTF_8))
                val bvid = o.optString("bvid")
                val transcript = o.optString("transcript")
                if (bvid.isBlank() || transcript.isBlank()) {
                    f.delete()
                } else {
                    start(
                        app, bvid = bvid, cid = o.optLong("cid", 0L),
                        title = o.optString("title"), subject = o.optString("subject", "general"),
                        transcript = transcript, resume = true,
                    )
                }
            }.onFailure { f.delete() }
        }
    }

    fun clearFinished() { _finished.value = null }

    fun dismissFailed(ctx: Context, id: String) {
        _jobs.update { list -> list.filterNot { it.id == id && !it.running } }
        if (_jobs.value.none { it.running }) LearnGenService.stop(ctx.applicationContext)
    }
}
