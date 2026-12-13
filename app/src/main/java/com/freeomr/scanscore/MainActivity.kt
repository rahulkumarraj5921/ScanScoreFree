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
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Quiz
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.freeomr.scanscore.ui.screens.ClassDetailScreen
import com.freeomr.scanscore.ui.screens.ClassesScreen
import com.freeomr.scanscore.ui.screens.ExamResultsScreen
import com.freeomr.scanscore.ui.screens.ExamsScreen
import com.freeomr.scanscore.ui.screens.HomeScreen
import com.freeomr.scanscore.ui.screens.ManageOrgScreen
import com.freeomr.scanscore.ui.screens.McqStudioScreen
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
    const val CLASSES = "classes"
    const val MCQ_STUDIO = "mcq_studio"
    const val SETTINGS = "settings"

    const val ADD_EXAM = "add_exam?examId={examId}"
    const val ANSWER_KEY = "answer_key/{examId}"
    const val SCANNER = "scanner/{examId}?keyMode={keyMode}"
    const val SCAN_RESULT = "scan_result/{examId}/{scanId}"
    const val EXAM_RESULTS = "exam_results/{examId}"
    const val REPORT_STUDIO = "report_studio/{examId}?scanId={scanId}"
    const val CLASS_DETAIL = "class_detail/{classId}"
    const val MANAGE_ORG = "manage_org"
    const val SCAN_TIPS = "scan_tips"

    fun addExam(examId: Long = 0L) = "add_exam?examId=$examId"
    fun answerKey(examId: Long) = "answer_key/$examId"
    fun scanner(examId: Long, keyMode: Boolean = false) = "scanner/$examId?keyMode=$keyMode"
    fun scanResult(examId: Long, scanId: Long) = "scan_result/$examId/$scanId"
    fun examResults(examId: Long) = "exam_results/$examId"
    fun reportStudio(examId: Long, scanId: Long? = null) = "report_studio/$examId?scanId=${scanId ?: -1L}"
    fun classDetail(classId: Long) = "class_detail/$classId"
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
    val workspaceClasses by vm.workspaceClasses.collectAsStateWithLifecycle()
    val allStudents by vm.allStudents.collectAsStateWithLifecycle()
    val allScanResults by vm.allScanResults.collectAsStateWithLifecycle()
    val allMcqs by vm.allMcqs.collectAsStateWithLifecycle()
    val scannedKeyHolder by vm.scannedKeyHolder.collectAsStateWithLifecycle()
    val statusMsg by vm.statusMessage.collectAsStateWithLifecycle()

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
        BottomNavTab(Routes.CLASSES, "Classes", Icons.Rounded.Groups),
        BottomNavTab(Routes.MCQ_STUDIO, "MCQ Studio", Icons.Rounded.Quiz),
        BottomNavTab(Routes.SETTINGS, "Settings", Icons.Rounded.Settings)
    )
    val showBottomChrome = currentRoute in topTabs.map { it.route }

    Scaffold(
        containerColor = ScanColors.SageBackground,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (showBottomChrome) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (currentRoute == Routes.HOME || currentRoute == Routes.EXAMS || currentRoute == Routes.CLASSES) {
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
                        scans = allScanResults,
                        onAddExam = { navController.navigate(Routes.addExam()) },
                        onOpenExams = { navController.navigate(Routes.EXAMS) },
                        onOpenClasses = { navController.navigate(Routes.CLASSES) },
                        onManageOrg = { navController.navigate(Routes.MANAGE_ORG) },
                        onOpenMcqStudio = { navController.navigate(Routes.MCQ_STUDIO) },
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
                        scanResults = allScanResults,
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

                composable(Routes.CLASSES) {
                    ClassesScreen(
                        classes = workspaceClasses,
                        allStudents = allStudents,
                        onAddClass = { n, sec, subj -> vm.saveClass(n, sec, subj) },
                        onDeleteClass = { vm.deleteClass(it) },
                        onOpenClassDetail = { id -> navController.navigate(Routes.classDetail(id)) }
                    )
                }

                composable(Routes.MCQ_STUDIO) {
                    McqStudioScreen(
                        mcqItems = allMcqs,
                        onAddMcq = { vm.saveMcqQuestion(it) },
                        onDeleteMcq = { vm.deleteMcq(it) },
                        onGenerateBundleAndExam = { title, subj, cls, selected, sets, createExam, exportPdf ->
                            vm.generateMultiSetPaperAndExam(
                                context = context,
                                title = title,
                                subject = subj,
                                className = cls,
                                selectedQuestions = selected,
                                setCount = sets,
                                positiveMarks = 1.0,
                                negativeMarks = 0.0,
                                createExamInApp = createExam,
                                exportPdf = exportPdf
                            )
                        }
                    )
                }

                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        examsCount = workspaceExams.size,
                        scansCount = allScanResults.size,
                        studentsCount = allStudents.size,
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
                        onBack = { navController.popBackStack() },
                        onSave = { config ->
                            vm.saveExam(config) { savedId ->
                                navController.popBackStack()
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
                            onBack = { navController.popBackStack() },
                            onScanKeySheet = { navController.navigate(Routes.scanner(examId, keyMode = true)) },
                            onToggleCancelQuestion = { qNum, mode -> vm.toggleCancelQuestion(examId, qNum, mode) },
                            onSaveKey = { setCode, ans, topics ->
                                vm.saveAnswerKey(examId, setCode, ans, topics) {
                                    navController.popBackStack()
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
                    examEntity?.let { exam ->
                        ScannerScreen(
                            examEntity = exam,
                            isKeyScanMode = keyMode,
                            onBack = { navController.popBackStack() },
                            onSaveScan = { read -> vm.saveOmrScan(examId, read) },
                            onKeyScanned = { parsed -> vm.setScannedKeyAnswers(parsed) },
                            onOpenScanResult = { scanId ->
                                navController.navigate(Routes.scanResult(examId, scanId))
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
                    val scanId = entry.arguments?.getLong("scanId") ?: 0L
                    val examEntity by vm.observeExam(examId).collectAsStateWithLifecycle(initialValue = null)
                    val scanEntity by vm.observeScanResult(scanId).collectAsStateWithLifecycle(initialValue = null)
                    val keys by vm.observeAnswerKeys(examId).collectAsStateWithLifecycle(initialValue = emptyList())
                    if (examEntity != null && scanEntity != null) {
                        ScanResultScreen(
                            examEntity = examEntity!!,
                            scanEntity = scanEntity!!,
                            answerKeys = keys,
                            onClose = { navController.popBackStack() },
                            onRescan = {
                                navController.popBackStack()
                            },
                            onNextStudent = {
                                navController.popBackStack()
                            },
                            onUpdateScan = { roll, setCode, marked, name ->
                                vm.updateScanCorrection(scanId, roll, setCode, marked, name)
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
                        val analysis = remember(exam, scans, allAnswerKeys) {
                            vm.buildClassAnalysis(exam.toDomain(), scans)
                        }
                        ExamResultsScreen(
                            examEntity = exam,
                            scans = scans,
                            allStudents = allStudents,
                            analysis = analysis,
                            onBack = { navController.popBackStack() },
                            onOpenReportStudio = { scanId ->
                                navController.navigate(Routes.reportStudio(examId, scanId))
                            },
                            onOpenScanResult = { scanId ->
                                navController.navigate(Routes.scanResult(examId, scanId))
                            },
                            onScanMore = { navController.navigate(Routes.scanner(examId)) },
                            onExportCsv = { vm.exportCsvResults(context, exam.toDomain(), scans) },
                            onMarkAbsent = { student -> vm.markStudentAbsent(examId, student) },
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
                            onClose = { navController.popBackStack() },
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

                composable(
                    route = Routes.CLASS_DETAIL,
                    arguments = listOf(navArgument("classId") { type = NavType.LongType })
                ) { entry ->
                    val classId = entry.arguments?.getLong("classId") ?: 0L
                    val cls by vm.observeClass(classId).collectAsStateWithLifecycle(initialValue = null)
                    val students by vm.observeStudents(classId).collectAsStateWithLifecycle(initialValue = emptyList())
                    cls?.let { schoolClass ->
                        ClassDetailScreen(
                            schoolClass = schoolClass,
                            students = students,
                            onBack = { navController.popBackStack() },
                            onAddStudent = { name, roll, phone -> vm.saveStudent(classId, name, roll, phone) },
                            onBulkImport = { raw -> vm.importStudentsBulk(classId, raw) },
                            onDeleteStudent = { vm.deleteStudent(it) }
                        )
                    }
                }

                composable(Routes.MANAGE_ORG) {
                    val orgWorkspace = workspaces.firstOrNull { it.isOrganisation }
                    ManageOrgScreen(
                        orgWorkspace = orgWorkspace,
                        onBack = { navController.popBackStack() },
                        onSaveOrg = { name, tagline, accentHex, logoUri ->
                            vm.saveWorkspaceBranding(name, tagline, accentHex, logoUri, context)
                        }
                    )
                }

                composable(Routes.SCAN_TIPS) {
                    ScanTipsScreen(onBack = { navController.popBackStack() })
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
