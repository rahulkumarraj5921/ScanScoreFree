package com.freeomr.scanscore.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.freeomr.scanscore.domain.omr.OfflineMcqEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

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
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            CoroutineScope(Dispatchers.IO).launch {
                                INSTANCE?.let { database ->
                                    seedInitialData(database)
                                }
                            }
                        }
                    })
                    .build()
                    .also { INSTANCE = it }
            }
        }

        private suspend fun seedInitialData(db: ScanScoreDatabase) {
            if (db.workspaceDao().getAll().isEmpty()) {
                db.workspaceDao().insert(
                    WorkspaceEntity(
                        id = 1L,
                        name = "Personal",
                        isOrganisation = false,
                        tagline = "My Teaching Workspace"
                    )
                )
                db.workspaceDao().insert(
                    WorkspaceEntity(
                        id = 2L,
                        name = "My Coaching / School",
                        isOrganisation = true,
                        tagline = "Excellence Through Assessment"
                    )
                )
            }
            if (db.mcqItemDao().getAll().isEmpty()) {
                val starter = OfflineMcqEngine.starterQuestionBank().map {
                    McqItemEntity.fromDomain(it)
                }
                db.mcqItemDao().insertAll(starter)
            }
        }
    }
}
