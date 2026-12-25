package com.freeomr.scanscore.data.scanner

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.freeomr.scanscore.MainActivity
import com.freeomr.scanscore.R
import com.freeomr.scanscore.ScanScoreApp
import com.freeomr.scanscore.data.local.ScanResultEntity
import com.freeomr.scanscore.domain.model.ExamConfig
import com.freeomr.scanscore.domain.omr.GradingEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

data class PendingAutoPdfExport(
    val exam: ExamConfig,
    val audience: String,
    val batchScans: List<ScanResultEntity>
)

data class HardwareScanUiState(
    val activeExamId: Long = 0L,
    val scanners: List<DiscoveredEsclScanner> = emptyList(),
    val selectedScanner: DiscoveredEsclScanner? = null,
    val selectedSource: EsclInputSource = EsclInputSource.ADF,
    val splitTwoPerA4: Boolean = false,
    val autoGeneratePdf: Boolean = true,
    val autoPdfAudience: String = "CLASS",
    val isDiscovering: Boolean = false,
    val isConnectingManual: Boolean = false,
    val isScanningJob: Boolean = false,
    val liveStatus: String = "Searching Wi-Fi Mopria / AirScan (eSCL) scanners...",
    val liveGradedCount: Int = 0,
    val liveErrorText: String? = null,
    val lastSummary: BatchScanSummary? = null,
    val pendingAutoPdf: PendingAutoPdfExport? = null
)

/**
 * Keeps CPU and Wi-Fi radio awake with finite safety timeouts while scanning over Wi-Fi or
 * processing multi-page printer PDFs, even if the phone locks or its screen turns off.
 */
internal class ScanPowerLockGuard(private val context: Context) {
    private val guard = Any()
    private var cpuWakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    fun acquire(tagSuffix: String) {
        synchronized(guard) {
            runCatching {
                val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                if (cpuWakeLock == null && pm != null) {
                    cpuWakeLock = pm.newWakeLock(
                        PowerManager.PARTIAL_WAKE_LOCK,
                        "ScanScoreFree:$tagSuffix"
                    ).apply { setReferenceCounted(false) }
                }
                cpuWakeLock?.acquire(MAX_LOCK_DURATION_MS)
            }
            runCatching {
                val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                if (wifiLock == null && wm != null) {
                    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                    } else {
                        @Suppress("DEPRECATION")
                        WifiManager.WIFI_MODE_FULL_HIGH_PERF
                    }
                    wifiLock = wm.createWifiLock(mode, "ScanScoreFree:Wifi_$tagSuffix").apply {
                        setReferenceCounted(false)
                    }
                }
                if (wifiLock?.isHeld == false) {
                    wifiLock?.acquire()
                }
            }
        }
    }

    fun release() {
        synchronized(guard) {
            runCatching {
                if (cpuWakeLock?.isHeld == true) cpuWakeLock?.release()
            }
            runCatching {
                if (wifiLock?.isHeld == true) wifiLock?.release()
            }
        }
    }

    companion object {
        private const val MAX_LOCK_DURATION_MS = 20L * 60L * 1000L
    }
}

/**
 * Foreground Service keeping Wi-Fi printer scanning and OMR grading active when the screen locks
 * or turns off on Android 7–15 devices.
 */
class PrinterScanForegroundService : Service() {

    private var lockGuard: ScanPowerLockGuard? = null
    private var inForeground = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        lockGuard = ScanPowerLockGuard(applicationContext)
        ensureChannel(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopAndCleanup()
            return START_NOT_STICKY
        }

        val status = intent?.getStringExtra(EXTRA_STATUS)
            ?.takeIf { it.isNotBlank() }
            ?: "Scanning OMR sheets from printer..."
        lockGuard?.acquire("PrinterFgs")

