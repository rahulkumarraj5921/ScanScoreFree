package com.freeomr.scanscore.data.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.room.withTransaction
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

    internal fun sanitizeFilenamePart(raw: String, fallback: String): String =
        raw.replace(Regex("[^A-Za-z0-9_-]"), "_").trim('_').take(28).ifBlank { fallback }

    internal fun isSafeExternalUrl(url: String): Boolean {
        val trimmed = url.trim().lowercase()
        return trimmed.startsWith("https://") || trimmed.startsWith("http://")
    }

    fun openExternalUrl(context: Context, url: String): Boolean {
        if (!isSafeExternalUrl(url)) return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())).apply {
                if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun launchChooser(context: Context, intent: Intent, title: String) {
        val chooser = Intent.createChooser(intent, title).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun shareFile(context: Context, file: File, mimeType: String, title: String) {
        runCatching {
            val uri = uriForFile(context, file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, title)
                clipData = ClipData.newUri(context.contentResolver, title, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            launchChooser(context, intent, title)
        }
    }

    fun openOrPrintPdf(context: Context, file: File) {
        runCatching {
            val uri = uriForFile(context, file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            launchChooser(context, intent, "Open or Print PDF")
        }.onFailure {
            shareFile(context, file, "application/pdf", "Share PDF")
        }
    }

    fun shareStudentReportCardImage(
        context: Context,
        imageFile: File,
        studentName: String,
        rollNumber: String
    ) {
        val label = studentName.ifBlank { "Roll $rollNumber" }
        shareFile(
            context = context,
            file = imageFile,
            mimeType = "image/png",
            title = "Share Report Card Image ($label)"
        )
    }

    fun exportExamCsv(
        context: Context,
        exam: ExamConfig,
        scans: List<ScanResultEntity>
    ): File {
        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val safeTitle = sanitizeFilenamePart(exam.title, "exam")
        val outFile = File(dir, "Results_${safeTitle}_${System.currentTimeMillis()}.csv")

        val ranked = scans
            .filter { it.attendanceStatus != AttendanceStatus.ABSENT.name }
            .sortedByDescending { it.totalScore }

        outFile.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.write("Rank,Roll Number,Student Name,Set,Status,Score,Max Score,Percentage,Grade,Correct,Wrong,Skipped")
            for (q in 1..exam.questionCount) {
                writer.write(",Q$q")
            }
            writer.write('\n'.code)

            ranked.forEachIndexed { idx, s ->
                val marked = JsonCodec.fromMarkedOptionsJson(s.markedOptionsJson)
                writer.write("${idx + 1},\"${s.rollNumber}\",\"${s.studentNameSnapshot.replace("\"", "\"\"")}\",${s.detectedSetCode},${s.attendanceStatus},${GradingEngine.formatScore(s.totalScore)},${GradingEngine.formatScore(s.maxScore)},${GradingEngine.formatScore(s.percentage)},${s.letterGrade},${s.correctCount},${s.wrongCount},${s.skippedCount}")
                for (q in 1..exam.questionCount) {
                    val opts = marked[q].orEmpty().joinToString("/") { ('A' + it).toString() }
                    writer.write(",\"$opts\"")
                }
                writer.write('\n'.code)
            }
        }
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

        db.withTransaction {
            payload.workspaces.forEach { db.workspaceDao().insert(it) }
            payload.exams.forEach { db.examDao().insert(it) }
            payload.answerKeys.forEach { db.answerKeyDao().upsert(it) }
            payload.classes.forEach { db.schoolClassDao().insert(it) }
            payload.students.chunked(500).forEach { db.studentDao().insertAll(it) }
            payload.scanResults.chunked(500).forEach { db.scanResultDao().insertAll(it) }
            payload.mcqItems.chunked(500).forEach { db.mcqItemDao().insertAll(it) }
        }

        payload.exams.size + payload.scanResults.size + payload.students.size
    }
}
