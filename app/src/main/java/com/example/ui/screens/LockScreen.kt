package com.example.ui.screens

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.painterResource
import com.example.R
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.viewmodel.VaultViewModel

@Composable
fun LockScreen(
    viewModel: VaultViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val pinEntry by viewModel.pinEntry.collectAsState()
    val dictWord by viewModel.currentDictionaryWord.collectAsState()
    val isTimeLocked by viewModel.isTimeLockActive.collectAsState()
    val isBiometricEnabled by viewModel.isBiometricEnabled.collectAsState()
    val isPinCreated by viewModel.isPinCreated.collectAsState()
    val lockoutSecs by viewModel.lockoutRemainingSeconds.collectAsState()

    // Colors matching genuine Kamus ID disguise theme
    val darkBg = Color(0xFF0A0A0C)
    val kamusGreen = Color(0xFF1A6B3C)
    val kamusDarkGreen = Color(0xFF155C33)
    val cardBg = Color(0xFF16161C)
    val borderCol = Color(0xFF2A2A35)
    val textColor = Color(0xFFE8E4DC)
    val mutedColor = Color(0xFF8C8996)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(darkBg)
    ) {
        // 1. App Bar (Header Hijau Kamus)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(kamusGreen)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_kamus),
                contentDescription = "Kamus Logo",
                tint = Color.Unspecified,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = "KamusID",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Serif
                )
                Text(
                    text = "Edisi Digital · Indeks Kosakata",
                    color = Color.White.copy(alpha = 0.75f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Normal
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "KBBI V",
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Light
            )
        }

        // 2. Search Bar (Index Search Disguise)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(kamusDarkGreen)
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.White)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Cari",
                    tint = kamusGreen,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (pinEntry.isEmpty()) {
                        Text(
                            text = if (isTimeLocked) "Pencarian dinonaktifkan..." else "Ketik nomor indeks (cth: 0010)...",
                            color = Color.Gray,
                            fontSize = 13.sp
                        )
                    } else {
                        Text(
                            text = "Indeks #$pinEntry",
                            color = Color.Black,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (pinEntry.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Hapus",
                        tint = Color.Gray,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable { viewModel.clearPinEntry() }
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "Suara",
                        tint = Color.Gray,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // 3. Main Content (Dictionary Word Result Card)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            AnimatedContent(
                targetState = dictWord,
                transitionSpec = {
                    fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(180))
                },
                label = "dictWordAnimation"
            ) { word ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = cardBg),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, borderCol)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.Bottom
                            ) {
                                Text(
                                    text = word.word,
                                    color = textColor,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Serif
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = word.syllable,
                                    color = Color(0xFF4CAF50),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF1E2A22))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "Kode #${word.code}",
                                    color = Color(0xFF81C784),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = word.partOfSpeech,
                            color = mutedColor,
                            fontSize = 12.sp,
                            fontStyle = FontStyle.Italic
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = word.definition,
                            color = textColor,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = word.example,
                            color = mutedColor,
                            fontSize = 12.sp,
                            fontStyle = FontStyle.Italic
                        )
                    }
                }
            }

            // Popular Indices Chips
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = null,
                        tint = mutedColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "INDEKS POPULER",
                        color = mutedColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val sampleCodes = listOf(
                        "0010" to "aksara",
                        "0100" to "cakrawala",
                        "1000" to "lentera",
                        "8888" to "samudra"
                    )
                    sampleCodes.forEach { (code, name) ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(cardBg)
                                .border(1.dp, borderCol, RoundedCornerShape(16.dp))
                                .clickable {
                                    viewModel.selectDictionaryCode(code, context)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "$code ($name)",
                                color = Color(0xFFC0BCC8),
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }

        // 4. Custom Numpad (Disguised Index Keypad)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(cardBg)
                .border(1.dp, borderCol, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .padding(horizontal = 24.dp, vertical = 10.dp)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val headerText = when {
                isTimeLocked -> "TIME-LOCK AKTIF"
                lockoutSecs > 0 -> "⛔ Penelusuran dibatasi sementara (${lockoutSecs}s)"
                !isPinCreated -> "🔑 Buat PIN Akses Masuk (4 Angka)"
                else -> "Pencarian Indeks Kosakata Digital"
            }
            Text(
                text = headerText,
                color = if (isTimeLocked || lockoutSecs > 0) Color(0xFFC0392B) else if (!isPinCreated) Color(0xFFC9A84C) else mutedColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                modifier = Modifier.padding(bottom = 10.dp)
            )

            val keys = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf(if (isBiometricEnabled) "FP" else "", "0", "⌫")
            )

            val isDisabled = isTimeLocked || lockoutSecs > 0

            keys.forEach { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    row.forEach { key ->
                        if (key.isEmpty()) {
                            Spacer(modifier = Modifier.size(60.dp))
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(CircleShape)
                                    .background(if (isDisabled) borderCol.copy(alpha = 0.5f) else Color(0xFF1A3D2B))
                                    .border(1.5.dp, if (isDisabled) borderCol else Color(0xFF2E7D52), CircleShape)
                                    .clickable(enabled = !isDisabled) {
                                        if (key == "⌫") {
                                            viewModel.deletePinDigit()
                                        } else if (key == "FP") {
                                            triggerBiometricPrompt(context, viewModel)
                                        } else {
                                            viewModel.inputPinDigit(key, context)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (key == "FP") {
                                    Icon(
                                        imageVector = Icons.Default.Fingerprint,
                                        contentDescription = "Sidik Jari",
                                        tint = if (isDisabled) mutedColor else Color.White,
                                        modifier = Modifier.size(24.dp)
                                    )
                                } else {
                                    Text(
                                        text = key,
                                        color = if (isDisabled) mutedColor else Color.White,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

fun triggerBiometricPrompt(context: Context, viewModel: VaultViewModel) {
    val activity = context as? FragmentActivity ?: return
    val biometricManager = BiometricManager.from(context)
    val canAuthenticate = biometricManager.canAuthenticate(
        BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK
    )
    when (canAuthenticate) {
        BiometricManager.BIOMETRIC_SUCCESS -> {
            val executor = ContextCompat.getMainExecutor(context)
            val biometricPrompt = BiometricPrompt(activity, executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        super.onAuthenticationError(errorCode, errString)
                        // Avoid prompting or confusing the user for standard system cancel actions
                        if (errorCode != BiometricPrompt.ERROR_USER_CANCELED && errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
                            viewModel.showToast("Sensor: $errString")
                        }
                    }

                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        super.onAuthenticationSucceeded(result)
                        viewModel.unlockWithBiometrics()
                        viewModel.showToast("🔓 Akses diberikan via Sidik Jari!")
                    }

                    override fun onAuthenticationFailed() {
                        super.onAuthenticationFailed()
                        viewModel.showToast("Sidik jari tidak dikenali!")
                    }
                })

            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle("Buka Kamus ID")
                .setSubtitle("Gunakan sidik jari Anda untuk mengakses entri pribadi")
                .setNegativeButtonText("Batal")
                .build()

            try {
                biometricPrompt.authenticate(promptInfo)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> {
            viewModel.showToast("Sidik jari belum terdaftar di HP Anda.")
        }
        BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> {
            viewModel.showToast("HP Anda tidak mendukung sensor sidik jari.")
        }
        BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> {
            viewModel.showToast("Sensor sidik jari sedang sibuk atau tidak tersedia.")
        }
        else -> {
            viewModel.showToast("Fitur Sidik Jari belum siap di HP Anda.")
        }
    }
}
