package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.viewmodel.VaultViewModel

@Composable
fun TimeLockOverlay(
    viewModel: VaultViewModel,
    modifier: Modifier = Modifier
) {
    val tlDays by viewModel.tlDays.collectAsState()
    val tlHours by viewModel.tlHours.collectAsState()
    val tlMins by viewModel.tlMins.collectAsState()
    val tlSecs by viewModel.tlSecs.collectAsState()
    val tlProgressPercent by viewModel.tlProgressPercent.collectAsState()
    val tlUnlockTime by viewModel.timeLockUnlockTime.collectAsState()

    val darkBg = Color(0xFF0A0A0C)
    val kamusGreen = Color(0xFF1A6B3C)
    val kamusDarkGreen = Color(0xFF155C33)
    val cardBg = Color(0xFF16161C)
    val borderCol = Color(0xFF2A2A35)
    val textColor = Color(0xFFE8E4DC)
    val mutedColor = Color(0xFF6B6872)

    val unlockDateStr = remember(tlUnlockTime) {
        if (tlUnlockTime != null) {
            val d = java.util.Date(tlUnlockTime!!)
            java.text.SimpleDateFormat("EEEE, dd MMMM yyyy, HH:mm:ss", java.util.Locale("id", "ID")).format(d)
        } else {
            "—"
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(darkBg)
    ) {
        // App Bar Identik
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
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = "Kamus ID",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Serif
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "Indonesia · Inggris",
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Light
            )
        }

        // Search Bar Palsu (Disabled)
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
                    .background(Color.White.copy(alpha = 0.6f))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = Color.Gray,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Pencarian tidak tersedia...",
                    color = Color.Gray,
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        // Body Tengah: Konten Time-Lock
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(20.dp),
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Card Kamus Palsu: terkunci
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
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text(
                            text = "terkunci",
                            color = textColor,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Serif
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "• ter·kun·ci •",
                            color = kamusGreen,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "adjective",
                        color = mutedColor,
                        fontSize = 12.sp,
                        fontStyle = FontStyle.Italic
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Dalam keadaan dikunci; tidak dapat dibuka sampai waktu yang ditentukan tiba.",
                        color = textColor,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "\"Pintu itu masih terkunci — bersabar menunggu waktunya.\"",
                        color = mutedColor,
                        fontSize = 12.sp,
                        fontStyle = FontStyle.Italic
                    )
                }
            }

            // Divider Line
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f).height(1.dp).background(borderCol))
                Text(
                    text = "HITUNG MUNDUR",
                    color = mutedColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.5.sp,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                Box(modifier = Modifier.weight(1f).height(1.dp).background(borderCol))
            }

            // Countdown Grid 2x2
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CountdownUnit(tlDays, "Hari", Modifier.weight(1f))
                CountdownUnit(tlHours, "Jam", Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CountdownUnit(tlMins, "Menit", Modifier.weight(1f))
                CountdownUnit(tlSecs, "Detik", Modifier.weight(1f))
            }

            // Unlock Date Info
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(cardBg)
                    .border(1.dp, Color(0xFF1A3D2B), RoundedCornerShape(10.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "VAULT BISA DIBUKA PADA",
                        color = mutedColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp
                    )
                    Text(
                        text = "🛡️ Anti-Tamper Aktif",
                        color = Color(0xFF4CAF50),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = unlockDateStr,
                    color = Color(0xFF4CAF50),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(4.dp))
                // Progress Bar
                LinearProgressIndicator(
                    progress = { tlProgressPercent },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = kamusGreen,
                    trackColor = borderCol
                )
            }

            // Bottom Hint
            Text(
                text = "Kamus ID — menjaga privasi Anda\nPerubahan waktu/tanggal di pengaturan HP tidak dapat mempercepat countdown.",
                color = mutedColor,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                lineHeight = 16.sp,
                modifier = Modifier.padding(bottom = 16.dp)
            )
        }
    }
}

@Composable
fun CountdownUnit(
    number: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color(0xFF16161C)),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Color(0xFF2A2A35))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = number,
                color = Color(0xFF1A6B3C),
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Serif
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label.uppercase(),
                color = Color(0xFF6B6872),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
        }
    }
}
