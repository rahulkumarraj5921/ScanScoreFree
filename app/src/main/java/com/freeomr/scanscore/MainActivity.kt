package com.freeomr.scanscore

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.freeomr.scanscore.domain.model.ClassAnalysisSummary
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.freeomr.scanscore.data.export.ReportOptions
import com.freeomr.scanscore.data.export.ShareAndExportHelper
import com.freeomr.scanscore.data.local.AnswerKeyDraftStore
import com.freeomr.scanscore.data.local.AppThemeMode
import com.freeomr.scanscore.data.local.ExamEntity
import com.freeomr.scanscore.data.local.JsonCodec
import com.freeomr.scanscore.data.local.ResultMessagePreferences
import com.freeomr.scanscore.data.local.ScanResultEntity
import com.freeomr.scanscore.data.local.ThemePreferences
import com.freeomr.scanscore.data.scanner.HardwareScanCoordinator
import com.freeomr.scanscore.data.security.BiometricHelper
import com.freeomr.scanscore.data.security.PinVerifyResult
import com.freeomr.scanscore.data.security.TeacherLockManager
import com.freeomr.scanscore.data.update.AppUpdateChecker
import com.freeomr.scanscore.data.update.AppUpdateInfo
import com.freeomr.scanscore.domain.model.AttendanceStatus
import com.freeomr.scanscore.domain.model.MessageChannel
import com.freeomr.scanscore.domain.model.ResultMessageTemplate
import com.freeomr.scanscore.ui.MainViewModel
import com.freeomr.scanscore.ui.components.AppUpdateDialog
import com.freeomr.scanscore.ui.components.BrandSplashScreen
import com.freeomr.scanscore.ui.components.FullAppLockOverlay
import com.freeomr.scanscore.ui.components.HardwareScannerDialog
import com.freeomr.scanscore.ui.components.PinUnlockDialog
import com.freeomr.scanscore.ui.components.QueueStudentMessageItem
import com.freeomr.scanscore.ui.components.ResultMessageTemplateDialog
import com.freeomr.scanscore.ui.components.SetupOrChangePinDialog
import com.freeomr.scanscore.ui.components.StatusPill
import com.freeomr.scanscore.ui.components.WorkspaceSwitcherPill
import com.freeomr.scanscore.ui.screens.AddExamScreen
import com.freeomr.scanscore.ui.screens.AnswerKeyScreen
import com.freeomr.scanscore.ui.screens.ExamResultsScreen
import com.freeomr.scanscore.ui.screens.ExamsScreen
import com.freeomr.scanscore.ui.screens.HomeScreen
import com.freeomr.scanscore.ui.screens.ManageOrgScreen
import com.freeomr.scanscore.ui.screens.MessageQueueScreen
import com.freeomr.scanscore.ui.screens.ReportStudioScreen
import com.freeomr.scanscore.ui.screens.ScanResultScreen
import com.freeomr.scanscore.ui.screens.ScanTipsScreen
import com.freeomr.scanscore.ui.screens.ScannerScreen
import com.freeomr.scanscore.ui.screens.SettingsScreen
import com.freeomr.scanscore.ui.screens.StudentsScreen
import com.freeomr.scanscore.ui.theme.ScanColors
import com.freeomr.scanscore.ui.theme.ScanScoreTheme
import com.freeomr.scanscore.ui.theme.ScanTheme

private object Routes {
    const val HOME = "home"
    const val EXAMS = "exams"
    const val SETTINGS = "settings"

    const val ADD_EXAM = "add_exam?examId={examId}"
    const val ANSWER_KEY = "answer_key/{examId}"
    const val SCANNER = "scanner/{examId}?keyMode={keyMode}"
    const val SCAN_RESULT = "scan_result/{examId}/{scanId}"
    const val EXAM_RESULTS = "exam_results/{examId}"
    const val MESSAGE_QUEUE = "message_queue/{examId}"
    const val REPORT_STUDIO = "report_studio/{examId}?scanId={scanId}"
    const val MANAGE_ORG = "manage_org"
    const val STUDENTS = "students?className={className}"
    const val SCAN_TIPS = "scan_tips?tab={tab}"

    fun addExam(examId: Long = 0L) = "add_exam?examId=$examId"
    fun answerKey(examId: Long) = "answer_key/$examId"
    fun scanner(examId: Long, keyMode: Boolean = false) = "scanner/$examId?keyMode=$keyMode"
    fun scanResult(examId: Long, scanId: Long) = "scan_result/$examId/$scanId"
    fun examResults(examId: Long) = "exam_results/$examId"
    fun messageQueue(examId: Long) = "message_queue/$examId"
    fun reportStudio(examId: Long, scanId: Long? = null) = "report_studio/$examId?scanId=${scanId ?: -1L}"
    fun students(className: String = "") = "students?className=${android.net.Uri.encode(className)}"
    fun scanTips(tab: Int = 0) = "scan_tips?tab=$tab"
}

private data class BottomNavTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private data class ProtectedActionRequest(
    val title: String,
    val subtitle: String,
    val action: () -> Unit
)

class MainActivity : ComponentActivity() {
    internal var lastExternalPickerLaunchElapsedMs: Long = 0L

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        lastExternalPickerLaunchElapsedMs = SystemClock.elapsedRealtime()
        super.startActivityForResult(intent, requestCode, options)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val themePrefs = remember(context) { ThemePreferences(context) }
            var themeMode by remember { mutableStateOf(themePrefs.readThemeMode()) }
            val systemDark = isSystemInDarkTheme()
            val isDark = when (themeMode) {
                AppThemeMode.SYSTEM -> systemDark
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }
            DisposableEffect(isDark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                    navigationBarStyle = if (isDark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    }
                )
                onDispose {}
            }
            ScanScoreTheme(darkTheme = isDark) {
                ScanScoreRootApp(
                    themeMode = themeMode,
                    onSelectThemeMode = { mode ->
                        themeMode = mode
                        themePrefs.saveThemeMode(mode)
                    }
                )
            }
        }
    }
}

