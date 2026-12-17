package com.freeomr.scanscore.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkspaceDao {
    @Query("SELECT * FROM workspaces ORDER BY isOrganisation ASC, id ASC")
    fun observeAll(): Flow<List<WorkspaceEntity>>

    @Query("SELECT * FROM workspaces ORDER BY isOrganisation ASC, id ASC")
    suspend fun getAll(): List<WorkspaceEntity>

    @Query("SELECT * FROM workspaces WHERE id = :id")
    suspend fun getById(id: Long): WorkspaceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: WorkspaceEntity): Long

    @Update
    suspend fun update(entity: WorkspaceEntity)

    @Delete
    suspend fun delete(entity: WorkspaceEntity)
}

@Dao
interface ExamDao {
    @Query("SELECT * FROM exams WHERE workspaceId = :workspaceId ORDER BY createdAt DESC")
    fun observeByWorkspace(workspaceId: Long): Flow<List<ExamEntity>>

    @Query("SELECT * FROM exams ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ExamEntity>>

    @Query("SELECT * FROM exams ORDER BY createdAt DESC")
    suspend fun getAll(): List<ExamEntity>

    @Query("SELECT * FROM exams WHERE id = :examId")
    fun observeById(examId: Long): Flow<ExamEntity?>

    @Query("SELECT * FROM exams WHERE id = :examId")
    suspend fun getById(examId: Long): ExamEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ExamEntity): Long

    @Update
    suspend fun update(entity: ExamEntity)

    @Delete
    suspend fun delete(entity: ExamEntity)
}

@Dao
interface AnswerKeyDao {
    @Query("SELECT * FROM answer_keys WHERE examId = :examId ORDER BY setCode ASC")
    fun observeByExam(examId: Long): Flow<List<AnswerKeyEntity>>

    @Query("SELECT * FROM answer_keys")
    fun observeAll(): Flow<List<AnswerKeyEntity>>

    @Query("SELECT * FROM answer_keys")
    suspend fun getAll(): List<AnswerKeyEntity>

    @Query("SELECT * FROM answer_keys WHERE examId = :examId ORDER BY setCode ASC")
    suspend fun getByExam(examId: Long): List<AnswerKeyEntity>

    @Query("SELECT * FROM answer_keys WHERE examId = :examId AND setCode = :setCode")
    suspend fun getByExamAndSet(examId: Long, setCode: String): AnswerKeyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AnswerKeyEntity)
}

@Dao
interface SchoolClassDao {
    @Query("SELECT * FROM school_classes WHERE workspaceId = :workspaceId ORDER BY createdAt DESC")
    fun observeByWorkspace(workspaceId: Long): Flow<List<SchoolClassEntity>>

    @Query("SELECT * FROM school_classes WHERE workspaceId = :workspaceId ORDER BY createdAt DESC")
    suspend fun getByWorkspace(workspaceId: Long): List<SchoolClassEntity>

    @Query("SELECT * FROM school_classes ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<SchoolClassEntity>>

    @Query("SELECT * FROM school_classes ORDER BY createdAt DESC")
    suspend fun getAll(): List<SchoolClassEntity>

    @Query("SELECT * FROM school_classes WHERE id = :classId")
    fun observeById(classId: Long): Flow<SchoolClassEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SchoolClassEntity): Long

    @Update
    suspend fun update(entity: SchoolClassEntity)

    @Delete
    suspend fun delete(entity: SchoolClassEntity)
}

@Dao
interface StudentDao {
    @Query("SELECT * FROM students WHERE classId = :classId ORDER BY rollNumber ASC, name ASC")
    fun observeByClass(classId: Long): Flow<List<StudentEntity>>

    @Query("SELECT * FROM students WHERE classId = :classId ORDER BY rollNumber ASC, name ASC")
    suspend fun getByClass(classId: Long): List<StudentEntity>

    @Query("SELECT * FROM students ORDER BY rollNumber ASC, name ASC")
    fun observeAll(): Flow<List<StudentEntity>>

    @Query("SELECT * FROM students ORDER BY rollNumber ASC, name ASC")
    suspend fun getAll(): List<StudentEntity>

    @Query("SELECT * FROM students WHERE rollNumber = :rollNumber LIMIT 1")
    suspend fun findByRollNumber(rollNumber: String): StudentEntity?

    @Query("SELECT * FROM students WHERE COALESCE(NULLIF(LTRIM(rollNumber, '0'), ''), '0') = :strippedRoll LIMIT 1")
    suspend fun findByStrippedRollNumber(strippedRoll: String): StudentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: StudentEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<StudentEntity>)

    @Update
    suspend fun update(entity: StudentEntity)

    @Delete
    suspend fun delete(entity: StudentEntity)

    @Query("DELETE FROM students WHERE classId = :classId")
    suspend fun deleteByClass(classId: Long)
}

data class ExamScanCount(
    val examId: Long,
    val count: Int
)

@Dao
interface ScanResultDao {
    @Query("SELECT * FROM scan_results WHERE examId = :examId ORDER BY totalScore DESC, scannedAt DESC")
    fun observeByExam(examId: Long): Flow<List<ScanResultEntity>>

    @Query("SELECT COUNT(*) FROM scan_results")
    fun observeTotalCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM scan_results WHERE examId = :examId")
    fun observeCountForExam(examId: Long): Flow<Int>

    @Query("SELECT examId, COUNT(*) AS count FROM scan_results WHERE attendanceStatus != 'ABSENT' GROUP BY examId")
    fun observePresentCountsByExam(): Flow<List<ExamScanCount>>

    @Query("SELECT * FROM scan_results ORDER BY scannedAt DESC")
    fun observeAll(): Flow<List<ScanResultEntity>>

    @Query("SELECT * FROM scan_results ORDER BY scannedAt DESC")
    suspend fun getAll(): List<ScanResultEntity>

    @Query("SELECT * FROM scan_results WHERE id = :id")
    fun observeById(id: Long): Flow<ScanResultEntity?>

    @Query("SELECT * FROM scan_results WHERE id = :id")
    suspend fun getById(id: Long): ScanResultEntity?

    @Query("SELECT * FROM scan_results WHERE examId = :examId")
    suspend fun getByExam(examId: Long): List<ScanResultEntity>

    @Query("SELECT * FROM scan_results WHERE rollNumber = :rollNumber ORDER BY scannedAt DESC")
    fun observeByRollNumber(rollNumber: String): Flow<List<ScanResultEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ScanResultEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<ScanResultEntity>)

    @Update
    suspend fun update(entity: ScanResultEntity)

    @Update
    suspend fun updateAll(entities: List<ScanResultEntity>)

    @Delete
    suspend fun delete(entity: ScanResultEntity)
}

@Dao
interface McqItemDao {
    @Query("SELECT * FROM mcq_items ORDER BY id DESC")
    fun observeAll(): Flow<List<McqItemEntity>>

    @Query("SELECT * FROM mcq_items ORDER BY id DESC")
    suspend fun getAll(): List<McqItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: McqItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<McqItemEntity>)

    @Delete
    suspend fun delete(entity: McqItemEntity)
}