        val notification = buildNotification(applicationContext, status)
        if (!inForeground) {
            val startedOk = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
                true
            }.getOrDefault(false)
            inForeground = startedOk
            if (!startedOk) {
                stopAndCleanup()
                return START_NOT_STICKY
            }
        } else {
            runCatching {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.notify(NOTIFICATION_ID, notification)
            }
        }
        serviceRunning.set(true)
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int) {
        HardwareScanCoordinator.onServiceTimedOut()
        stopAndCleanup()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        HardwareScanCoordinator.onServiceTimedOut()
        stopAndCleanup()
    }

    override fun onDestroy() {
        serviceRunning.set(false)
        inForeground = false
        lockGuard?.release()
        lockGuard = null
        super.onDestroy()
    }

    private fun stopAndCleanup() {
        serviceRunning.set(false)
        inForeground = false
        lockGuard?.release()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        stopSelf()
    }

    companion object {
        private const val ACTION_START = "com.freeomr.scanscore.action.START_PRINTER_SCAN"
        private const val ACTION_STOP = "com.freeomr.scanscore.action.STOP_PRINTER_SCAN"
        private const val EXTRA_STATUS = "extra_printer_status"
        private const val CHANNEL_ID = "scanscore_printer_scan"
        private const val NOTIFICATION_ID = 4109

        private val serviceRunning = AtomicBoolean(false)

        fun start(context: Context, initialStatus: String) {
            val appCtx = context.applicationContext
            ensureChannel(appCtx)
            val intent = Intent(appCtx, PrinterScanForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_STATUS, initialStatus)
            }
            runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
            }
        }

        fun updateProgress(context: Context, statusText: String) {
            if (!serviceRunning.get()) return
            val appCtx = context.applicationContext
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(appCtx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            runCatching {
                val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.notify(NOTIFICATION_ID, buildNotification(appCtx, statusText))
            }
        }

        fun stop(context: Context) {
            serviceRunning.set(false)
            val appCtx = context.applicationContext
            runCatching {
                appCtx.stopService(Intent(appCtx, PrinterScanForegroundService::class.java))
            }
            runCatching {
                val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(NOTIFICATION_ID)
            }
        }

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "Printer & Batch OMR Scanning",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Keeps Wi-Fi printer scanning and OMR evaluation active while screen turns off."
                        setShowBadge(false)
                    }
                    nm.createNotificationChannel(channel)
                }
            }
        }

        private fun buildNotification(context: Context, statusText: String): Notification {
            val tapIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val tapFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pendingTap = PendingIntent.getActivity(context, 4109, tapIntent, tapFlags)

            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context)
            }
            return builder
                .setSmallIcon(R.drawable.ic_stat_scan)
                .setContentTitle("ScanScore Free • Printer Scan Active")
                .setContentText(statusText)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(pendingTap)
                .build()
        }
    }
}

/**
 * Application-scoped coordinator owning printer/batch scan execution so jobs keep running cleanly
 * across screen timeouts, device lock, orientation changes, and temporary UI closures.
 */
object HardwareScanCoordinator {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(HardwareScanUiState())
    val state: StateFlow<HardwareScanUiState> = _state.asStateFlow()

    @Volatile
    private var activeJob: Job? = null
    private val jobStartLock = Any()

    @Volatile
    private var liveSheetSavedListener: ((ScanResultEntity) -> Unit)? = null

    fun setLiveSheetSavedListener(listener: ((ScanResultEntity) -> Unit)?) {
        liveSheetSavedListener = listener
    }

    fun bindExam(examId: Long) {
        _state.update { cur ->
            if (cur.activeExamId == examId || cur.isScanningJob) cur
            else cur.copy(
                activeExamId = examId,
                liveGradedCount = 0,
                liveErrorText = null,
                lastSummary = null
            )
        }
    }

    fun selectScanner(scanner: DiscoveredEsclScanner) {
        _state.update { cur ->
            cur.copy(
                selectedScanner = scanner,
                selectedSource = if (scanner.capabilities.adf != null) EsclInputSource.ADF else EsclInputSource.PLATEN
            )
        }
    }

    fun selectSource(source: EsclInputSource) {
        _state.update { it.copy(selectedSource = source) }
    }

    fun setSplitTwoPerA4(enabled: Boolean) {
        _state.update { it.copy(splitTwoPerA4 = enabled) }
    }

    fun setAutoGeneratePdf(enabled: Boolean) {
        _state.update { it.copy(autoGeneratePdf = enabled) }
    }

    fun setAutoPdfAudience(audience: String) {
        _state.update { it.copy(autoPdfAudience = audience) }
    }

