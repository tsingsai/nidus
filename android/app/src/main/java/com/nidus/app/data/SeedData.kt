package com.nidus.app.data

import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID
import kotlin.random.Random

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

    suspend fun seedIfEmpty(db: NidusDatabase) {
        val dao = db.noteDao()
        if (dao.count() > 0) return

        val random = Random(20261111) // 固定种子,每次造出来的一样,方便对照
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.now()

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

        // 第一版:最初写下的那一次
        dao.insertEdit(
            NoteEditEntity(
                id = UUID.randomUUID().toString(),
                noteId = noteId,
                content = content,
                startedAt = started.toMillis(zone),
                savedAt = savedAt.toMillis(zone),
            )
        )

        // 之后每次编辑,追加一版
        repeat(editCount) { i ->
            started = savedAt.plusSeconds(random.nextLong(120, 7200))
            savedAt = started.plusSeconds(random.nextLong(20, 600))
            content += "(改${i + 1})"
            dao.insertEdit(
                NoteEditEntity(
                    id = UUID.randomUUID().toString(),
                    noteId = noteId,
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
            )
        )
    }
}

private fun LocalDateTime.toMillis(zone: ZoneId): Long =
    atZone(zone).toInstant().toEpochMilli()
