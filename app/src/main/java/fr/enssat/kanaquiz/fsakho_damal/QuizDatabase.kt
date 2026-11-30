package fr.enssat.kanaquiz.fsakho_damal

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [QuizResult::class], version = 2, exportSchema = false)
abstract class QuizDatabase : RoomDatabase() {
    abstract fun quizResultDao(): QuizResultDao

    companion object {
        internal val migration1To2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE QuizResult ADD COLUMN completedAt INTEGER")
                db.execSQL("ALTER TABLE QuizResult ADD COLUMN isFake INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE QuizResult ADD COLUMN sessionId TEXT")
                db.execSQL("CREATE UNIQUE INDEX index_QuizResult_sessionId ON QuizResult (sessionId)")
            }
        }

        @Volatile
        private var instance: QuizDatabase? = null

        fun getDatabase(context: Context): QuizDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    QuizDatabase::class.java,
                    "quiz_database"
                ).addMigrations(migration1To2).build().also { instance = it }
            }
    }
}
