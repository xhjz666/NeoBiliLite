// ============================================================================
// BiliLite — Android 数据层骨架
// 纯本地 Room: UP主/视频/观看记录/队列。专注密码用 keystore(生产)或本地(骨架)。
// 真实 B 站登录/API 需另行接入(见 README),这里只定义本地持久结构。
// ============================================================================
package com.bililite.data

import androidx.room.*
import androidx.room.migration.Migration

@Entity(tableName = "upmain")
data class Up(
    @PrimaryKey val id: String,      // B站 mid
    val name: String,
    val fans: Long = 0,              // 搜索时显示,防选错
    val face: String = "",           // UP 头像 url
    val tags: List<String> = emptyList(), // 自定义分类标签
    val grp: String = "",            // UP 分组(如"数学"/"英语"),用于首页快速筛选
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "video")
data class Video(
    @PrimaryKey val id: Long,        // B站 aid(稳定唯一)
    val bvid: String = "",
    val cid: Long = 0,
    val upId: String,
    val title: String,
    val durationSec: Int,
    val pages: Int = 1,
    val series: String = "",         // 分P系列名(空=单P)
    val pic: String = "",            // 封面图 url
    val playCount: Long = 0,         // 播放量(用于排序)
    val pubdate: Long = 0,           // 发布时间(Unix 秒)
    val favorite: Boolean = false,   // 是否收藏
    val favCategory: String = "",    // 本地收藏分类(空=未分类)
    val tags: List<String> = emptyList()
)

@Entity(tableName = "watch")
data class Watch(
    @PrimaryKey val videoId: Long,
    val cid: Long = 0,               // 分P标识(0=单P或P1)
    val mode: String = "deep",       // quick / deep
    var progress: Int = 0,           // 0-100
    var summary: String = "",        // 精读总结
    var learned: Boolean = false,    // 已完成
    val startedAt: Long = System.currentTimeMillis(),
    var secs: Long = 0,               // 断点续播位置（秒），不是观看时长
    var hidden: Boolean = false,      // v2.6.0: 用户手动从「继续学习」里移除
    // v3.5.1: 真实累计观看时长与最近观看时间。
    // 旧的报告把 secs（断点位置）当观看时长求和，数字完全失真；这里改为累计实际播放秒数。
    var watchedSecs: Long = 0,
    var lastWatchedAt: Long = 0L
)

@Entity(tableName = "queue_item")
data class QueueItem(
    @PrimaryKey val videoId: Long,
    val status: String = "todo",     // todo / done
    val addedAt: Long = System.currentTimeMillis()
)

/**
 * v2.8.0: 视频截图。
 * 播放器内一键截图，既落一份到系统相册（MediaStore），也在本地 DB 留档：
 * 按 (bvid, cid) 归组到视频，timeSec 记录截图时刻，可点击跳回该进度继续观看。
 */
