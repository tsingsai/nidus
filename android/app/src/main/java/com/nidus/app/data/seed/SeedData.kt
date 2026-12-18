package com.nidus.app.data.seed

import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID
import kotlin.random.Random
import com.nidus.app.data.edit.EditEntity
import com.nidus.app.data.memorial.MemorialDao
import com.nidus.app.data.memorial.MemorialEntity
import com.nidus.app.data.db.NidusDatabase
import com.nidus.app.data.note.NoteDao
import com.nidus.app.data.note.NoteEntity
import com.nidus.app.data.todo.TodoDao
import com.nidus.app.data.todo.TodoEntity
import com.nidus.app.data.announce.AnnounceSeenEntity

/**
 * 开发期用的测试数据。
 *
 * **只在库里一条记事都没有时**才填,填完就再也不会动。
 * 正式发布前应当删掉这个文件和它的调用处。
 *
 * 目的:让月视图、年视图、编辑记录弹窗都有东西可点,
 * 不然破坏性迁移清空之后,历史视图全是空白,没法验证。
 */
object SeedData {

    private val TEMPLATES = listOf(
        "今天去了超市,买了牛奶和面包。",
        "下午改了三版方案,还是第一版最顺眼。",
        "和老王聊了半小时,他说这个方向可以试试。",
        "睡了八个小时,起来还是困。",
        "把桌子收拾了一遍,心情好了点。",
        "记一下:周日前要把报告写完。",
        "下雨,没出门,看了一下午书。",
        "试了新的咖啡馆,比楼下那家安静。",
    )

    /** 造多少个月的、从哪个月开始。 */
    private val START_MONTH = YearMonth.of(2025, 1)

    /** 备份验证用的数据版本。变了就重新生成。 */
    private const val PREFS = "nidus_prefs"
    private const val FLAG = "seed_backup_v1"

    private suspend fun seedIfEmpty(db: NidusDatabase) {
        val dao = db.noteDao()
        val now = LocalDateTime.now()

        if (dao.count() == 0) {
            seedNotes(dao, now)
            // 长文本只在首次造数据时补 —— 它属于"记事",不该单独判断
            seedLongNotes(dao, now)
        }
        val todoDao = db.todoDao()
        if (todoDao.count() == 0) {
            seedTodos(dao, todoDao, now)
        }
        val memorialDao = db.memorialDao()
        if (memorialDao.count() == 0) {
            seedMemorials(memorialDao, now)
        }
        // 回收站里要有东西可看:把几条记事移进去(只在回收站为空时补一次)
        if (dao.allTrashNotes().isEmpty()) {
            seedTrash(dao, now)
        }
    }

    /**
     * 备份验证专用:一次性把覆盖全部检查项的数据造出来。
     *
     * 与 [seedIfEmpty] 不同:**它会先清空全部数据**,然后重写。
     * 由 SharedPreferences 里的一个标记控制,只在标记不在时跑一次 ——
     * 恢复备份之后重启 App 不会再被它覆盖。
     */
    /** 检查 + 置标记要原子,所以用一把锁。 */
    private val seedLock = Any()

    suspend fun seedForBackupTest(db: NidusDatabase, context: android.content.Context) {
        val prefs = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)

        // **先占位,再灌数据**:检查与置标记在同一个锁里、并用 commit 同步落盘。
        // 之前是先灌完再 apply(),若是并发/快速重进(例如连按两次 Run),
        // 两次都会看到"还没标记",各灌一份 → 数据双份。
        val first = synchronized(seedLock) {
            if (prefs.getBoolean(FLAG, false)) {
                false
            } else {
                prefs.edit().putBoolean(FLAG, true).commit()
                true
            }
        }
        if (!first) return

        val dao = db.noteDao()
        val now = LocalDateTime.now()

        // 先清空,不保留旧数据
        dao.clearNotes()
        dao.clearAllEdits()
        dao.clearTodos()
        dao.clearMemorials()
        dao.clearAnnounceSeen()

