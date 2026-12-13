package com.freeomr.scanscore.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeomr.scanscore.data.local.SchoolClassEntity
import com.freeomr.scanscore.data.local.StudentEntity
import com.freeomr.scanscore.ui.components.EmptyStateBox
import com.freeomr.scanscore.ui.components.ScanCard
import com.freeomr.scanscore.ui.components.StatusPill
import com.freeomr.scanscore.ui.theme.ScanColors

@Composable
fun ClassesScreen(
    classes: List<SchoolClassEntity>,
    allStudents: List<StudentEntity>,
    onAddClass: (name: String, section: String, subject: String) -> Unit,
    onDeleteClass: (SchoolClassEntity) -> Unit,
    onOpenClassDetail: (Long) -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ScanColors.SageBackground)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Classes & Rosters",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = { showAddDialog = true },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, ScanColors.EmeraldPrimary)
            ) {
                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp), tint = ScanColors.EmeraldPrimary)
                Spacer(Modifier.width(4.dp))
                Text("New Class", color = ScanColors.EmeraldPrimary, fontWeight = FontWeight.SemiBold)
            }
        }

        if (classes.isEmpty()) {
            EmptyStateBox(
                icon = Icons.Rounded.Groups,
                title = "No classes yet",
                description = "Add your classes and student roll numbers so scanned OMR sheets automatically match student names!",
                actionButton = {
                    Button(
                        onClick = { showAddDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = ScanColors.EmeraldPrimary)
                    ) {
                        Text("Add Class")
                    }
                }
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(classes, key = { it.id }) { cls ->
                    val count = allStudents.count { it.classId == cls.id }
                    ScanCard(onClick = { onOpenClassDetail(cls.id) }) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ScanColors.InfoBlueSoft,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Groups, null, tint = ScanColors.InfoBlue)
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = buildString {
                                        append(cls.name)
                                        if (cls.section.isNotBlank()) append(" (${cls.section})")
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                                Text(
                                    text = cls.subject.ifBlank { "All Subjects" },
                                    fontSize = 13.sp,
                                    color = ScanColors.MutedText
                                )
                            }
                            StatusPill("$count students", ScanColors.EmeraldSoft, ScanColors.EmeraldPrimary)
                            IconButton(onClick = { onDeleteClass(cls) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = ScanColors.MutedText)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var section by remember { mutableStateOf("") }
        var subject by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Create Class / Batch") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Class Name (e.g. Class 10)") }, singleLine = true)
                    OutlinedTextField(value = section, onValueChange = { section = it }, label = { Text("Section / Batch (e.g. A)") }, singleLine = true)
                    OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("Primary Subject") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            onAddClass(name.trim(), section.trim(), subject.trim())
                            showAddDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ScanColors.EmeraldPrimary)
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun ClassDetailScreen(
    schoolClass: SchoolClassEntity,
    students: List<StudentEntity>,
    onBack: () -> Unit,
    onAddStudent: (name: String, roll: String, phone: String) -> Unit,
    onBulkImport: (rawLines: String) -> Unit,
    onDeleteStudent: (StudentEntity) -> Unit
) {
    var showAddStudent by remember { mutableStateOf(false) }
    var showBulkImport by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ScanColors.SageBackground)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(schoolClass.name, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("${students.size} students enrolled", fontSize = 12.5.sp, color = ScanColors.MutedText)
            }
            IconButton(onClick = { showBulkImport = true }) {
                Icon(Icons.Rounded.UploadFile, contentDescription = "Bulk Import", tint = ScanColors.EmeraldPrimary)
            }
            IconButton(onClick = { showAddStudent = true }) {
                Icon(Icons.Rounded.PersonAdd, contentDescription = "Add Student", tint = ScanColors.EmeraldPrimary)
            }
        }

        if (students.isEmpty()) {
            EmptyStateBox(
                icon = Icons.Rounded.PersonAdd,
                title = "No students in ${schoolClass.name}",
                description = "Add students individually or paste a CSV/list (Roll, Name) to auto-match scanned sheets.",
                actionButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { showBulkImport = true }) { Text("Paste List") }
                        Button(
                            onClick = { showAddStudent = true },
                            colors = ButtonDefaults.buttonColors(containerColor = ScanColors.EmeraldPrimary)
                        ) { Text("Add Student") }
                    }
                }
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(students, key = { it.id }) { st ->
                    ScanCard {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill("Roll ${st.rollNumber}", ScanColors.EmeraldSoft, ScanColors.EmeraldDark)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(st.name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                if (st.parentPhone.isNotBlank()) {
                                    Text(st.parentPhone, fontSize = 12.sp, color = ScanColors.MutedText)
                                }
                            }
                            IconButton(onClick = { onDeleteStudent(st) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Remove", tint = ScanColors.MutedText)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddStudent) {
        var name by remember { mutableStateOf("") }
        var roll by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddStudent = false },
            title = { Text("Add Student") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = roll, onValueChange = { roll = it }, label = { Text("Roll Number (e.g. 000001)") }, singleLine = true)
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Student Name") }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Parent Phone (Optional)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank() && roll.isNotBlank()) {
                            onAddStudent(name.trim(), roll.trim(), phone.trim())
                            showAddStudent = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ScanColors.EmeraldPrimary)
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddStudent = false }) { Text("Cancel") } }
        )
    }

    if (showBulkImport) {
        var raw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showBulkImport = false },
            title = { Text("Bulk Import Students") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter one student per line as: RollNumber, Name, Phone(optional)", fontSize = 12.5.sp, color = ScanColors.MutedText)
                    OutlinedTextField(
                        value = raw,
                        onValueChange = { raw = it },
                        minLines = 5,
                        maxLines = 9,
                        placeholder = { Text("000001, Priya Sharma\n000002, Aniket Verma\n000003, Sakshi Gupta") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onBulkImport(raw)
                        showBulkImport = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ScanColors.EmeraldPrimary)
                ) { Text("Import") }
            },
            dismissButton = { TextButton(onClick = { showBulkImport = false }) { Text("Cancel") } }
        )
    }
}
