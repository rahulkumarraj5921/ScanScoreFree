package com.freeomr.scanscore.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.freeomr.scanscore.ScanScoreApp
import com.freeomr.scanscore.data.export.BackupRestoreManager
import com.freeomr.scanscore.data.export.McqPaperPdfGenerator
import com.freeomr.scanscore.data.export.OmrPdfGenerator
import com.freeomr.scanscore.data.export.ReportOptions
import com.freeomr.scanscore.data.export.ReportPdfGenerator
import com.freeomr.scanscore.data.export.ShareAndExportHelper
import com.freeomr.scanscore.data.local.AnswerKeyEntity
import com.freeomr.scanscore.data.local.ExamEntity
import com.freeomr.scanscore.data.local.JsonCodec
import com.freeomr.scanscore.data.local.McqItemEntity
import com.freeomr.scanscore.data.local.ScanResultEntity
import com.freeomr.scanscore.data.local.SchoolClassEntity
import com.freeomr.scanscore.data.local.StudentEntity
import com.freeomr.scanscore.data.local.WorkspaceEntity
import com.freeomr.scanscore.domain.model.AttendanceStatus
import com.freeomr.scanscore.domain.model.CancelMode
import com.freeomr.scanscore.domain.model.ClassAnalysisSummary
import com.freeomr.scanscore.domain.model.ExamConfig
import com.freeomr.scanscore.domain.model.McqQuestion
import com.freeomr.scanscore.domain.model.MultiSetPaperBundle
import com.freeomr.scanscore.domain.model.OmrReadResult
import com.freeomr.scanscore.domain.omr.GradingEngine
import com.freeomr.scanscore.domain.omr.OfflineMcqEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as ScanScoreApp
    val repository = app.repository
    private val db = app.database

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

    val allScanResults: StateFlow<List<ScanResultEntity>> = repository.allScanResults
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allMcqs: StateFlow<List<McqItemEntity>> = repository.allMcqs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val workspaceExams: StateFlow<List<ExamEntity>> = combine(allExams, selectedWorkspaceId) { exams, wsId ->
        exams.filter { it.workspaceId == wsId }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val workspaceClasses: StateFlow<List<SchoolClassEntity>> = combine(allClasses, selectedWorkspaceId) { classes, wsId ->
        classes.filter { it.workspaceId == wsId }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val currentWorkspace: StateFlow<WorkspaceEntity?> = combine(workspaces, selectedWorkspaceId) { list, wsId ->
        list.firstOrNull { it.id == wsId } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    // Temporary holder for scanned answer key results when scanning a key sheet
    private val _scannedKeyHolder = MutableStateFlow<Map<Int, Int>?>(null)
    val scannedKeyHolder: StateFlow<Map<Int, Int>?> = _scannedKeyHolder.asStateFlow()

    init {
        viewModelScope.launch {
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
    fun observeScanResult(scanId: Long): Flow<ScanResultEntity?> = repository.observeScanResult(scanId)
    fun observeStudents(classId: Long): Flow<List<StudentEntity>> = repository.observeStudents(classId)
    fun observeClass(classId: Long): Flow<SchoolClassEntity?> = repository.observeClass(classId)

    fun saveExam(config: ExamConfig, onSaved: (Long) -> Unit = {}) {
        viewModelScope.launch {
            val id = repository.saveExam(config.copy(workspaceId = selectedWorkspaceId.value))
            _statusMessage.value = "Exam '${config.title}' saved"
            onSaved(id)
        }
    }

    fun duplicateExam(exam: ExamEntity) {
        viewModelScope.launch {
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
        viewModelScope.launch {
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
        viewModelScope.launch {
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

    fun toggleCancelQuestion(examId: Long, questionNumber: Int, mode: CancelMode?) {
        viewModelScope.launch {
            repository.updateQuestionCancellation(examId, questionNumber, mode)
            _statusMessage.value = if (mode == null) {
                "Q$questionNumber restored"
            } else {
                "Q$questionNumber marked cancelled (${mode.name.lowercase().replace('_', ' ')})"
            }
        }
    }

    suspend fun saveOmrScan(examId: Long, readResult: OmrReadResult): ScanResultEntity? {
        return repository.saveScanFromOmr(examId, readResult)
    }

    fun updateScanCorrection(
        scanId: Long,
        rollNumber: String? = null,
        setCode: String? = null,
        markedOptions: Map<Int, List<Int>>? = null,
        studentName: String? = null
    ) {
        viewModelScope.launch {
            repository.updateScanCorrection(scanId, rollNumber, setCode, markedOptions, studentName)
            _statusMessage.value = "Scan updated & score recalculated"
        }
    }

    fun deleteScanResult(scan: ScanResultEntity) {
        viewModelScope.launch {
            repository.deleteScanResult(scan)
            _statusMessage.value = "Scanned sheet removed"
        }
    }

    fun markStudentAbsent(examId: Long, student: StudentEntity) {
        viewModelScope.launch {
            repository.markStudentAbsent(examId, student)
            _statusMessage.value = "${student.name} marked absent"
        }
    }

    fun saveClass(name: String, section: String, subject: String) {
        viewModelScope.launch {
            repository.saveClass(
                SchoolClassEntity(
                    workspaceId = selectedWorkspaceId.value,
                    name = name,
                    section = section,
                    subject = subject
                )
            )
            _statusMessage.value = "Class '$name' added"
        }
    }

    fun deleteClass(schoolClass: SchoolClassEntity) {
        viewModelScope.launch {
            repository.deleteClass(schoolClass)
            _statusMessage.value = "Class deleted"
        }
    }

    fun saveStudent(classId: Long, name: String, rollNumber: String, parentPhone: String) {
        viewModelScope.launch {
            repository.saveStudent(
                StudentEntity(
                    classId = classId,
                    name = name,
                    rollNumber = rollNumber,
                    parentPhone = parentPhone
                )
            )
            _statusMessage.value = "Student '$name' saved"
        }
    }

    fun importStudentsBulk(classId: Long, rawLines: String) {
        viewModelScope.launch {
            val count = repository.importStudentsBulk(classId, rawLines)
            _statusMessage.value = if (count > 0) "Imported $count students" else "No valid rows found (use Roll, Name)"
        }
    }

    fun deleteStudent(student: StudentEntity) {
        viewModelScope.launch {
            repository.deleteStudent(student)
        }
    }

    fun saveWorkspaceBranding(
        name: String,
        tagline: String,
        accentColorHex: Long,
        logoUri: Uri?,
        context: Context
    ) {
        viewModelScope.launch {
            val org = workspaces.value.firstOrNull { it.isOrganisation }
            var savedLogoPath = org?.logoPath ?: ""
            if (logoUri != null) {
                savedLogoPath = withContext(Dispatchers.IO) {
                    runCatching {
                        val dir = File(context.filesDir, "logos").apply { mkdirs() }
                        val outFile = File(dir, "org_logo_${System.currentTimeMillis()}.png")
                        context.contentResolver.openInputStream(logoUri)?.use { input ->
                            FileOutputStream(outFile).use { output -> input.copyTo(output) }
                        }
                        outFile.absolutePath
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
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                OmrPdfGenerator.generateOmrSheetPdf(context, exam, currentWorkspace.value)
            }
            ShareAndExportHelper.openOrPrintPdf(context, file)
        }
    }

    fun exportCsvResults(context: Context, exam: ExamConfig, scans: List<ScanResultEntity>) {
        viewModelScope.launch {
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
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                when (audience) {
                    "CLASS" -> {
                        val analysis = buildClassAnalysis(exam, scans)
                        ReportPdfGenerator.generateClassSummaryPdf(
                            context, exam, scans, analysis, currentWorkspace.value, options
                        )
                    }
                    "ALL" -> ReportPdfGenerator.generateStudentReportPdf(
                        context, exam, scans, currentWorkspace.value, options, singleScan = null
                    )
                    else -> ReportPdfGenerator.generateStudentReportPdf(
                        context, exam, scans, currentWorkspace.value, options, singleScan = selectedScan ?: scans.firstOrNull()
                    )
                }
            }
            ShareAndExportHelper.openOrPrintPdf(context, file)
        }
    }

    fun saveMcqQuestion(question: McqQuestion) {
        viewModelScope.launch {
            repository.saveMcq(question)
            _statusMessage.value = "Question added to offline bank"
        }
    }

    fun deleteMcq(item: McqItemEntity) {
        viewModelScope.launch {
            repository.deleteMcq(item)
        }
    }

    fun generateMultiSetPaperAndExam(
        context: Context,
        title: String,
        subject: String,
        className: String,
        selectedQuestions: List<McqQuestion>,
        setCount: Int,
        positiveMarks: Double,
        negativeMarks: Double,
        createExamInApp: Boolean,
        exportPdf: Boolean,
        onExamCreated: (Long) -> Unit = {}
    ) {
        viewModelScope.launch {
            val bundle: MultiSetPaperBundle = withContext(Dispatchers.Default) {
                OfflineMcqEngine.generateMultiSetPaper(
                    title = title,
                    subject = subject,
                    className = className,
                    questions = selectedQuestions,
                    setCount = setCount
                )
            }
            if (createExamInApp) {
                val config = ExamConfig(
                    workspaceId = selectedWorkspaceId.value,
                    title = title,
                    subject = subject,
                    className = className,
                    questionCount = selectedQuestions.size.coerceIn(1, 200),
                    optionCount = (selectedQuestions.maxOfOrNull { it.options.size } ?: 4).coerceIn(4, 5),
                    setCount = setCount,
                    markingScheme = com.freeomr.scanscore.domain.model.MarkingScheme(
                        positiveMarks = positiveMarks,
                        negativeMarks = negativeMarks
                    )
                )
                val examId = repository.saveExam(config)
                for (paperSet in bundle.sets) {
                    val topics = paperSet.items.associate { it.setQuestionNumber to it.topic }
                    repository.saveAnswerKey(examId, paperSet.setCode, paperSet.answerKey, topics)
                }
                _statusMessage.value = "Created exam & ${bundle.sets.size} shuffled answer keys!"
                onExamCreated(examId)
            }
            if (exportPdf) {
                val pdfFile = withContext(Dispatchers.IO) {
                    McqPaperPdfGenerator.generatePaperBundlePdf(context, bundle)
                }
                ShareAndExportHelper.openOrPrintPdf(context, pdfFile)
            }
        }
    }

    fun exportFullBackup(context: Context) {
        viewModelScope.launch {
            val file = BackupRestoreManager.exportBackupJson(context, db)
            ShareAndExportHelper.shareFile(context, file, "application/json", "Save ScanScore Free Backup")
        }
    }

    fun restoreFullBackup(context: Context, uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val json = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: throw IllegalStateException("Cannot read file")
                }
                BackupRestoreManager.restoreBackupJson(json, db)
            }.onSuccess { count ->
                _statusMessage.value = "Backup restored ($count records)"
            }.onFailure { err ->
                _statusMessage.value = "Restore failed: ${err.message}"
            }
        }
    }

    fun buildClassAnalysis(exam: ExamConfig, scans: List<ScanResultEntity>): ClassAnalysisSummary {
        val keys = allAnswerKeys.value.filter { it.examId == exam.id }.associateBy { it.setCode }
        val present = scans.filter { it.attendanceStatus != AttendanceStatus.ABSENT.name }
        val pairs = present.map { s ->
            val keyEntity = keys[s.detectedSetCode] ?: keys["A"]
            val ansKey = keyEntity?.let { JsonCodec.fromAnswersJson(it.answersJson) } ?: emptyMap()
            val topics = keyEntity?.let { JsonCodec.fromTopicTagsJson(it.topicTagsJson) } ?: emptyMap()
            val marked = JsonCodec.fromMarkedOptionsJson(s.markedOptionsJson)
            GradingEngine.grade(exam, ansKey, marked, topics) to ansKey
        }
        return GradingEngine.computeClassAnalysis(exam, pairs)
    }
}