@Composable
fun ScanScoreRootApp(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    onSelectThemeMode: (AppThemeMode) -> Unit = {},
    vm: MainViewModel = viewModel()
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val workspaces by vm.workspaces.collectAsStateWithLifecycle()
    val selectedWorkspaceId by vm.selectedWorkspaceId.collectAsStateWithLifecycle()
    val currentWorkspace by vm.currentWorkspace.collectAsStateWithLifecycle()
    val workspaceExams by vm.workspaceExams.collectAsStateWithLifecycle()
    val allAnswerKeys by vm.allAnswerKeys.collectAsStateWithLifecycle()
    val workspaceClasses by vm.workspaceClasses.collectAsStateWithLifecycle()
    val allStudents by vm.allStudents.collectAsStateWithLifecycle()
    val workspaceStudentCount by vm.workspaceStudentCount.collectAsStateWithLifecycle()
    val totalScanCount by vm.totalScanCount.collectAsStateWithLifecycle()
    val presentScanCountsByExam by vm.presentScanCountsByExam.collectAsStateWithLifecycle()
    val scannedKeyHolder by vm.scannedKeyHolder.collectAsStateWithLifecycle()
    val pendingPreviewScan by vm.pendingPreviewScan.collectAsStateWithLifecycle()
    val checkedOmrExportProgress by vm.checkedOmrExportProgress.collectAsStateWithLifecycle()
    val statusMsg by vm.statusMessage.collectAsStateWithLifecycle()
    val rootScope = rememberCoroutineScope()
    val navSafeHandler = remember {
        CoroutineExceptionHandler { _, throwable ->
            vm.showMessage("Action failed safely: ${throwable.localizedMessage ?: "Unexpected error"}")
        }
    }

    fun safePopBackStack() {
        if (navController.previousBackStackEntry != null) {
            navController.popBackStack()
        }
    }

    LaunchedEffect(statusMsg) {
        statusMsg?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearMessage()
        }
    }

    var showSplash by rememberSaveable { mutableStateOf(true) }
    var examPickerPurpose by remember { mutableStateOf<String?>(null) } // "SCAN", "PRINT", "RESULTS"

    val hostActivity = context as? MainActivity
    val lifecycleOwner = LocalLifecycleOwner.current
    val lockManager = remember(context) { TeacherLockManager(context) }
    var lockConfig by remember { mutableStateOf(lockManager.readConfig()) }
    val messagePrefs = remember(context) { ResultMessagePreferences(context) }
    var msgChannel by remember { mutableStateOf(messagePrefs.readDefaultChannel()) }
    var msgCountryCode by remember { mutableStateOf(messagePrefs.readCountryCode()) }
    var msgTemplate by remember(selectedWorkspaceId) { mutableStateOf(messagePrefs.readTemplate(selectedWorkspaceId)) }
    var coachingPhone by remember(selectedWorkspaceId) { mutableStateOf(messagePrefs.readCoachingPhone(selectedWorkspaceId)) }
    var coachingAddress by remember(selectedWorkspaceId) { mutableStateOf(messagePrefs.readCoachingAddress(selectedWorkspaceId)) }
    var showMsgTemplateDialog by rememberSaveable { mutableStateOf(false) }
    var sendingOmrScanId by remember { mutableStateOf<Long?>(null) }
    var availableUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    val studentsByClassId = remember(allStudents) { allStudents.groupBy { it.classId } }
    val currentCoachingName = currentWorkspace?.name?.takeIf { it.isNotBlank() } ?: "ScanScore Free"

    fun checkForAppUpdates(manual: Boolean) {
        if (isCheckingUpdate) return
        isCheckingUpdate = true
        rootScope.launch(navSafeHandler) {
            try {
                val res = AppUpdateChecker.checkForUpdate(context, ignoreSkip = manual)
                res.onSuccess { info ->
                    if (info != null) {
                        availableUpdate = info
                    } else if (manual) {
                        vm.showMessage("You are on the latest version (v${BuildConfig.VERSION_NAME}).")
                    }
                }.onFailure {
                    if (manual) {
                        vm.showMessage("Could not check updates right now. Check your internet connection.")
                    }
                }
            } finally {
                isCheckingUpdate = false
            }
        }
    }

    LaunchedEffect(showSplash) {
        if (!showSplash && AppUpdateChecker.shouldRunAutoCheck(context)) {
            delay(1200L)
            checkForAppUpdates(manual = false)
        }
    }

    fun sendCheckedOmrToWhatsApp(
        examDomain: com.freeomr.scanscore.domain.model.ExamConfig,
        allScans: List<ScanResultEntity>,
        scan: ScanResultEntity,
        rank: Int,
        overridePhone: String? = null,
        requireValidPhone: Boolean = false,
        onMarkedSent: ((Set<Long>) -> Unit)? = null
    ) {
        val phone = overridePhone ?: ResultMessageTemplate.resolveStudentPhone(
            scan = scan,
            workspaceId = examDomain.workspaceId,
            examClassName = examDomain.className,
            classesInWorkspace = workspaceClasses,
            studentsByClassId = studentsByClassId
        )
        if (requireValidPhone && !ResultMessageTemplate.isValidPhoneForChannel(phone, MessageChannel.WHATSAPP, msgCountryCode)) {
            vm.showMessage("No valid phone saved for ${scan.studentNameSnapshot} (Roll ${scan.rollNumber}). Add it in Students List.")
            return
        }
        val rendered = ResultMessageTemplate.renderMessage(
            template = messagePrefs.readTemplate(examDomain.workspaceId),
            coachingName = currentCoachingName,
            exam = examDomain,
            scan = scan,
            rank = rank,
            coachingPhone = messagePrefs.readCoachingPhone(examDomain.workspaceId),
            coachingAddress = messagePrefs.readCoachingAddress(examDomain.workspaceId)
        )
        sendingOmrScanId = scan.id
        rootScope.launch(navSafeHandler) {
            try {
                val imgFile = vm.generateCheckedOmrImageFile(
                    context = context,
                    exam = examDomain,
                    scans = allScans,
                    selectedScan = scan
                )
                val launched = ShareAndExportHelper.shareImageToWhatsAppPhone(
                    context = context,
                    imageFile = imgFile,
                    rawPhone = phone,
                    captionText = rendered,
                    defaultCountryCode = msgCountryCode
                )
                if (launched && scan.id > 0L) {
                    val updated = messagePrefs.markScanSent(examDomain.id, scan.id)
                    onMarkedSent?.invoke(updated)
                } else if (!launched) {
                    vm.showMessage("Could not open WhatsApp for this OMR sheet.")
                }
            } finally {
                sendingOmrScanId = null
            }
        }
    }

    fun launchStudentScoreMessage(
        examDomain: com.freeomr.scanscore.domain.model.ExamConfig,
        allScans: List<ScanResultEntity>,
        scan: ScanResultEntity,
        rank: Int,
        channel: MessageChannel = msgChannel,
        overridePhone: String? = null,
        onMarkedSent: ((Set<Long>) -> Unit)? = null
    ) {
        if (channel == MessageChannel.WHATSAPP) {
            sendCheckedOmrToWhatsApp(
                examDomain = examDomain,
                allScans = allScans,
                scan = scan,
                rank = rank,
                overridePhone = overridePhone,
                requireValidPhone = true,
                onMarkedSent = onMarkedSent
            )
            return
        }
        val phone = overridePhone ?: ResultMessageTemplate.resolveStudentPhone(
            scan = scan,
            workspaceId = examDomain.workspaceId,
            examClassName = examDomain.className,
            classesInWorkspace = workspaceClasses,
            studentsByClassId = studentsByClassId
        )
        if (!ResultMessageTemplate.isValidPhoneForChannel(phone, channel, msgCountryCode)) {
            vm.showMessage("No valid phone saved for ${scan.studentNameSnapshot} (Roll ${scan.rollNumber}). Add it in Students List.")
            return
        }
        val rendered = ResultMessageTemplate.renderMessage(
            template = messagePrefs.readTemplate(examDomain.workspaceId),
            coachingName = currentCoachingName,
            exam = examDomain,
            scan = scan,
            rank = rank,
            coachingPhone = messagePrefs.readCoachingPhone(examDomain.workspaceId),
            coachingAddress = messagePrefs.readCoachingAddress(examDomain.workspaceId)
        )
        val launched = ShareAndExportHelper.openSmsComposer(context, phone, rendered)
        if (launched) {
            if (scan.id > 0L) {
                val updated = messagePrefs.markScanSent(examDomain.id, scan.id)
                onMarkedSent?.invoke(updated)
            }
        } else {
            vm.showMessage("Could not open SMS app for this number.")
        }
    }
    val biometricAvailable = remember(context) { BiometricHelper.canUseBiometric(context) }
    var unlockedAtElapsedMs by remember { mutableStateOf<Long?>(null) }
    var wentBackgroundAtElapsedMs by remember { mutableStateOf<Long?>(null) }
    var suppressNextBackgroundRelock by remember { mutableStateOf(false) }
    var isActivityResumed by remember { mutableStateOf(true) }
    val hardwareScanState by HardwareScanCoordinator.state.collectAsStateWithLifecycle()
    var pendingProtectedAction by remember { mutableStateOf<ProtectedActionRequest?>(null) }
    var pinSetupTitleOverride by remember { mutableStateOf<String?>(null) }
    var showPinSetupDialog by remember { mutableStateOf(false) }

    fun isSessionCurrentlyUnlocked(): Boolean {
        if (!lockConfig.enabled) return true
        val unlockedAt = unlockedAtElapsedMs ?: return false
        if (lockConfig.sessionTimeoutMinutes <= 0) return true
        val elapsed = SystemClock.elapsedRealtime() - unlockedAt
        return elapsed < lockConfig.sessionTimeoutMinutes * 60_000L
    }

    val isSessionUnlocked = isSessionCurrentlyUnlocked()

    fun markSessionUnlocked() {
        lockConfig = lockManager.clearLockoutAfterExternalAuth()
        unlockedAtElapsedMs = SystemClock.elapsedRealtime()
    }

    fun runProtectedAction(title: String, subtitle: String, action: () -> Unit) {
        if (!lockConfig.enabled || isSessionCurrentlyUnlocked()) {
            action()
        } else {
            pendingProtectedAction = ProtectedActionRequest(title, subtitle, action)
        }
    }

    LaunchedEffect(unlockedAtElapsedMs, lockConfig.enabled, lockConfig.sessionTimeoutMinutes) {
        val unlockedAt = unlockedAtElapsedMs
        if (lockConfig.enabled && unlockedAt != null && lockConfig.sessionTimeoutMinutes > 0) {
            val remainingMs = lockConfig.sessionTimeoutMinutes * 60_000L - (SystemClock.elapsedRealtime() - unlockedAt)
            if (remainingMs > 0L) {
                delay(remainingMs)
            }
            unlockedAtElapsedMs = null
        }
    }

    DisposableEffect(lifecycleOwner, lockConfig.enabled, lockConfig.sessionTimeoutMinutes) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isActivityResumed = true
                }
                Lifecycle.Event.ON_PAUSE -> {
                    isActivityResumed = false
                }
                Lifecycle.Event.ON_STOP -> {
                    val now = SystemClock.elapsedRealtime()
                    val recentInternalPicker = (now - (hostActivity?.lastExternalPickerLaunchElapsedMs ?: 0L)) < 2500L
                    val skipLock = suppressNextBackgroundRelock || recentInternalPicker
                    suppressNextBackgroundRelock = false
                    if (!skipLock && lockConfig.enabled) {
                        wentBackgroundAtElapsedMs = now
                        if (lockConfig.sessionTimeoutMinutes == 0) {
                            unlockedAtElapsedMs = null
                        }
                    }
                }
                Lifecycle.Event.ON_START -> {
                    if (lockConfig.enabled) {
                        lockConfig = lockManager.readConfig()
                        val now = SystemClock.elapsedRealtime()
                        val unlockedAt = unlockedAtElapsedMs
                        if (unlockedAt != null && lockConfig.sessionTimeoutMinutes > 0) {
                            if (now - unlockedAt >= lockConfig.sessionTimeoutMinutes * 60_000L) {
                                unlockedAtElapsedMs = null
                            }
                        }
                        if (wentBackgroundAtElapsedMs != null && lockConfig.sessionTimeoutMinutes == 0) {
                            unlockedAtElapsedMs = null
                        }
                        wentBackgroundAtElapsedMs = null
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(
        isActivityResumed,
        showSplash,
        lockConfig.enabled,
        lockConfig.lockEntireApp,
        unlockedAtElapsedMs,
        hardwareScanState.pendingAutoPdf
    ) {
        val pendingPdf = hardwareScanState.pendingAutoPdf ?: return@LaunchedEffect
        val fullAppBlocked = lockConfig.enabled && lockConfig.lockEntireApp && !isSessionCurrentlyUnlocked()
        if (!showSplash && isActivityResumed && !fullAppBlocked) {
            HardwareScanCoordinator.consumePendingAutoPdf()
            vm.generateAndOpenLatestExamPdf(
                context = context,
                exam = pendingPdf.exam,
                audience = pendingPdf.audience,
                scansOverride = pendingPdf.batchScans
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val hostWindow = (context as? Activity)?.window
    val fullAppLockedNow = lockConfig.enabled && lockConfig.lockEntireApp && !isSessionUnlocked
    val blockCapture = (lockConfig.enabled && currentRoute == Routes.ANSWER_KEY) ||
        fullAppLockedNow ||
        pendingProtectedAction != null ||
        showPinSetupDialog
    DisposableEffect(blockCapture, hostWindow) {
        if (blockCapture && hostWindow != null) {
            hostWindow.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (blockCapture && hostWindow != null) {
                hostWindow.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
    val topTabs = listOf(
        BottomNavTab(Routes.HOME, "Home", Icons.Rounded.Home),
        BottomNavTab(Routes.EXAMS, "Exams", Icons.Rounded.Description),
        BottomNavTab(Routes.SETTINGS, "Settings", Icons.Rounded.Settings)
    )
    val showBottomChrome = currentRoute in topTabs.map { it.route }

    val colorScheme = MaterialTheme.colorScheme
    Scaffold(
        containerColor = colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (showBottomChrome) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (currentRoute == Routes.HOME || currentRoute == Routes.EXAMS) {
                        WorkspaceSwitcherPill(
                            workspaces = workspaces,
                            selectedWorkspaceId = selectedWorkspaceId,
                            onSelectWorkspace = { vm.selectWorkspace(it) },
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }
                    NavigationBar(containerColor = colorScheme.surface) {
                        topTabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(Routes.HOME) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = colorScheme.primary,
                                    selectedTextColor = colorScheme.primary,
                                    indicatorColor = colorScheme.primaryContainer,
                                    unselectedIconColor = colorScheme.onSurfaceVariant,
                                    unselectedTextColor = colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            NavHost(navController = navController, startDestination = Routes.HOME) {
                composable(Routes.HOME) {
                    HomeScreen(
                        workspace = currentWorkspace,
                        exams = workspaceExams,
                        totalScansCount = totalScanCount,
                        classesCount = workspaceClasses.size,
                        studentsCount = workspaceStudentCount,
                        onAddExam = { navController.navigate(Routes.addExam()) },
                        onOpenExams = { navController.navigate(Routes.EXAMS) },
                        onManageOrg = { navController.navigate(Routes.MANAGE_ORG) },
                        onOpenStudents = { navController.navigate(Routes.students()) },
                        onOpenAnalytics = {
                            when {
                                workspaceExams.isEmpty() -> navController.navigate(Routes.addExam())
                                workspaceExams.size == 1 -> navController.navigate(Routes.examResults(workspaceExams.first().id))
                                else -> examPickerPurpose = "RESULTS"
                            }
                        },
                        onPrintOmr = {
                            when {
                                workspaceExams.isEmpty() -> navController.navigate(Routes.addExam())
                                workspaceExams.size == 1 -> vm.printOrShareOmrPdf(context, workspaceExams.first().toDomain())
                                else -> examPickerPurpose = "PRINT"
                            }
                        },
                        onOpenScanTips = { navController.navigate(Routes.scanTips(0)) },
                        onOpenOmrGuide = { navController.navigate(Routes.scanTips(1)) },
                        onOpenNeedHelp = { navController.navigate(Routes.scanTips(2)) },
                        onOpenBackup = { navController.navigate(Routes.SETTINGS) },
                        onQuickScan = {
                            when {
                                workspaceExams.isEmpty() -> {
                                    vm.showMessage("Create an exam first, then scan OMR sheets!")
                                    navController.navigate(Routes.addExam())
                                }
                                workspaceExams.size == 1 -> navController.navigate(Routes.scanner(workspaceExams.first().id))
                                else -> examPickerPurpose = "SCAN"
                            }
                        }
                    )
                }

                composable(Routes.EXAMS) {
                    ExamsScreen(
                        exams = workspaceExams,
                        answerKeys = allAnswerKeys,
                        scanCountsByExam = presentScanCountsByExam,
                        onCreateExam = { navController.navigate(Routes.addExam()) },
                        onEditExam = { id ->
                            runProtectedAction(
                                title = "Edit Exam Settings",
                                subtitle = "Verify Teacher PIN or Biometric to modify exam"
                            ) {
                                navController.navigate(Routes.addExam(id))
                            }
                        },
                        onSetAnswerKey = { id ->
                            runProtectedAction(
                                title = "Unlock Answer Key",
                                subtitle = "Enter Teacher PIN or Biometric to view or edit key"
                            ) {
                                navController.navigate(Routes.answerKey(id))
                            }
                        },
                        onScanExam = { id -> navController.navigate(Routes.scanner(id)) },
                        onOpenResults = { id -> navController.navigate(Routes.examResults(id)) },
                        onPrintOmrPdf = { exam -> vm.printOrShareOmrPdf(context, exam.toDomain()) },
                        onDuplicateExam = { exam ->
                            runProtectedAction(
                                title = "Duplicate Exam",
                                subtitle = "Verify Teacher PIN or Biometric to duplicate exam"
                            ) {
                                vm.duplicateExam(exam)
                            }
                        },
                        onDeleteExam = { exam ->
                            runProtectedAction(
                                title = "Delete Exam",
                                subtitle = "Verify Teacher PIN or Biometric to delete ${exam.title}"
                            ) {
                                vm.deleteExam(exam)
                            }
                        }
                    )
                }

                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        examsCount = workspaceExams.size,
                        scansCount = totalScanCount,
                        classesCount = workspaceClasses.size,
                        studentsCount = workspaceStudentCount,
                        themeMode = themeMode,
                        onSelectThemeMode = onSelectThemeMode,
                        lockConfig = lockConfig,
                        biometricAvailable = biometricAvailable,
                        isSessionUnlocked = isSessionUnlocked,
                        onSetupOrEnablePin = {
                            pinSetupTitleOverride = null
                            showPinSetupDialog = true
                        },
                        onChangePin = {
                            runProtectedAction(
                                title = "Change Teacher PIN",
                                subtitle = "Verify your current PIN or Biometric first"
                            ) {
                                pinSetupTitleOverride = "Set New Teacher PIN"
                                showPinSetupDialog = true
                            }
                        },
                        onDisableLock = {
                            runProtectedAction(
                                title = "Turn Off App Lock",
                                subtitle = "Verify Teacher PIN or Biometric to disable protection"
                            ) {
                                lockConfig = lockManager.disableLock()
                                unlockedAtElapsedMs = null
                                vm.showMessage("Answer Key & App Lock disabled.")
                            }
                        },
                        onToggleLockEntireApp = { fullApp ->
                            runProtectedAction(
                                title = "Update Security Mode",
                                subtitle = "Verify Teacher PIN or Biometric"
                            ) {
                                lockConfig = lockManager.updateLockEntireApp(fullApp)
                            }
                        },
                        onToggleBiometric = { bio ->
                            runProtectedAction(
                                title = "Update Biometric Unlock",
                                subtitle = "Verify Teacher PIN or Biometric"
                            ) {
                                lockConfig = lockManager.updateBiometricEnabled(bio)
                            }
                        },
                        onSelectTimeoutMinutes = { mins ->
                            runProtectedAction(
                                title = "Update Auto-Relock Timer",
                                subtitle = "Verify Teacher PIN or Biometric"
                            ) {
                                lockConfig = lockManager.updateSessionTimeoutMinutes(mins)
                            }
                        },
                        onLockNow = {
                            unlockedAtElapsedMs = null
                            vm.showMessage("Teacher session locked.")
                        },
                        onManageOrg = { navController.navigate(Routes.MANAGE_ORG) },
                        onOpenStudents = { navController.navigate(Routes.students()) },
                        onExportBackup = {
                            runProtectedAction(
                                title = "Export JSON Backup",
                                subtitle = "Backup includes Answer Keys — verify PIN or Biometric"
                            ) {
                                suppressNextBackgroundRelock = true
                                vm.exportFullBackup(context)
                            }
                        },
                        onRequestRestore = { launchPicker ->
                            runProtectedAction(
                                title = "Restore Offline Backup",
                                subtitle = "Verify Teacher PIN or Biometric before restoring"
                            ) {
                                suppressNextBackgroundRelock = true
                                launchPicker()
                            }
                        },
                        onRestoreBackup = { uri -> vm.restoreFullBackup(context, uri) },
                        onOpenScanTips = { navController.navigate(Routes.scanTips(0)) },
                        onOpenMessageTemplate = {
                            msgTemplate = messagePrefs.readTemplate(selectedWorkspaceId)
                            showMsgTemplateDialog = true
                        },
                        currentVersionName = BuildConfig.VERSION_NAME,
                        isCheckingUpdate = isCheckingUpdate,
                        onCheckForUpdates = { checkForAppUpdates(manual = true) }
                    )
                }

                composable(
                    route = Routes.ADD_EXAM,
                    arguments = listOf(navArgument("examId") { type = NavType.LongType; defaultValue = 0L })
                ) { entry ->
                    val examId = entry.arguments?.getLong("examId") ?: 0L
                    val examEntity by vm.observeExam(examId).collectAsStateWithLifecycle(initialValue = null)
                    AddExamScreen(
                        existingExam = if (examId > 0L) examEntity else null,
                        existingClasses = workspaceClasses,
                        onBack = { safePopBackStack() },
                        onSave = { config ->
                            vm.saveExam(config) { savedId ->
                                safePopBackStack()
                                if (examId == 0L) {
                                    runProtectedAction(
                                        title = "Set Official Answer Key",
                                        subtitle = "Verify Teacher PIN or Biometric to set Answer Key"
                                    ) {
                                        navController.navigate(Routes.answerKey(savedId))
                                    }
                                }
                            }
                        }
                    )
                }

                composable(
                    route = Routes.ANSWER_KEY,
                    arguments = listOf(navArgument("examId") { type = NavType.LongType })
                ) { entry ->
                    val examId = entry.arguments?.getLong("examId") ?: 0L
                    val examEntity by vm.observeExam(examId).collectAsStateWithLifecycle(initialValue = null)
                    val keysState by vm.observeAnswerKeys(examId).collectAsStateWithLifecycle(initialValue = null)
                    val keys = keysState.orEmpty()
                    val keysLoaded = keysState != null
                    if (lockConfig.enabled && !isSessionUnlocked) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(colorScheme.background),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(Icons.Rounded.Lock, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(44.dp))
                                Text("Answer Key Protected", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = colorScheme.onBackground)
                                Text(
                                    "Unlock with your Teacher PIN or Biometric to view or edit official Answer Keys.",
                                    fontSize = 13.sp,
                                    color = colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Button(
                                    onClick = {
                                        pendingProtectedAction = ProtectedActionRequest(
                                            title = "Unlock Answer Key",
                                            subtitle = "Enter Teacher PIN or Biometric to open Answer Key"
                                        ) {}
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colorScheme.primary,
                                        contentColor = colorScheme.onPrimary
                                    )
                                ) {
                                    Text("Unlock Answer Key", color = colorScheme.onPrimary, fontWeight = FontWeight.SemiBold)
                                }
                                TextButton(onClick = { safePopBackStack() }) {
                                    Text("Back", color = colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    } else {
                        examEntity?.let { exam ->
                            AnswerKeyScreen(
                                examEntity = exam,
                                existingKeys = keys,
                                keysLoaded = keysLoaded,
                                scannedKeyAnswers = scannedKeyHolder,
                                onConsumeScannedKey = { vm.consumeScannedKeyAnswers() },
                                onBack = { safePopBackStack() },
                                onScanKeySheet = {
                                    runProtectedAction(
                                        title = "Scan Answer Key Sheet",
                                        subtitle = "Verify Teacher PIN or Biometric to scan official key"
                                    ) {
                                        navController.navigate(Routes.scanner(examId, keyMode = true))
                                    }
                                },
                                onToggleCancelQuestion = { qNum, mode, setCode ->
                                    vm.toggleCancelQuestion(examId, qNum, mode, setCode)
                                },
                                onSaveKey = { setCode, ans, topics ->
                                    vm.saveAnswerKey(examId, setCode, ans, topics) {
                                        AnswerKeyDraftStore(context).clearDraft(examId, setCode)
                                        safePopBackStack()
                                    }
                                }
                            )
                        }
                    }
                }

                composable(
                    route = Routes.SCANNER,
                    arguments = listOf(
                        navArgument("examId") { type = NavType.LongType },
                        navArgument("keyMode") { type = NavType.BoolType; defaultValue = false }
                    )
                ) { entry ->
                    val examId = entry.arguments?.getLong("examId") ?: 0L
                    val keyMode = entry.arguments?.getBoolean("keyMode") ?: false
                    val examEntity by vm.observeExam(examId).collectAsStateWithLifecycle(initialValue = null)
                    val savedExamCount by vm.observeScanCount(examId).collectAsStateWithLifecycle(initialValue = 0)
                    val hasAnswerKey = remember(allAnswerKeys, examId) {
                        allAnswerKeys.any { it.examId == examId && JsonCodec.fromAnswersJson(it.answersJson).isNotEmpty() }
                    }
                    examEntity?.let { exam ->
                        ScannerScreen(
                            examEntity = exam,
                            isKeyScanMode = keyMode,
                            hasAnswerKey = hasAnswerKey,
                            pendingDraft = pendingPreviewScan?.takeIf { it.examId == examId },
                            savedExamCount = savedExamCount,
                            onBack = { safePopBackStack() },
                            onOpenAnswerKey = {
                                runProtectedAction(
                                    title = "Unlock Answer Key",
                                    subtitle = "Enter Teacher PIN or Biometric to set Answer Key"
                                ) {
                                    navController.navigate(Routes.answerKey(examId))
                                }
                            },
                            onPreparePreviewScan = { read -> vm.prepareScanPreview(examId, read) },
                            onSaveBatchScan = { read -> vm.saveOmrScan(examId, read) },
                            onCommitPendingScan = { vm.commitPendingPreviewScan() },
                            onDiscardPendingScan = { vm.discardPendingPreviewScan() },
                            onKeyScanned = { parsed -> vm.setScannedKeyAnswers(parsed) },
                            onOpenScanResult = { scanId ->
                                navController.navigate(Routes.scanResult(examId, scanId)) {
                                    launchSingleTop = true
                                }
                            },
                            onExportBatchResultPdf = { audience, batchScans ->
                                vm.generateAndOpenLatestExamPdf(context, exam.toDomain(), audience, scansOverride = batchScans)
                            }
                        )
                    }
                }

                composable(
                    route = Routes.SCAN_RESULT,
                    arguments = listOf(
                        navArgument("examId") { type = NavType.LongType },
                        navArgument("scanId") { type = NavType.LongType }
                    )
                ) { entry ->
                    val examId = entry.arguments?.getLong("examId") ?: 0L
                    val argScanId = entry.arguments?.getLong("scanId") ?: 0L
                    var activeSavedId by rememberSaveable { mutableLongStateOf(argScanId) }
                    val examEntity by vm.observeExam(examId).collectAsStateWithLifecycle(initialValue = null)
                    val dbScanEntity by vm.observeScanResult(activeSavedId).collectAsStateWithLifecycle(initialValue = null)
                    val allScansForExam by vm.observeScanResults(examId).collectAsStateWithLifecycle(initialValue = emptyList())
                    val keys by vm.observeAnswerKeys(examId).collectAsStateWithLifecycle(initialValue = emptyList())
                    val liveScan = if (activeSavedId > 0L) dbScanEntity else pendingPreviewScan
                    var cachedScan by remember { mutableStateOf(liveScan) }
                    LaunchedEffect(liveScan) {
                        if (liveScan != null) cachedScan = liveScan
                    }
                    val shownScan = liveScan ?: cachedScan
                    val currentExam = examEntity
                    var isCommitting by remember { mutableStateOf(false) }
                    if (currentExam != null && shownScan != null) {
                        ScanResultScreen(
                            examEntity = currentExam,
                            scanEntity = shownScan,
                            answerKeys = keys,
                            onClose = { safePopBackStack() },
                            onSaveDraft = if (activeSavedId == 0L) {
                                {
                                    if (!isCommitting) {
                                        isCommitting = true
                                        rootScope.launch(navSafeHandler) {
                                            try {
                                                val saved = vm.commitPendingPreviewScan()
                                                if (saved != null) {
                                                    activeSavedId = saved.id
                                                }
                                            } finally {
                                                isCommitting = false
                                            }
                                        }
                                    }
                                }
                            } else null,
                            onDownloadPdf = {
                                if (activeSavedId == 0L) {
                                    if (!isCommitting) {
                                        isCommitting = true
                                        rootScope.launch(navSafeHandler) {
                                            try {
                                                val saved = vm.commitPendingPreviewScan()
                                                val target = saved ?: shownScan
                                                if (saved != null) {
                                                    activeSavedId = saved.id
                                                }
                                                vm.generateAndOpenReportPdf(
                                                    context = context,
                                                    exam = currentExam.toDomain(),
                                                    scans = (allScansForExam + target).distinctBy { it.id },
                                                    options = ReportOptions(),
                                                    audience = "STUDENT",
                                                    selectedScan = target
                                                )
                                            } finally {
                                                isCommitting = false
                                            }
                                        }
                                    }
                                } else {
                                    vm.generateAndOpenReportPdf(
                                        context = context,
                                        exam = currentExam.toDomain(),
                                        scans = allScansForExam.ifEmpty { listOf(shownScan) },
                                        options = ReportOptions(),
                                        audience = "STUDENT",
                                        selectedScan = shownScan
                                    )
                                }
                            },
                            onShareImage = {
                                val domainExam = currentExam.toDomain()
                                val pool = (allScansForExam + shownScan).distinctBy { it.id }
                                val rankedPool = pool.filter { it.attendanceStatus != AttendanceStatus.ABSENT.name }
                                    .sortedByDescending { it.totalScore }
                                val rank = rankedPool.indexOfFirst { it.id == shownScan.id }.let { if (it >= 0) it + 1 else 1 }
                                sendCheckedOmrToWhatsApp(
                                    examDomain = domainExam,
                                    allScans = pool,
                                    scan = shownScan,
                                    rank = rank,
                                    requireValidPhone = false
                                )
                            },
                            onSendMessage = {
                                val domainExam = currentExam.toDomain()
                                val pool = (allScansForExam + shownScan).distinctBy { it.id }
                                val rankedPool = pool
                                    .filter { it.attendanceStatus != AttendanceStatus.ABSENT.name }
                                    .sortedByDescending { it.totalScore }
                                val rank = rankedPool.indexOfFirst { it.id == shownScan.id }.let { if (it >= 0) it + 1 else 0 }
                                launchStudentScoreMessage(domainExam, pool, shownScan, rank)
                            },
                            onRescan = {
                                if (!isCommitting) {
                                    if (activeSavedId == 0L) {
                                        vm.discardPendingPreviewScan()
                                    }
                                    safePopBackStack()
                                }
                            },
                            onNextStudent = {
                                if (activeSavedId == 0L) {
                                    if (!isCommitting) {
                                        isCommitting = true
                                        rootScope.launch(navSafeHandler) {
                                            try {
                                                vm.commitPendingPreviewScan()
                                                safePopBackStack()
                                            } finally {
                                                isCommitting = false
                                            }
                                        }
                                    }
                                } else {
                                    safePopBackStack()
                                }
                            },
                            onUpdateScan = { roll, setCode, marked, name ->
                                if (activeSavedId > 0L) {
                                    vm.updateScanCorrection(activeSavedId, roll, setCode, marked, name)
                                } else {
                                    vm.updatePendingPreviewCorrection(roll, setCode, marked, name)
                                }
                            }
                        )
                    }
                }

                composable(
                    route = Routes.EXAM_RESULTS,
                    arguments = listOf(navArgument("examId") { type = NavType.LongType })
                ) { entry ->
                    val examId = entry.arguments?.getLong("examId") ?: 0L
                    val examEntity by vm.observeExam(examId).collectAsStateWithLifecycle(initialValue = null)
                    val scans by vm.observeScanResults(examId).collectAsStateWithLifecycle(initialValue = emptyList())
                    examEntity?.let { exam ->
                        val analysis by produceState<ClassAnalysisSummary?>(
                            initialValue = null,
                            key1 = exam,
                            key2 = scans,
                            key3 = allAnswerKeys
                        ) {
                            value = vm.buildClassAnalysisAsync(exam.toDomain(), scans)
                        }
                        var showHardwareScanner by rememberSaveable { mutableStateOf(false) }
                        var sentScanIds by remember(examId) { mutableStateOf(messagePrefs.readSentScanIds(examId)) }
                        val examDomain = remember(exam) { exam.toDomain() }
                        val presentRanked = remember(scans) {
                            scans.filter { it.attendanceStatus != AttendanceStatus.ABSENT.name }
                                .sortedByDescending { it.totalScore }
                        }
                        val rankMap = remember(presentRanked) {
                            presentRanked.mapIndexed { idx, s -> s.id to (idx + 1) }.toMap()
                        }
                        LaunchedEffect(examId, scans.size) {
                            sentScanIds = messagePrefs.readSentScanIds(examId)
                        }
                        ExamResultsScreen(
                            examEntity = exam,
                            scans = scans,
                            analysis = analysis,
                            onBack = { safePopBackStack() },
                            onOpenReportStudio = { scanId ->
                                navController.navigate(Routes.reportStudio(examId, scanId))
                            },
                            onDownloadStudentPdf = { scan ->
                                vm.generateAndOpenReportPdf(
                                    context = context,
                                    exam = exam.toDomain(),
                                    scans = scans,
                                    options = ReportOptions(),
                                    audience = "STUDENT",
                                    selectedScan = scan
                                )
                            },
                            onShareStudentImage = { scan ->
                                sendCheckedOmrToWhatsApp(
                                    examDomain = examDomain,
                                    allScans = scans,
                                    scan = scan,
                                    rank = rankMap[scan.id] ?: 1,
                                    requireValidPhone = false,
                                    onMarkedSent = { updated -> sentScanIds = updated }
                                )
                            },
                            onOpenScanResult = { scanId ->
                                navController.navigate(Routes.scanResult(examId, scanId))
                            },
                            onScanMore = { navController.navigate(Routes.scanner(examId)) },
                            onExportCsv = { vm.exportCsvResults(context, exam.toDomain(), scans) },
                            onMarkRollAbsent = { roll, name -> vm.markRollAbsent(examId, roll, name) },
                            onToggleCancelQuestion = { qNum, mode ->
                                runProtectedAction(
                                    title = "Modify Question Rule",
                                    subtitle = "Verify Teacher PIN or Biometric to cancel/restore Q$qNum"
                                ) {
                                    vm.toggleCancelQuestion(examId, qNum, mode)
                                }
                            },
                            onDeleteScan = { scanToDelete ->
                                runProtectedAction(
                                    title = "Delete Student Result",
                                    subtitle = "Verify Teacher PIN or Biometric to delete Roll ${scanToDelete.rollNumber}"
                                ) {
                                    vm.deleteScanResult(scanToDelete)
                                }
                            },
                            onOpenHardwareScanner = { showHardwareScanner = true },
                            onOpenStudentsList = { navController.navigate(Routes.students(exam.className)) },
                            onSyncStudentNames = { vm.syncExamStudentNames(examId) },
                            checkedOmrExportProgress = checkedOmrExportProgress,
                            onDownloadAllCheckedOmr = {
                                vm.generateAndOpenCheckedOmrSheetsPdf(
                                    context = context,
                                    exam = exam.toDomain(),
                                    scans = scans
                                )
                            },
                            sentMessageCount = sentScanIds.count { id -> presentRanked.any { it.id == id } },
                            onOpenMessageQueue = {
                                navController.navigate(Routes.messageQueue(examId))
                            },
                            onSendSingleMessage = { scan ->
                                launchStudentScoreMessage(
                                    examDomain = examDomain,
                                    allScans = scans,
                                    scan = scan,
                                    rank = rankMap[scan.id] ?: 1,
                                    onMarkedSent = { updated -> sentScanIds = updated }
                                )
                            }
                        )
                        if (showHardwareScanner) {
                            HardwareScannerDialog(
                                exam = exam.toDomain(),
                                onDismiss = { showHardwareScanner = false },
                                onExportResultPdf = { audience, batchScans ->
                                    vm.generateAndOpenLatestExamPdf(context, exam.toDomain(), audience, scansOverride = batchScans)
                                }
                            )
                        }
                    }
                }

                composable(
                    route = Routes.MESSAGE_QUEUE,
                    arguments = listOf(navArgument("examId") { type = NavType.LongType })
                ) { entry ->
                    val examId = entry.arguments?.getLong("examId") ?: 0L
                    val examEntity by vm.observeExam(examId).collectAsStateWithLifecycle(initialValue = null)
                    val scans by vm.observeScanResults(examId).collectAsStateWithLifecycle(initialValue = emptyList())
                    examEntity?.let { exam ->
                        val examDomain = remember(exam) { exam.toDomain() }
                        var sentScanIds by remember(examId) { mutableStateOf(messagePrefs.readSentScanIds(examId)) }
                        val presentRanked = remember(scans) {
                            scans.filter { it.attendanceStatus != AttendanceStatus.ABSENT.name }
                                .sortedByDescending { it.totalScore }
                        }
                        val rankMap = remember(presentRanked) {
                            presentRanked.mapIndexed { idx, s -> s.id to (idx + 1) }.toMap()
                        }
                        val queueItems = remember(presentRanked, rankMap, workspaceClasses, studentsByClassId, sentScanIds, msgTemplate, currentCoachingName, coachingPhone, coachingAddress, examDomain) {
                            presentRanked.map { s ->
                                val rank = rankMap[s.id] ?: 1
                                val phone = ResultMessageTemplate.resolveStudentPhone(
                                    scan = s,
                                    workspaceId = examDomain.workspaceId,
                                    examClassName = examDomain.className,
                                    classesInWorkspace = workspaceClasses,
                                    studentsByClassId = studentsByClassId
                                )
                                val rendered = ResultMessageTemplate.renderMessage(
                                    template = msgTemplate,
                                    coachingName = currentCoachingName,
                                    exam = examDomain,
                                    scan = s,
                                    rank = rank,
                                    coachingPhone = coachingPhone,
                                    coachingAddress = coachingAddress
                                )
                                QueueStudentMessageItem(
                                    scan = s,
                                    rank = rank,
                                    phone = phone,
                                    isSent = s.id in sentScanIds,
                                    renderedMessage = rendered
                                )
                            }
                        }
                        MessageQueueScreen(
                            examTitle = exam.title,
                            coachingName = currentCoachingName,
                            items = queueItems,
                            selectedChannel = msgChannel,
                            countryCode = msgCountryCode,
                            sendingScanId = sendingOmrScanId,
                            onBack = { safePopBackStack() },
                            onSelectChannel = { ch ->
                                msgChannel = ch
                                messagePrefs.saveDefaultChannel(ch)
                            },
                            onEditTemplate = {
                                msgTemplate = messagePrefs.readTemplate(examDomain.workspaceId)
                                showMsgTemplateDialog = true
                            },
                            onSendStudent = { item, ch ->
                                launchStudentScoreMessage(
                                    examDomain = examDomain,
                                    allScans = scans,
                                    scan = item.scan,
                                    rank = item.rank,
                                    channel = ch,
                                    overridePhone = item.phone,
                                    onMarkedSent = { updated -> sentScanIds = updated }
                                )
                            },
                            onToggleSent = { item, markSent ->
                                sentScanIds = if (markSent) {
                                    messagePrefs.markScanSent(examId, item.scan.id)
                                } else {
                                    messagePrefs.unmarkScanSent(examId, item.scan.id)
                                }
                            },
                            onResetAllSent = {
                                messagePrefs.clearExamSentIds(examId)
                                sentScanIds = emptySet()
                                vm.showMessage("Message sent status reset for this exam.")
                            },
                            onOpenStudentsList = { navController.navigate(Routes.students(exam.className)) }
                        )
                    }
                }

                composable(
                    route = Routes.REPORT_STUDIO,
                    arguments = listOf(
                        navArgument("examId") { type = NavType.LongType },
                        navArgument("scanId") { type = NavType.LongType; defaultValue = -1L }
                    )
                ) { entry ->
                    val examId = entry.arguments?.getLong("examId") ?: 0L
                    val scanIdArg = entry.arguments?.getLong("scanId") ?: -1L
                    val examEntity by vm.observeExam(examId).collectAsStateWithLifecycle(initialValue = null)
                    val scans by vm.observeScanResults(examId).collectAsStateWithLifecycle(initialValue = emptyList())
                    examEntity?.let { exam ->
                        ReportStudioScreen(
                            examEntity = exam,
                            scans = scans,
                            workspace = currentWorkspace,
                            initialScanId = if (scanIdArg > 0L) scanIdArg else null,
                            onClose = { safePopBackStack() },
                            onGeneratePdf = { opts, audience, selScan ->
                                vm.generateAndOpenReportPdf(
                                    context = context,
                                    exam = exam.toDomain(),
                                    scans = scans,
                                    options = opts,
                                    audience = audience,
                                    selectedScan = selScan
                                )
                            },
                            checkedOmrExportProgress = checkedOmrExportProgress,
                            onGenerateCheckedOmrPdf = { opts ->
                                vm.generateAndOpenCheckedOmrSheetsPdf(
                                    context = context,
                                    exam = exam.toDomain(),
                                    scans = scans,
                                    options = opts
                                )
                            }
                        )
                    }
                }

                composable(Routes.MANAGE_ORG) {
                    val orgWorkspace = workspaces.firstOrNull { it.isOrganisation }
                    val orgTargetId = orgWorkspace?.id ?: selectedWorkspaceId
                    ManageOrgScreen(
                        orgWorkspace = orgWorkspace,
                        initialPhone = messagePrefs.readCoachingPhone(orgTargetId),
                        initialAddress = messagePrefs.readCoachingAddress(orgTargetId),
                        onBack = { safePopBackStack() },
                        onSaveContactInfo = { phone, address ->
                            messagePrefs.saveCoachingPhone(orgWorkspace?.id, phone)
                            messagePrefs.saveCoachingAddress(orgWorkspace?.id, address)
                            coachingPhone = phone
                            coachingAddress = address
                        },
                        onSaveOrg = { name, tagline, accentHex, logoUri ->
                            vm.saveWorkspaceBranding(name, tagline, accentHex, logoUri, context)
                        }
                    )
                }

                composable(
                    route = Routes.STUDENTS,
                    arguments = listOf(navArgument("className") { type = NavType.StringType; defaultValue = "" })
                ) { entry ->
                    val classArg = entry.arguments?.getString("className").orEmpty()
                    StudentsScreen(
                        classes = workspaceClasses,
                        allStudents = allStudents,
                        initialClassName = classArg,
                        onBack = { safePopBackStack() },
                        onSaveClass = { clsId, name, section, subject, onCreated ->
                            vm.saveSchoolClass(clsId, name, section, subject, onCreated)
                        },
                        onDeleteClass = { cls ->
                            runProtectedAction(
                                title = "Delete Class Roster",
                                subtitle = "Verify Teacher PIN or Biometric to delete ${cls.name}"
                            ) {
                                vm.deleteSchoolClass(cls)
                            }
                        },
                        onSaveStudent = { clsId, studentId, roll, name, phone ->
                            vm.saveStudent(clsId, studentId, roll, name, phone)
                        },
                        onImportStudents = { clsId, rows, replaceExisting ->
                            vm.importStudentsToClass(clsId, rows, replaceExisting)
                        },
                        onDeleteStudent = { student ->
                            vm.deleteStudent(student)
                        },
                        onDownloadSampleCsv = {
                            suppressNextBackgroundRelock = true
                            vm.downloadSampleStudentCsv(context)
                        },
                        onShowMessage = { msg -> vm.showMessage(msg) }
                    )
                }

                composable(
                    route = Routes.SCAN_TIPS,
                    arguments = listOf(navArgument("tab") { type = NavType.IntType; defaultValue = 0 })
                ) { entry ->
                    val tab = entry.arguments?.getInt("tab") ?: 0
                    ScanTipsScreen(
                        initialTab = tab,
                        onBack = { safePopBackStack() }
                    )
                }
            }
        }
    }

    examPickerPurpose?.let { purpose ->
        ExamSelectionDialog(
            purpose = purpose,
            exams = workspaceExams,
            onSelect = { exam ->
                examPickerPurpose = null
                when (purpose) {
                    "PRINT" -> vm.printOrShareOmrPdf(context, exam.toDomain())
                    "RESULTS" -> navController.navigate(Routes.examResults(exam.id))
                    else -> navController.navigate(Routes.scanner(exam.id))
                }
            },
            onDismiss = { examPickerPurpose = null }
        )
    }

    val isPlayStoreInstall = remember(context) { AppUpdateChecker.isInstalledFromPlayStore(context) }
    availableUpdate?.let { info ->
        AppUpdateDialog(
            currentVersion = BuildConfig.VERSION_NAME,
            updateInfo = info,
            isPlayStoreInstall = isPlayStoreInstall,
            onDownloadUpdate = {
                val targetUrl = info.apkDownloadUrl ?: info.htmlUrl
                val opened = ShareAndExportHelper.openExternalUrl(context, targetUrl)
                if (!opened) {
                    ShareAndExportHelper.openExternalUrl(context, info.htmlUrl)
                }
                availableUpdate = null
            },
            onOpenPlayStore = {
                val opened = ShareAndExportHelper.openPlayStoreListing(context)
                if (!opened) {
                    vm.showMessage("Could not open Google Play Store on this device.")
                }
                availableUpdate = null
            },
            onSkipVersion = {
                AppUpdateChecker.skipTag(context, info.tagName)
                availableUpdate = null
            },
            onDismiss = { availableUpdate = null }
        )
    }

    if (showMsgTemplateDialog) {
        ResultMessageTemplateDialog(
            coachingName = currentCoachingName,
            coachingPhone = coachingPhone,
            coachingAddress = coachingAddress,
            initialTemplate = messagePrefs.readTemplate(selectedWorkspaceId),
            initialChannel = msgChannel,
            initialCountryCode = msgCountryCode,
            onSave = { template, ch, cc ->
                messagePrefs.saveTemplate(selectedWorkspaceId, template)
                messagePrefs.saveDefaultChannel(ch)
                messagePrefs.saveCountryCode(cc)
                msgTemplate = messagePrefs.readTemplate(selectedWorkspaceId)
                msgChannel = ch
                msgCountryCode = cc
                showMsgTemplateDialog = false
                vm.showMessage("Result message template saved.")
            },
            onDismiss = { showMsgTemplateDialog = false }
        )
    }

    pendingProtectedAction?.let { req ->
        PinUnlockDialog(
            reasonTitle = req.title,
            reasonSubtitle = req.subtitle,
            config = lockConfig,
            biometricAvailable = biometricAvailable,
            onVerifyPin = { enteredPin ->
                val (res, updated) = lockManager.verifyPin(enteredPin)
                lockConfig = updated
                if (res is PinVerifyResult.Success) {
                    unlockedAtElapsedMs = SystemClock.elapsedRealtime()
                    val callback = req.action
                    pendingProtectedAction = null
                    callback()
                }
                res
            },
            onBiometricAuthenticated = {
                markSessionUnlocked()
                val callback = req.action
                pendingProtectedAction = null
                callback()
            },
            onDeviceCredentialRecovered = {
                markSessionUnlocked()
                pendingProtectedAction = null
                pinSetupTitleOverride = "Phone Verified • Set New PIN"
                showPinSetupDialog = true
            },
            onLaunchingExternalAuth = { suppressNextBackgroundRelock = true },
            onDismiss = { pendingProtectedAction = null }
        )
    }

    if (showPinSetupDialog) {
        SetupOrChangePinDialog(
            isChangingExisting = lockConfig.enabled,
            titleOverride = pinSetupTitleOverride,
            onDismiss = {
                showPinSetupDialog = false
                pinSetupTitleOverride = null
            },
            onSavePin = { newPin ->
                lockConfig = lockManager.setPinAndEnable(newPin)
                unlockedAtElapsedMs = SystemClock.elapsedRealtime()
                showPinSetupDialog = false
                pinSetupTitleOverride = null
                vm.showMessage("Teacher PIN saved! Answer Keys & controls are now protected.")
            }
        )
    }

    if (!showSplash && lockConfig.enabled && lockConfig.lockEntireApp && !isSessionUnlocked) {
        FullAppLockOverlay(
            config = lockConfig,
            biometricAvailable = biometricAvailable,
            onVerifyPin = { enteredPin ->
                val (res, updated) = lockManager.verifyPin(enteredPin)
                lockConfig = updated
                if (res is PinVerifyResult.Success) {
                    unlockedAtElapsedMs = SystemClock.elapsedRealtime()
                }
                res
            },
            onBiometricAuthenticated = { markSessionUnlocked() },
            onDeviceCredentialRecovered = {
                markSessionUnlocked()
                pinSetupTitleOverride = "Phone Verified • Set New PIN"
                showPinSetupDialog = true
            },
            onLaunchingExternalAuth = { suppressNextBackgroundRelock = true }
        )
    }

    AnimatedVisibility(
        visible = showSplash,
        enter = fadeIn(animationSpec = tween(220)),
        exit = fadeOut(animationSpec = tween(340, easing = FastOutSlowInEasing)) +
            scaleOut(targetScale = 1.07f, animationSpec = tween(340, easing = FastOutSlowInEasing))
    ) {
        BrandSplashScreen(
            workspace = currentWorkspace,
            onFinished = { showSplash = false }
        )
    }
}
}

private data class PickerHeaderSpec(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val iconTint: Color,
    val iconBg: Color
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExamSelectionDialog(
    purpose: String,
    exams: List<ExamEntity>,
    onSelect: (ExamEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val palette = ScanTheme.colors
    val header = when (purpose) {
        "PRINT" -> PickerHeaderSpec(
            title = "Print A4 OMR Sheet",
            subtitle = "Choose an exam to download Full-HD printable OMR PDF",
            icon = Icons.Rounded.Print,
            iconTint = palette.tilePrintFg,
            iconBg = palette.tilePrintBg
        )
        "RESULTS" -> PickerHeaderSpec(
            title = "Exam Analytics & Reports",
            subtitle = "Choose an exam to inspect scores, merit list & Result PDF",
            icon = Icons.Rounded.BarChart,
            iconTint = colorScheme.primary,
            iconBg = colorScheme.primaryContainer
        )
        else -> PickerHeaderSpec(
            title = "Scan OMR Sheet",
            subtitle = "Select the exam matching your printed OMR sheet",
            icon = Icons.Rounded.DocumentScanner,
            iconTint = colorScheme.primary,
            iconBg = colorScheme.primaryContainer
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = colorScheme.surface,
            border = BorderStroke(1.dp, colorScheme.outline),
            tonalElevation = 4.dp
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(header.iconBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = header.icon,
                            contentDescription = null,
                            tint = header.iconTint,
                            modifier = Modifier.size(23.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = header.title,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = header.subtitle,
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    }
                }

                Spacer(Modifier.height(14.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 330.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(exams, key = { it.id }) { exam ->
                        val isHalfSheet = exam.questionCount <= 50
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(exam) },
                            shape = RoundedCornerShape(16.dp),
                            color = colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (isHalfSheet) palette.tilePrintBg else colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Quiz,
                                        contentDescription = null,
                                        tint = if (isHalfSheet) palette.tilePrintFg else colorScheme.primary,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                                Spacer(Modifier.width(11.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = exam.title,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = buildString {
                                            append(exam.subject)
                                            if (exam.className.isNotBlank()) append(" • ${exam.className}")
                                        },
                                        fontSize = 12.5.sp,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        StatusPill(
                                            text = "${exam.questionCount} Q",
                                            backgroundColor = colorScheme.surface,
                                            textColor = colorScheme.onSurface
                                        )
                                        StatusPill(
                                            text = if (isHalfSheet) "Half-A4 (2/page)" else "Full A4",
                                            backgroundColor = if (isHalfSheet) palette.tilePrintBg else palette.passBg,
                                            textColor = if (isHalfSheet) palette.tilePrintFg else palette.passFg
                                        )
                                        StatusPill(
                                            text = "${exam.rollDigits}-digit Roll",
                                            backgroundColor = palette.amberBg,
                                            textColor = palette.amberFg
                                        )
                                    }
                                }
                                Spacer(Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(colorScheme.surface),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        tint = colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${exams.size} exam${if (exams.size == 1) "" else "s"} available",
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium
                    )
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colorScheme.outline),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
                    ) {
                        Text("Close", fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                    }
                }
            }
        }
    }
}