        seedNotes(dao, now)
        seedLongNotes(dao, now)
        seedTrash(dao, now)
        seedTodos(dao, db.todoDao(), now)
        seedMemorials(db.memorialDao(), now)
        seedExtras(db, now)
    }

    /**
     * 原有数据没覆盖到的、备份清单里要验的几样:
     *   归档的待办、回收站里的待办、有第二版的纪念、回收站里的纪念、
     *   公告的"弹过"标记
     */
    private suspend fun seedExtras(db: NidusDatabase, now: LocalDateTime) {
        val zone = ZoneId.systemDefault()
        val todoDao = db.todoDao()
        val memorialDao = db.memorialDao()
        val noteDao = db.noteDao()

        // ---- 归档的待办(两条:一条有日期,一条没有) ----
        val archivedAt = now.minusDays(2).toMillis(zone)
        listOf(
            Triple("已归档的待办 A", now.plusDays(3).toMillis(zone), true),
            Triple("已归档的待办 B", 0L, true),
        ).forEach { (text, dueMillis, done) ->
            val id = UUID.randomUUID().toString()
            val createdAt = now.minusDays(5).toMillis(zone)
            todoDao.upsert(
                TodoEntity(
                    id = id,
                    noteId = null,
                    text = text,
                    due = dueMillis,
                    done = done,
                    archivedAt = archivedAt,
                    deletedAt = 0,
                    createdAt = createdAt,
                    savedAt = archivedAt,
                )
            )
            todoDao.insertEdit(
                EditEntity(
                    id = UUID.randomUUID().toString(),
                    ownerType = EditEntity.TODO,
                    ownerId = id,
                    content = text,
                    due = dueMillis,
                    done = done,
                    startedAt = createdAt,
                    savedAt = archivedAt,
                )
            )
        }

        // ---- 回收站里的待办 ----
        run {
            val id = UUID.randomUUID().toString()
            val createdAt = now.minusDays(3).toMillis(zone)
            val deletedAt = now.minusHours(2).toMillis(zone)
            todoDao.upsert(
                TodoEntity(
                    id = id,
                    noteId = noteDao.allNotes().firstOrNull()?.id,
                    text = "回收站里的待办",
                    due = now.plusDays(2).toMillis(zone),
                    done = false,
                    archivedAt = 0,
                    deletedAt = deletedAt,
                    createdAt = createdAt,
                    savedAt = createdAt,
                )
            )
            todoDao.insertEdit(
                EditEntity(
                    id = UUID.randomUUID().toString(),
                    ownerType = EditEntity.TODO,
                    ownerId = id,
                    content = "回收站里的待办",
                    due = now.plusDays(2).toMillis(zone),
                    done = false,
                    startedAt = createdAt,
                    savedAt = createdAt,
                )
            )
        }

        // ---- 纪念:挑一条再造第二版;再造一条进回收站 ----
        val memorials = noteDao.allMemorialsForBackup()
        if (memorials.isNotEmpty()) {
            val m = memorials.first()
            val later = now.minusDays(1).toMillis(zone)
            val edited = m.copy(content = m.content + "(改1)", savedAt = later)
            memorialDao.edit(
                edited,
                EditEntity(
                    id = UUID.randomUUID().toString(),
                    ownerType = EditEntity.MEMORIAL,
                    ownerId = m.id,
                    content = edited.content,
                    startedAt = later,
                    savedAt = later,
                ),
            )
        }
        run {
            val id = UUID.randomUUID().toString()
            val createdAt = now.minusDays(30).toMillis(zone)
            val deletedAt = now.minusHours(1).toMillis(zone)
            memorialDao.create(
                memorial = MemorialEntity(
                    id = id,
                    month = 6,
                    day = 18,
                    year = now.year,
                    startYear = now.year,
                    content = "回收站里的纪念",
                    deletedAt = deletedAt,
                    createdAt = createdAt,
                    savedAt = createdAt,
                ),
                firstEdit = EditEntity(
                    id = UUID.randomUUID().toString(),
                    ownerType = EditEntity.MEMORIAL,
                    ownerId = id,
                    content = "回收站里的纪念",
                    startedAt = createdAt,
                    savedAt = createdAt,
                ),
            )
        }

        // ---- 公告的"弹过"标记:挑一条 3~6 天内到期的待办与一条纪念 ----
        val seenDao = db.announceSeenDao()
        val dueTodo = noteDao.allTodosForBackup().firstOrNull {
            it.deletedAt == 0L && !it.done && it.due > now.toMillis(zone) &&
                it.due < now.plusDays(7).toMillis(zone)
        }
        dueTodo?.let {
            seenDao.markSeen(
                AnnounceSeenEntity(
                    key = "todo:${it.id}:7",
                    seenAt = now.toMillis(zone),
                )
            )
        }
        memorials.firstOrNull()?.let { m ->
            seenDao.markSeen(
                AnnounceSeenEntity(
                    key = "memorial:${m.id}:7",
                    seenAt = now.toMillis(zone),
                )
            )
        }
    }

    /**
     * 把已经造好的几条记事移进回收站,让回收站页有内容可看。
     *
     * 挑不同日期的几条,这样"年 / 月 / 日 / 时"四档分段都能验到。
     */
    private suspend fun seedTrash(dao: NoteDao, now: LocalDateTime) {
        val zone = ZoneId.systemDefault()
        // 挑最近的三条,删掉时间错开一小时 —— 让回收站的分段有层次
        val candidates = dao.allNotes().takeLast(3)
        val base = now.minusHours(6).toMillis(zone)
        candidates.forEachIndexed { index, note ->
            dao.markDeleted(note.id, base + index * 3600_000L)
        }
    }

    /**
     * 造几条**长文本**记事 —— 用来验正面的折叠与展开。
     *
     * 短的、两行的、明显超两行的各一条;正文里刻意带换行和长句。
     */
    private suspend fun seedLongNotes(dao: NoteDao, now: LocalDateTime) {
        val zone = ZoneId.systemDefault()
        LONG_TEXTS.forEachIndexed { index, text ->
            val at = now.minusDays(index.toLong() + 1).withHour(10).withMinute(30).withSecond(15)
            val id = UUID.randomUUID().toString()
            val millis = at.toMillis(zone)
            dao.upsert(
                NoteEntity(
                    id = id,
                    content = text,
                    createdAt = millis,
                    savedAt = millis + 90_000,
                    editCount = 0,
                    activeSeconds = 90,
                )
            )
            dao.insertEdit(
                EditEntity(
                    id = UUID.randomUUID().toString(),
                    ownerType = EditEntity.NOTE,
                    ownerId = id,
                    content = text,
                    startedAt = millis,
                    savedAt = millis + 90_000,
                )
            )
        }
    }

    private val LONG_TEXTS = listOf(
        "把今天这一整段都记下来。早上去医院取报告,排队的人比上次多,等了快四十分钟。抽血的护士说结果要下午才出,就先回家了。路上买了个煎饼,加了两个蛋,老板问要不要辣,我说不要。中午睡不着,起来把书架理了一遍,翻出去年买的那本一直没看的书。",
        "下午三点收到短信说报告出来了,一切正常。松了口气,但也有点空落落的 —— 紧张了一周,忽然没事了,反倒不知道接下来该干什么。",
        "一句话。",
    )

    /** 造几个纪念:覆盖"有周年""刚设的第 0 年""同一天不同年"这几种情况。 */
    private suspend fun seedMemorials(dao: MemorialDao, now: LocalDateTime) {
        val zone = ZoneId.systemDefault()
        val thisYear = now.year

        MEMORIAL_SEEDS.forEach { seed ->
            val id = UUID.randomUUID().toString()
            val createdAt = now.minusDays(seed.ageDays).toMillis(zone)
            val content = seed.content

            dao.create(
                memorial = MemorialEntity(
                    id = id,
                    month = seed.month,
                    day = seed.day,
                    // 先造今年这一条;同一天的旧年份的之后另说
                    year = thisYear + seed.yearOffset,
                    startYear = thisYear - seed.yearsAgo,
                    content = content,
                    createdAt = createdAt,
                    savedAt = createdAt,
                ),
                firstEdit = EditEntity(
                    id = UUID.randomUUID().toString(),
                    ownerType = EditEntity.MEMORIAL,
                    ownerId = id,
                    content = content,
                    startedAt = createdAt,
                    savedAt = createdAt,
                ),
            )
        }
    }

    private data class MemorialSeed(
        val month: Int,
        val day: Int,
        /** 从几年前的这一年算起(0 = 今年设的,第 0 年)。 */
        val yearsAgo: Int,
        val ageDays: Long,
        val content: String,
        /** 属于哪一年的那一次,相对今年。0 = 今年,-1 = 去年。 */
        val yearOffset: Int = 0,
    )

    private val MEMORIAL_SEEDS = listOf(
        MemorialSeed(1, 1, 3, 800, "元旦。每年这一天把去年的本子收起来，换新的。"),
        MemorialSeed(2, 14, 6, 1200, "第一次一起吃饭。那天下雪，店里暖气很足。"),
        MemorialSeed(5, 20, 30, 2000, "妈妈的生日。她总是说不用过，但每次都记得我打过电话没有。"),
        MemorialSeed(8, 2, 0, 10, "搬进这间屋子。窗朝西，傍晚有太阳。"),
        MemorialSeed(10, 1, 1, 300, "国庆。街上挂旗子，人多。"),
        MemorialSeed(12, 25, 4, 900, "圣诞。去年在楼下那家店买了个小蛋糕。"),
        MemorialSeed(12, 31, 12, 3000, "年末。把这一年的记事从头翻一遍。"),
        // 同一天、不同年份的两条:用来验"这一天有几条"和累积
        MemorialSeed(12, 10, 2, 700, "去年的今天,第一次去那家面馆。", yearOffset = 0),
        MemorialSeed(12, 10, 3, 380, "前年的今天,还在旧房子那边。", yearOffset = -1),
    )

    private suspend fun seedNotes(dao: NoteDao, now: LocalDateTime) {
        val random = Random(20261111) // 固定种子,每次造出来的一样,方便对照
        val zone = ZoneId.systemDefault()

        var index = 1
        var month = START_MONTH
        val lastMonth = YearMonth.from(now)

        while (!month.isAfter(lastMonth)) {
            val daysInMonth = month.lengthOfMonth()
            val wantedDays = random.nextInt(8, 16)
            val days = (1..daysInMonth)
                .shuffled(random)
                .take(minOf(wantedDays, daysInMonth))
                .sorted()

            for (day in days) {
                val perDay = random.nextInt(1, 5)
                repeat(perDay) {
                    val createdAt = LocalDateTime.of(
                        month.atDay(day),
                        LocalTime.of(
                            random.nextInt(7, 23),
                            random.nextInt(0, 60),
                            random.nextInt(0, 60),
                        ),
                    )
                    // 不造未来的时间
                    if (createdAt.isAfter(now)) return@repeat

                    insertOne(dao, random, zone, createdAt, index)
                    index++
                }
            }
            month = month.plusMonths(1)
        }
    }

    private suspend fun insertOne(
        dao: NoteDao,
        random: Random,
        zone: ZoneId,
        createdAt: LocalDateTime,
        index: Int,
    ) {
        val noteId = UUID.randomUUID().toString()
        val editCount = random.nextInt(0, 4)

        var content = "测试 #$index " + TEMPLATES[random.nextInt(TEMPLATES.size)]
        var started = createdAt
        var savedAt = createdAt.plusSeconds(random.nextLong(20, 900))
        // 每一版的用时累加,和正式保存时算的是同一件事
        var activeSeconds = Duration.between(createdAt, savedAt).seconds

        // 第一版:最初写下的那一次
        dao.insertEdit(
            EditEntity(
                id = UUID.randomUUID().toString(),
                ownerType = EditEntity.NOTE,
                ownerId = noteId,
                content = content,
                startedAt = started.toMillis(zone),
                savedAt = savedAt.toMillis(zone),
            )
        )

        // 之后每次编辑,追加一版
        repeat(editCount) { i ->
            started = savedAt.plusSeconds(random.nextLong(120, 7200))
            savedAt = started.plusSeconds(random.nextLong(20, 600))
            activeSeconds += Duration.between(started, savedAt).seconds
            content += "(改${i + 1})"
            dao.insertEdit(
                EditEntity(
                    id = UUID.randomUUID().toString(),
                    ownerType = EditEntity.NOTE,
                    ownerId = noteId,
                    content = content,
                    startedAt = started.toMillis(zone),
                    savedAt = savedAt.toMillis(zone),
                )
            )
        }

        dao.upsert(
            NoteEntity(
                id = noteId,
                content = content,
                createdAt = createdAt.toMillis(zone),
                savedAt = savedAt.toMillis(zone),
                editCount = editCount,
                activeSeconds = activeSeconds,
            )
        )
    }
    /**
     * 造一批待办,专门覆盖"剩余时间"的每一种显示:
     *
     *   几小时  /  几天  /  一个月  /  一年  /  已逾期  /  不设日期  /  已完成
     */
    private suspend fun seedTodos(
        noteDao: NoteDao,
        todoDao: TodoDao,
        now: LocalDateTime,
    ) {
        val zone = ZoneId.systemDefault()
        // 挑几条记事当来源,让 📎 有东西可挂
        val noteIds = noteDao.allNotes().take(12).map { it.id }

        TODO_SEEDS.forEachIndexed { i, seed ->
            val id = UUID.randomUUID().toString()
            val createdAt = now.minusDays((60L - i * 3).coerceAtLeast(0))
            val due = seed.dueMinutes?.let { now.plusMinutes(it) }
            val dueMillis = due?.toMillis(zone) ?: 0L
            val noteId = if (seed.linkNote && noteIds.isNotEmpty()) {
                noteIds[i % noteIds.size]
            } else {
                null
            }

            todoDao.create(
                todo = TodoEntity(
                    id = id,
                    noteId = noteId,
                    text = seed.text,
                    due = dueMillis,
                    done = seed.done,
                    createdAt = createdAt.toMillis(zone),
                    savedAt = createdAt.toMillis(zone),
                ),
                firstEdit = EditEntity(
                    id = UUID.randomUUID().toString(),
                    ownerType = EditEntity.TODO,
                    ownerId = id,
                    content = seed.text,
                    due = dueMillis,
                    done = seed.done,
                    startedAt = createdAt.toMillis(zone),
                    savedAt = createdAt.toMillis(zone),
                ),
            )

            // 已完成的再补一版"状态记录" —— 正常使用时勾掉会写这么一版,
            // 缺了它编辑记录里就看不出"什么时候完成的"
            if (seed.done) {
                val doneAt = createdAt.plusHours(3).toMillis(zone)
                todoDao.insertEdit(
                    EditEntity(
                        id = UUID.randomUUID().toString(),
                        ownerType = EditEntity.TODO,
                        ownerId = id,
                        content = seed.text,
                        due = dueMillis,
                        done = true,
                        startedAt = doneAt,
                        savedAt = doneAt,
                    ),
                )
            }
        }
    }

    private data class TodoSeed(
        val text: String,
        /** 距离现在多少分钟;null = 不设日期。负数表示已逾期。用分钟是为了能造"就差一两分钟到期"。 */
        val dueMinutes: Long?,
        val done: Boolean,
        /** 是否挂到某条记事上(背面显示 📎)。 */
        val linkNote: Boolean,
    )

    /**
     * 造出来的数据要覆盖时间轴上的每一段,以及"正在操作时别的条目跳段"这个场景。
     *
     * 所以特意留了 **2 分钟、45 分钟** 这两条 —— 停在页面上能看到它们自己从
     * 「未到期」跳到「已逾期」。
     */
    private val TODO_SEEDS = listOf(
        // 马上到期(看它自己跳段)
        TodoSeed("喝水", 2, false, false),
        TodoSeed("回个电话", 45, false, true),
        // 几小时内
        TodoSeed("再吃一次面", 120, false, true),
        TodoSeed("吃药", 180, false, false),
        TodoSeed("约理发", 360, false, false),
        // 几天
        TodoSeed("写周报", 1_440, false, true),
        TodoSeed("还书", 1_440 * 3, false, true),
        TodoSeed("交房租", 1_440 * 12, false, false),
        // 一个多月
        TodoSeed("体检", 1_440 * 45, false, true),
        // 一年
        TodoSeed("学一句日语", 1_440 * 400, false, false),
        // 已逾期
        TodoSeed("看牙", -1_440 * 3, false, true),
        TodoSeed("续借图书馆的书", -1_440 * 400, false, false),
        // 不设日期
        TodoSeed("给妈妈打电话", null, false, false),
        TodoSeed("买猫粮", null, false, true),
        TodoSeed("整理书架", null, false, false),
        // 已完成 —— 一条在时间轴中间,一条已逾期,一条没日期
        TodoSeed("换手机壳", 1_440 * 7, true, false),
        TodoSeed("交材料", -1_440 * 2, true, true),
        TodoSeed("洗车", null, true, false),
    )
}

private fun LocalDateTime.toMillis(zone: ZoneId): Long =
    atZone(zone).toInstant().toEpochMilli()
