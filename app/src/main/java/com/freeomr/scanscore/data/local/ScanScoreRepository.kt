package com.freeomr.scanscore.data.local

import android.content.Context
import android.graphics.Bitmap
import androidx.room.withTransaction
import com.freeomr.scanscore.domain.model.AttendanceStatus
import com.freeomr.scanscore.domain.model.CancelMode
import com.freeomr.scanscore.domain.model.ExamConfig
import com.freeomr.scanscore.domain.model.McqQuestion
import com.freeomr.scanscore.domain.model.OmrReadResult
import com.freeomr.scanscore.domain.omr.GradingEngine
import com.freeomr.scanscore.domain.omr.OfflineMcqEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class ScanScoreRepository(
    private val context: Context,
    private val db: ScanScoreDatabase
) {
    private val seedMutex = Mutex()
    val workspaces: Flow<List<WorkspaceEntity>> = db.workspaceDao().observeAll()
    val allExams: Flow<List<ExamEntity>> = db.examDao().observeAll()
    val allAnswerKeys: Flow<List<AnswerKeyEntity>> = db.answerKeyDao().observeAll()
    val allClasses: Flow<List<SchoolClassEntity>> = db.schoolClassDao().observeAll()
    val allStudents: Flow<List<StudentEntity>> = db.studentDao().observeAll()
    val allScanResults: Flow<List<ScanResultEntity>> = db.scanResultDao().observeAll()
    val totalScanCount: Flow<Int> = db.scanResultDao().observeTotalCount()
    val presentScanCountsByExam: Flow<Map<Long, Int>> = db.scanResultDao().observePresentCountsByExam()
        .map { rows -> rows.associate { it.examId to it.count } }
    val allMcqs: Flow<List<McqItemEntity>> = db.mcqItemDao().observeAll()

    fun observeScanCount(examId: Long): Flow<Int> = db.scanResultDao().observeCountForExam(examId)

    fun observeExamsByWorkspace(workspaceId: Long): Flow<List<ExamEntity>> =
        db.examDao().observeByWorkspace(workspaceId)

    fun observeExam(examId: Long): Flow<ExamEntity?> = db.examDao().observeById(examId)

    fun observeAnswerKeys(examId: Long): Flow<List<AnswerKeyEntity>> =
        db.answerKeyDao().observeByExam(examId)

    fun observeScanResults(examId: Long): Flow<List<ScanResultEntity>> =
        db.scanResultDao().observeByExam(examId)

    fun observeScanResult(scanId: Long): Flow<ScanResultEntity?> =
        db.scanResultDao().observeById(scanId)

    fun observeClassesByWorkspace(workspaceId: Long): Flow<List<SchoolClassEntity>> =
        db.schoolClassDao().observeByWorkspace(workspaceId)

    fun observeClass(classId: Long): Flow<SchoolClassEntity?> =
        db.schoolClassDao().observeById(classId)

    fun observeStudents(classId: Long): Flow<List<StudentEntity>> =
        db.studentDao().observeByClass(classId)

    fun observeStudentHistory(rollNumber: String): Flow<List<ScanResultEntity>> =
        db.scanResultDao().observeByRollNumber(rollNumber)

    suspend fun ensureSeeded() {
        seedMutex.withLock {
            withContext(Dispatchers.IO) {
                db.withTransaction {
                    if (db.workspaceDao().getAll().isEmpty()) {
                        db.workspaceDao().insert(
                            WorkspaceEntity(id = 1L, name = "Personal", isOrganisation = false, tagline = "My Teaching Workspace")
                        )
                        db.workspaceDao().insert(
                            WorkspaceEntity(id = 2L, name = "My Coaching / School", isOrganisation = true, tagline = "Excellence Through Assessment")
                        )
                    }
                    if (db.mcqItemDao().getAll().isEmpty()) {
                        db.mcqItemDao().insertAll(OfflineMcqEngine.starterQuestionBank().map { McqItemEntity.fromDomain(it) })
                    }
                }
            }
        }
    }

    suspend fun saveWorkspace(workspace: WorkspaceEntity): Long = withContext(Dispatchers.IO) {
        if (workspace.id == 0L) db.workspaceDao().insert(workspace) else {
            db.workspaceDao().update(workspace)
            workspace.id
        }
    }

    suspend fun deleteWorkspace(workspace: WorkspaceEntity) = withContext(Dispatchers.IO) {
        if (workspace.id != 1L) db.workspaceDao().delete(workspace)
    }

    suspend fun saveExam(config: ExamConfig): Long = withContext(Dispatchers.IO) {
        val entity = ExamEntity.fromDomain(config)
        val id = db.examDao().insert(entity)
        regradeAllScansForExam(id)
        id
    }

    suspend fun deleteExam(exam: ExamEntity) = withContext(Dispatchers.IO) {
        db.examDao().delete(exam)
    }

    suspend fun saveAnswerKey(
        examId: Long,
        setCode: String,
        answers: Map<Int, Int>,
        topicTags: Map<Int, String>
    ) = withContext(Dispatchers.IO) {
        db.answerKeyDao().upsert(
            AnswerKeyEntity(
                examId = examId,
                setCode = setCode,
                answersJson = JsonCodec.toAnswersJson(answers),
                topicTagsJson = JsonCodec.toTopicTagsJson(topicTags),
                updatedAt = System.currentTimeMillis()
            )
        )
        regradeAllScansForExam(examId)
    }

    suspend fun updateQuestionCancellation(
        examId: Long,
        questionNumber: Int,
        mode: CancelMode?
    ) = withContext(Dispatchers.IO) {
        val exam = db.examDao().getById(examId)?.toDomain() ?: return@withContext
        val updated = exam.cancelledQuestions.toMutableMap()
        if (mode == null) updated.remove(questionNumber) else updated[questionNumber] = mode
        db.examDao().update(ExamEntity.fromDomain(exam.copy(cancelledQuestions = updated)))
        regradeAllScansForExam(examId)
    }

    /**
     * Grades an OMR scan result and saves the warped preview image without inserting into Room yet,
     * allowing the user to preview, edit, discard, or confirm-save before committing.
     */
    suspend fun prepareDraftScanFromOmr(
        examId: Long,
        omrResult: OmrReadResult
    ): ScanResultEntity? = withContext(Dispatchers.IO) {
        buildScanEntityFromOmr(examId, omrResult)
    }

    suspend fun saveScanFromOmr(
        examId: Long,
        omrResult: OmrReadResult
    ): ScanResultEntity? = withContext(Dispatchers.IO) {
        val entity = buildScanEntityFromOmr(examId, omrResult) ?: return@withContext null
        val insertedId = db.scanResultDao().insert(entity)
        entity.copy(id = insertedId)
    }

    suspend fun commitDraftScan(draft: ScanResultEntity): ScanResultEntity = withContext(Dispatchers.IO) {
        if (draft.id > 0L) return@withContext draft
        val insertedId = db.scanResultDao().insert(draft.copy(scannedAt = System.currentTimeMillis()))
        draft.copy(id = insertedId)
    }

    suspend fun discardDraftScan(draft: ScanResultEntity) = withContext(Dispatchers.IO) {
        if (draft.id == 0L && draft.imagePath.isNotBlank()) {
            runCatching { File(draft.imagePath).delete() }
        }
    }

    suspend fun updateDraftScanCorrection(
        current: ScanResultEntity,
        newRollNumber: String? = null,
        newSetCode: String? = null,
        updatedMarkedOptions: Map<Int, List<Int>>? = null,
        newStudentName: String? = null
    ): ScanResultEntity? = withContext(Dispatchers.IO) {
        applyScanCorrectionToEntity(current, newRollNumber, newSetCode, updatedMarkedOptions, newStudentName)
    }

    suspend fun updateScanCorrection(
        scanId: Long,
        newRollNumber: String? = null,
        newSetCode: String? = null,
        updatedMarkedOptions: Map<Int, List<Int>>? = null,
        newStudentName: String? = null
    ): ScanResultEntity? = withContext(Dispatchers.IO) {
        val current = db.scanResultDao().getById(scanId) ?: return@withContext null
        val updatedEntity = applyScanCorrectionToEntity(current, newRollNumber, newSetCode, updatedMarkedOptions, newStudentName)
            ?: return@withContext null
        db.scanResultDao().update(updatedEntity)
        updatedEntity
    }

    private suspend fun resolveAnswerKeyForSet(examId: Long, setCode: String): Pair<Map<Int, Int>, Map<Int, String>> {
        val exact = db.answerKeyDao().getByExamAndSet(examId, setCode)
        val exactAnswers = exact?.let { JsonCodec.fromAnswersJson(it.answersJson) }.orEmpty()
        if (exact != null && exactAnswers.isNotEmpty()) {
            return exactAnswers to JsonCodec.fromTopicTagsJson(exact.topicTagsJson)
        }
        val fallbackA = db.answerKeyDao().getByExamAndSet(examId, "A")
        val aAnswers = fallbackA?.let { JsonCodec.fromAnswersJson(it.answersJson) }.orEmpty()
        return aAnswers to (fallbackA?.let { JsonCodec.fromTopicTagsJson(it.topicTagsJson) } ?: emptyMap())
    }

    suspend fun getAnswerKeysBySet(examId: Long): Map<String, Map<Int, Int>> = withContext(Dispatchers.IO) {
        val keys = db.answerKeyDao().getByExam(examId)
        val nonEmpty = keys.associate { it.setCode to JsonCodec.fromAnswersJson(it.answersJson) }
        val fallbackA = nonEmpty["A"].orEmpty()
        nonEmpty.mapValues { (_, map) -> map.ifEmpty { fallbackA } }
    }

    private suspend fun buildScanEntityFromOmr(
        examId: Long,
        omrResult: OmrReadResult
    ): ScanResultEntity? {
        val examEntity = db.examDao().getById(examId) ?: return null
        val exam = examEntity.toDomain()
        val setCode = omrResult.detectedSetCode.ifBlank { "A" }
        val (answerKey, topicTags) = resolveAnswerKeyForSet(examId, setCode)

        val markedMap = omrResult.questionReads.associate { read ->
            read.questionNumber to read.markedOptions
        }

        val graded = GradingEngine.grade(
            exam = exam,
            answerKey = answerKey,
            markedAnswers = markedMap,
            topicTags = topicTags
        )

        val matchedStudent = findStudentMatchingRoll(omrResult.rollNumber)
        val imagePath = saveWarpedScanImage(omrResult)

        return ScanResultEntity(
            examId = examId,
            studentId = matchedStudent?.id,
            studentNameSnapshot = matchedStudent?.name ?: "Student ${omrResult.rollNumber.ifBlank { "Sheet" }}",
            rollNumber = omrResult.rollNumber,
            detectedSetCode = setCode,
            scannedAt = System.currentTimeMillis(),
            imagePath = imagePath,
            markedOptionsJson = JsonCodec.toMarkedOptionsJson(markedMap),
            doubtfulQuestionsJson = JsonCodec.toIntListJson(omrResult.doubtfulQuestions),
            correctCount = graded.correctCount,
            wrongCount = graded.wrongCount,
            skippedCount = graded.skippedCount,
            multiMarkedCount = graded.multiMarkedCount,
            cancelledAwardedCount = graded.cancelledAwardedCount,
            totalScore = graded.totalScore,
            maxScore = graded.maxScore,
            percentage = graded.percentage,
            letterGrade = graded.letterGrade,
            passed = graded.passed,
            attendanceStatus = AttendanceStatus.PRESENT.name,
            sectionScoresJson = JsonCodec.toSectionScoresJson(graded.sectionScores),
            topicScoresJson = JsonCodec.toTopicScoresJson(graded.topicScores)
        )
    }

    private suspend fun applyScanCorrectionToEntity(
        current: ScanResultEntity,
        newRollNumber: String?,
        newSetCode: String?,
        updatedMarkedOptions: Map<Int, List<Int>>?,
        newStudentName: String?
    ): ScanResultEntity? {
        val exam = db.examDao().getById(current.examId)?.toDomain() ?: return null
        val roll = newRollNumber ?: current.rollNumber
        val setCode = newSetCode ?: current.detectedSetCode
        val marked = updatedMarkedOptions ?: JsonCodec.fromMarkedOptionsJson(current.markedOptionsJson)
        val matched = if (newRollNumber != null) findStudentMatchingRoll(roll) else null
        val name = newStudentName ?: matched?.name ?: current.studentNameSnapshot

        val (answerKey, topicTags) = resolveAnswerKeyForSet(current.examId, setCode)

        val graded = GradingEngine.grade(
            exam = exam,
            answerKey = answerKey,
            markedAnswers = marked,
            topicTags = topicTags
        )

        return current.copy(
            studentId = matched?.id ?: current.studentId,
            studentNameSnapshot = name,
            rollNumber = roll,
            detectedSetCode = setCode,
            markedOptionsJson = JsonCodec.toMarkedOptionsJson(marked),
            correctCount = graded.correctCount,
            wrongCount = graded.wrongCount,
            skippedCount = graded.skippedCount,
            multiMarkedCount = graded.multiMarkedCount,
            cancelledAwardedCount = graded.cancelledAwardedCount,
            totalScore = graded.totalScore,
            maxScore = graded.maxScore,
            percentage = graded.percentage,
            letterGrade = graded.letterGrade,
            passed = graded.passed,
            sectionScoresJson = JsonCodec.toSectionScoresJson(graded.sectionScores),
            topicScoresJson = JsonCodec.toTopicScoresJson(graded.topicScores)
        )
    }

    suspend fun deleteScanResult(scan: ScanResultEntity) = withContext(Dispatchers.IO) {
        if (scan.imagePath.isNotBlank()) {
            runCatching { File(scan.imagePath).delete() }
        }
        db.scanResultDao().delete(scan)
    }

    suspend fun markRollAbsent(examId: Long, rollNumber: String, name: String) = withContext(Dispatchers.IO) {
        val cleanRoll = rollNumber.trim()
        val cleanName = name.trim().ifBlank { "Student $cleanRoll" }
        val existing = db.scanResultDao().getByExam(examId)
            .firstOrNull { it.rollNumber == cleanRoll && cleanRoll.isNotEmpty() }
        if (existing == null) {
            db.scanResultDao().insert(
                ScanResultEntity(
                    examId = examId,
                    studentNameSnapshot = cleanName,
                    rollNumber = cleanRoll,
                    attendanceStatus = AttendanceStatus.ABSENT.name
                )
            )
        } else {
            db.scanResultDao().update(existing.copy(attendanceStatus = AttendanceStatus.ABSENT.name))
        }
    }

    suspend fun regradeAllScansForExam(examId: Long) = withContext(Dispatchers.IO) {
        val exam = db.examDao().getById(examId)?.toDomain() ?: return@withContext
        val keys = db.answerKeyDao().getByExam(examId).associateBy { it.setCode }
        val scans = db.scanResultDao().getByExam(examId)
        if (scans.isEmpty()) return@withContext

        val updatedList = ArrayList<ScanResultEntity>(scans.size)
        for (scan in scans) {
            if (scan.attendanceStatus == AttendanceStatus.ABSENT.name) continue
            val exactEntity = keys[scan.detectedSetCode]
            val exactAns = exactEntity?.let { JsonCodec.fromAnswersJson(it.answersJson) }.orEmpty()
            val keyEntity = if (exactEntity != null && exactAns.isNotEmpty()) exactEntity else keys["A"]
            val answerKey = if (keyEntity === exactEntity) exactAns else keyEntity?.let { JsonCodec.fromAnswersJson(it.answersJson) } ?: emptyMap()
            val topicTags = keyEntity?.let { JsonCodec.fromTopicTagsJson(it.topicTagsJson) } ?: emptyMap()
            val marked = JsonCodec.fromMarkedOptionsJson(scan.markedOptionsJson)
            val graded = GradingEngine.grade(exam, answerKey, marked, topicTags)

            updatedList.add(
                scan.copy(
                    correctCount = graded.correctCount,
                    wrongCount = graded.wrongCount,
                    skippedCount = graded.skippedCount,
                    multiMarkedCount = graded.multiMarkedCount,
                    cancelledAwardedCount = graded.cancelledAwardedCount,
                    totalScore = graded.totalScore,
                    maxScore = graded.maxScore,
                    percentage = graded.percentage,
                    letterGrade = graded.letterGrade,
                    passed = graded.passed,
                    sectionScoresJson = JsonCodec.toSectionScoresJson(graded.sectionScores),
                    topicScoresJson = JsonCodec.toTopicScoresJson(graded.topicScores)
                )
            )
        }
        if (updatedList.isNotEmpty()) {
            db.withTransaction {
                updatedList.chunked(400).forEach { batch ->
                    db.scanResultDao().updateAll(batch)
                }
            }
        }
    }

    suspend fun saveClass(schoolClass: SchoolClassEntity): Long = withContext(Dispatchers.IO) {
        db.schoolClassDao().insert(schoolClass)
    }

    suspend fun deleteClass(schoolClass: SchoolClassEntity) = withContext(Dispatchers.IO) {
        db.schoolClassDao().delete(schoolClass)
    }

    suspend fun saveStudent(student: StudentEntity): Long = withContext(Dispatchers.IO) {
        db.studentDao().insert(student)
    }

    suspend fun importStudentsBulk(classId: Long, rawLines: String): Int = withContext(Dispatchers.IO) {
        val parsed = rawLines.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val parts = line.split(',', '\t', ';', '|').map { it.trim() }.filter { it.isNotBlank() }
                when {
                    parts.size >= 2 && parts[0].all { it.isDigit() } -> {
                        StudentEntity(
                            classId = classId,
                            rollNumber = parts[0],
                            name = parts[1],
                            parentPhone = parts.getOrElse(2) { "" }
                        )
                    }
                    parts.size >= 2 -> {
                        StudentEntity(
                            classId = classId,
                            name = parts[0],
                            rollNumber = parts[1],
                            parentPhone = parts.getOrElse(2) { "" }
                        )
                    }
                    else -> null
                }
            }
            .toList()
        if (parsed.isNotEmpty()) {
            db.studentDao().insertAll(parsed)
        }
        parsed.size
    }

    suspend fun deleteStudent(student: StudentEntity) = withContext(Dispatchers.IO) {
        db.studentDao().delete(student)
    }

    suspend fun saveMcq(question: McqQuestion): Long = withContext(Dispatchers.IO) {
        db.mcqItemDao().insert(McqItemEntity.fromDomain(question))
    }

    suspend fun deleteMcq(item: McqItemEntity) = withContext(Dispatchers.IO) {
        db.mcqItemDao().delete(item)
    }

    private suspend fun findStudentMatchingRoll(roll: String): StudentEntity? {
        if (roll.isBlank()) return null
        val exact = db.studentDao().findByRollNumber(roll)
        if (exact != null) return exact
        val stripped = roll.trimStart('0').ifEmpty { "0" }
        return db.studentDao().findByStrippedRollNumber(stripped)
    }

    private fun saveWarpedScanImage(omrResult: OmrReadResult): String {
        val pixels = omrResult.warpedPixels ?: return ""
        val w = omrResult.warpedWidth
        val h = omrResult.warpedHeight
        if (w <= 0 || h <= 0) return ""
        var bmp: Bitmap? = null
        return runCatching {
            val dir = File(context.filesDir, "scans").apply { mkdirs() }
            val file = File(dir, "scan_${System.currentTimeMillis()}.jpg")
            val createdBmp = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
            bmp = createdBmp
            FileOutputStream(file).use { out ->
                createdBmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            file.absolutePath
        }.getOrDefault("").also {
            runCatching { bmp?.recycle() }
        }
    }
}
