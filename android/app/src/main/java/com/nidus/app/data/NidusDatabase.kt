package com.nidus.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * 数据库本体。
 *
 * version = 1 表示当前是第 1 版表结构。以后加字段时,版本号 +1 并补一个 Migration。
 * exportSchema = false:不导出表结构快照文件,现阶段用不上。
 */
@Database(
    entities = [NoteEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class NidusDatabase : RoomDatabase() {

    abstract fun noteDao(): NoteDao

    companion object {
        private const val DB_NAME = "nidus.db"

        @Volatile
        private var instance: NidusDatabase? = null

        /** 全 App 共用一个实例。数据库对象创建代价高,不能每次用到就建一个。 */
        fun get(context: Context): NidusDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NidusDatabase::class.java,
                    DB_NAME,
                ).build().also { instance = it }
            }
    }
}