    fun consumePendingAutoPdf() {
        _state.update { it.copy(pendingAutoPdf = null) }
    }

    fun refreshDiscovery(context: Context) {
        val snapshot = _state.value
        if (snapshot.isScanningJob || snapshot.isDiscovering) return
        val appCtx = context.applicationContext
        scope.launch {
            _state.update {
                it.copy(
                    isDiscovering = true,
                    liveErrorText = null,
                    liveStatus = "Searching same Wi-Fi network for Mopria / eSCL scanners..."
                )
            }
            try {
                val found = EsclNetworkClient.discoverWifiScanners(
                    context = appCtx,
                    timeoutMs = 4200L,
                    onScannerFound = { scanner ->
                        _state.update { cur ->
                            val list = cur.scanners.toMutableList()
                            val idx = list.indexOfFirst { it.id == scanner.id }
                            if (idx >= 0) list[idx] = scanner else list.add(scanner)
                            val sel = cur.selectedScanner ?: scanner
                            val src = if (cur.selectedScanner == null) {
                                if (scanner.capabilities.adf != null) EsclInputSource.ADF else EsclInputSource.PLATEN
                            } else cur.selectedSource
                            cur.copy(scanners = list, selectedScanner = sel, selectedSource = src)
                        }
                    }
                )
                _state.update { cur ->
                    val list = cur.scanners.toMutableList()
                    found.forEach { s ->
                        if (list.none { it.id == s.id }) list.add(s)
                    }
                    val sel = cur.selectedScanner ?: list.firstOrNull()
                    val src = if (cur.selectedScanner == null && sel != null) {
                        if (sel.capabilities.adf != null) EsclInputSource.ADF else EsclInputSource.PLATEN
                    } else cur.selectedSource
                    val statusMsg = if (list.isEmpty()) {
                        "No Wi-Fi eSCL scanner auto-found. Enter printer IP below or import ADF PDF."
                    } else {
                        "Found ${list.size} Wi-Fi scanner(s). Select ADF or Flatbed and start."
                    }
                    cur.copy(scanners = list, selectedScanner = sel, selectedSource = src, liveStatus = statusMsg)
                }
            } catch (_: Throwable) {
                _state.update { it.copy(liveStatus = "Wi-Fi scan discovery unavailable. Enter printer IP or import ADF PDF.") }
            } finally {
                _state.update { it.copy(isDiscovering = false) }
            }
        }
    }

    fun connectManual(rawHostOrUrl: String) {
        val snapshot = _state.value
        if (snapshot.isScanningJob || snapshot.isConnectingManual) return
        scope.launch {
            _state.update {
                it.copy(
                    isConnectingManual = true,
                    liveErrorText = null,
                    liveStatus = "Connecting to $rawHostOrUrl..."
                )
            }
            val result = EsclNetworkClient.connectManual(rawHostOrUrl)
            result.onSuccess { scanner ->
                _state.update { cur ->
                    val list = cur.scanners.toMutableList()
                    val idx = list.indexOfFirst { it.id == scanner.id }
                    if (idx >= 0) list[idx] = scanner else list.add(0, scanner)
                    cur.copy(
                        scanners = list,
                        selectedScanner = scanner,
                        selectedSource = if (scanner.capabilities.adf != null) EsclInputSource.ADF else EsclInputSource.PLATEN,
                        liveStatus = "Connected to ${scanner.name}. Ready to scan."
                    )
                }
            }.onFailure { err ->
                _state.update { cur ->
                    cur.copy(
                        liveErrorText = err.localizedMessage ?: "Connection failed",
                        liveStatus = "Could not connect to manual IP."
                    )
                }
            }
            _state.update { it.copy(isConnectingManual = false) }
        }
    }

