package com.freeomr.scanscore.data.export

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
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
import com.freeomr.scanscore.domain.model.ResultMessageTemplate
import com.freeomr.scanscore.domain.model.StudentRosterParser
import com.freeomr.scanscore.domain.omr.GradingEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder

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

    internal fun escapeCsvCell(raw: String): String {
        val neutralized = if (raw.isNotEmpty() && raw[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) {
            "'$raw"
        } else {
            raw
        }
        return neutralized.replace("\"", "\"\"")
    }

    internal fun isSafeExternalUrl(url: String): Boolean {
        val trimmed = url.trim().lowercase()
        return trimmed.startsWith("https://") || trimmed.startsWith("http://")
    }

    internal fun sanitizeChannelCode(raw: String): String =
        raw.trim().replace(Regex("[^A-Za-z0-9_-]"), "")

    internal fun buildWhatsAppChannelNativeUriString(channelCode: String): String {
        val code = sanitizeChannelCode(channelCode)
        return "whatsapp://channel/$code"
    }

    internal fun buildWhatsAppDirectSendUrl(waDigits: String, message: String): String {
        val cleanDigits = waDigits.filter { it.isDigit() }
        val encoded = URLEncoder.encode(message, "UTF-8").replace("+", "%20")
        return "https://api.whatsapp.com/send?phone=$cleanDigits&text=$encoded"
    }

    /**
     * Play Store-safe SMS composer intent (ACTION_SENDTO smsto:).
     * Requires zero SEND_SMS permission; opens pre-filled message for the exact student.
     */
    fun openSmsComposer(context: Context, rawPhone: String, message: String): Boolean {
        val normalized = ResultMessageTemplate.normalizePhoneForSms(rawPhone) ?: return false
        return runCatching {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$normalized")).apply {
                putExtra("sms_body", message)
                if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /**
     * Opens a pre-filled WhatsApp chat directly to the student's normalized phone number
     * (compatible with both WhatsApp and WhatsApp Business).
     */
    fun openWhatsAppDirectMessage(
        context: Context,
        rawPhone: String,
        message: String,
        defaultCountryCode: String = "91"
    ): Boolean {
        val waDigits = ResultMessageTemplate.normalizePhoneForWhatsApp(rawPhone, defaultCountryCode) ?: return false
        val url = buildWhatsAppDirectSendUrl(waDigits, message)
        return openExternalUrl(context, url)
    }

    fun openExternalUrl(context: Context, url: String): Boolean {
        if (!isSafeExternalUrl(url)) return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /**
     * Opens the app's Google Play Store listing safely (native Play Store app first,
     * falling back cleanly to the HTTPS Play Store web URL with zero crashes).
     */
    fun openPlayStoreListing(context: Context): Boolean {
        val pkg = context.packageName
        val nativeMarket = runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).apply {
                setPackage("com.android.vending")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (nativeMarket) return true
        return openExternalUrl(context, "https://play.google.com/store/apps/details?id=$pkg")
    }

    /**
     * Opens the WhatsApp Channel directly via WhatsApp's native deep-link URI scheme
     * (matching WhatsApp's own "View in WhatsApp" handler), falling back to the canonical
     * https://www.whatsapp.com/channel/... App Link if no direct scheme handler responds.
     */
    fun openWhatsAppChannel(context: Context, channelCode: String, fallbackWebUrl: String): Boolean {
        val cleanCode = sanitizeChannelCode(channelCode)
        if (cleanCode.isNotEmpty()) {
            val nativeLaunched = runCatching {
                val nativeIntent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse(buildWhatsAppChannelNativeUriString(cleanCode))
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(nativeIntent)
                true
            }.getOrDefault(false)
            if (nativeLaunched) return true
        }
        return openExternalUrl(context, fallbackWebUrl)
    }

    /**
     * Opens the URL specifically inside an installed Web Browser (Chrome, Samsung Internet, etc.)
     * so users can view the official WhatsApp Channel landing page and tap "View in WhatsApp".
     */
    fun openUrlInBrowser(context: Context, url: String): Boolean {
        if (!isSafeExternalUrl(url)) return false
        val targetUri = Uri.parse(url.trim())
        val browserPkg = runCatching {
            val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
                .addCategory(Intent.CATEGORY_BROWSABLE)
            val resolved = context.packageManager.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
            resolved.firstOrNull { info ->
                val pkg = info.activityInfo?.packageName ?: ""
                pkg.isNotEmpty() && pkg != "android" && !pkg.contains("whatsapp", ignoreCase = true)
            }?.activityInfo?.packageName
        }.getOrNull()

        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, targetUri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (!browserPkg.isNullOrBlank()) setPackage(browserPkg)
            }
            context.startActivity(intent)
            true
        }.getOrElse {
            openExternalUrl(context, url)
        }
    }

    fun copyTextToClipboard(context: Context, label: String, text: String, toastMessage: String) {
        runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
            Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
        }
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

    /**
     * Sends a checked OMR sheet PNG (with optional caption text) directly to a student's
     * WhatsApp / WhatsApp Business chat using the normalized phone JID, falling back safely
     * to the standard Android image share chooser if WhatsApp is unavailable.
     */
    fun shareImageToWhatsAppPhone(
        context: Context,
        imageFile: File,
        rawPhone: String,
        captionText: String,
        defaultCountryCode: String = "91"
    ): Boolean {
        val uri = uriForFile(context, imageFile)
        val waDigits = ResultMessageTemplate.normalizePhoneForWhatsApp(rawPhone, defaultCountryCode)
        if (waDigits != null) {
            for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
                val sentDirect = runCatching {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        setPackage(pkg)
                        putExtra(Intent.EXTRA_STREAM, uri)
                        if (captionText.isNotBlank()) putExtra(Intent.EXTRA_TEXT, captionText)
                        putExtra("jid", "$waDigits@s.whatsapp.net")
                        clipData = ClipData.newUri(context.contentResolver, "Checked OMR Sheet", uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    true
                }.getOrDefault(false)
                if (sentDirect) return true
            }
        }
        return runCatching {
            val fallback = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                if (captionText.isNotBlank()) putExtra(Intent.EXTRA_TEXT, captionText)
                clipData = ClipData.newUri(context.contentResolver, "Checked OMR Sheet", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            launchChooser(context, fallback, "Send Checked OMR Sheet")
            true
        }.getOrDefault(false)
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
                writer.write("${idx + 1},\"${escapeCsvCell(s.rollNumber)}\",\"${escapeCsvCell(s.studentNameSnapshot)}\",${s.detectedSetCode},${s.attendanceStatus},${GradingEngine.formatScore(s.totalScore)},${GradingEngine.formatScore(s.maxScore)},${GradingEngine.formatScore(s.percentage)},${s.letterGrade},${s.correctCount},${s.wrongCount},${s.skippedCount}")
                for (q in 1..exam.questionCount) {
                    val opts = marked[q].orEmpty().joinToString("/") { ('A' + it).toString() }
                    writer.write(",\"$opts\"")
                }
                writer.write('\n'.code)
            }
        }
        return outFile
    }

    fun exportSampleStudentCsv(context: Context): File {
        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val outFile = File(dir, "ScanScore_Student_List_Template.csv")
        outFile.writeText(StudentRosterParser.buildSampleCsvContent(), Charsets.UTF_8)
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
