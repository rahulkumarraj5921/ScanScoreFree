package com.freeomr.scanscore.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.freeomr.scanscore.ScanScoreApp
import com.freeomr.scanscore.data.export.BackupRestoreManager
import com.freeomr.scanscore.data.export.OmrPdfGenerator
import com.freeomr.scanscore.data.export.ReportOptions
import com.freeomr.scanscore.data.export.ReportPdfGenerator
import com.freeomr.scanscore.data.export.ShareAndExportHelper
import com.freeomr.scanscore.data.local.AnswerKeyEntity
import com.freeomr.scanscore.data.local.ExamEntity
import com.freeomr.scanscore.data.local.JsonCodec
import com.freeomr.scanscore.data.local.ScanResultEntity
import com.freeomr.scanscore.data.local.SchoolClassEntity
import com.freeomr.scanscore.data.local.StudentEntity
import com.freeomr.scanscore.data.local.WorkspaceEntity
import com.freeomr.scanscore.domain.model.AttendanceStatus
import com.freeomr.scanscore.domain.model.CancelMode
import com.freeomr.scanscore.domain.model.ClassAnalysisSummary
import com.freeomr.scanscore.domain.model.ExamConfig
import com.freeomr.scanscore.domain.model.OmrReadResult
import com.freeomr.scanscore.domain.model.ParsedStudentRow
import com.freeomr.scanscore.domain.omr.GradingEngine
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as ScanScoreApp
    val repository = app.repository
    private val db = app.database
    private val scanMutex = Mutex()
    private var isSharingScorecard = false
    private val safeHandler = CoroutineExceptionHandler { _, throwable ->
        _statusMessage.value = "Action failed safely: ${throwable.localizedMessage ?: "Unexpected error"}"
    }

    private val _selectedWorkspaceId = MutableStateFlow(1L)
    val selectedWorkspaceId: StateFlow<Long> = _selectedWorkspaceId.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    val workspaces: StateFlow<List<WorkspaceEntity>> = repository.workspaces
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allExams: StateFlow<List<ExamEntity>> = repository.allExams
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allAnswerKeys: StateFlow<List<AnswerKeyEntity>> = repository.allAnswerKeys
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allClasses: StateFlow<List<SchoolClassEntity>> = repository.allClasses
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allStudents: StateFlow<List<StudentEntity>> = repository.allStudents
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val workspaceClasses: StateFlow<List<SchoolClassEntity>> = combine(allClasses, selectedWorkspaceId) { classes, wsId ->
        classes.filter { it.workspaceId == wsId }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val workspaceStudentCount: StateFlow<Int> = combine(workspaceClasses, allStudents) { classes, students ->
        val classIds = classes.map { it.id }.toSet()
        students.count { it.classId in classIds }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val totalScanCount: StateFlow<Int> = repository.totalScanCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val presentScanCountsByExam: StateFlow<Map<Long, Int>> = repository.presentScanCountsByExam
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val workspaceExams: StateFlow<List<ExamEntity>> = combine(allExams, selectedWorkspaceId) { exams, wsId ->
        exams.filter { it.workspaceId == wsId }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val currentWorkspace: StateFlow<WorkspaceEntity?> = combine(workspaces, selectedWorkspaceId) { list, wsId ->
        list.firstOrNull { it.id == wsId } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    // Temporary holder for scanned answer key results when scanning a key sheet
    private val _scannedKeyHolder = MutableStateFlow<Map<Int, Int>?>(null)
    val scannedKeyHolder: StateFlow<Map<Int, Int>?> = _scannedKeyHolder.asStateFlow()

    // Unsaved draft scan held for preview before the user taps Save / Next
    private val _pendingPreviewScan = MutableStateFlow<ScanResultEntity?>(null)
    val pendingPreviewScan: StateFlow<ScanResultEntity?> = _pendingPreviewScan.asStateFlow()

    // Live progress indicator for the standalone All Checked OMR Sheets PDF exporter
    private val _checkedOmrExportProgress = MutableStateFlow<String?>(null)
    val checkedOmrExportProgress: StateFlow<String?> = _checkedOmrExportProgress.asStateFlow()

    init {
        viewModelScope.launch(safeHandler) {
            repository.ensureSeeded()
        }
    }

    fun selectWorkspace(workspaceId: Long) {
        _selectedWorkspaceId.value = workspaceId
    }

    fun clearMessage() {
        _statusMessage.value = null
    }

    fun showMessage(msg: String) {
        _statusMessage.value = msg
    }

    fun observeExam(examId: Long): Flow<ExamEntity?> = repository.observeExam(examId)
    fun observeAnswerKeys(examId: Long): Flow<List<AnswerKeyEntity>> = repository.observeAnswerKeys(examId)
    fun observeScanResults(examId: Long): Flow<List<ScanResultEntity>> = repository.observeScanResults(examId)
    fun observeScanCount(examId: Long): Flow<Int> = repository.observeScanCount(examId)
    fun observeScanResult(scanId: Long): Flow<ScanResultEntity?> = repository.observeScanResult(scanId)

    fun saveExam(config: ExamConfig, onSaved: (Long) -> Unit = {}) {
        viewModelScope.launch(safeHandler) {
            val id = repository.saveExam(config.copy(workspaceId = selectedWorkspaceId.value))
            _statusMessage.value = "Exam '${config.title}' saved"
            onSaved(id)
        }
    }

    fun duplicateExam(exam: ExamEntity) {
        viewModelScope.launch(safeHandler) {
            val copyConfig = exam.toDomain().copy(
                id = 0L,
                title = "${exam.title} (Copy)",
                createdAt = System.currentTimeMillis()
            )
            val newId = repository.saveExam(copyConfig)
            val keys = allAnswerKeys.value.filter { it.examId == exam.id }
            for (k in keys) {
                repository.saveAnswerKey(
                    newId,
                    k.setCode,
                    JsonCodec.fromAnswersJson(k.answersJson),
                    JsonCodec.fromTopicTagsJson(k.topicTagsJson)
                )
            }
            _statusMessage.value = "Exam duplicated"
        }
    }

    fun deleteExam(exam: ExamEntity) {
        viewModelScope.launch(safeHandler) {
            repository.deleteExam(exam)
            _statusMessage.value = "Exam deleted"
        }
    }

    fun saveAnswerKey(
        examId: Long,
        setCode: String,
        answers: Map<Int, Int>,
        topicTags: Map<Int, String>,
        onDone: () -> Unit = {}
    ) {
        viewModelScope.launch(safeHandler) {
            repository.saveAnswerKey(examId, setCode, answers, topicTags)
            _statusMessage.value = "Answer key (Set $setCode) saved & sheets re-graded"
            onDone()
        }
    }

    fun setScannedKeyAnswers(answers: Map<Int, Int>) {
        _scannedKeyHolder.value = answers
    }

    fun consumeScannedKeyAnswers() {
        _scannedKeyHolder.value = null
    }

    fun toggleCancelQuestion(
        examId: Long,
        questionNumber: Int,
        mode: CancelMode?,
        setCode: String? = null
    ) {
        viewModelScope.launch(safeHandler) {
            repository.updateQuestionCancellation(examId, questionNumber, mode, setCode)
            val scopeLabel = setCode?.trim()?.uppercase()?.takeIf { it.isNotBlank() }?.let { "Set $it" } ?: "All sets"
            _statusMessage.value = if (mode == null) {
                "Q$questionNumber restored ($scopeLabel)"
            } else {
                "Q$questionNumber bonus/cancelled ($scopeLabel • ${mode.name.lowercase().replace('_', ' ')})"
            }
        }
    }

    suspend fun prepareScanPreview(examId: Long, readResult: OmrReadResult): ScanResultEntity? {
        return scanMutex.withLock {
            _pendingPreviewScan.value?.let { previous ->
                if (previous.id == 0L) repository.discardDraftScan(previous)
            }
            val draft = repository.prepareDraftScanFromOmr(examId, readResult)
            _pendingPreviewScan.value = draft
            draft
        }
    }

    suspend fun saveOmrScan(examId: Long, readResult: OmrReadResult): ScanResultEntity? {
        return scanMutex.withLock {
            repository.saveScanFromOmr(examId, readResult)
        }
    }

    suspend fun commitPendingPreviewScan(): ScanResultEntity? {
        return scanMutex.withLock {
            val draft = _pendingPreviewScan.value ?: return@withLock null
            val saved = repository.commitDraftScan(draft)
            _pendingPreviewScan.value = null
            _statusMessage.value = "Result saved for Roll ${saved.rollNumber.ifBlank { "Sheet" }}"
            saved
        }
    }

    fun discardPendingPreviewScan() {
        val draft = _pendingPreviewScan.value ?: return
        _pendingPreviewScan.value = null
        viewModelScope.launch(safeHandler) {
            repository.discardDraftScan(draft)
        }
    }

    fun updatePendingPreviewCorrection(
        rollNumber: String? = null,
        setCode: String? = null,
        markedOptions: Map<Int, List<Int>>? = null,
        studentName: String? = null
    ) {
        val draft = _pendingPreviewScan.value ?: return
        viewModelScope.launch(safeHandler) {
            val updated = repository.updateDraftScanCorrection(draft, rollNumber, setCode, markedOptions, studentName)
            if (updated != null) {
                _pendingPreviewScan.value = updated
                _statusMessage.value = "Preview updated"
            }
        }
    }

    fun updateScanCorrection(
        scanId: Long,
        rollNumber: String? = null,
        setCode: String? = null,
        markedOptions: Map<Int, List<Int>>? = null,
        studentName: String? = null
    ) {
        viewModelScope.launch(safeHandler) {
            repository.updateScanCorrection(scanId, rollNumber, setCode, markedOptions, studentName)
            _statusMessage.value = "Scan updated & score recalculated"
        }
    }

    fun deleteScanResult(scan: ScanResultEntity) {
        viewModelScope.launch(safeHandler) {
            repository.deleteScanResult(scan)
            _statusMessage.value = "Scanned sheet removed"
        }
    }

    fun markRollAbsent(examId: Long, rollNumber: String, name: String) {
        viewModelScope.launch(safeHandler) {
            repository.markRollAbsent(examId, rollNumber, name)
            _statusMessage.value = "Roll $rollNumber marked absent"
        }
    }

    fun saveSchoolClass(
        classId: Long,
        name: String,
        section: String,
        subject: String,
        onCreated: (Long) -> Unit = {}
    ) {
        viewModelScope.launch(safeHandler) {
            val savedId = repository.saveSchoolClass(
                SchoolClassEntity(
                    id = classId,
                    workspaceId = selectedWorkspaceId.value,
                    name = name,
                    section = section,
                    subject = subject
                )
            )
            _statusMessage.value = "Class '$name' saved"
            onCreated(savedId)
        }
    }

    fun deleteSchoolClass(schoolClass: SchoolClassEntity) {
        viewModelScope.launch(safeHandler) {
            repository.deleteSchoolClass(schoolClass)
            _statusMessage.value = "Class '${schoolClass.name}' removed"
        }
    }

    fun saveStudent(
        classId: Long,
        studentId: Long,
        rollNumber: String,
        name: String,
        parentPhone: String
    ) {
        viewModelScope.launch(safeHandler) {
            repository.upsertStudent(classId, studentId, rollNumber, name, parentPhone)
            _statusMessage.value = "Saved $name (Roll $rollNumber)"
        }
    }

    fun importStudentsToClass(
        classId: Long,
        rows: List<ParsedStudentRow>,
        replaceExisting: Boolean
    ) {
        viewModelScope.launch(safeHandler) {
            val count = repository.importStudentsToClass(classId, rows, replaceExisting)
            _statusMessage.value = "Imported $count students into class list"
        }
    }

    fun deleteStudent(student: StudentEntity) {
        viewModelScope.launch(safeHandler) {
            repository.deleteStudent(student)
            _statusMessage.value = "Removed ${student.name}"
        }
    }

    fun downloadSampleStudentCsv(context: Context) {
        viewModelScope.launch(safeHandler) {
            val file = withContext(Dispatchers.IO) {
                ShareAndExportHelper.exportSampleStudentCsv(context)
            }
            ShareAndExportHelper.shareFile(context, file, "text/csv", "Save Sample Student List CSV")
        }
    }

    fun syncExamStudentNames(examId: Long) {
        viewModelScope.launch(safeHandler) {
            val updated = repository.syncStudentNamesForExam(examId)
            _statusMessage.value = if (updated > 0) {
                "Updated $updated student name(s) from Class Roll List"
            } else {
                "All matching Roll Numbers are already up to date (check Class name matches)"
            }
        }
    }

    fun saveWorkspaceBranding(
        name: String,
        tagline: String,
        accentColorHex: Long,
        logoUri: Uri?,
        context: Context
    ) {
        viewModelScope.launch(safeHandler) {
            val org = workspaces.value.firstOrNull { it.isOrganisation }
            var savedLogoPath = org?.logoPath ?: ""
            if (logoUri != null) {
                savedLogoPath = withContext(Dispatchers.IO) {
                    runCatching {
                        val dir = File(context.filesDir, "logos").apply { mkdirs() }
                        val outFile = File(dir, "org_logo_${System.currentTimeMillis()}.png")
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        context.contentResolver.openInputStream(logoUri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                        if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                            var sample = 1
                            val rawMax = max(bounds.outWidth, bounds.outHeight)
                            while (rawMax / (sample * 2) >= 512) sample *= 2
                            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                            val decoded = context.contentResolver.openInputStream(logoUri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
                            if (decoded != null) {
                                var scaled: Bitmap? = null
                                try {
                                    val curMax = max(decoded.width, decoded.height).coerceAtLeast(1)
                                    scaled = if (curMax > 512) {
                                        val r = 512f / curMax
                                        Bitmap.createScaledBitmap(decoded, max(64, (decoded.width * r).roundToInt()), max(64, (decoded.height * r).roundToInt()), true)
                                    } else decoded
                                    FileOutputStream(outFile).use { output ->
                                        scaled.compress(Bitmap.CompressFormat.PNG, 92, output)
                                    }
                                    outFile.absolutePath
                                } finally {
                                    if (scaled != null && scaled !== decoded && !scaled.isRecycled) scaled.recycle()
                                    if (!decoded.isRecycled) decoded.recycle()
                                }
                            } else savedLogoPath
                        } else savedLogoPath
                    }.getOrDefault(savedLogoPath)
                }
            }
            val updated = if (org != null) {
                org.copy(
                    name = name,
                    tagline = tagline,
                    accentColorHex = accentColorHex,
                    logoPath = savedLogoPath
                )
            } else {
                WorkspaceEntity(
                    name = name,
                    isOrganisation = true,
                    tagline = tagline,
                    accentColorHex = accentColorHex,
                    logoPath = savedLogoPath
                )
            }
            val id = repository.saveWorkspace(updated)
            _selectedWorkspaceId.value = id
            _statusMessage.value = "Organisation profile & OMR branding saved"
        }
    }

    fun printOrShareOmrPdf(context: Context, exam: ExamConfig) {
        viewModelScope.launch(safeHandler) {
            val file = withContext(Dispatchers.IO) {
                OmrPdfGenerator.generateOmrSheetPdf(context, exam, currentWorkspace.value)
            }
            ShareAndExportHelper.openOrPrintPdf(context, file)
        }
    }

    fun exportCsvResults(context: Context, exam: ExamConfig, scans: List<ScanResultEntity>) {
        viewModelScope.launch(safeHandler) {
            val file = withContext(Dispatchers.IO) {
                ShareAndExportHelper.exportExamCsv(context, exam, scans)
            }
            ShareAndExportHelper.shareFile(context, file, "text/csv", "Export Results CSV")
        }
    }

    fun generateAndOpenReportPdf(
        context: Context,
        exam: ExamConfig,
        scans: List<ScanResultEntity>,
        options: ReportOptions,
        audience: String, // "STUDENT", "CLASS", "ALL"
        selectedScan: ScanResultEntity?
    ) {
        viewModelScope.launch(safeHandler) {
            val file = withContext(Dispatchers.IO) {
                val keysBySet = repository.getAnswerKeysBySet(exam.id)
                when (audience) {
                    "CLASS" -> {
                        val analysis = buildClassAnalysisAsync(exam, scans)
                        ReportPdfGenerator.generateClassSummaryPdf(
                            context, exam, scans, analysis, currentWorkspace.value, options
                        )
                    }
                    "ALL" -> {
                        if (scans.count { it.attendanceStatus != AttendanceStatus.ABSENT.name } > 250) {
                            _statusMessage.value = "Exporting top 250 students' PDF report cards (use Class Summary or CSV for all ${scans.size} records)"
                        }
                        ReportPdfGenerator.generateStudentReportPdf(
                            context, exam, scans, currentWorkspace.value, options, singleScan = null, answerKeysBySet = keysBySet
                        )
                    }
                    else -> ReportPdfGenerator.generateStudentReportPdf(
                        context, exam, scans, currentWorkspace.value, options,
                        singleScan = selectedScan ?: scans.firstOrNull(),
                        answerKeysBySet = keysBySet
                    )
                }
            }
            ShareAndExportHelper.openOrPrintPdf(context, file)
        }
    }

    fun generateAndOpenLatestExamPdf(
        context: Context,
        exam: ExamConfig,
        audience: String,
        scansOverride: List<ScanResultEntity>? = null
    ) {
        viewModelScope.launch(safeHandler) {
            val targetScans = scansOverride?.takeIf { it.isNotEmpty() } ?: withContext(Dispatchers.IO) {
                db.scanResultDao().getByExam(exam.id)
            }
            if (targetScans.isEmpty()) {
                _statusMessage.value = "No scanned sheets found yet for this exam."
                return@launch
            }
            generateAndOpenReportPdf(
                context = context,
                exam = exam,
                scans = targetScans,
                options = ReportOptions(),
                audience = audience,
                selectedScan = targetScans.firstOrNull()
            )
        }
    }

    fun generateAndOpenCheckedOmrSheetsPdf(
        context: Context,
        exam: ExamConfig,
        scans: List<ScanResultEntity>,
        options: ReportOptions = ReportOptions()
    ) {
        if (_checkedOmrExportProgress.value != null) return
        val presentCount = scans.count { it.attendanceStatus != AttendanceStatus.ABSENT.name }
        if (presentCount == 0) {
            _statusMessage.value = "No scanned OMR sheets found yet for this exam."
            return
        }
        val cappedCount = minOf(presentCount, 250)
        _checkedOmrExportProgress.value = "Preparing Checked OMR 0 / $cappedCount..."
        if (presentCount > 250) {
            _statusMessage.value = "Exporting first 250 checked OMR sheets (of $presentCount)"
        }
        viewModelScope.launch(safeHandler) {
            try {
                val file = withContext(Dispatchers.IO) {
                    val keysBySet = repository.getAnswerKeysBySet(exam.id)
                    ReportPdfGenerator.generateCheckedOmrSheetsPdf(
                        context = context,
                        exam = exam,
                        scans = scans,
                        workspace = currentWorkspace.value,
                        options = options,
                        answerKeysBySet = keysBySet,
                        onProgress = { cur, tot ->
                            _checkedOmrExportProgress.value = "Preparing Checked OMR $cur / $tot..."
                        }
                    )
                }
                ShareAndExportHelper.openOrPrintPdf(context, file)
            } finally {
                _checkedOmrExportProgress.value = null
            }
        }
    }

    fun shareStudentReportCardImage(
        context: Context,
        exam: ExamConfig,
        scans: List<ScanResultEntity>,
        selectedScan: ScanResultEntity
    ) {
        if (isSharingScorecard) return
        isSharingScorecard = true
        viewModelScope.launch(safeHandler) {
            try {
                val imageFile = withContext(Dispatchers.IO) {
                    val keysBySet = repository.getAnswerKeysBySet(exam.id)
                    ReportPdfGenerator.generateStudentScorecardImage(
                        context = context,
                        exam = exam,
                        scans = scans,
                        workspace = currentWorkspace.value,
                        singleScan = selectedScan,
                        answerKeysBySet = keysBySet
                    )
                }
                ShareAndExportHelper.shareStudentReportCardImage(
                    context = context,
                    imageFile = imageFile,
                    studentName = selectedScan.studentNameSnapshot,
                    rollNumber = selectedScan.rollNumber
                )
            } finally {
                isSharingScorecard = false
            }
        }
    }

    suspend fun generateCheckedOmrImageFile(
        context: Context,
        exam: ExamConfig,
        scans: List<ScanResultEntity>,
        selectedScan: ScanResultEntity
    ): File = withContext(Dispatchers.IO) {
        val keysBySet = repository.getAnswerKeysBySet(exam.id)
        ReportPdfGenerator.generateSingleCheckedOmrImage(
            context = context,
            exam = exam,
            allScans = scans,
            workspace = currentWorkspace.value,
            singleScan = selectedScan,
            answerKeysBySet = keysBySet
        )
    }

    fun exportFullBackup(context: Context) {
        viewModelScope.launch(safeHandler) {
            val file = BackupRestoreManager.exportBackupJson(context, db)
            ShareAndExportHelper.shareFile(context, file, "application/json", "Save ScanScore Free Backup")
        }
    }

    fun restoreFullBackup(context: Context, uri: Uri) {
        viewModelScope.launch(safeHandler) {
            runCatching {
                val json = withContext(Dispatchers.IO) {
                    val maxBytes = 25 * 1024 * 1024
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Cannot read file")
                    stream.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            total += read
                            if (total > maxBytes) {
                                throw IllegalArgumentException("Backup file is too large (max 25 MB)")
                            }
                            out.write(buf, 0, read)
                        }
                        out.toString("UTF-8")
                    }
                }
                BackupRestoreManager.restoreBackupJson(json, db)
            }.onSuccess { count ->
                _statusMessage.value = "Backup restored ($count records)"
            }.onFailure { err ->
                _statusMessage.value = "Restore failed: ${err.message}"
            }
        }
    }

    suspend fun buildClassAnalysisAsync(exam: ExamConfig, scans: List<ScanResultEntity>): ClassAnalysisSummary =
        withContext(Dispatchers.Default) {
            val keys = allAnswerKeys.value
                .filter { it.examId == exam.id }
                .associate { k ->
                    k.setCode to (JsonCodec.fromAnswersJson(k.answersJson) to JsonCodec.fromTopicTagsJson(k.topicTagsJson))
                }
            val present = scans.asSequence()
                .filter { it.attendanceStatus != AttendanceStatus.ABSENT.name }
                .map { s ->
                    GradingEngine.StreamingScanInput(
                        detectedSetCode = s.detectedSetCode,
                        markedAnswers = JsonCodec.fromMarkedOptionsJson(s.markedOptionsJson),
                        cachedScore = s.totalScore,
                        cachedPercent = s.percentage,
                        cachedPassed = s.passed
                    )
                }
                .toList()
            GradingEngine.computeClassAnalysisStreaming(exam, present, keys)
        }
}
