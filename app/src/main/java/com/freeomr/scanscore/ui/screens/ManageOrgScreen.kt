package com.freeomr.scanscore.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeomr.scanscore.data.local.WorkspaceEntity
import com.freeomr.scanscore.ui.components.CoachingAvatar
import com.freeomr.scanscore.ui.components.ScanCard
import com.freeomr.scanscore.ui.components.StatusPill
import com.freeomr.scanscore.ui.theme.ScanTheme

private val OMR_ACCENT_PRESETS = listOf(
    0xFF1557A0L to "Royal Blue",
    0xFF154738L to "Emerald",
    0xFF991B1BL to "Crimson",
    0xFF1E293BL to "Slate"
)

@Composable
fun ManageOrgScreen(
    orgWorkspace: WorkspaceEntity?,
    onBack: () -> Unit,
    onSaveOrg: (name: String, tagline: String, accentColorHex: Long, logoUri: Uri?) -> Unit
) {
    val context = LocalContext.current
    var orgName by remember(orgWorkspace) { mutableStateOf(orgWorkspace?.name ?: "My Coaching / School") }
    var tagline by remember(orgWorkspace) { mutableStateOf(orgWorkspace?.tagline ?: "Excellence Through Assessment") }
    var selectedAccentHex by remember(orgWorkspace) {
        val current = orgWorkspace?.accentColorHex ?: 0xFF1557A0L
        mutableLongStateOf(if (current == 0xFF154738L) 0xFF1557A0L else current)
    }
    var pickedLogoUri by remember { mutableStateOf<Uri?>(null) }

    val pickedPreviewBmp by produceState<Bitmap?>(initialValue = null, key1 = pickedLogoUri) {
        value = pickedLogoUri?.let { uri ->
            withContext(Dispatchers.IO) {
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    var sample = 1
                    val rawMax = max(bounds.outWidth, bounds.outHeight)
                    while (rawMax / (sample * 2) >= 256) sample *= 2
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                }.getOrNull()
            }
        }
    }

    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) pickedLogoUri = uri
    }

    val colorScheme = MaterialTheme.colorScheme
    val palette = ScanTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = colorScheme.onBackground)
            }
            Text("Coaching & OMR Branding", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = colorScheme.onBackground)
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                ScanCard(containerColor = colorScheme.primaryContainer) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Verified, null, tint = colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("White-Label Branding Unlocked Free", fontWeight = FontWeight.Bold, color = colorScheme.onPrimaryContainer)
                            Text(
                                "Your coaching name, circular logo, and color theme auto-adjust cleanly on 50, 100, 150 & 200-question OMR PDFs.",
                                fontSize = 12.5.sp,
                                color = colorScheme.primary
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
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            val currentPreview = pickedPreviewBmp
                            if (currentPreview != null) {
                                Image(
                                    bitmap = currentPreview.asImageBitmap(),
                                    contentDescription = "Selected Logo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .border(2.dp, Color(selectedAccentHex), CircleShape)
                                )
                            } else {
                                CoachingAvatar(workspace = orgWorkspace, size = 56.dp)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(orgName.ifBlank { "My Coaching / School" }, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = colorScheme.onSurface)
                                Text(tagline.ifBlank { "OMR Answer Sheet" }, fontSize = 12.5.sp, color = colorScheme.onSurfaceVariant)
                            }
                        }

                        OutlinedTextField(
                            value = orgName,
                            onValueChange = { orgName = it },
                            label = { Text("School / Coaching Name (Hindi or English)") },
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

                        Text("OMR Sheet Theme Color", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = colorScheme.onSurface)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OMR_ACCENT_PRESETS.forEach { (hex, label) ->
                                val isSel = selectedAccentHex == hex
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.clickable { selectedAccentHex = hex }
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(Color(hex))
                                            .border(
                                                width = if (isSel) 3.dp else 1.dp,
                                                color = if (isSel) colorScheme.onSurface else colorScheme.outline,
                                                shape = CircleShape
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isSel) {
                                            Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    Spacer(Modifier.height(3.dp))
                                    Text(label, fontSize = 11.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal, color = colorScheme.onSurface)
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { logoPicker.launch("image/*") },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.Image, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Choose Coaching Logo")
                            }
                            if (pickedLogoUri != null || !orgWorkspace?.logoPath.isNullOrBlank()) {
                                StatusPill("Logo ready", palette.passBg, palette.passFg)
                            }
                        }

                        Button(
                            onClick = {
                                onSaveOrg(
                                    orgName.trim().ifBlank { "My Coaching / School" },
                                    tagline.trim(),
                                    selectedAccentHex,
                                    pickedLogoUri
                                )
                                onBack()
                            },
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colorScheme.primary,
                                contentColor = colorScheme.onPrimary
                            )
                        ) {
                            Text("Save Branding & Switch to Org Workspace", color = colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
