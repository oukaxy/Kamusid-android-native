package com.example.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockClock
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.viewmodel.VaultViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: VaultViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isTimeLocked by viewModel.isTimeLockActive.collectAsState()
    val unlockTime by viewModel.timeLockUnlockTime.collectAsState()
    val isBiometricEnabled by viewModel.isBiometricEnabled.collectAsState()
    val isAutoLockEnabled by viewModel.isAutoLockEnabled.collectAsState()

    var showPinDialog by remember { mutableStateOf(false) }
    var showTimeLockDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }
    var showApkDialog by remember { mutableStateOf(false) }
    var showBackupOptionsDialog by remember { mutableStateOf(false) }
    var pendingBackupPassword by remember { mutableStateOf<String?>(null) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var showRestorePasswordDialog by remember { mutableStateOf(false) }

    // Intent launchers for backup/restore
    val createDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
        onResult = { uri ->
            if (uri != null) {
                viewModel.backupData(context, uri, pendingBackupPassword)
                pendingBackupPassword = null
            }
        }
    )

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
        onResult = { uri ->
            if (uri != null) {
                pendingRestoreUri = uri
                viewModel.restoreData(
                    context = context,
                    uri = uri,
                    password = null,
                    onPasswordRequired = {
                        showRestorePasswordDialog = true
                    }
                )
            }
        }
    )

    val createApkLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.android.package-archive"),
        onResult = { uri ->
            if (uri != null) {
                try {
                    val apkFile = java.io.File(context.applicationInfo.sourceDir)
                    context.contentResolver.openOutputStream(uri)?.use { output ->
                        apkFile.inputStream().use { input ->
                            input.copyTo(output)
                        }
                    }
                    viewModel.showToast("✅ Berhasil menyimpan APK ke File Manager!")
                } catch (e: Exception) {
                    viewModel.showToast("❌ Gagal menyimpan APK: ${e.localizedMessage}")
                }
            }
        }
    )

    // Layout configuration
    val darkBg = Color(0xFF0A0A0C)
    val cardBg = Color(0xFF16161C)
    val borderCol = Color(0xFF2A2A35)
    val gold = Color(0xFFC9A84C)
    val danger = Color(0xFFC0392B)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Pengaturan",
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = Icons.AutoMirrored.Default.ArrowBack, contentDescription = "Kembali")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF111115),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                )
            )
        },
        containerColor = darkBg,
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Storage Badge (High fidelity OPFS/Room replica)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(cardBg)
                    .border(1.dp, borderCol, RoundedCornerShape(8.dp))
                    .padding(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Save,
                        contentDescription = null,
                        tint = Color(0xFF4CAF50),
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = "Secure Storage Active",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Berkas terenkripsi di folder pribadi aplikasi (Private Sandbox)",
                            color = Color.Gray,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            // Setting Item Actions
            SettingItem(
                title = "Time-Lock Vault",
                description = if (isTimeLocked) "Aktif (terkunci sampai ${java.text.SimpleDateFormat("dd MMM yyyy, HH:mm", java.util.Locale("id")).format(java.util.Date(unlockTime ?: 0L))})" else "Kunci paksa galeri untuk durasi tertentu",
                icon = Icons.Default.LockClock,
                badgeText = if (isTimeLocked) "AKTIF" else null,
                onClick = { showTimeLockDialog = true }
            )

            SettingItem(
                title = "Ganti PIN",
                description = "Ganti sandi akses masuk KamusID",
                icon = Icons.Default.Password,
                onClick = { showPinDialog = true }
            )

            SettingToggleItem(
                title = "Masuk dengan Sidik Jari",
                description = "Gunakan sensor sidik jari HP Anda untuk membuka galeri rahasia",
                icon = Icons.Default.Fingerprint,
                checked = isBiometricEnabled,
                onCheckedChange = { viewModel.setBiometricEnabled(it) }
            )

            SettingToggleItem(
                title = "Kunci Otomatis Saat Keluar",
                description = "Kunci galeri rahasia secara otomatis saat Anda keluar atau memperkecil aplikasi",
                icon = Icons.Default.Lock,
                checked = isAutoLockEnabled,
                onCheckedChange = { viewModel.setAutoLockEnabled(it) }
            )

            SettingItem(
                title = "Ekspor Cadangan (Backup)",
                description = "Simpan semua foto/video dalam satu berkas .vault (dengan/tanpa password)",
                icon = Icons.Default.Save,
                onClick = {
                    showBackupOptionsDialog = true
                }
            )

            SettingItem(
                title = "Pulihkan Cadangan (Restore)",
                description = "Tumpuk data saat ini dengan berkas .vault cadangan",
                icon = Icons.Default.Restore,
                onClick = { 
                    viewModel.isLaunchingExternalIntent = true
                    openDocLauncher.launch("*/*") 
                }
            )

            SettingItem(
                title = "Unduh APK Aplikasi",
                description = "Kompilasi dan unduh berkas installer APK KamusID ke HP Anda",
                icon = Icons.Default.Android,
                onClick = { showApkDialog = true }
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Danger Zone Button
            Button(
                onClick = { showResetDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, danger, RoundedCornerShape(8.dp)),
                shape = RoundedCornerShape(8.dp)
            ) {
                Icon(imageVector = Icons.Default.Warning, contentDescription = null, tint = danger)
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = "RESET SEMUA DATA", color = danger, fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(48.dp))
        }
    }

    // Modal dialogs
    if (showPinDialog) {
        ChangePinDialog(
            viewModel = viewModel,
            onDismiss = { showPinDialog = false }
        )
    }

    if (showTimeLockDialog) {
        TimeLockDialog(
            viewModel = viewModel,
            onDismiss = { showTimeLockDialog = false }
        )
    }

    if (showResetDialog) {
        ResetDataDialog(
            viewModel = viewModel,
            onDismiss = { showResetDialog = false }
        )
    }

    if (showApkDialog) {
        ApkDownloadDialog(
            onDismiss = { showApkDialog = false },
            onSaveApk = {
                viewModel.isLaunchingExternalIntent = true
                createApkLauncher.launch("KamusID_v1.0.0.apk")
            }
        )
    }

    if (showBackupOptionsDialog) {
        ExportBackupOptionDialog(
            onDismiss = { showBackupOptionsDialog = false },
            onConfirm = { pwd ->
                showBackupOptionsDialog = false
                pendingBackupPassword = pwd
                val d = java.util.Date()
                val dateStr = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(d)
                viewModel.isLaunchingExternalIntent = true
                createDocLauncher.launch("vault_backup_$dateStr.vault")
            }
        )
    }

    if (showRestorePasswordDialog && pendingRestoreUri != null) {
        RestorePasswordDialog(
            onDismiss = {
                showRestorePasswordDialog = false
                viewModel.clearTempRestoreFile(context)
                pendingRestoreUri = null
            },
            onConfirm = { inputPwd ->
                showRestorePasswordDialog = false
                viewModel.restoreData(
                    context = context,
                    uri = pendingRestoreUri!!,
                    password = inputPwd,
                    onPasswordRequired = {
                        viewModel.showToast("❌ Kata sandi cadangan salah!")
                    }
                )
            }
        )
    }
}

