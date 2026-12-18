package com.ctimer2.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    // 必须显式声明 defaultValue：MIGRATION_1_2 用 ALTER TABLE ... DEFAULT 0 补的列，
    // Room 打开数据库时会比对「库里的列默认值」与「实体的默认值」，不一致会抛
    // IllegalStateException: Migration didn't properly handle。
    @ColumnInfo(defaultValue = "0") val sortOrder: Int = 0
)
