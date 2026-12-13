package com.freeomr.scanscore.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeomr.scanscore.data.local.WorkspaceEntity
import com.freeomr.scanscore.ui.components.ScanCard
import com.freeomr.scanscore.ui.components.StatusPill
import com.freeomr.scanscore.ui.theme.ScanColors

@Composable
fun ManageOrgScreen(
    orgWorkspace: WorkspaceEntity?,
    onBack: () -> Unit,
    onSaveOrg: (name: String, tagline: String, logoUri: Uri?) -> Unit
) {
    val context = LocalContext.current
    var orgName by remember(orgWorkspace) { mutableStateOf(orgWorkspace?.name ?: "My Coaching / School") }
    var tagline by remember(orgWorkspace) { mutableStateOf(orgWorkspace?.tagline ?: "Excellence Through Assessment") }
    var pickedLogoUri by remember { mutableStateOf<Uri?>(null) }

    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) pickedLogoUri = uri
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ScanColors.SageBackground)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text("Organisation & Branding", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                ScanCard(containerColor = ScanColors.EmeraldSoft) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Verified, null, tint = ScanColors.EmeraldPrimary)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("White-Label Branding Unlocked Free", fontWeight = FontWeight.Bold, color = ScanColors.EmeraldDark)
                            Text(
                                "Your school/coaching name and logo print directly on OMR sheets and PDF report cards — zero seat fees or subscriptions.",
                                fontSize = 12.5.sp,
                                color = ScanColors.EmeraldPrimary
                            )
                        }
                    }
                }
            }

            item {
                ScanCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.School, null, tint = ScanColors.EmeraldPrimary)
                            Text("Institute Profile", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                        OutlinedTextField(
                            value = orgName,
                            onValueChange = { orgName = it },
                            label = { Text("School / Coaching Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = tagline,
                            onValueChange = { tagline = it },
                            label = { Text("Tagline / Subtitle") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { logoPicker.launch("image/*") },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.Image, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Choose School Logo")
                            }
                            if (pickedLogoUri != null || !orgWorkspace?.logoPath.isNullOrBlank()) {
                                StatusPill("Logo ready", ScanColors.PassGreenSoft, ScanColors.PassGreen)
                            }
                        }

                        Button(
                            onClick = {
                                onSaveOrg(orgName.trim().ifBlank { "My Institute" }, tagline.trim(), pickedLogoUri)
                                onBack()
                            },
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ScanColors.EmeraldPrimary)
                        ) {
                            Text("Save Branding & Switch to Org Workspace", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