    fun startEsclScan(
        context: Context,
        exam: ExamConfig,
        scanner: DiscoveredEsclScanner
    ) {
        val appCtx = context.applicationContext
        val preferredSource: EsclInputSource
        val splitTwoPerA4: Boolean
        synchronized(jobStartLock) {
            if (_state.value.isScanningJob || activeJob?.isActive == true) return
            preferredSource = _state.value.selectedSource
            splitTwoPerA4 = _state.value.splitTwoPerA4
            _state.update {
                it.copy(
                    activeExamId = exam.id,
                    isScanningJob = true,
                    liveErrorText = null,
                    liveGradedCount = 0,
                    lastSummary = null,
                    pendingAutoPdf = null,
                    liveStatus = "Starting Wi-Fi scan on ${scanner.name}..."
                )
            }
        }
        val spec = exam.toTemplateSpec()

        activeJob = scope.launch {
            val lockGuard = ScanPowerLockGuard(appCtx)
            lockGuard.acquire("CoordinatorEscl")
            PrinterScanForegroundService.start(appCtx, "Connecting to ${scanner.name}...")

            val allSaved = ArrayList<ScanResultEntity>()
            val allFails = ArrayList<String>()
            val allDups = ArrayList<String>()
            val allConflicts = ArrayList<String>()
            val batchDeduplicator = BatchScanDeduplicator()
            val esclDuplicates = java.util.concurrent.atomic.AtomicInteger(0)
            var pulledPages = 0
            var evalTotal = 0
            var batchDupTotal = 0

            val saveScanFn: suspend (com.freeomr.scanscore.domain.model.OmrReadResult) -> ScanResultEntity? = { read ->
                val saved = withContext(NonCancellable) {
                    (appCtx as ScanScoreApp).repository.saveScanFromOmr(exam.id, read)
                }
                if (saved != null) {
                    liveSheetSavedListener?.invoke(saved)
                }
                saved
            }

            try {
                val jobResult = EsclNetworkClient.executeScanJob(
                    scanner = scanner,
                    preferredSource = preferredSource,
                    cacheDir = appCtx.cacheDir,
                    onProgressStatus = { msg ->
                        _state.update { it.copy(liveStatus = msg) }
                        PrinterScanForegroundService.updateProgress(appCtx, msg)
                    },
                    onDuplicatePageSkipped = { count ->
                        esclDuplicates.set(count)
                        val msg = "Duplicate printer replay skipped ($count) — pulling next sheet..."
                        _state.update { it.copy(liveStatus = msg) }
                        PrinterScanForegroundService.updateProgress(appCtx, msg)
                    },
                    onDocumentPage = { doc ->
                        val pageSummary = BatchOmrImportEngine.processDocumentBytes(
                            context = appCtx,
                            pageLabel = "Sheet #${doc.pageNumber}",
                            bytes = doc.bytes,
                            mimeType = doc.mimeType,
                            spec = spec,
                            splitTwoPerA4For50Q = splitTwoPerA4,
                            saveScan = saveScanFn,
                            deduplicator = batchDeduplicator,
                            onStatus = { msg ->
                                _state.update { it.copy(liveStatus = msg) }
                                PrinterScanForegroundService.updateProgress(appCtx, msg)
                            }
                        )
                        pulledPages += maxOf(1, pageSummary.totalInputPages)
                        evalTotal += pageSummary.evaluatedSheets
                        allSaved.addAll(pageSummary.savedScans)
                        allFails.addAll(pageSummary.failedNotes)
                        batchDupTotal += pageSummary.duplicateCount
                        allDups.addAll(pageSummary.duplicateNotes)
                        allConflicts.addAll(pageSummary.rollConflictNotes)
                        _state.update { it.copy(liveGradedCount = allSaved.size) }
                        PrinterScanForegroundService.updateProgress(
                            appCtx,
                            "Graded ${allSaved.size} unique sheet(s) from $pulledPages page(s)..."
                        )
                    }
                )

                val totalDupCount = esclDuplicates.get() + batchDupTotal
                val totalPrinterPages = pulledPages + esclDuplicates.get()
                val dupNotesFinal = if (esclDuplicates.get() > 0) {
                    listOf("Printer re-sent ${esclDuplicates.get()} exact duplicate page(s) — skipped automatically") + allDups
                } else allDups

                jobResult.onSuccess {
                    completeBatch(
                        exam = exam,
                        summary = BatchScanSummary(
                            sourceLabel = scanner.name,
                            totalInputPages = totalPrinterPages,
                            evaluatedSheets = evalTotal,
                            savedCount = allSaved.size,
                            failedNotes = allFails,
                            savedScans = allSaved,
                            duplicateCount = totalDupCount,
                            duplicateNotes = dupNotesFinal,
                            rollConflictNotes = allConflicts
                        )
                    )
                }.onFailure { err ->
                    if (allSaved.isNotEmpty()) {
                        completeBatch(
                            exam = exam,
                            summary = BatchScanSummary(
                                sourceLabel = scanner.name,
                                totalInputPages = totalPrinterPages,
                                evaluatedSheets = evalTotal,
                                savedCount = allSaved.size,
                                failedNotes = allFails + (err.localizedMessage ?: "Stopped mid-job"),
                                savedScans = allSaved,
                                duplicateCount = totalDupCount,
                                duplicateNotes = dupNotesFinal,
                                rollConflictNotes = allConflicts
                            )
                        )
                    } else {
                        _state.update {
                            it.copy(
                                liveErrorText = err.localizedMessage ?: "Could not pull sheets from Wi-Fi scanner",
                                liveStatus = "Wi-Fi scan did not complete."
                            )
                        }
                    }
                }
            } catch (_: CancellationException) {
                val totalDupCount = esclDuplicates.get() + batchDupTotal
                val totalPrinterPages = pulledPages + esclDuplicates.get()
                if (allSaved.isNotEmpty()) {
                    _state.update { cur ->
                        cur.copy(
                            lastSummary = BatchScanSummary(
                                sourceLabel = scanner.name,
                                totalInputPages = totalPrinterPages,
                                evaluatedSheets = evalTotal,
                                savedCount = allSaved.size,
                                failedNotes = allFails,
                                savedScans = allSaved,
                                duplicateCount = totalDupCount,
                                duplicateNotes = allDups,
                                rollConflictNotes = allConflicts
                            ),
                            liveStatus = "Stopped scan after ${allSaved.size} unique sheet(s)."
                        )
                    }
                } else {
                    _state.update { it.copy(liveStatus = "Scan stopped.") }
                }
            } finally {
                PrinterScanForegroundService.stop(appCtx)
                lockGuard.release()
                _state.update { it.copy(isScanningJob = false) }
                activeJob = null
            }
        }
    }

