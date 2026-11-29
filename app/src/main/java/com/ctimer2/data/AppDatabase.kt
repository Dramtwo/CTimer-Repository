package com.ctimer2.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [SessionEntity::class, SolveRecord::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao
    abstract fun solveDao(): SolveDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        /**
         * v1 → v2：多列表改造时给 SessionEntity 补了 sortOrder（列表排序）。
         * 以前这里用 fallbackToDestructiveMigration()，一旦版本对不上就把用户的成绩库整库清空；
         * 现在改成正规迁移，只加列、不动数据。SolveRecord 理论上 v1 就有，
         * 这里用 IF NOT EXISTS 兜底，防止极早期包确实没建过这张表。
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 先保证两张表都存在（老库里 SessionEntity 一定在，SolveRecord 也基本都在）
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `SessionEntity` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`sortOrder` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `SolveRecord` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`sessionId` INTEGER NOT NULL, " +
                        "`timeMs` INTEGER NOT NULL, " +
                        "`timestamp` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`sessionId`) REFERENCES `SessionEntity`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_SolveRecord_sessionId` " +
                        "ON `SolveRecord` (`sessionId`)"
                )

                // 老表里没有 sortOrder 才补列（有则跳过，避免重复 ALTER 报错）
                val columns = mutableSetOf<String>()
                db.query("PRAGMA table_info(`SessionEntity`)").use { c ->
                    val nameIndex = c.getColumnIndex("name")
                    while (c.moveToNext()) {
                        if (nameIndex >= 0) columns += c.getString(nameIndex)
                    }
                }
                if ("sortOrder" !in columns) {
                    db.execSQL(
                        "ALTER TABLE `SessionEntity` ADD COLUMN `sortOrder` INTEGER NOT NULL DEFAULT 0"
                    )
                }
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "ctimer2.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
