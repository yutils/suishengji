package io.github.yutils.suishengji.core.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.util.UUID
import io.github.yutils.suishengji.core.i18n.L10n

class AppDatabase(context: Context) : SQLiteOpenHelper(context.applicationContext, "suishengji.db", null, 1) {

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS transcripts (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                scene TEXT NOT NULL DEFAULT 'general',
                language_code TEXT NOT NULL DEFAULT 'zh-Hans',
                audio_path TEXT,
                audio_exists INTEGER NOT NULL DEFAULT 0,
                duration_ms INTEGER NOT NULL DEFAULT 0,
                char_count INTEGER NOT NULL DEFAULT 0,
                word_count_en INTEGER NOT NULL DEFAULT 0,
                first_pass_text TEXT NOT NULL DEFAULT '',
                refined_text TEXT NOT NULL DEFAULT '',
                edited_text TEXT,
                active_version TEXT NOT NULL DEFAULT 'first',
                words_json TEXT NOT NULL DEFAULT '[]',
                first_words_json TEXT NOT NULL DEFAULT '[]',
                refined_words_json TEXT NOT NULL DEFAULT '[]',
                segments_json TEXT NOT NULL DEFAULT '[]',
                waveform_peaks TEXT NOT NULL DEFAULT '[]',
                context_json TEXT NOT NULL DEFAULT '{}',
                notes_summary TEXT NOT NULL DEFAULT '',
                tags TEXT NOT NULL DEFAULT '',
                refine_status TEXT NOT NULL DEFAULT 'NONE',
                rtf_speed REAL NOT NULL DEFAULT 0,
                refine_cost_ms INTEGER NOT NULL DEFAULT 0,
                is_starred INTEGER NOT NULL DEFAULT 0,
                is_pinned INTEGER NOT NULL DEFAULT 0,
                is_sample INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                deleted_at INTEGER
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_tr_del_created ON transcripts(deleted_at, created_at DESC)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_tr_star ON transcripts(is_starred, deleted_at)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_tr_scene ON transcripts(scene, deleted_at)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS lexicon_packs (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                is_builtin INTEGER NOT NULL DEFAULT 0,
                title_words TEXT NOT NULL DEFAULT '',
                caption_words TEXT NOT NULL DEFAULT '',
                description_text TEXT NOT NULL DEFAULT '',
                score REAL NOT NULL DEFAULT 1.5,
                is_enabled INTEGER NOT NULL DEFAULT 1,
                bound_scene TEXT NOT NULL DEFAULT '',
                updated_at INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS replace_rules (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                from_text TEXT NOT NULL,
                to_text TEXT NOT NULL,
                case_sensitive INTEGER NOT NULL DEFAULT 0,
                enabled INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v1 baseline; future migrations run incremental ALTER TABLE here.
    }
}

class SuiShengJiRepository(private val context: Context, private val dbHelper: AppDatabase) {

    private val appContext = context.applicationContext
    private val _revision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = _revision

    private fun notifyChanged() {
        _revision.value = _revision.value + 1
    }

    private fun TranscriptRecord.toValues(): ContentValues = ContentValues().apply {
        put("id", id)
        put("title", title)
        put("scene", scene)
        put("language_code", languageCode)
        put("audio_path", audioPath)
        put("audio_exists", if (audioExists) 1 else 0)
        put("duration_ms", durationMs)
        put("char_count", charCount)
        put("word_count_en", wordCountEn)
        put("first_pass_text", firstPassText)
        put("refined_text", refinedText)
        put("edited_text", editedText)
        put("active_version", activeVersion)
        put("words_json", wordsJson)
        put("first_words_json", firstWordsJson)
        put("refined_words_json", refinedWordsJson)
        put("segments_json", segmentsJson)
        put("waveform_peaks", waveformPeaks)
        put("context_json", contextJson)
        put("notes_summary", notesSummary)
        put("tags", tags)
        put("refine_status", refineStatus)
        put("rtf_speed", rtfSpeed)
        put("refine_cost_ms", refineCostMs)
        put("is_starred", if (isStarred) 1 else 0)
        put("is_pinned", if (isPinned) 1 else 0)
        put("is_sample", if (isSample) 1 else 0)
        put("created_at", createdAt)
        put("updated_at", updatedAt)
        if (deletedAt == null) putNull("deleted_at") else put("deleted_at", deletedAt)
    }

    private fun Cursor.toRecord(): TranscriptRecord = TranscriptRecord(
        id = getString(getColumnIndexOrThrow("id")),
        title = getString(getColumnIndexOrThrow("title")),
        scene = getString(getColumnIndexOrThrow("scene")),
        languageCode = getString(getColumnIndexOrThrow("language_code")),
        audioPath = getString(getColumnIndexOrThrow("audio_path")),
        audioExists = getInt(getColumnIndexOrThrow("audio_exists")) == 1,
        durationMs = getLong(getColumnIndexOrThrow("duration_ms")),
        charCount = getInt(getColumnIndexOrThrow("char_count")),
        wordCountEn = getInt(getColumnIndexOrThrow("word_count_en")),
        firstPassText = getString(getColumnIndexOrThrow("first_pass_text")) ?: "",
        refinedText = getString(getColumnIndexOrThrow("refined_text")) ?: "",
        editedText = getString(getColumnIndexOrThrow("edited_text")),
        activeVersion = getString(getColumnIndexOrThrow("active_version")) ?: "first",
        wordsJson = getString(getColumnIndexOrThrow("words_json")) ?: "[]",
        firstWordsJson = getString(getColumnIndexOrThrow("first_words_json")) ?: "[]",
        refinedWordsJson = getString(getColumnIndexOrThrow("refined_words_json")) ?: "[]",
        segmentsJson = getString(getColumnIndexOrThrow("segments_json")) ?: "[]",
        waveformPeaks = getString(getColumnIndexOrThrow("waveform_peaks")) ?: "[]",
        contextJson = getString(getColumnIndexOrThrow("context_json")) ?: "{}",
        notesSummary = getString(getColumnIndexOrThrow("notes_summary")) ?: "",
        tags = getString(getColumnIndexOrThrow("tags")) ?: "",
        refineStatus = getString(getColumnIndexOrThrow("refine_status")) ?: "NONE",
        rtfSpeed = getDouble(getColumnIndexOrThrow("rtf_speed")),
        refineCostMs = getLong(getColumnIndexOrThrow("refine_cost_ms")),
        isStarred = getInt(getColumnIndexOrThrow("is_starred")) == 1,
        isPinned = getInt(getColumnIndexOrThrow("is_pinned")) == 1,
        isSample = getInt(getColumnIndexOrThrow("is_sample")) == 1,
        createdAt = getLong(getColumnIndexOrThrow("created_at")),
        updatedAt = getLong(getColumnIndexOrThrow("updated_at")),
        deletedAt = if (isNull(getColumnIndexOrThrow("deleted_at"))) null else getLong(getColumnIndexOrThrow("deleted_at"))
    )

    suspend fun upsert(record: TranscriptRecord) = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.insertWithOnConflict(
            "transcripts", null, record.toValues(), SQLiteDatabase.CONFLICT_REPLACE
        )
        notifyChanged()
    }

    suspend fun updateFields(id: String, block: (TranscriptRecord) -> TranscriptRecord) {
        val current = getById(id) ?: return
        upsert(block(current).copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun getById(id: String): TranscriptRecord? = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.query(
            "transcripts", null, "id=?", arrayOf(id), null, null, null, "1"
        ).use { c -> if (c.moveToFirst()) c.toRecord() else null }
    }

    suspend fun query(
        search: String = "",
        filter: String = "all",
        sort: String = "created",
        trash: Boolean = false,
        limit: Int = 2000
    ): List<TranscriptRecord> = withContext(Dispatchers.IO) {
        val clauses = ArrayList<String>()
        val args = ArrayList<String>()
        clauses.add(if (trash) "deleted_at IS NOT NULL" else "deleted_at IS NULL")
        val q = search.trim()
        if (q.isNotEmpty()) {
            val like = "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
            clauses.add("(title LIKE ? ESCAPE '\\' OR first_pass_text LIKE ? ESCAPE '\\' OR refined_text LIKE ? ESCAPE '\\' OR edited_text LIKE ? ESCAPE '\\' OR tags LIKE ? ESCAPE '\\')")
            repeat(5) { args.add(like) }
        }
        when (filter) {
            "starred" -> clauses.add("is_starred=1")
            "meeting" -> clauses.add("scene='meeting'")
            "lecture" -> clauses.add("scene='lecture'")
            "interview" -> clauses.add("scene='interview'")
            "memo" -> clauses.add("scene IN ('general','memo')")
            "refined" -> clauses.add("refine_status='DONE'")
            "audio" -> clauses.add("audio_exists=1 AND audio_path IS NOT NULL")
        }
        val order = when (sort) {
            "updated" -> "updated_at DESC"
            "duration" -> "duration_ms DESC"
            "chars" -> "char_count DESC"
            else -> "is_pinned DESC, created_at DESC"
        }
        val list = ArrayList<TranscriptRecord>()
        dbHelper.readableDatabase.query(
            "transcripts", null, clauses.joinToString(" AND "), args.toTypedArray(), null, null,
            order, limit.toString()
        ).use { c -> while (c.moveToNext()) list.add(c.toRecord()) }
        list
    }

    suspend fun allActive(): List<TranscriptRecord> = query(limit = 10000)

    suspend fun softDelete(ids: Collection<String>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        val now = System.currentTimeMillis()
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            val cv = ContentValues().apply { put("deleted_at", now); put("updated_at", now) }
            for (id in ids) db.update("transcripts", cv, "id=?", arrayOf(id))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notifyChanged()
    }

    suspend fun restore(ids: Collection<String>) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val cv = ContentValues().apply { putNull("deleted_at"); put("updated_at", System.currentTimeMillis()) }
        for (id in ids) db.update("transcripts", cv, "id=?", arrayOf(id))
        notifyChanged()
    }

    private fun safeDeleteAudio(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val f = File(path)
            val internalRoot = appContext.filesDir.canonicalPath
            if (f.canonicalPath.startsWith(internalRoot + File.separator) && f.exists()) {
                f.delete()
            }
        }
    }

