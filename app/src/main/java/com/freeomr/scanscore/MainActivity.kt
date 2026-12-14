package com.freeomr.scanscore

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.freeomr.scanscore.domain.model.ClassAnalysisSummary
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.freeomr.scanscore.data.local.ExamEntity
import com.freeomr.scanscore.ui.MainViewModel
import com.freeomr.scanscore.ui.components.BrandSplashScreen
import com.freeomr.scanscore.ui.components.WorkspaceSwitcherPill
import com.freeomr.scanscore.ui.screens.AddExamScreen
import com.freeomr.scanscore.ui.screens.AnswerKeyScreen
import com.freeomr.scanscore.ui.screens.ExamResultsScreen
import com.freeomr.scanscore.ui.screens.ExamsScreen
import com.freeomr.scanscore.ui.screens.HomeScreen
import com.freeomr.scanscore.ui.screens.ManageOrgScreen
import com.freeomr.scanscore.ui.screens.ReportStudioScreen
import com.freeomr.scanscore.ui.screens.ScanResultScreen
import com.freeomr.scanscore.ui.screens.ScanTipsScreen
import com.freeomr.scanscore.ui.screens.ScannerScreen
import com.freeomr.scanscore.ui.screens.SettingsScreen
import com.freeomr.scanscore.ui.theme.ScanColors
import com.freeomr.scanscore.ui.theme.ScanScoreTheme

private object Routes {
    const val HOME = "home"
    const val EXAMS = "exams"
    const val SETTINGS = "settings"

    const val ADD_EXAM = "add_exam?examId={examId}"
    const val ANSWER_KEY = "answer_key/{examId}"
    const val SCANNER = "scanner/{examId}?keyMode={keyMode}"
    const val SCAN_RESULT = "scan_result/{examId}/{scanId}"
    const val EXAM_RESULTS = "exam_results/{examId}"
    const val REPORT_STUDIO = "report_studio/{examId}?scanId={scanId}"
    const val MANAGE_ORG = "manage_org"
    const val SCAN_TIPS = "scan_tips"

    fun addExam(examId: Long = 0L) = "add_exam?examId=$examId"
    fun answerKey(examId: Long) = "answer_key/$examId"
    fun scanner(examId: Long, keyMode: Boolean = false) = "scanner/$examId?keyMode=$keyMode"
    fun scanResult(examId: Long, scanId: Long) = "scan_result/$examId/$scanId"
    fun examResults(examId: Long) = "exam_results/$examId"
    fun reportStudio(examId: Long, scanId: Long? = null) = "report_studio/$examId?scanId=${scanId ?: -1L}"
}

private data class BottomNavTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ScanScoreTheme {
                ScanScoreRootApp()
            }
        }
    }
}

