package fr.enssat.kanaquiz.fsakho_damal

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(indices = [Index(value = ["sessionId"], unique = true)])
data class QuizResult(
    val mode: String,
    val questionType: String,
    val grade: Int,
    val score: Int,
    val totalQuestions: Int,
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val completedAt: Long? = null,
    @ColumnInfo(defaultValue = "0") val isFake: Boolean = false,
    val sessionId: String? = null
)