@Entity(tableName = "screenshot")
data class Screenshot(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bvid: String,                // 视频 bvid
    val videoTitle: String,          // 视频标题（列表分组展示用）
    val cid: Long = 0,               // 分P cid(0=单P)
    val pageIndex: Int = 0,          // 分P序号(0 起)
    val pageTitle: String = "",      // 分P标题
    val timeSec: Long = 0,           // 截图时刻(秒)
    val filePath: String,            // 本地图片路径（app 私有目录，相册里另有一份）
    val albumSaved: Boolean = false, // 是否已写入系统相册
    val width: Int = 0,
    val height: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

/** 视频书签(三击/按钮打点) */
@Entity(tableName = "bookmark")
data class Bookmark(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bvid: String,                // 视频 bvid
    val videoTitle: String,          // 视频标题
    val cid: Long = 0,               // 分P cid(0=单P)
    val pageIndex: Int = 0,          // 分P序号(0 起)
    val pageTitle: String = "",      // 分P标题
    val timeSec: Long = 0,           // 时间点(秒)
    val note: String = "",           // 备注(可重命名)
    val createdAt: Long = System.currentTimeMillis()
)

// 专注密码(6位): 生产应存 Android Keystore / 单向 hash
object FocusLock {
    // v1.2.0 fix: 去掉可碰撞的 hashCode，改 SHA-256 加盐
    fun hash(pin: String): String {
        val d = java.security.MessageDigest.getInstance("SHA-256")
            .digest(("neobili_focus:" + pin).toByteArray(Charsets.UTF_8))
        return d.joinToString("") { "%02x".format(it) }
    }
    fun verify(stored: String, pin: String): Boolean = stored == hash(pin)
}


class Converters {
    @TypeConverter
    fun fromList(v: List<String>?): String =
        if (v.isNullOrEmpty()) "" else org.json.JSONArray(v).toString()

    @TypeConverter
    fun toList(v: String): List<String> {
        if (v.isBlank()) return emptyList()
        val a = org.json.JSONArray(v)
        return (0 until a.length()).map { a.getString(it) }
    }
}


@TypeConverters(Converters::class)
@Database(
    entities = [Up::class, Video::class, Watch::class, QueueItem::class, Bookmark::class, Screenshot::class], version = 12, exportSchema = false)
abstract class BiliDb : RoomDatabase() {
    abstract fun upDao(): UpDao
    abstract fun videoDao(): VideoDao
    abstract fun watchDao(): WatchDao
    abstract fun queueDao(): QueueDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun screenshotDao(): ScreenshotDao

    companion object {
        @Volatile private var I: BiliDb? = null
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `bookmark` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `bvid` TEXT NOT NULL,
                        `videoTitle` TEXT NOT NULL,
                        `cid` INTEGER NOT NULL DEFAULT 0,
                        `pageIndex` INTEGER NOT NULL DEFAULT 0,
                        `pageTitle` TEXT NOT NULL DEFAULT '',
                        `timeSec` INTEGER NOT NULL DEFAULT 0,
                        `note` TEXT NOT NULL DEFAULT '',
                        `createdAt` INTEGER NOT NULL
                    )
                """.trimIndent())
            }
        }
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `watch` ADD COLUMN `cid` INTEGER NOT NULL DEFAULT 0")
            }
        }
        // v9: 收藏分类 + UP 分组
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `video` ADD COLUMN `favCategory` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `upmain` ADD COLUMN `grp` TEXT NOT NULL DEFAULT ''")
            }
        }
        // v10(v2.6.0): 「继续学习」支持手动移除——隐藏标记与「已学完」分离，
        // 避免用户只是不想再看到这条，却被算进已完成统计。
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `watch` ADD COLUMN `hidden` INTEGER NOT NULL DEFAULT 0")
            }
        }
        // v11(v2.8.0): 视频截图——播放器一键截图、按视频分组、可跳回原进度
        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `screenshot` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `bvid` TEXT NOT NULL,
                        `videoTitle` TEXT NOT NULL,
                        `cid` INTEGER NOT NULL DEFAULT 0,
                        `pageIndex` INTEGER NOT NULL DEFAULT 0,
                        `pageTitle` TEXT NOT NULL DEFAULT '',
                        `timeSec` INTEGER NOT NULL DEFAULT 0,
                        `filePath` TEXT NOT NULL,
                        `albumSaved` INTEGER NOT NULL DEFAULT 0,
                        `width` INTEGER NOT NULL DEFAULT 0,
                        `height` INTEGER NOT NULL DEFAULT 0,
                        `createdAt` INTEGER NOT NULL
                    )
                """.trimIndent())
            }
        }
        // v12(v3.5.1): 真实观看时长统计——累计观看秒数 + 最近观看时间。
        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `watch` ADD COLUMN `watchedSecs` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `watch` ADD COLUMN `lastWatchedAt` INTEGER NOT NULL DEFAULT 0")
            }
        }
        // v1.2.0 fix: 去掉 fallbackToDestructiveMigration（会在版本不匹配时清空订阅/历史/笔记）。
        // 补齐 1→6 的幂等建表迁移；后续版本已有 6→7/7→8/8→9，形成完整非破坏性迁移链。
        private val MIGRATION_1_6 = object : Migration(1, 6) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `upmain` (`id` TEXT NOT NULL PRIMARY KEY, `name` TEXT NOT NULL, `fans` INTEGER NOT NULL DEFAULT 0, `face` TEXT NOT NULL DEFAULT '', `tags` TEXT NOT NULL DEFAULT '', `addedAt` INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `video` (`id` INTEGER NOT NULL PRIMARY KEY, `bvid` TEXT NOT NULL DEFAULT '', `cid` INTEGER NOT NULL DEFAULT 0, `upId` TEXT NOT NULL, `title` TEXT NOT NULL, `durationSec` INTEGER NOT NULL, `pages` INTEGER NOT NULL DEFAULT 1, `series` TEXT NOT NULL DEFAULT '', `pic` TEXT NOT NULL DEFAULT '', `playCount` INTEGER NOT NULL DEFAULT 0, `pubdate` INTEGER NOT NULL DEFAULT 0, `favorite` INTEGER NOT NULL DEFAULT 0, `tags` TEXT NOT NULL DEFAULT '')")
                db.execSQL("CREATE TABLE IF NOT EXISTS `watch` (`videoId` INTEGER NOT NULL PRIMARY KEY, `mode` TEXT NOT NULL DEFAULT 'deep', `progress` INTEGER NOT NULL DEFAULT 0, `summary` TEXT NOT NULL DEFAULT '', `learned` INTEGER NOT NULL DEFAULT 0, `startedAt` INTEGER NOT NULL, `secs` INTEGER NOT NULL DEFAULT 0)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `queue_item` (`videoId` INTEGER NOT NULL PRIMARY KEY, `status` TEXT NOT NULL DEFAULT 'todo', `addedAt` INTEGER NOT NULL)")
            }
        }
        fun get(c: android.content.Context): BiliDb = I ?: synchronized(this) {
            I ?: Room.databaseBuilder(c.applicationContext, BiliDb::class.java, "bililite.db")
                .addMigrations(MIGRATION_1_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10,
                    MIGRATION_10_11, MIGRATION_11_12)
                .build().also { I = it }
        }
    }
}