@Composable
fun ScanScoreRootApp(vm: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val workspaces by vm.workspaces.collectAsStateWithLifecycle()
    val selectedWorkspaceId by vm.selectedWorkspaceId.collectAsStateWithLifecycle()
    val currentWorkspace by vm.currentWorkspace.collectAsStateWithLifecycle()
    val workspaceExams by vm.workspaceExams.collectAsStateWithLifecycle()
    val allAnswerKeys by vm.allAnswerKeys.collectAsStateWithLifecycle()
    val totalScanCount by vm.totalScanCount.collectAsStateWithLifecycle()
    val presentScanCountsByExam by vm.presentScanCountsByExam.collectAsStateWithLifecycle()
    val scannedKeyHolder by vm.scannedKeyHolder.collectAsStateWithLifecycle()
    val pendingPreviewScan by vm.pendingPreviewScan.collectAsStateWithLifecycle()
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

    Box(modifier = Modifier.fillMaxSize()) {

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val topTabs = listOf(
        BottomNavTab(Routes.HOME, "Home", Icons.Rounded.Home),
        BottomNavTab(Routes.EXAMS, "Exams", Icons.Rounded.Description),
        BottomNavTab(Routes.SETTINGS, "Settings", Icons.Rounded.Settings)
    )
    val showBottomChrome = currentRoute in topTabs.map { it.route }

    Scaffold(
        containerColor = ScanColors.SageBackground,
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
                    NavigationBar(containerColor = Color.White) {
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
                                    selectedIconColor = ScanColors.EmeraldPrimary,
                                    selectedTextColor = ScanColors.EmeraldPrimary,
                                    indicatorColor = ScanColors.EmeraldSoft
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
                        onAddExam = { navController.navigate(Routes.addExam()) },
                        onOpenExams = { navController.navigate(Routes.EXAMS) },
                        onManageOrg = { navController.navigate(Routes.MANAGE_ORG) },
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
                        onOpenScanTips = { navController.navigate(Routes.SCAN_TIPS) },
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
                        onEditExam = { id -> navController.navigate(Routes.addExam(id)) },
                        onSetAnswerKey = { id -> navController.navigate(Routes.answerKey(id)) },
                        onScanExam = { id -> navController.navigate(Routes.scanner(id)) },
                        onOpenResults = { id -> navController.navigate(Routes.examResults(id)) },
                        onPrintOmrPdf = { exam -> vm.printOrShareOmrPdf(context, exam.toDomain()) },
                        onDuplicateExam = { exam -> vm.duplicateExam(exam) },
                        onDeleteExam = { exam -> vm.deleteExam(exam) }
                    )
                }

                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        examsCount = workspaceExams.size,
                        scansCount = totalScanCount,
                        onManageOrg = { navController.navigate(Routes.MANAGE_ORG) },
                        onExportBackup = { vm.exportFullBackup(context) },
                        onRestoreBackup = { uri -> vm.restoreFullBackup(context, uri) },
                        onOpenScanTips = { navController.navigate(Routes.SCAN_TIPS) }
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
                        onBack = { safePopBackStack() },
                        onSave = { config ->
                            vm.saveExam(config) { savedId ->
                                safePopBackStack()
                                if (examId == 0L) {
                                    navController.navigate(Routes.answerKey(savedId))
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
                    val keys by vm.observeAnswerKeys(examId).collectAsStateWithLifecycle(initialValue = emptyList())
                    examEntity?.let { exam ->
                        AnswerKeyScreen(
                            examEntity = exam,
                            existingKeys = keys,
                            scannedKeyAnswers = scannedKeyHolder,
                            onConsumeScannedKey = { vm.consumeScannedKeyAnswers() },
                            onBack = { safePopBackStack() },
                            onScanKeySheet = { navController.navigate(Routes.scanner(examId, keyMode = true)) },
                            onToggleCancelQuestion = { qNum, mode -> vm.toggleCancelQuestion(examId, qNum, mode) },
                            onSaveKey = { setCode, ans, topics ->
                                vm.saveAnswerKey(examId, setCode, ans, topics) {
                                    safePopBackStack()
                                }
                            }
                        )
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
                    examEntity?.let { exam ->
                        ScannerScreen(
                            examEntity = exam,
                            isKeyScanMode = keyMode,
                            pendingDraft = pendingPreviewScan?.takeIf { it.examId == examId },
                            savedExamCount = savedExamCount,
                            onBack = { safePopBackStack() },
                            onPreparePreviewScan = { read -> vm.prepareScanPreview(examId, read) },
                            onSaveBatchScan = { read -> vm.saveOmrScan(examId, read) },
                            onCommitPendingScan = { vm.commitPendingPreviewScan() },
                            onDiscardPendingScan = { vm.discardPendingPreviewScan() },
                            onKeyScanned = { parsed -> vm.setScannedKeyAnswers(parsed) },
                            onOpenScanResult = { scanId ->
                                navController.navigate(Routes.scanResult(examId, scanId)) {
                                    launchSingleTop = true
                                }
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
                        ExamResultsScreen(
                            examEntity = exam,
                            scans = scans,
                            analysis = analysis,
                            onBack = { safePopBackStack() },
                            onOpenReportStudio = { scanId ->
                                navController.navigate(Routes.reportStudio(examId, scanId))
                            },
                            onOpenScanResult = { scanId ->
                                navController.navigate(Routes.scanResult(examId, scanId))
                            },
                            onScanMore = { navController.navigate(Routes.scanner(examId)) },
                            onExportCsv = { vm.exportCsvResults(context, exam.toDomain(), scans) },
                            onMarkRollAbsent = { roll, name -> vm.markRollAbsent(examId, roll, name) },
                            onToggleCancelQuestion = { qNum, mode -> vm.toggleCancelQuestion(examId, qNum, mode) },
                            onDeleteScan = { vm.deleteScanResult(it) }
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
                            onEditOrg = { navController.navigate(Routes.MANAGE_ORG) },
                            onGeneratePdf = { opts, audience, selScan ->
                                vm.generateAndOpenReportPdf(
                                    context = context,
                                    exam = exam.toDomain(),
                                    scans = scans,
                                    options = opts,
                                    audience = audience,
                                    selectedScan = selScan
                                )
                            }
                        )
                    }
                }

                composable(Routes.MANAGE_ORG) {
                    val orgWorkspace = workspaces.firstOrNull { it.isOrganisation }
                    ManageOrgScreen(
                        orgWorkspace = orgWorkspace,
                        onBack = { safePopBackStack() },
                        onSaveOrg = { name, tagline, accentHex, logoUri ->
                            vm.saveWorkspaceBranding(name, tagline, accentHex, logoUri, context)
                        }
                    )
                }

                composable(Routes.SCAN_TIPS) {
                    ScanTipsScreen(onBack = { safePopBackStack() })
                }
            }
        }
    }

    examPickerPurpose?.let { purpose ->
        ExamSelectionDialog(
            title = when (purpose) {
                "PRINT" -> "Select Exam to Print A4 OMR"
                "RESULTS" -> "Select Exam Analytics"
                else -> "Select Exam to Scan"
            },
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

    AnimatedVisibility(
        visible = showSplash,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        BrandSplashScreen(
            workspace = currentWorkspace,
            onFinished = { showSplash = false }
        )
    }
}
}

@Composable
private fun ExamSelectionDialog(
    title: String,
    exams: List<ExamEntity>,
    onSelect: (ExamEntity) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn(
                modifier = Modifier.height(260.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(exams, key = { it.id }) { exam ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(exam) }
                            .padding(vertical = 8.dp)
                    ) {
                        Text(exam.title, fontWeight = FontWeight.Bold)
                        Text("${exam.subject} • ${exam.questionCount} questions", color = ScanColors.MutedText)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
