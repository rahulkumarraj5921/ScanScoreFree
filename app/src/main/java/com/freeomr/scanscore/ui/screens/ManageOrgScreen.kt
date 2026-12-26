package com.freeomr.scanscore.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeomr.scanscore.data.local.WorkspaceEntity
import com.freeomr.scanscore.ui.components.CoachingAvatar
import com.freeomr.scanscore.ui.components.ScanCard
import com.freeomr.scanscore.ui.components.StatusPill
import com.freeomr.scanscore.ui.theme.ScanTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

private val OMR_ACCENT_PRESETS = listOf(
    0xFF1557A0L to "Royal Blue",
    0xFF154738L to "Emerald",
    0xFF991B1BL to "Crimson",
    0xFF1E293BL to "Slate"
)

@Composable
fun ManageOrgScreen(
    orgWorkspace: WorkspaceEntity?,
    initialPhone: String = "",
    initialAddress: String = "",
    onBack: () -> Unit,
    onSaveContactInfo: (phone: String, address: String) -> Unit = { _, _ -> },
    onSaveOrg: (name: String, tagline: String, accentColorHex: Long, logoUri: Uri?) -> Unit
) {
    val context = LocalContext.current
    var orgName by remember(orgWorkspace) { mutableStateOf(orgWorkspace?.name ?: "My Coaching / School") }
    var tagline by remember(orgWorkspace) { mutableStateOf(orgWorkspace?.tagline ?: "Excellence Through Assessment") }
    var contactPhone by remember(initialPhone) { mutableStateOf(initialPhone) }
    var contactAddress by remember(initialAddress) { mutableStateOf(initialAddress) }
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
    val accentColor = Color(selectedAccentHex)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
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
                Text("Coaching & OMR Branding", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = colorScheme.onBackground)
                Text("White-label profile for OMR PDFs & Hindi result messages", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Live Coaching Identity Card Preview
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = accentColor,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    listOf(accentColor, accentColor.copy(alpha = 0.78f), Color(0xFF0A192F).copy(alpha = 0.85f))
                                )
                            )
                            .padding(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val currentPreview = pickedPreviewBmp
                                if (currentPreview != null) {
                                    Image(
                                        bitmap = currentPreview.asImageBitmap(),
                                        contentDescription = "Selected Logo",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(58.dp)
                                            .clip(CircleShape)
                                            .border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .border(2.dp, Color.White.copy(alpha = 0.75f), CircleShape)
                                    ) {
                                        CoachingAvatar(workspace = orgWorkspace, size = 56.dp)
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = orgName.ifBlank { "My Coaching / School" },
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 17.sp,
                                        color = Color.White,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = tagline.ifBlank { "OMR Answer Sheet & Merit Reports" },
                                        fontSize = 12.sp,
                                        color = Color.White.copy(alpha = 0.82f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color.White.copy(alpha = 0.16f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(Icons.Rounded.Verified, null, tint = Color(0xFF6EE7B7), modifier = Modifier.size(13.dp))
                                        Text("FREE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            if (contactPhone.isNotBlank() || contactAddress.isNotBlank()) {
                                HorizontalDivider(color = Color.White.copy(alpha = 0.18f))
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (contactPhone.isNotBlank()) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Icon(Icons.Rounded.Phone, null, tint = Color(0xFF86EFAC), modifier = Modifier.size(14.dp))
                                            Text(contactPhone, color = Color.White.copy(alpha = 0.92f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                    if (contactAddress.isNotBlank()) {
                                        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Icon(Icons.Rounded.LocationOn, null, tint = Color(0xFF93C5FD), modifier = Modifier.size(14.dp).padding(top = 1.dp))
                                            Text(
                                                contactAddress,
                                                color = Color.White.copy(alpha = 0.86f),
                                                fontSize = 11.8.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Section 1: Coaching Identity
            item {
                ScanCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.School, null, tint = colorScheme.primary, modifier = Modifier.size(19.dp))
                            Text("Institute Identity", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = colorScheme.onSurface)
                        }
                        OutlinedTextField(
                            value = orgName,
                            onValueChange = { orgName = it },
                            label = { Text("School / Coaching Name (Hindi or English)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = tagline,
                            onValueChange = { tagline = it },
                            label = { Text("Tagline / Subtitle") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Section 2: Coaching Contact & Address (auto-used in result messages)
            item {
                ScanCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Sms, null, tint = colorScheme.primary, modifier = Modifier.size(19.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Coaching Contact & Address", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = colorScheme.onSurface)
                                Text(
                                    "Auto-included in Hindi / English result messages via {phone} & {address}",
                                    fontSize = 11.5.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        OutlinedTextField(
                            value = contactPhone,
                            onValueChange = { contactPhone = it.filter { c -> c.isDigit() || c in charArrayOf('+', '-', ' ', ',') }.take(32) },
                            label = { Text("Coaching Helpline / Mobile Number") },
                            placeholder = { Text("e.g. +91 98765 43210") },
                            leadingIcon = { Icon(Icons.Rounded.Phone, null, modifier = Modifier.size(18.dp)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = contactAddress,
                            onValueChange = { contactAddress = it.take(180) },
                            label = { Text("Coaching Full Address") },
                            placeholder = { Text("e.g. Main Road, Near Station, Patna") },
                            leadingIcon = { Icon(Icons.Rounded.LocationOn, null, modifier = Modifier.size(18.dp)) },
                            minLines = 2,
                            maxLines = 3,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Section 3: Theme Accent & Logo
            item {
                ScanCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Palette, null, tint = colorScheme.primary, modifier = Modifier.size(19.dp))
                            Text("OMR Sheet Theme Color & Logo", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = colorScheme.onSurface)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            OMR_ACCENT_PRESETS.forEach { (hex, label) ->
                                val isSel = selectedAccentHex == hex
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .clickable { selectedAccentHex = hex }
                                        .padding(horizontal = 4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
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
                                            Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(19.dp))
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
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
                    }
                }
            }

            item {
                Button(
                    onClick = {
                        onSaveContactInfo(contactPhone.trim(), contactAddress.trim())
                        onSaveOrg(
                            orgName.trim().ifBlank { "My Coaching / School" },
                            tagline.trim(),
                            selectedAccentHex,
                            pickedLogoUri
                        )
                        onBack()
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colorScheme.primary,
                        contentColor = colorScheme.onPrimary
                    )
                ) {
                    Text("Save Coaching Profile & Switch Workspace", color = colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}
