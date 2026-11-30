package fr.enssat.kanaquiz.fsakho_damal

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface QuizResultDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(result: QuizResult)

    @Query("SELECT * FROM QuizResult WHERE isFake = 0 ORDER BY completedAt, id")
    fun observeHistory(): Flow<List<QuizResult>>

    @Query("DELETE FROM QuizResult WHERE isFake = 1")
    suspend fun deleteFakeResults(): Int
}