    suspend fun deleteForever(ids: Collection<String>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        val db = dbHelper.writableDatabase
        for (id in ids) {
            val r = getByIdBlocking(db, id)
            safeDeleteAudio(r?.audioPath)
            db.delete("transcripts", "id=?", arrayOf(id))
        }
        notifyChanged()
    }

    private fun getByIdBlocking(db: SQLiteDatabase, id: String): TranscriptRecord? {
        db.query("transcripts", null, "id=?", arrayOf(id), null, null, null, "1").use {
            return if (it.moveToFirst()) it.toRecord() else null
        }
    }

    suspend fun purgeExpiredTrash(retentionDays: Int = 30) = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - retentionDays * 24L * 3600 * 1000
        val ids = ArrayList<String>()
        dbHelper.readableDatabase.query(
            "transcripts", arrayOf("id"), "deleted_at IS NOT NULL AND deleted_at < ?",
            arrayOf(cutoff.toString()), null, null, null
        ).use { c -> while (c.moveToNext()) ids.add(c.getString(0)) }
        if (ids.isNotEmpty()) deleteForever(ids)
    }

    suspend fun batchUpdateTags(ids: Collection<String>, tags: String) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val cv = ContentValues().apply { put("tags", tags); put("updated_at", System.currentTimeMillis()) }
        for (id in ids) db.update("transcripts", cv, "id=?", arrayOf(id))
        notifyChanged()
    }

    // ---- Lexicon packs ----

    suspend fun listLexicons(): List<LexiconPack> = withContext(Dispatchers.IO) {
        val out = ArrayList<LexiconPack>()
        dbHelper.readableDatabase.query("lexicon_packs", null, null, null, null, null, "is_builtin DESC, updated_at DESC").use { c ->
            while (c.moveToNext()) {
                out.add(
                    LexiconPack(
                        id = c.getString(c.getColumnIndexOrThrow("id")),
                        name = c.getString(c.getColumnIndexOrThrow("name")),
                        isBuiltin = c.getInt(c.getColumnIndexOrThrow("is_builtin")) == 1,
                        titleWords = c.getString(c.getColumnIndexOrThrow("title_words")) ?: "",
                        captionWords = c.getString(c.getColumnIndexOrThrow("caption_words")) ?: "",
                        descriptionText = c.getString(c.getColumnIndexOrThrow("description_text")) ?: "",
                        score = c.getFloat(c.getColumnIndexOrThrow("score")),
                        isEnabled = c.getInt(c.getColumnIndexOrThrow("is_enabled")) == 1,
                        boundScene = c.getString(c.getColumnIndexOrThrow("bound_scene")) ?: ""
                    )
                )
            }
        }
        out
    }

    suspend fun saveLexicon(pack: LexiconPack) = withContext(Dispatchers.IO) {
        val cv = ContentValues().apply {
            put("id", pack.id)
            put("name", pack.name)
            put("is_builtin", if (pack.isBuiltin) 1 else 0)
            put("title_words", pack.titleWords)
            put("caption_words", pack.captionWords)
            put("description_text", pack.descriptionText)
            put("score", pack.score)
            put("is_enabled", if (pack.isEnabled) 1 else 0)
            put("bound_scene", pack.boundScene)
            put("updated_at", System.currentTimeMillis())
        }
        dbHelper.writableDatabase.insertWithOnConflict("lexicon_packs", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        notifyChanged()
    }

    suspend fun deleteLexicon(id: String) = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.delete("lexicon_packs", "id=? AND is_builtin=0", arrayOf(id))
        notifyChanged()
    }

    suspend fun seedDefaultsIfNeeded() = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        var count = 0
        db.rawQuery("SELECT COUNT(*) FROM lexicon_packs", null).use { c -> if (c.moveToFirst()) count = c.getInt(0) }
        if (count == 0) {
            val now = System.currentTimeMillis()
            val defaults = listOf(
                LexiconPack("builtin_office", "职场通用会议", true, "OKR KPI ROI 里程碑 复盘 对齐 闭环 排期", "项目管理 季度目标 会议纪要", "这是一场公司内部业务复盘与计划会议，包含目标拆解、资源协调与风险跟进。", 1.5f, false, "meeting"),
                LexiconPack("builtin_tech", "互联网产品研发", true, "PRD 原型 灰度 埋点 联调 回归 热修复 随声记 TinyASR Zipformer", "需求评审 版本迭代 A/B测试", "这是一场软件产品研发团队的需求评审与技术联调会议。", 1.6f, false, ""),
                LexiconPack("builtin_academic", "学术课堂与论文", true, "文献综述 方法论 假设检验 显著性 样本量 实验组 对照组", "研究设计 实验结果 参考文献", "这是一段学术讲座或研究生组会录音，包含研究方法、实验设计与文献讨论。", 1.4f, false, "lecture"),
                LexiconPack("builtin_creator", "自媒体口播创作", true, "完播率 转化率 选题 脚本 分镜 钩子 切片 投流", "短视频 口播稿 内容创作", "这是一段短视频脚本口播或内容复盘，语气自然口语化。", 1.4f, false, "")
            )
            for (p in defaults) {
                val cv = ContentValues().apply {
                    put("id", p.id); put("name", p.name); put("is_builtin", 1)
                    put("title_words", p.titleWords); put("caption_words", p.captionWords)
                    put("description_text", p.descriptionText); put("score", p.score)
                    put("is_enabled", 0); put("bound_scene", p.boundScene); put("updated_at", now)
                }
                db.insertWithOnConflict("lexicon_packs", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
            }
        }
        // Never seed demo/sample records. Also purge legacy seeded samples from older builds.
        db.delete("transcripts", "is_sample=1", null)
        notifyChanged()
    }


    // ---- Replace rules ----

    suspend fun listReplaceRules(): List<ReplaceRule> = withContext(Dispatchers.IO) {
        val out = ArrayList<ReplaceRule>()
        dbHelper.readableDatabase.query("replace_rules", null, null, null, null, null, "id DESC").use { c ->
            while (c.moveToNext()) {
                out.add(
                    ReplaceRule(
                        id = c.getLong(0),
                        fromText = c.getString(1),
                        toText = c.getString(2),
                        caseSensitive = c.getInt(3) == 1,
                        enabled = c.getInt(4) == 1
                    )
                )
            }
        }
        out
    }

    suspend fun saveReplaceRule(rule: ReplaceRule) = withContext(Dispatchers.IO) {
        val cv = ContentValues().apply {
            if (rule.id > 0) put("id", rule.id)
            put("from_text", rule.fromText)
            put("to_text", rule.toText)
            put("case_sensitive", if (rule.caseSensitive) 1 else 0)
            put("enabled", if (rule.enabled) 1 else 0)
        }
        dbHelper.writableDatabase.insertWithOnConflict("replace_rules", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        notifyChanged()
    }

    suspend fun deleteReplaceRule(id: Long) = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.delete("replace_rules", "id=?", arrayOf(id.toString()))
        notifyChanged()
    }

    suspend fun applyEnabledRules(text: String): Pair<String, Int> {
        val rules = listReplaceRules().filter { it.enabled && it.fromText.length >= 2 }
        var cur = text
        var total = 0
        for (r in rules) {
            val count = countOccurrences(cur, r.fromText, r.caseSensitive)
            if (count > 0) {
                cur = cur.replace(r.fromText, r.toText, ignoreCase = !r.caseSensitive)
                total += count
            }
        }
        return Pair(cur, total)
    }

    private fun countOccurrences(source: String, needle: String, caseSensitive: Boolean): Int {
        if (needle.isEmpty()) return 0
        var idx = 0
        var count = 0
        while (idx < source.length) {
            val found = source.indexOf(needle, idx, ignoreCase = !caseSensitive)
            if (found < 0) break
            count++
            idx = found + needle.length
        }
        return count
    }
}
