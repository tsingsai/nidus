package com.nidus.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * 数据库本体。
 *
 * version = 3:新增 note_edit 表(每次保存都留一个版本),note 表新增 edit_count 列。
 * exportSchema = false:不导出表结构快照文件,现阶段用不上。
 *
 * **破坏性迁移**:版本变化时直接清空重建,不写迁移脚本。
 * 这是开发期的取舍——稳定版发布前,库里的都是测试数据。
 * 发布前必须换成正规模移,否则用户升级会丢数据。
 */
@Database(
    entities = [NoteEntity::class, NoteEditEntity::class],
    version = 3,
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
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