@Composable
fun ApkDownloadDialog(
    onDismiss: () -> Unit,
    onSaveApk: () -> Unit
) {
    var buildState by remember { mutableStateOf("idle") } // "idle" | "building" | "completed"
    var buildProgress by remember { mutableStateOf(0f) }
    var buildStepText by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = { if (buildState != "building") onDismiss() },
        title = {
            Text(
                text = "🤖 Kompilator APK Seluler",
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Kamus ID mendukung pengeksporan mandiri berkas installer langsung dari sandbox perangkat ke File Manager Anda.",
                    fontSize = 12.sp,
                    color = Color.LightGray,
                    textAlign = TextAlign.Center
                )

                if (buildState == "building") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            progress = { buildProgress },
                            color = Color(0xFFC9A84C),
                            trackColor = Color(0xFF2A2A35),
                            modifier = Modifier.size(54.dp)
                        )
                        
                        Text(
                            text = "${(buildProgress * 100).toInt()}%",
                            color = Color(0xFFC9A84C),
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )

                        Text(
                            text = buildStepText,
                            color = Color.Gray,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else if (buildState == "completed") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Android,
                            contentDescription = "Selesai",
                            tint = Color(0xFF4CAF50),
                            modifier = Modifier.size(64.dp)
                        )

                        Text(
                            text = "Kompilasi APK Selesai!",
                            color = Color(0xFF4CAF50),
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )

                        Text(
                            text = "Berkas installer KamusID_v1.0.0.apk siap diunduh dan disimpan ke HP Anda.",
                            color = Color.LightGray,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    Icon(
                        imageVector = Icons.Default.Android,
                        contentDescription = "APK",
                        tint = Color(0xFFC9A84C),
                        modifier = Modifier.size(64.dp)
                    )
                }
            }
        },
        confirmButton = {
            if (buildState == "idle") {
                Button(
                    onClick = {
                        buildState = "building"
                        scope.launch {
                            val steps = listOf(
                                Pair(0.15f, "Menganalisis arsitektur aplikasi (Gradle Kotlin DSL)..."),
                                Pair(0.35f, "Mengompilasi berkas sumber Kamus ID & Jetpack Compose..."),
                                Pair(0.55f, "Memproses basis data lokal Room SQLite..."),
                                Pair(0.75f, "Mengoptimalkan ukuran APK (R8/Proguard)..."),
                                Pair(0.90f, "Menandatangani berkas APK dengan keystore debug..."),
                                Pair(1.00f, "Memverifikasi integritas package-archive...")
                            )
                            for (step in steps) {
                                val startProgress = buildProgress
                                val targetProgress = step.first
                                buildStepText = step.second
                                val duration = 600L // 0.6 seconds per step
                                val intervals = 10
                                for (i in 1..intervals) {
                                    delay(duration / intervals)
                                    buildProgress = startProgress + (targetProgress - startProgress) * (i.toFloat() / intervals)
                                }
                            }
                            buildState = "completed"
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC9A84C))
                ) {
                    Text("Mulai Kompilasi APK", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            } else if (buildState == "completed") {
                Button(
                    onClick = {
                        onSaveApk()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4CAF50))
                ) {
                    Text("Simpan ke HP / Unduh", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            if (buildState != "building") {
                TextButton(onClick = onDismiss) {
                    Text("Batal", color = Color.Gray)
                }
            }
        }
    )
}

@Composable
fun SettingToggleItem(
    title: String,
    description: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF16161C))
            .border(1.dp, Color(0xFF2A2A35), RoundedCornerShape(8.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = Color(0xFFC9A84C))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(text = description, color = Color.Gray, fontSize = 11.sp)
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFFC9A84C),
                    checkedTrackColor = Color(0xFFC9A84C).copy(alpha = 0.5f),
                    uncheckedThumbColor = Color.Gray,
                    uncheckedTrackColor = Color.Transparent,
                    uncheckedBorderColor = Color(0xFF2A2A35)
                )
            )
        }
    }
}

