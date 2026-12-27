package com.ctimer2.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    foreignKeys = [ForeignKey(
        entity = SessionEntity::class,
        parentColumns = ["id"],
        childColumns = ["sessionId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("sessionId")]
)
data class SolveRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val timeMs: Long,
    val timestamp: Long,
    /** 罚时：0 = 正常，1 = +2，2 = DNF（见 util.Penalty） */
    @ColumnInfo(defaultValue = "0") val penalty: Int = 0,
    /** 这条成绩对应的打乱公式（老数据为 null） */
    val scramble: String? = null
)
