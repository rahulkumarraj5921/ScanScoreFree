package com.freeomr.scanscore.data.local

import android.content.Context
import android.graphics.Bitmap
import androidx.room.withTransaction
import com.freeomr.scanscore.domain.model.AttendanceStatus
import com.freeomr.scanscore.domain.model.CancelMode
import com.freeomr.scanscore.domain.model.ExamConfig
import com.freeomr.scanscore.domain.model.OmrReadResult
import com.freeomr.scanscore.domain.model.ParsedStudentRow
import com.freeomr.scanscore.domain.model.StudentRosterParser
import com.freeomr.scanscore.domain.omr.GradingEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicLong

class ScanScoreRepository(
    private val context: Context,
    private val db: ScanScoreDatabase
) {
    private val seedMutex = Mutex()
    private val warpedImageSeq = AtomicLong(0L)
    val workspaces: Flow<List<WorkspaceEntity>> = db.workspaceDao().observeAll()
    val allExams: Flow<List<ExamEntity>> = db.examDao().observeAll()
    val allAnswerKeys: Flow<List<AnswerKeyEntity>> = db.answerKeyDao().observeAll()
    val allClasses: Flow<List<SchoolClassEntity>> = db.schoolClassDao().observeAll()
    val allStudents: Flow<List<StudentEntity>> = db.studentDao().observeAll()
    val totalScanCount: Flow<Int> = db.scanResultDao().observeTotalCount()
    val presentScanCountsByExam: Flow<Map<Long, Int>> = db.scanResultDao().observePresentCountsByExam()
        .map { rows -> rows.associate { it.examId to it.count } }

    fun observeScanCount(examId: Long): Flow<Int> = db.scanResultDao().observeCountForExam(examId)

    fun observeExam(examId: Long): Flow<ExamEntity?> = db.examDao().observeById(examId)

    fun observeAnswerKeys(examId: Long): Flow<List<AnswerKeyEntity>> =
        db.answerKeyDao().observeByExam(examId)

    fun observeScanResults(examId: Long): Flow<List<ScanResultEntity>> =
        db.scanResultDao().observeByExam(examId)

    fun observeScanResult(scanId: Long): Flow<ScanResultEntity?> =
        db.scanResultDao().observeById(scanId)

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

    suspend fun saveSchoolClass(schoolClass: SchoolClassEntity): Long = withContext(Dispatchers.IO) {
        val clean = schoolClass.copy(
            name = schoolClass.name.trim(),
            section = schoolClass.section.trim(),
            subject = schoolClass.subject.trim()
        )
        if (clean.id == 0L) db.schoolClassDao().insert(clean) else {
            db.schoolClassDao().update(clean)
            clean.id
        }
    }

    suspend fun deleteSchoolClass(schoolClass: SchoolClassEntity) = withContext(Dispatchers.IO) {
        db.schoolClassDao().delete(schoolClass)
    }

    suspend fun upsertStudent(
        classId: Long,
        studentId: Long = 0L,
        rollNumber: String,
        name: String,
        parentPhone: String = ""
    ): Long = withContext(Dispatchers.IO) {
        val cleanRoll = StudentRosterParser.normalizeRollNumber(rollNumber)
        val cleanName = name.trim()
        val cleanPhone = parentPhone.trim()
        val existingInClass = db.studentDao().getByClass(classId)
        val targetId = if (studentId > 0L) {
            studentId
        } else {
            existingInClass.firstOrNull { StudentRosterParser.rollsMatch(it.rollNumber, cleanRoll) }?.id ?: 0L
        }
        val entity = StudentEntity(
            id = targetId,
            classId = classId,
            name = cleanName,
            rollNumber = cleanRoll,
            parentPhone = cleanPhone
        )
        if (targetId == 0L) db.studentDao().insert(entity) else {
            db.studentDao().update(entity)
            targetId
        }
    }

    suspend fun importStudentsToClass(
        classId: Long,
        rows: List<ParsedStudentRow>,
        replaceExisting: Boolean
    ): Int = withContext(Dispatchers.IO) {
        if (rows.isEmpty()) return@withContext 0
        db.withTransaction {
            if (replaceExisting) {
                db.studentDao().deleteByClass(classId)
            }
            val currentMap = if (replaceExisting) {
                emptyMap()
            } else {
                db.studentDao().getByClass(classId)
                    .associateBy { StudentRosterParser.stripLeadingZeros(it.rollNumber) }
            }
            val toInsertOrReplace = rows.map { row ->
                val cleanRoll = StudentRosterParser.normalizeRollNumber(row.rollNumber)
                val key = StudentRosterParser.stripLeadingZeros(cleanRoll)
                val existing = currentMap[key]
                StudentEntity(
                    id = existing?.id ?: 0L,
                    classId = classId,
                    name = row.name.trim(),
                    rollNumber = cleanRoll,
                    parentPhone = row.parentPhone.trim().ifBlank { existing?.parentPhone ?: "" }
                )
            }
            toInsertOrReplace.chunked(500).forEach { chunk ->
                db.studentDao().insertAll(chunk)
            }
            toInsertOrReplace.size
        }
    }

    suspend fun deleteStudent(student: StudentEntity) = withContext(Dispatchers.IO) {
        db.studentDao().delete(student)
    }

    suspend fun syncStudentNamesForExam(examId: Long): Int = withContext(Dispatchers.IO) {
        val exam = db.examDao().getById(examId) ?: return@withContext 0
        val scans = db.scanResultDao().getByExam(examId)
        if (scans.isEmpty()) return@withContext 0

        val workspaceClasses = db.schoolClassDao().getByWorkspace(exam.workspaceId)
        val studentsByClass = workspaceClasses.associate { cls ->
            cls.id to db.studentDao().getByClass(cls.id)
        }
        val updates = ArrayList<ScanResultEntity>()
        for (scan in scans) {
            if (scan.rollNumber.isBlank()) continue
            val matched = StudentRosterParser.findStudentMatch(
                scannedRoll = scan.rollNumber,
                workspaceId = exam.workspaceId,
                examClassName = exam.className,
                classesInWorkspace = workspaceClasses,
                studentsByClassId = studentsByClass
            ) ?: continue
            if (scan.studentNameSnapshot != matched.name || scan.studentId != matched.id) {
                updates.add(scan.copy(studentId = matched.id, studentNameSnapshot = matched.name))
            }
        }
        if (updates.isNotEmpty()) {
            db.withTransaction {
                updates.chunked(400).forEach { db.scanResultDao().updateAll(it) }
            }
        }
        updates.size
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
        mode: CancelMode?,
        setCode: String? = null
    ) = withContext(Dispatchers.IO) {
        val exam = db.examDao().getById(examId)?.toDomain() ?: return@withContext
        val normalizedSet = setCode?.trim()?.uppercase()?.takeIf { it.isNotBlank() }
        val updatedExam = if (normalizedSet == null) {
            val globalUpdated = exam.cancelledQuestions.toMutableMap()
            if (mode == null) globalUpdated.remove(questionNumber) else globalUpdated[questionNumber] = mode
            // Clear stale per-set override for this question so "All sets" / global restore wins cleanly
            val setsUpdated = LinkedHashMap<String, Map<Int, CancelMode>>()
            exam.cancelledQuestionsBySet.forEach { (sc, qMap) ->
                val filtered = qMap.filterKeys { it != questionNumber }
                if (filtered.isNotEmpty()) setsUpdated[sc] = filtered
            }
            exam.copy(
                cancelledQuestions = globalUpdated,
                cancelledQuestionsBySet = setsUpdated
            )
        } else {
            val setsUpdated = exam.cancelledQuestionsBySet.toMutableMap()
            val currentSetMap = setsUpdated[normalizedSet].orEmpty().toMutableMap()
            if (mode == null) currentSetMap.remove(questionNumber) else currentSetMap[questionNumber] = mode
            if (currentSetMap.isEmpty()) setsUpdated.remove(normalizedSet) else setsUpdated[normalizedSet] = currentSetMap
            exam.copy(cancelledQuestionsBySet = setsUpdated)
        }
        db.examDao().update(ExamEntity.fromDomain(updatedExam))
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
            topicTags = topicTags,
            setCode = setCode
        )

        val matchedStudent = findStudentMatchingRoll(
            roll = omrResult.rollNumber,
            workspaceId = examEntity.workspaceId,
            examClassName = examEntity.className
        )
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
        val examEntity = db.examDao().getById(current.examId) ?: return null
        val exam = examEntity.toDomain()
        val roll = newRollNumber ?: current.rollNumber
        val setCode = newSetCode ?: current.detectedSetCode
        val marked = updatedMarkedOptions ?: JsonCodec.fromMarkedOptionsJson(current.markedOptionsJson)
        val rollChanged = newRollNumber != null && !StudentRosterParser.rollsMatch(newRollNumber, current.rollNumber)
        val matched = if (newRollNumber != null) {
            findStudentMatchingRoll(roll, examEntity.workspaceId, examEntity.className)
        } else null
        val hasExplicitCustomName = !newStudentName.isNullOrBlank() &&
            (!rollChanged || (newStudentName != current.studentNameSnapshot && !newStudentName.startsWith("Student ")))
        val name = when {
            hasExplicitCustomName -> newStudentName!!
            matched != null -> matched.name
            rollChanged && current.studentNameSnapshot.startsWith("Student ") -> "Student ${roll.ifBlank { "Sheet" }}"
            !newStudentName.isNullOrBlank() -> newStudentName
            else -> current.studentNameSnapshot
        }

        val (answerKey, topicTags) = resolveAnswerKeyForSet(current.examId, setCode)

        val graded = GradingEngine.grade(
            exam = exam,
            answerKey = answerKey,
            markedAnswers = marked,
            topicTags = topicTags,
            setCode = setCode
        )

        return current.copy(
            studentId = if (rollChanged) matched?.id else (matched?.id ?: current.studentId),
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
        val exam = db.examDao().getById(examId)
        val cleanRoll = rollNumber.trim()
        val matched = if (name.isBlank() && exam != null) {
            findStudentMatchingRoll(cleanRoll, exam.workspaceId, exam.className)
        } else null
        val cleanName = name.trim().ifBlank { matched?.name ?: "Student $cleanRoll" }
        val existing = db.scanResultDao().getByExam(examId)
            .firstOrNull { it.rollNumber == cleanRoll && cleanRoll.isNotEmpty() }
        if (existing == null) {
            db.scanResultDao().insert(
                ScanResultEntity(
                    examId = examId,
                    studentId = matched?.id,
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
            val graded = GradingEngine.grade(exam, answerKey, marked, topicTags, setCode = scan.detectedSetCode)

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

    private suspend fun findStudentMatchingRoll(
        roll: String,
        workspaceId: Long,
        examClassName: String
    ): StudentEntity? {
        if (roll.isBlank()) return null
        val workspaceClasses = db.schoolClassDao().getByWorkspace(workspaceId)
        if (workspaceClasses.isEmpty()) return null
        val studentsByClass = workspaceClasses.associate { cls ->
            cls.id to db.studentDao().getByClass(cls.id)
        }
        return StudentRosterParser.findStudentMatch(
            scannedRoll = roll,
            workspaceId = workspaceId,
            examClassName = examClassName,
            classesInWorkspace = workspaceClasses,
            studentsByClassId = studentsByClass
        )
    }

    private fun saveWarpedScanImage(omrResult: OmrReadResult): String {
        val pixels = omrResult.warpedPixels ?: return ""
        val w = omrResult.warpedWidth
        val h = omrResult.warpedHeight
        if (w <= 0 || h <= 0) return ""
        var bmp: Bitmap? = null
        return runCatching {
            val dir = File(context.filesDir, "scans").apply { mkdirs() }
            val file = File(dir, "scan_${System.currentTimeMillis()}_${warpedImageSeq.incrementAndGet()}.jpg")
            val createdBmp = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
            bmp = createdBmp
            FileOutputStream(file).use { out ->
                createdBmp.compress(Bitmap.CompressFormat.JPEG, 95, out)
            }
            file.absolutePath
        }.getOrDefault("").also {
            runCatching { bmp?.recycle() }
        }
    }
}
