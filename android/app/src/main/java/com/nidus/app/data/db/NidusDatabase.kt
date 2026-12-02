package com.nidus.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import com.nidus.app.data.announce.AnnounceSeenDao
import com.nidus.app.data.announce.AnnounceSeenEntity
import com.nidus.app.data.edit.EditEntity
import com.nidus.app.data.memorial.MemorialDao
import com.nidus.app.data.memorial.MemorialEntity
import com.nidus.app.data.note.NoteDao
import com.nidus.app.data.note.NoteEntity
import com.nidus.app.data.todo.TodoDao
import com.nidus.app.data.todo.TodoEntity

/**
 * 数据库本体。
 *
 * **整库加密**:用 SQLCipher 打开,口令由 [DbKey] 提供(Keystore 保护)。
 * 文件被拷走也只能看到密文。
 *
 * 库名是 `nidus_enc.db` —— 和以前的明文库 `nidus.db` 分开。
 * 旧文件留在原处不读,里面是测试数据,需要时手动删。
 *
 * version = 15:todo / memorial 加 deleted_at —— 回收站要装三种东西。
 * **破坏性迁移**:版本变化时清空重建,不写迁移脚本。发布前必须换成正规模移。
 */
@Database(
    entities = [
        NoteEntity::class,
        TodoEntity::class,
        EditEntity::class,
        MemorialEntity::class,
        AnnounceSeenEntity::class,
    ],
    version = 17,
    exportSchema = false,
)
abstract class NidusDatabase : RoomDatabase() {

    abstract fun noteDao(): NoteDao

    abstract fun todoDao(): TodoDao

    abstract fun memorialDao(): MemorialDao

    abstract fun announceSeenDao(): AnnounceSeenDao

    companion object {
        private const val DB_NAME = "nidus_enc.db"

        // SQLCipher 的 native 库必须在使用前手动加载,否则会在开库时抛 UnsatisfiedLinkError
        init {
            System.loadLibrary("sqlcipher")
        }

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
                    .openHelperFactory(
                        SupportOpenHelperFactory(DbKey.passphrase(context))
                    )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
