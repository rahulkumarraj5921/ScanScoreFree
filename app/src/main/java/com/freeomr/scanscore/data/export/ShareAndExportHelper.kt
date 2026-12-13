package com.freeomr.scanscore.data.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.freeomr.scanscore.data.local.AnswerKeyEntity
import com.freeomr.scanscore.data.local.ExamEntity
import com.freeomr.scanscore.data.local.JsonCodec
import com.freeomr.scanscore.data.local.McqItemEntity
import com.freeomr.scanscore.data.local.ScanResultEntity
import com.freeomr.scanscore.data.local.ScanScoreDatabase
import com.freeomr.scanscore.data.local.SchoolClassEntity
import com.freeomr.scanscore.data.local.StudentEntity
import com.freeomr.scanscore.data.local.WorkspaceEntity
import com.freeomr.scanscore.domain.model.AttendanceStatus
import com.freeomr.scanscore.domain.model.ExamConfig
import com.freeomr.scanscore.domain.omr.GradingEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object ShareAndExportHelper {

    fun uriForFile(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun shareFile(context: Context, file: File, mimeType: String, title: String) {
        val uri = uriForFile(context, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    fun openOrPrintPdf(context: Context, file: File) {
        val uri = uriForFile(context, file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Open or Print PDF"))
        }.onFailure {
            shareFile(context, file, "application/pdf", "Share PDF")
        }
    }

    fun shareStudentWhatsAppScorecard(
        context: Context,
        exam: ExamConfig,
        scan: ScanResultEntity,
        rank: Int?,
        totalStudents: Int
    ) {
        val rankLine = if (rank != null) "\nRank: #$rank / $totalStudents" else ""
        val message = buildString {
            append("*${exam.title}* (${exam.subject})\n")
            append("Student: *${scan.studentNameSnapshot}*\n")
            append("Roll No: ${scan.rollNumber} | Set: ${scan.detectedSetCode}\n")
            append("Score: *${GradingEngine.formatScore(scan.totalScore)} / ${GradingEngine.formatScore(scan.maxScore)}* (${GradingEngine.formatScore(scan.percentage)}% • ${scan.letterGrade})")
            append(rankLine)
            append("\n✓ Correct: ${scan.correctCount}  |  ✕ Wrong: ${scan.wrongCount}  |  — Skipped: ${scan.skippedCount}")
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message)
        }
        context.startActivity(Intent.createChooser(intent, "Share Scorecard via WhatsApp / Message"))
    }

    fun exportExamCsv(
        context: Context,
        exam: ExamConfig,
        scans: List<ScanResultEntity>
    ): File {
        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val safeTitle = exam.title.replace(Regex("[^A-Za-z0-9_-]"), "_").take(28).ifBlank { "exam" }
        val outFile = File(dir, "Results_${safeTitle}_${System.currentTimeMillis()}.csv")

        val ranked = scans
            .filter { it.attendanceStatus != AttendanceStatus.ABSENT.name }
            .sortedByDescending { it.totalScore }

        val sb = StringBuilder()
        sb.append("Rank,Roll Number,Student Name,Set,Status,Score,Max Score,Percentage,Grade,Correct,Wrong,Skipped")
        for (q in 1..exam.questionCount) {
            sb.append(",Q$q")
        }
        sb.append('\n')

        ranked.forEachIndexed { idx, s ->
            val marked = JsonCodec.fromMarkedOptionsJson(s.markedOptionsJson)
            sb.append("${idx + 1},\"${s.rollNumber}\",\"${s.studentNameSnapshot.replace("\"", "\"\"")}\",${s.detectedSetCode},${s.attendanceStatus},${GradingEngine.formatScore(s.totalScore)},${GradingEngine.formatScore(s.maxScore)},${GradingEngine.formatScore(s.percentage)},${s.letterGrade},${s.correctCount},${s.wrongCount},${s.skippedCount}")
            for (q in 1..exam.questionCount) {
                val opts = marked[q].orEmpty().joinToString("/") { ('A' + it).toString() }
                sb.append(",\"$opts\"")
            }
            sb.append('\n')
        }

        FileOutputStream(outFile).use { it.write(sb.toString().toByteArray(Charsets.UTF_8)) }
        return outFile
    }
}

data class FullBackupPayload(
    val version: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val workspaces: List<WorkspaceEntity> = emptyList(),
    val exams: List<ExamEntity> = emptyList(),
    val answerKeys: List<AnswerKeyEntity> = emptyList(),
    val classes: List<SchoolClassEntity> = emptyList(),
    val students: List<StudentEntity> = emptyList(),
    val scanResults: List<ScanResultEntity> = emptyList(),
    val mcqItems: List<McqItemEntity> = emptyList()
)

object BackupRestoreManager {

    suspend fun exportBackupJson(context: Context, db: ScanScoreDatabase): File = withContext(Dispatchers.IO) {
        val payload = FullBackupPayload(
            workspaces = db.workspaceDao().getAll(),
            exams = db.examDao().getAll(),
            answerKeys = db.answerKeyDao().getAll(),
            classes = db.schoolClassDao().getAll(),
            students = db.studentDao().getAll(),
            scanResults = db.scanResultDao().getAll(),
            mcqItems = db.mcqItemDao().getAll()
        )
        val json = JsonCodec.gson.toJson(payload)
        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val file = File(dir, "ScanScoreFree_Backup_${System.currentTimeMillis()}.json")
        FileOutputStream(file).use { it.write(json.toByteArray(Charsets.UTF_8)) }
        file
    }

    suspend fun restoreBackupJson(json: String, db: ScanScoreDatabase): Int = withContext(Dispatchers.IO) {
        val payload = JsonCodec.gson.fromJson(json, FullBackupPayload::class.java)
            ?: throw IllegalArgumentException("Invalid backup file")

        payload.workspaces.forEach { db.workspaceDao().insert(it) }
        payload.exams.forEach { db.examDao().insert(it) }
        payload.answerKeys.forEach { db.answerKeyDao().upsert(it) }
        payload.classes.forEach { db.schoolClassDao().insert(it) }
        db.studentDao().insertAll(payload.students)
        payload.scanResults.forEach { db.scanResultDao().insert(it) }
        db.mcqItemDao().insertAll(payload.mcqItems)

        payload.exams.size + payload.scanResults.size + payload.students.size
    }
}