@Dao interface UpDao {
    @Query("SELECT * FROM upmain") suspend fun all(): List<Up>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(u: Up)
    @Query("DELETE FROM upmain WHERE id=:id") suspend fun delete(id: String)
}
@Dao interface VideoDao {
    @Query("SELECT * FROM video WHERE upId IN (:ups)") suspend fun byUps(ups: List<String>): List<Video>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertAll(v: List<Video>)
    @Query("DELETE FROM video WHERE upId=:upId") suspend fun deleteByUp(upId: String)
    @Query("UPDATE video SET favorite=:fav WHERE id=:id") suspend fun setFavorite(id: Long, fav: Boolean)
    @Query("UPDATE video SET favCategory=:cat WHERE id=:id") suspend fun setFavCategory(id: Long, cat: String)
    @Query("SELECT * FROM video WHERE favorite=1 ORDER BY id DESC") suspend fun favorites(): List<Video>
    @Query("SELECT id FROM video WHERE favorite=1") suspend fun favoriteIds(): List<Long>
}
@Dao interface WatchDao {
    @Query("SELECT * FROM watch WHERE videoId=:id") suspend fun get(id: Long): Watch?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(w: Watch)
    @Query("SELECT * FROM watch") suspend fun all(): List<Watch>
    @Query("SELECT * FROM watch ORDER BY startedAt DESC") suspend fun history(): List<Watch>
    @Query("DELETE FROM watch") suspend fun clear()
    @Query("SELECT videoId FROM watch WHERE learned=1") suspend fun learnedIds(): List<Long>
}
@Dao interface QueueDao {
    @Query("SELECT * FROM queue_item ORDER BY addedAt") suspend fun all(): List<QueueItem>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(q: QueueItem)
    @Query("DELETE FROM queue_item WHERE videoId=:id") suspend fun delete(id: Long)
}
@Dao interface BookmarkDao {
    @Query("SELECT * FROM bookmark ORDER BY createdAt DESC") suspend fun all(): List<Bookmark>
    @Query("SELECT * FROM bookmark WHERE bvid=:bvid ORDER BY timeSec ASC") suspend fun byBvid(bvid: String): List<Bookmark>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(b: Bookmark)
    @Query("UPDATE bookmark SET note=:note WHERE id=:id") suspend fun rename(id: Long, note: String)
    @Query("DELETE FROM bookmark WHERE id=:id") suspend fun delete(id: Long)
}
@Dao interface ScreenshotDao {
    @Query("SELECT * FROM screenshot ORDER BY createdAt DESC") suspend fun all(): List<Screenshot>
    @Query("SELECT * FROM screenshot WHERE bvid=:bvid ORDER BY timeSec ASC") suspend fun byBvid(bvid: String): List<Screenshot>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(s: Screenshot): Long
    @Query("SELECT COUNT(*) FROM screenshot") suspend fun count(): Int
    @Query("DELETE FROM screenshot WHERE id=:id") suspend fun delete(id: Long)
    @Query("UPDATE screenshot SET albumSaved=1 WHERE id=:id") suspend fun markAlbum(id: Long)
}