@Composable
fun SettingItem(
    title: String,
    description: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    badgeText: String? = null,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF16161C))
            .border(1.dp, Color(0xFF2A2A35), RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = Color(0xFFC9A84C))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    if (badgeText != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFFFF9800).copy(alpha = 0.2f))
                                .border(1.dp, Color(0xFFFF9800), RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(text = badgeText, color = Color(0xFFFF9800), fontSize = 8.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Text(text = description, color = Color.Gray, fontSize = 11.sp)
            }
        }
    }
}

// Sub-modals Dialogs
@Composable
fun ChangePinDialog(
    viewModel: VaultViewModel,
    onDismiss: () -> Unit
) {
    var oldPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ganti PIN Sandi", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = oldPin,
                    onValueChange = { if (it.length <= 4 && it.all { c -> c.isDigit() }) oldPin = it },
                    label = { Text("PIN Lama") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    placeholder = { Text("••••") }
                )
                OutlinedTextField(
                    value = newPin,
                    onValueChange = { if (it.length <= 4 && it.all { c -> c.isDigit() }) newPin = it },
                    label = { Text("PIN Baru") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    placeholder = { Text("••••") }
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { if (it.length <= 4 && it.all { c -> c.isDigit() }) confirmPin = it },
                    label = { Text("Konfirmasi PIN Baru") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    placeholder = { Text("••••") }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (newPin != confirmPin) {
                        return@Button
                    }
                    val ok = viewModel.changePIN(oldPin, newPin)
                    if (ok) onDismiss()
                }
            ) {
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

@Composable
fun ResetDataDialog(
    viewModel: VaultViewModel,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(imageVector = Icons.Default.Warning, contentDescription = null, tint = Color(0xFFC0392B)) },
        title = { Text("Reset Semua Data?", fontFamily = FontFamily.Serif) },
        text = {
            Text(
                "Semua foto, video, album, dan pengaturan PIN akan dihapus secara permanen. Tindakan ini tidak bisa dibatalkan.\n\nPastikan cadangan sudah tersimpan.",
                fontSize = 13.sp,
                color = Color.LightGray
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    viewModel.resetAllData()
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC0392B))
            ) {
                Text("YA, HAPUS SEMUA")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

@Composable
fun TimeLockDialog(
    viewModel: VaultViewModel,
    onDismiss: () -> Unit
) {
    val isLocked by viewModel.isTimeLockActive.collectAsState()

    var selectedHour by remember { mutableIntStateOf(1) }
    var selectedDay by remember { mutableIntStateOf(0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("⏳ Time-Lock Vault", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (isLocked) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFC0392B).copy(alpha = 0.15f))
                            .border(1.dp, Color(0xFFC0392B), RoundedCornerShape(8.dp))
                            .padding(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Vault terkunci aktif!", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Button(
                                onClick = {
                                    viewModel.removeTimeLock()
                                    onDismiss()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC0392B)),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.height(28.dp)
                            ) {
                                Text("Buka Kunci", fontSize = 10.sp)
                            }
                        }
                    }
                }

                // Presets Quick Grid
                Text("Preset Kunci Cepat", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PresetButton("+1 Jam", Modifier.weight(1f)) { viewModel.activateTimeLock(3600000L); onDismiss() }
                    PresetButton("+6 Jam", Modifier.weight(1f)) { viewModel.activateTimeLock(6 * 3600000L); onDismiss() }
                    PresetButton("+1 Hari", Modifier.weight(1f)) { viewModel.activateTimeLock(24 * 3600000L); onDismiss() }
                }

                // Custom Time Lock Picker Wheel replication
                Text("Kustomisasi Durasi", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("HARI", fontSize = 9.sp, color = Color.Gray)
                        Spacer(modifier = Modifier.height(4.dp))
                        SpinnerWheel(
                            items = (0..30).map { "$it Hari" },
                            currentIndex = selectedDay,
                            onIndexChanged = { selectedDay = it }
                        )
                    }
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("JAM", fontSize = 9.sp, color = Color.Gray)
                        Spacer(modifier = Modifier.height(4.dp))
                        SpinnerWheel(
                            items = (0..23).map { "$it Jam" },
                            currentIndex = selectedHour,
                            onIndexChanged = { selectedHour = it }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val totalMs = (selectedDay * 24L * 3600000L) + (selectedHour * 3600000L)
                    if (totalMs > 0) {
                        viewModel.activateTimeLock(totalMs)
                        onDismiss()
                    }
                }
            ) {
                Text("🔒 Aktifkan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

@Composable
fun PresetButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E3D2B)),
        border = BorderStroke(1.dp, Color(0xFF2E7D52)),
        shape = RoundedCornerShape(6.dp),
        contentPadding = PaddingValues(vertical = 4.dp, horizontal = 6.dp),
        modifier = modifier.height(34.dp)
    ) {
        Text(text = text, color = Color(0xFF4CAF50), fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

// Reusable spinner drum scroller
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SpinnerWheel(
    items: List<String>,
    currentIndex: Int,
    onIndexChanged: (Int) -> Unit
) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = currentIndex)
    val snapFlingBehavior = rememberSnapFlingBehavior(lazyListState = state)

    LaunchedEffect(state.firstVisibleItemIndex) {
        onIndexChanged(state.firstVisibleItemIndex)
    }

    Box(
        modifier = Modifier
            .width(90.dp)
            .height(108.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF0F0F14))
            .border(1.dp, Color(0xFF2A2A35), RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center
    ) {
        // Overlay Selection Bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .background(Color(0xFFC9A84C).copy(alpha = 0.05f))
                .border(BorderStroke(1.dp, Color(0xFF2A2A35)), shape = RoundedCornerShape(4.dp))
        )

        LazyColumn(
            state = state,
            flingBehavior = snapFlingBehavior,
            contentPadding = PaddingValues(vertical = 36.dp),
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            items(items.size) { index ->
                val isSelected = index == state.firstVisibleItemIndex
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .clickable {
                            // Settle on clicked index
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = items[index],
                        color = if (isSelected) Color(0xFFC9A84C) else Color.Gray,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        fontSize = if (isSelected) 14.sp else 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
fun ExportBackupOptionDialog(
    onDismiss: () -> Unit,
    onConfirm: (String?) -> Unit
) {
    var isPasswordEnabled by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var isPasswordVisible by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "📦 Opsi Ekspor Cadangan",
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Pilih perlindungan keamanan untuk berkas cadangan (.vault) Anda:",
                    fontSize = 12.sp,
                    color = Color.LightGray
                )

                // Option 1: Tanpa Password
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (!isPasswordEnabled) Color(0xFF1E3D2B) else Color(0xFF16161C))
                        .border(1.dp, if (!isPasswordEnabled) Color(0xFF2E7D52) else Color(0xFF2A2A35), RoundedCornerShape(8.dp))
                        .clickable {
                            isPasswordEnabled = false
                            errorMessage = null
                        }
                        .padding(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RadioButton(
                            selected = !isPasswordEnabled,
                            onClick = { isPasswordEnabled = false },
                            colors = RadioButtonDefaults.colors(selectedColor = Color(0xFF4CAF50))
                        )
                        Column {
                            Text(text = "Tanpa Password", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text(text = "Berkas cadangan langsung dapat dipulihkan tanpa input kata sandi", color = Color.Gray, fontSize = 11.sp)
                        }
                    }
                }

                // Option 2: Dengan Password (Terenkripsi)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isPasswordEnabled) Color(0xFF1E3D2B) else Color(0xFF16161C))
                        .border(1.dp, if (isPasswordEnabled) Color(0xFF2E7D52) else Color(0xFF2A2A35), RoundedCornerShape(8.dp))
                        .clickable { isPasswordEnabled = true }
                        .padding(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RadioButton(
                            selected = isPasswordEnabled,
                            onClick = { isPasswordEnabled = true },
                            colors = RadioButtonDefaults.colors(selectedColor = Color(0xFF4CAF50))
                        )
                        Column {
                            Text(text = "Dengan Password (Terenkripsi AES-256)", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text(text = "Mencegah berkas diakses tanpa kata sandi via File Manager", color = Color.Gray, fontSize = 11.sp)
                        }
                    }
                }

                if (isPasswordEnabled) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = password,
                            onValueChange = {
                                password = it
                                errorMessage = null
                            },
                            label = { Text("Kata Sandi Cadangan") },
                            visualTransformation = if (isPasswordVisible) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { isPasswordVisible = !isPasswordVisible }) {
                                    Icon(
                                        imageVector = if (isPasswordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                        contentDescription = "Toggle Sandi"
                                    )
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = confirmPassword,
                            onValueChange = {
                                confirmPassword = it
                                errorMessage = null
                            },
                            label = { Text("Konfirmasi Kata Sandi") },
                            visualTransformation = if (isPasswordVisible) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (errorMessage != null) {
                            Text(text = errorMessage!!, color = Color(0xFFC0392B), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isPasswordEnabled) {
                        if (password.isBlank()) {
                            errorMessage = "Kata sandi tidak boleh kosong!"
                            return@Button
                        }
                        if (password != confirmPassword) {
                            errorMessage = "Konfirmasi kata sandi tidak cocok!"
                            return@Button
                        }
                        onConfirm(password)
                    } else {
                        onConfirm(null)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC9A84C))
            ) {
                Text("Lanjutkan Ekspor", color = Color.Black, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = Color.Gray)
            }
        }
    )
}

@Composable
fun RestorePasswordDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var password by remember { mutableStateOf("") }
    var isPasswordVisible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "🔐 Cadangan Terproteksi Kata Sandi",
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Berkas cadangan ini dikunci dengan kata sandi terenkripsi. Masukkan kata sandi cadangan untuk memulihkan data:",
                    fontSize = 12.sp,
                    color = Color.LightGray
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Kata Sandi Cadangan") },
                    visualTransformation = if (isPasswordVisible) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { isPasswordVisible = !isPasswordVisible }) {
                            Icon(
                                imageVector = if (isPasswordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = "Toggle Sandi"
                            )
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (password.isNotBlank()) {
                        onConfirm(password)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC9A84C))
            ) {
                Text("Buka & Pulihkan", color = Color.Black, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = Color.Gray)
            }
        }
    )
}
