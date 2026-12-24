package com.freeomr.scanscore.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeomr.scanscore.data.local.SchoolClassEntity
import com.freeomr.scanscore.data.local.StudentEntity
import com.freeomr.scanscore.domain.model.ParsedStudentRow
import com.freeomr.scanscore.domain.model.RosterParseResult
import com.freeomr.scanscore.domain.model.StudentRosterParser
import com.freeomr.scanscore.ui.components.ScanCard
import com.freeomr.scanscore.ui.components.StatusPill
import com.freeomr.scanscore.ui.theme.ScanTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun StudentsScreen(
    classes: List<SchoolClassEntity>,
    allStudents: List<StudentEntity>,
    initialClassName: String? = null,
    onBack: () -> Unit,
    onSaveClass: (classId: Long, name: String, section: String, subject: String, onCreated: (Long) -> Unit) -> Unit,
    onDeleteClass: (SchoolClassEntity) -> Unit,
    onSaveStudent: (classId: Long, studentId: Long, roll: String, name: String, phone: String) -> Unit,
    onImportStudents: (classId: Long, rows: List<ParsedStudentRow>, replaceExisting: Boolean) -> Unit,
    onDeleteStudent: (StudentEntity) -> Unit,
    onDownloadSampleCsv: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedClassId by rememberSaveable { mutableLongStateOf(0L) }
    LaunchedEffect(classes, initialClassName) {
        val currentExists = classes.any { it.id == selectedClassId }
        if (!currentExists) {
            val preferred = initialClassName?.trim()?.takeIf { it.isNotEmpty() }?.let { target ->
                classes.firstOrNull { it.name.trim().equals(target, ignoreCase = true) }
            }
            selectedClassId = preferred?.id ?: classes.firstOrNull()?.id ?: 0L
        }
    }

    val selectedClass = classes.firstOrNull { it.id == selectedClassId }
    val workspaceClassIds = remember(classes) { classes.map { it.id }.toSet() }
    val totalWorkspaceStudents = remember(allStudents, workspaceClassIds) {
        allStudents.count { it.classId in workspaceClassIds }
    }

    var searchQuery by remember { mutableStateOf("") }
    val classStudents = remember(allStudents, selectedClassId, searchQuery) {
        val q = searchQuery.trim().lowercase()
        allStudents
            .filter { it.classId == selectedClassId }
            .filter {
                q.isEmpty() || it.name.lowercase().contains(q) || it.rollNumber.lowercase().contains(q)
            }
            .sortedWith { a, b -> StudentRosterParser.compareRollNumbers(a.rollNumber, b.rollNumber) }
    }

    var editingClass by remember { mutableStateOf<SchoolClassEntity?>(null) }
    var showCreateClassDialog by remember { mutableStateOf(false) }
    var showAddStudentDialog by remember { mutableStateOf(false) }
    var editingStudent by remember { mutableStateOf<StudentEntity?>(null) }
    var showBulkPasteDialog by remember { mutableStateOf(false) }
    var pendingCsvImport by remember { mutableStateOf<RosterParseResult?>(null) }
    var pendingDeleteClass by remember { mutableStateOf<SchoolClassEntity?>(null) }

    val csvPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null || selectedClass == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = context.contentResolver.openInputStream(uri)
                        ?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }
                        ?: throw IllegalStateException("Cannot read selected file")
                    StudentRosterParser.parseCsvOrText(text)
                }
            }
            result.onSuccess { parsed ->
                if (parsed.rows.isEmpty()) {
                    onShowMessage("No valid Roll No + Name rows found in CSV file. Download Sample CSV for format.")
                } else {
                    pendingCsvImport = parsed
                }
            }.onFailure { err ->
                onShowMessage("Could not read CSV: ${err.localizedMessage ?: "Unsupported file"}")
            }
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    val palette = ScanTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = colorScheme.onBackground)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Class & Student Roll List",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${classes.size} classes • $totalWorkspaceStudents students saved offline",
                    fontSize = 12.sp,
                    color = colorScheme.onSurfaceVariant
                )
            }
            Surface(
                onClick = { showCreateClassDialog = true },
                shape = RoundedCornerShape(12.dp),
                color = colorScheme.primaryContainer,
                border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.25f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.Add, null, tint = colorScheme.primary, modifier = Modifier.size(16.dp))
                    Text("Class", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.primary)
                }
            }
        }

        // Class / Batch Selector Bar
        if (classes.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                classes.forEach { cls ->
                    val count = allStudents.count { it.classId == cls.id }
                    val selected = cls.id == selectedClassId
                    FilterChip(
                        selected = selected,
                        onClick = { selectedClassId = cls.id },
                        label = {
                            Text(
                                "${cls.name} ($count)",
                                fontSize = 12.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colorScheme.primary,
                            selectedLabelColor = colorScheme.onPrimary
                        )
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (selectedClass == null) {
                item {
                    ScanCard {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.Groups, null, tint = colorScheme.primary, modifier = Modifier.size(44.dp))
                            Text("Create a Class / Batch First", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = colorScheme.onSurface)
                            Text(
                                "Add a Class (for example: Class 10, NEET Batch A, or General) and upload Roll No + Student Name via CSV or Copy-Paste. OMR scans automatically attach student names & generate ordered PDF lists.",
                                fontSize = 13.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = { showCreateClassDialog = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colorScheme.primary,
                                    contentColor = colorScheme.onPrimary
                                )
                            ) {
                                Icon(Icons.Rounded.Add, null, tint = colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Create First Class / Batch", color = colorScheme.onPrimary, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            } else {
                // Selected Class Info & Quick Edit/Delete Header
                item {
                    ScanCard(containerColor = colorScheme.primaryContainer) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        selectedClass.name,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        color = colorScheme.onPrimaryContainer
                                    )
                                    val subParts = listOfNotNull(
                                        selectedClass.section.takeIf { it.isNotBlank() }?.let { "Section $it" },
                                        selectedClass.subject.takeIf { it.isNotBlank() }
                                    )
                                    Text(
                                        if (subParts.isNotEmpty()) subParts.joinToString(" • ")
                                        else "Match this name in Exam → Class / Batch for auto student naming",
                                        fontSize = 12.sp,
                                        color = colorScheme.primary
                                    )
                                }
                                Row {
                                    IconButton(
                                        onClick = { editingClass = selectedClass },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "Rename Class", tint = colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { pendingDeleteClass = selectedClass },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete Class", tint = palette.redFg, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }

                            // 2x2 Action Buttons Grid
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { showAddStudentDialog = true },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(11.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colorScheme.primary,
                                        contentColor = colorScheme.onPrimary
                                    ),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp)
                                ) {
                                    Icon(Icons.Rounded.PersonAdd, null, tint = colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Add Student", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = {
                                        csvPicker.launch(
                                            arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*")
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(11.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp)
                                ) {
                                    Icon(Icons.Rounded.UploadFile, null, modifier = Modifier.size(16.dp), tint = colorScheme.primary)
                                    Spacer(Modifier.width(5.dp))
                                    Text("Upload CSV", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { showBulkPasteDialog = true },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(11.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp)
                                ) {
                                    Icon(Icons.Rounded.ContentPaste, null, modifier = Modifier.size(16.dp), tint = colorScheme.onPrimaryContainer)
                                    Spacer(Modifier.width(5.dp))
                                    Text("Paste List", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onPrimaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = onDownloadSampleCsv,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(11.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp)
                                ) {
                                    Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp), tint = colorScheme.onPrimaryContainer)
                                    Spacer(Modifier.width(5.dp))
                                    Text("Sample CSV", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onPrimaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }

                // Search bar
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search Roll No or Name") },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = colorScheme.surface,
                            unfocusedContainerColor = colorScheme.surface,
                            focusedBorderColor = colorScheme.primary,
                            unfocusedBorderColor = colorScheme.outline
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (classStudents.isEmpty()) {
                    item {
                        ScanCard {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    if (searchQuery.isNotBlank()) "No matching students found"
                                    else "No students in ${selectedClass.name} yet",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.5.sp,
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    "Use Add Student, Upload CSV, or Paste List above. Once saved, OMR scans automatically match Roll Numbers & fill names in PDFs.",
                                    fontSize = 12.5.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(classStudents, key = { it.id }) { student ->
                        ScanCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusPill(
                                    text = student.rollNumber.ifBlank { "-" },
                                    backgroundColor = colorScheme.primaryContainer,
                                    textColor = colorScheme.onPrimaryContainer
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        student.name,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.5.sp,
                                        color = colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (student.parentPhone.isNotBlank()) {
                                        Text(
                                            student.parentPhone,
                                            fontSize = 12.sp,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { editingStudent = student },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit Student", tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { onDeleteStudent(student) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete Student", tint = colorScheme.error, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Create / Edit Class Dialog
    if (showCreateClassDialog || editingClass != null) {
        val target = editingClass
        var nameText by remember(target) { mutableStateOf(target?.name ?: "") }
        var sectionText by remember(target) { mutableStateOf(target?.section ?: "") }
        var subjectText by remember(target) { mutableStateOf(target?.subject ?: "") }
        var errorMsg by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = {
                showCreateClassDialog = false
                editingClass = null
            },
            title = { Text(if (target == null) "New Class / Batch" else "Edit Class / Batch", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nameText,
                        onValueChange = { nameText = it; errorMsg = null },
                        label = { Text("Class / Batch Name (e.g. Class 10)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = sectionText,
                            onValueChange = { sectionText = it },
                            label = { Text("Section (opt)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = subjectText,
                            onValueChange = { subjectText = it },
                            label = { Text("Batch Note (opt)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    errorMsg?.let { Text(it, color = colorScheme.error, fontSize = 12.sp) }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (nameText.isBlank()) {
                            errorMsg = "Enter Class / Batch name"
                        } else {
                            onSaveClass(target?.id ?: 0L, nameText.trim(), sectionText.trim(), subjectText.trim()) { newId ->
                                selectedClassId = newId
                            }
                            showCreateClassDialog = false
                            editingClass = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colorScheme.primary,
                        contentColor = colorScheme.onPrimary
                    )
                ) { Text("Save", color = colorScheme.onPrimary) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showCreateClassDialog = false
                    editingClass = null
                }) { Text("Cancel") }
            }
        )
    }

    // Add / Edit Student Dialog
    if ((showAddStudentDialog || editingStudent != null) && selectedClass != null) {
        val target = editingStudent
        var rollText by remember(target) { mutableStateOf(target?.rollNumber ?: "") }
        var nameText by remember(target) { mutableStateOf(target?.name ?: "") }
        var phoneText by remember(target) { mutableStateOf(target?.parentPhone ?: "") }
        var errorMsg by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = {
                showAddStudentDialog = false
                editingStudent = null
            },
            title = { Text(if (target == null) "Add Student to ${selectedClass.name}" else "Edit Student", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = rollText,
                        onValueChange = { rollText = it; errorMsg = null },
                        label = { Text("Roll Number (e.g. 001)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = nameText,
                        onValueChange = { nameText = it; errorMsg = null },
                        label = { Text("Student Full Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = phoneText,
                        onValueChange = { phoneText = it },
                        label = { Text("Phone / WhatsApp (Optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    errorMsg?.let { Text(it, color = colorScheme.error, fontSize = 12.sp) }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when {
                            rollText.isBlank() -> errorMsg = "Enter Roll Number"
                            nameText.isBlank() -> errorMsg = "Enter Student Name"
                            else -> {
                                onSaveStudent(selectedClass.id, target?.id ?: 0L, rollText.trim(), nameText.trim(), phoneText.trim())
                                showAddStudentDialog = false
                                editingStudent = null
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colorScheme.primary,
                        contentColor = colorScheme.onPrimary
                    )
                ) { Text("Save", color = colorScheme.onPrimary) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAddStudentDialog = false
                    editingStudent = null
                }) { Text("Cancel") }
            }
        )
    }

    // Bulk Copy-Paste List Dialog
    if (showBulkPasteDialog && selectedClass != null) {
        var rawText by remember { mutableStateOf("") }
        var replaceExisting by remember { mutableStateOf(false) }
        val preview = remember(rawText) { StudentRosterParser.parseCsvOrText(rawText) }

        AlertDialog(
            onDismissRequest = { showBulkPasteDialog = false },
            title = { Text("Paste Student List (${selectedClass.name})", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "One student per line (Roll No, Name):",
                        fontSize = 12.5.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = rawText,
                        onValueChange = { rawText = it },
                        placeholder = { Text("001, Rahul Kumar\n002, Priya Sharma\n003 - Aman Verma") },
                        minLines = 5,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (preview.rows.isNotEmpty()) {
                        Text(
                            "Detected ${preview.rows.size} students ready to import" +
                                if (preview.skippedLines > 0) " (${preview.skippedLines} skipped)" else "",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.passFg
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Checkbox(checked = replaceExisting, onCheckedChange = { replaceExisting = it })
                        Text("Replace old list of ${selectedClass.name}", fontSize = 12.5.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = preview.rows.isNotEmpty(),
                    onClick = {
                        onImportStudents(selectedClass.id, preview.rows, replaceExisting)
                        showBulkPasteDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colorScheme.primary,
                        contentColor = colorScheme.onPrimary
                    )
                ) { Text("Import (${preview.rows.size})", color = colorScheme.onPrimary) }
            },
            dismissButton = {
                TextButton(onClick = { showBulkPasteDialog = false }) { Text("Cancel") }
            }
        )
    }

    // CSV File Import Preview Dialog
    pendingCsvImport?.let { parsed ->
        val targetClass = selectedClass
        if (targetClass != null) {
            var replaceExisting by remember(parsed) { mutableStateOf(false) }
            AlertDialog(
                onDismissRequest = { pendingCsvImport = null },
                title = { Text("Import CSV into ${targetClass.name}", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Found ${parsed.rows.size} students (${parsed.detectedFormat})." +
                                if (parsed.skippedLines > 0) " Skipped ${parsed.skippedLines} invalid rows." else "",
                            fontSize = 13.sp,
                            color = colorScheme.onSurface
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, colorScheme.outline)
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Preview (first rows):", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurfaceVariant)
                                parsed.rows.take(5).forEach { row ->
                                    Text("${row.rollNumber}  →  ${row.name}", fontSize = 12.5.sp, color = colorScheme.onSurface)
                                }
                                if (parsed.rows.size > 5) {
                                    Text("... +${parsed.rows.size - 5} more students", fontSize = 11.5.sp, color = colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = replaceExisting, onCheckedChange = { replaceExisting = it })
                            Text("Replace existing list of ${targetClass.name}", fontSize = 12.5.sp)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onImportStudents(targetClass.id, parsed.rows, replaceExisting)
                            pendingCsvImport = null
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colorScheme.primary,
                            contentColor = colorScheme.onPrimary
                        )
                    ) { Text("Import ${parsed.rows.size} Students", color = colorScheme.onPrimary) }
                },
                dismissButton = {
                    TextButton(onClick = { pendingCsvImport = null }) { Text("Cancel") }
                }
            )
        }
    }

    pendingDeleteClass?.let { clsToDelete ->
        AlertDialog(
            onDismissRequest = { pendingDeleteClass = null },
            title = { Text("Delete ${clsToDelete.name}?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "All saved Roll Numbers & Student Names inside ${clsToDelete.name} will be removed. Already graded OMR Scan Results & PDFs will stay safe.",
                    fontSize = 13.sp,
                    color = colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteClass(clsToDelete)
                        pendingDeleteClass = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colorScheme.error,
                        contentColor = colorScheme.onError
                    )
                ) { Text("Delete Class", color = colorScheme.onError) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteClass = null }) { Text("Cancel") }
            }
        )
    }
}