    fun startPdfBatchScan(context: Context, exam: ExamConfig, uri: Uri) {
        val appCtx = context.applicationContext
        val splitTwoPerA4: Boolean
        synchronized(jobStartLock) {
            if (_state.value.isScanningJob || activeJob?.isActive == true) return
            splitTwoPerA4 = _state.value.splitTwoPerA4
            _state.update {
                it.copy(
                    activeExamId = exam.id,
                    isScanningJob = true,
                    liveErrorText = null,
                    liveGradedCount = 0,
                    lastSummary = null,
                    pendingAutoPdf = null,
                    liveStatus = "Opening multi-page scanner PDF..."
                )
            }
        }
        val spec = exam.toTemplateSpec()

        activeJob = scope.launch {
            val lockGuard = ScanPowerLockGuard(appCtx)
            lockGuard.acquire("CoordinatorPdf")
            PrinterScanForegroundService.start(appCtx, "Processing scanner PDF batch...")
            val saveScanFn: suspend (com.freeomr.scanscore.domain.model.OmrReadResult) -> ScanResultEntity? = { read ->
                val saved = withContext(NonCancellable) {
                    (appCtx as ScanScoreApp).repository.saveScanFromOmr(exam.id, read)
                }
                if (saved != null) liveSheetSavedListener?.invoke(saved)
                saved
            }
            try {
                val summary = BatchOmrImportEngine.processPdfUri(
                    context = appCtx,
                    uri = uri,
                    spec = spec,
                    splitTwoPerA4For50Q = splitTwoPerA4,
                    saveScan = saveScanFn,
                    onStatus = { status ->
                        _state.update { it.copy(liveStatus = status) }
                        PrinterScanForegroundService.updateProgress(appCtx, status)
                    }
                )
                _state.update { it.copy(liveGradedCount = summary.savedCount) }
                completeBatch(exam, summary)
            } catch (_: CancellationException) {
                _state.update { it.copy(liveStatus = "PDF batch scan cancelled.") }
            } catch (t: Throwable) {
                _state.update { it.copy(liveErrorText = t.localizedMessage ?: "Failed to process PDF batch") }
            } finally {
                PrinterScanForegroundService.stop(appCtx)
                lockGuard.release()
                _state.update { it.copy(isScanningJob = false) }
                activeJob = null
            }
        }
    }

