package com.ctimer2.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [SessionEntity::class, SolveRecord::class],
    version = 4,
    exportSchema = true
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
                // 建表语句与实体最终形态（v3）保持一致：sortOrder 带 DEFAULT 0
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `SessionEntity` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`sortOrder` INTEGER NOT NULL DEFAULT 0)"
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

        /**
         * v2 → v3：修正 2.11.x 的迁移隐患。
         * 2.11.0/2.11.1 的实体没写 @ColumnInfo(defaultValue = "0")，但 1→2 迁移用 DEFAULT 0 补列，
         * 老用户升级上来打开数据库时会因默认值不匹配而崩；而 2.11.x 全新安装的库则是「无默认值」。
         * 这里统一重建 SessionEntity，让两条路径落到同一份 schema：sortOrder INTEGER NOT NULL DEFAULT 0。
         * 用 defer_foreign_keys 避免 DROP 父表时触发 SolveRecord 的级联删除。
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("PRAGMA defer_foreign_keys = TRUE")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `SessionEntity_new` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`sortOrder` INTEGER NOT NULL DEFAULT 0)"
                )
                db.execSQL(
                    "INSERT INTO `SessionEntity_new` (`id`, `name`, `createdAt`, `sortOrder`) " +
                        "SELECT `id`, `name`, `createdAt`, `sortOrder` FROM `SessionEntity`"
                )
                db.execSQL("DROP TABLE `SessionEntity`")
                db.execSQL("ALTER TABLE `SessionEntity_new` RENAME TO `SessionEntity`")
            }
        }

        /**
         * v3 → v4：成绩表新增「罚时」与「打乱公式」两列（2.13.5）：
         * - penalty：0 正常 / 1 +2 / 2 DNF，老成绩默认 0；
         * - scramble：这条成绩所用的打乱公式，可空，老成绩为 NULL。
         * 只加列不改旧数据，不走破坏性迁移。
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `SolveRecord` ADD COLUMN `penalty` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `SolveRecord` ADD COLUMN `scramble` TEXT")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "ctimer2.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
