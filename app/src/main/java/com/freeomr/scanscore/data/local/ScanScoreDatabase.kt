package com.freeomr.scanscore.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        WorkspaceEntity::class,
        ExamEntity::class,
        AnswerKeyEntity::class,
        SchoolClassEntity::class,
        StudentEntity::class,
        ScanResultEntity::class,
        McqItemEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class ScanScoreDatabase : RoomDatabase() {
    abstract fun workspaceDao(): WorkspaceDao
    abstract fun examDao(): ExamDao
    abstract fun answerKeyDao(): AnswerKeyDao
    abstract fun schoolClassDao(): SchoolClassDao
    abstract fun studentDao(): StudentDao
    abstract fun scanResultDao(): ScanResultDao
    abstract fun mcqItemDao(): McqItemDao

    companion object {
        @Volatile
        private var INSTANCE: ScanScoreDatabase? = null

        fun getInstance(context: Context): ScanScoreDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ScanScoreDatabase::class.java,
                    "scanscore_free.db"
                )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