    fun startImageBatchScan(context: Context, exam: ExamConfig, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val appCtx = context.applicationContext
        val splitTwoPerA4: Boolean
        synchronized(jobStartLock) {
            if (_state.value.isScanningJob || activeJob?.isActive == true) return
            splitTwoPerA4 = _state.value.splitTwoPerA4
            _state.update {
                it.copy(
                    activeExamId = exam.id,
                    isScanningJob = true,
                    liveErrorText = null,
                    liveGradedCount = 0,
                    lastSummary = null,
                    pendingAutoPdf = null,
                    liveStatus = "Starting batch scan of ${uris.size} photo(s)..."
                )
            }
        }
        val spec = exam.toTemplateSpec()

        activeJob = scope.launch {
            val lockGuard = ScanPowerLockGuard(appCtx)
            lockGuard.acquire("CoordinatorImages")
            PrinterScanForegroundService.start(appCtx, "Processing ${uris.size} scanned photo(s)...")
            val saveScanFn: suspend (com.freeomr.scanscore.domain.model.OmrReadResult) -> ScanResultEntity? = { read ->
                val saved = withContext(NonCancellable) {
                    (appCtx as ScanScoreApp).repository.saveScanFromOmr(exam.id, read)
                }
                if (saved != null) liveSheetSavedListener?.invoke(saved)
                saved
            }
            try {
                val summary = BatchOmrImportEngine.processImageUris(
                    context = appCtx,
                    uris = uris,
                    spec = spec,
                    splitTwoPerA4For50Q = splitTwoPerA4,
                    saveScan = saveScanFn,
                    onStatus = { status ->
                        _state.update { it.copy(liveStatus = status) }
                        PrinterScanForegroundService.updateProgress(appCtx, status)
                    }
                )
                _state.update { it.copy(liveGradedCount = summary.savedCount) }
                completeBatch(exam, summary)
            } catch (_: CancellationException) {
                _state.update { it.copy(liveStatus = "Photo batch scan cancelled.") }
            } catch (t: Throwable) {
                _state.update { it.copy(liveErrorText = t.localizedMessage ?: "Failed to process scanned photos") }
            } finally {
                PrinterScanForegroundService.stop(appCtx)
                lockGuard.release()
                _state.update { it.copy(isScanningJob = false) }
                activeJob = null
            }
        }
    }

    fun stopActiveScan() {
        activeJob?.cancel()
    }

    fun onServiceTimedOut() {
        activeJob?.cancel()
    }

    internal fun completeBatch(exam: ExamConfig, summary: BatchScanSummary) {
        _state.update { cur ->
            val hasIssues = summary.failedNotes.isNotEmpty()
            if (summary.savedCount > 0) {
                val autoPdf = if (cur.autoGeneratePdf && !hasIssues) {
                    PendingAutoPdfExport(exam, cur.autoPdfAudience, summary.savedScans)
                } else null
                cur.copy(
                    lastSummary = summary,
                    liveErrorText = if (hasIssues) {
                        "${summary.failedNotes.size} skipped/issue(s) while grading ${summary.totalInputPages} printer page(s). Review below before exporting."
                    } else null,
                    liveStatus = if (hasIssues) {
                        buildString {
                            append("Attention: ${summary.savedCount} graded")
                            if (summary.duplicateCount > 0) append(", ${summary.duplicateCount} dup skipped")
                            append(", ${summary.failedNotes.size} skipped/issue.")
                        }
                    } else {
                        buildString {
                            append("Done: ${summary.savedCount} unique sheet(s) graded")
                            if (summary.duplicateCount > 0) append(" (${summary.duplicateCount} duplicate skipped)")
                            append(".")
                        }
                    },
                    pendingAutoPdf = autoPdf
                )
            } else {
                cur.copy(
                    lastSummary = summary,
                    liveErrorText = summary.failedNotes.firstOrNull() ?: "No valid OMR sheets detected in the scanned pages.",
                    liveStatus = "Scan finished (0 valid sheets saved)."
                )
            }
        }
    }
}
