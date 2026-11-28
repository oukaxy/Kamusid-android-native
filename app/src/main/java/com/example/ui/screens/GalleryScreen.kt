package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import java.io.File
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.ui.graphics.graphicsLayer
import coil.compose.AsyncImage
import coil.request.ImageRequest
import android.graphics.Bitmap
import androidx.compose.ui.platform.LocalContext
import com.example.data.model.Album
import com.example.data.model.VaultMedia
import com.example.ui.viewmodel.VaultViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun GalleryScreen(
    viewModel: VaultViewModel,
    onOpenSettings: () -> Unit,
    onOpenLightbox: (Int, List<VaultMedia>) -> Unit,
    gridState: LazyGridState = rememberLazyGridState(),
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()

    // ViewModel Flows
    val albumsList by viewModel.albums.collectAsState()
    val mediaList by viewModel.filteredMedia.collectAsState()
    val rawMediaList by viewModel.rawMedia.collectAsState()
    val stats by viewModel.statsRow.collectAsState()
    val curFilter by viewModel.curFilter.collectAsState()
    val curSort by viewModel.curSort.collectAsState()
    val curAlbumId by viewModel.curAlbumId.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()

    val isMultiSelect by viewModel.isMultiSelectMode.collectAsState()
    val selectedIds by viewModel.selectedIds.collectAsState()

    val gridColumns by viewModel.gridColumns.collectAsState()

    // Track changes to reset scroll only when user changes albums, search, filter or sort
    var lastAlbumId by remember { mutableStateOf(curAlbumId) }
    var lastFilter by remember { mutableStateOf(curFilter) }
    var lastSort by remember { mutableStateOf(curSort) }
    var lastSearchQuery by remember { mutableStateOf(searchQuery) }

    LaunchedEffect(curAlbumId, curFilter, curSort, searchQuery) {
        if (lastAlbumId != curAlbumId || lastFilter != curFilter || lastSort != curSort || lastSearchQuery != searchQuery) {
            lastAlbumId = curAlbumId
            lastFilter = curFilter
            lastSort = curSort
            lastSearchQuery = searchQuery
            if (gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0) {
                gridState.scrollToItem(0)
            }
        }
    }

    // Dialog trigger states
    var showCreateAlbumDialog by remember { mutableStateOf(false) }
    var showRenameAlbumDialog by remember { mutableStateOf(null as Album?) }
    var showDeleteAlbumDialog by remember { mutableStateOf(null as Album?) }
    var showMoveSheet by remember { mutableStateOf(false) }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }
    var showBulkSaveDialog by remember { mutableStateOf(false) }

    // System Photo Picker launcher
    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                viewModel.addMediaFromUris(uris, curAlbumId)
            }
        }
    )

    // Palette Definition
    val darkBg = Color(0xFF0A0A0C)
    val cardBg = Color(0xFF16161C)
    val borderCol = Color(0xFF2A2A35)
    val gold = Color(0xFFC9A84C)

    val currentAlbum = remember(curAlbumId, albumsList) {
        albumsList.find { it.id == curAlbumId }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(darkBg)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. App Bar Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF111115))
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = gold,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "KamusID",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Serif
                    )
                    Text(
                        text = "PRIVATE VAULT GALLERY",
                        color = gold,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Light,
                        letterSpacing = 1.2.sp
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                // Actions
                IconButton(onClick = { 
                    viewModel.isLaunchingExternalIntent = true
                    pickerLauncher.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) 
                }) {
                    Icon(imageVector = Icons.Default.Add, contentDescription = "Upload", tint = gold)
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(imageVector = Icons.Default.Settings, contentDescription = "Settings", tint = Color.Gray)
                }
                IconButton(onClick = { viewModel.lockApp() }) {
                    Icon(imageVector = Icons.Default.Lock, contentDescription = "Lock", tint = Color.Gray)
                }
            }

            // 2. Stats Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(cardBg)
                    .border(1.dp, borderCol, RoundedCornerShape(0.dp))
            ) {
                StatItem("Media", stats.mediaCount.toString(), modifier = Modifier.weight(1f))
                StatItem("Album", stats.albumCount.toString(), modifier = Modifier.weight(1f))
                StatItem("Favorit", stats.favCount.toString(), modifier = Modifier.weight(1f))
                StatItem("Ukuran", stats.sizeString, modifier = Modifier.weight(1f))
            }

            // 3. Breadcrumb
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(darkBg)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.clickable { viewModel.enterAlbum(null) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(imageVector = Icons.Default.Home, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = "VAULT", color = Color.Gray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }

                if (currentAlbum != null) {
                    Text(text = "›", color = borderCol, fontSize = 14.sp)
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(imageVector = Icons.Default.Folder, contentDescription = null, tint = gold, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = currentAlbum.name.uppercase(),
                            color = gold,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Search Bar
            TextField(
                value = searchQuery,
                onValueChange = { viewModel.setSearchQuery(it) },
                placeholder = { Text("Cari berkas rahasia...", fontSize = 12.sp) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Cari",
                        tint = if (searchQuery.isNotEmpty()) gold else Color.Gray,
                        modifier = Modifier.size(16.dp)
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { viewModel.setSearchQuery("") },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Hapus",
                                tint = Color.Gray,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                },
                singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = cardBg,
                    unfocusedContainerColor = cardBg,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedPlaceholderColor = Color.Gray,
                    unfocusedPlaceholderColor = Color.Gray,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = gold
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .height(48.dp)
                    .border(1.dp, borderCol, RoundedCornerShape(20.dp))
            )

            // 4. Filters & Controls Row (Horizontal Scroll for no cutoff)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Scrollable filters
                androidx.compose.foundation.lazy.LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    item { FilterTab("Semua", curFilter == "all") { viewModel.setFilter("all") } }
                    item { FilterTab("⭐ Favorit", curFilter == "fav") { viewModel.setFilter("fav") } }
                    item { FilterTab("Foto", curFilter == "photo") { viewModel.setFilter("photo") } }
                    item { FilterTab("Video", curFilter == "video") { viewModel.setFilter("video") } }
                    item { FilterTab("GIF", curFilter == "gif") { viewModel.setFilter("gif") } }
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Column adjust button
                Surface(
                    onClick = { viewModel.cycleGridColumns() },
                    shape = RoundedCornerShape(8.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, borderCol),
                    modifier = Modifier.height(32.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = when (gridColumns) {
                                2 -> Icons.Default.ViewModule
                                3 -> Icons.Default.GridView
                                else -> Icons.Default.ViewCompact
                            },
                            contentDescription = "Grid Columns",
                            tint = gold,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "${gridColumns}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Sort button
                val sortLabel = when (curSort) {
                    "newest" -> "Terbaru"
                    "oldest" -> "Terlama"
                    "largest" -> "Ukuran"
                    "name" -> "A–Z"
                    else -> "Urut"
                }

                Surface(
                    onClick = {
                        val nextSort = when (curSort) {
                            "newest" -> "oldest"
                            "oldest" -> "largest"
                            "largest" -> "name"
                            else -> "newest"
                        }
                        viewModel.setSort(nextSort)
                    },
                    shape = RoundedCornerShape(8.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, borderCol),
                    modifier = Modifier.height(32.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(imageVector = Icons.Default.Sort, contentDescription = "Sort", tint = gold, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = sortLabel, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            // 5. Scroll Grid Content
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(gridColumns),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                // If on Home and not filtering files specifically, show Albums list at the top
                if (curAlbumId == null && curFilter == "all") {
                    item(span = { GridItemSpan(gridColumns) }) {
                        SectionHeader("ALBUMS (${albumsList.size})")
                    }

                    // Render Album cards
                    items(albumsList, key = { it.id }) { alb ->
                        val firstMedia = remember(alb.id, rawMediaList) {
                            rawMediaList.filter { it.albumId == alb.id }
                                .minByOrNull { it.timestamp }
                        }
                        AlbumCard(
                            album = alb,
                            firstMedia = firstMedia,
                            viewModel = viewModel,
                            onClick = { viewModel.enterAlbum(alb.id) },
                            onRename = { showRenameAlbumDialog = alb },
                            onDelete = { showDeleteAlbumDialog = alb }
                        )
                    }

                    // "+" Album card
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .background(cardBg)
                                .border(1.5.dp, borderCol, RoundedCornerShape(8.dp))
                                .clickable { showCreateAlbumDialog = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(imageVector = Icons.Default.CreateNewFolder, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(text = "ALBUM BARU", color = Color.Gray, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    item(span = { GridItemSpan(gridColumns) }) {
                        SectionHeader("TANPA ALBUM (${mediaList.size})")
                    }
                }

                // Render Media items
                if (mediaList.isEmpty()) {
                    item(span = { GridItemSpan(gridColumns) }) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    tint = Color.Gray.copy(alpha = 0.5f),
                                    modifier = Modifier.size(48.dp)
                                )
                                Text(
                                    text = if (searchQuery.isNotBlank()) {
                                        "Tidak ada hasil pencarian untuk\n\"$searchQuery\"."
                                    } else {
                                        "Vault masih kosong.\nKetuk tombol + di atas untuk menyimpan foto & video rahasiamu."
                                    },
                                    color = Color.Gray,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center,
                                    lineHeight = 18.sp
                                )
                                if (searchQuery.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = { viewModel.setSearchQuery("") },
                                        border = BorderStroke(1.dp, gold.copy(alpha = 0.5f)),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = gold),
                                        shape = RoundedCornerShape(16.dp),
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                        modifier = Modifier.height(32.dp)
                                    ) {
                                        Text("Hapus Pencarian", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    items(
                        count = mediaList.size,
                        key = { index -> mediaList[index].id },
                        contentType = { "media" }
                    ) { index ->
                        val media = mediaList[index]
                        val isSelected = selectedIds.contains(media.id)

                        MediaThumbnailCard(
                            media = media,
                            isSelected = isSelected,
                            isSelectMode = isMultiSelect,
                            viewModel = viewModel,
                            onClick = {
                                if (isMultiSelect) {
                                    viewModel.toggleSelectId(media.id)
                                } else {
                                    onOpenLightbox(index, mediaList)
                                }
                            },
                            onLongClick = {
                                viewModel.toggleSelectId(media.id)
                            }
                        )
                    }
                }
            }
        }

        // 6. Floating Bottom Multi-Select Bar
        if (isMultiSelect) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter),
                shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                color = Color(0xFF14141A),
                border = BorderStroke(1.dp, gold.copy(alpha = 0.5f)),
                shadowElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${selectedIds.size} dipilih",
                        color = gold,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.weight(1f))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Select All
                        FilledTonalButton(
                            onClick = { viewModel.selectAllVisible(mediaList.map { it.id }) },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = Color(0xFF22222C),
                                contentColor = Color.White
                            ),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Text(text = "Semua", fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }

                        // Move
                        FilledTonalButton(
                            onClick = { showMoveSheet = true },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = Color(0xFF22222C),
                                contentColor = gold
                            ),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(imageVector = Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(13.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = "Pindah", fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }

                        // Save to Gallery
                        FilledTonalButton(
                            onClick = { showBulkSaveDialog = true },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = Color(0xFF0C2738),
                                contentColor = Color(0xFF38BDF8)
                            ),
                            border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.4f)),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(imageVector = Icons.Default.Download, contentDescription = null, modifier = Modifier.size(13.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = "Simpan", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }

                        // Delete
                        FilledTonalButton(
                            onClick = { showBulkDeleteConfirm = true },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = Color(0xFF381414),
                                contentColor = Color(0xFFFF6B6B)
                            ),
                            border = BorderStroke(1.dp, Color(0xFFFF6B6B).copy(alpha = 0.4f)),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(imageVector = Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(13.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = "Hapus", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }

                        // Cancel Close
                        IconButton(
                            onClick = { viewModel.cancelMultiSelect() },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(imageVector = Icons.Default.Close, contentDescription = "Batal", tint = Color.Gray, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // 7. Popups & Sheets
        if (showCreateAlbumDialog) {
            var nameInput by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showCreateAlbumDialog = false },
                title = { Text("Album Baru") },
                text = {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        placeholder = { Text("Nama album...") },
                        maxLines = 1
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (nameInput.isNotBlank()) {
                                viewModel.createAlbum(nameInput.trim())
                                showCreateAlbumDialog = false
                            }
                        }
                    ) {
                        Text("Buat")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showCreateAlbumDialog = false }) {
                        Text("Batal")
                    }
                }
            )
        }

        if (showRenameAlbumDialog != null) {
            val alb = showRenameAlbumDialog!!
            var nameInput by remember { mutableStateOf(alb.name) }
            AlertDialog(
                onDismissRequest = { showRenameAlbumDialog = null },
                title = { Text("Ganti Nama Album") },
                text = {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        maxLines = 1
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (nameInput.isNotBlank()) {
                                viewModel.renameAlbum(alb.id, nameInput.trim())
                                showRenameAlbumDialog = null
                            }
                        }
                    ) {
                        Text("Simpan")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showRenameAlbumDialog = null }) {
                        Text("Batal")
                    }
                }
            )
        }

        if (showDeleteAlbumDialog != null) {
            val alb = showDeleteAlbumDialog!!
            AlertDialog(
                onDismissRequest = { showDeleteAlbumDialog = null },
                title = { Text("Hapus Album?") },
                text = { Text("Menghapus album \"${alb.name}\" tidak akan menghapus berkas di dalamnya. Berkas akan dilepas ke bagian Tanpa Album.") },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.deleteAlbum(alb.id)
                            showDeleteAlbumDialog = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC0392B))
                    ) {
                        Text("Hapus")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteAlbumDialog = null }) {
                        Text("Batal")
                    }
                }
            )
        }

        if (showBulkDeleteConfirm) {
            AlertDialog(
                onDismissRequest = { showBulkDeleteConfirm = false },
                title = { Text("Hapus File Terpilih?", fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontWeight = FontWeight.Bold) },
                text = { Text("Apakah Anda yakin ingin menghapus semua berkas yang dipilih secara permanen?") },
                confirmButton = {
                    Button(
                        onClick = {
                            showBulkDeleteConfirm = false
                            viewModel.bulkDeleteSelected()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC0392B))
                    ) {
                        Text("Hapus", color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showBulkDeleteConfirm = false }) {
                        Text("Batal", color = Color.Gray)
                    }
                }
            )
        }

        if (showBulkSaveDialog) {
            AlertDialog(
                onDismissRequest = { showBulkSaveDialog = false },
                title = { Text("Simpan ke Galeri HP", fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Pilih tindakan untuk ${selectedIds.size} berkas yang dipilih:")
                        Text(
                            text = "• Salin ke Galeri: Berkas diekspor ke galeri publik perangkat dan tetap tersimpan di dalam Vault.\n• Pulihkan ke Galeri: Berkas diekspor ke galeri publik perangkat dan dihapus dari Vault.",
                            fontSize = 12.sp,
                            color = Color.LightGray
                        )
                    }
                },
                confirmButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                showBulkSaveDialog = false
                                viewModel.bulkExportSelected(deleteFromVault = false)
                            }
                        ) {
                            Text("Salin")
                        }
                        Button(
                            onClick = {
                                showBulkSaveDialog = false
                                viewModel.bulkExportSelected(deleteFromVault = true)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = gold)
                        ) {
                            Text("Pulihkan", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showBulkSaveDialog = false }) {
                        Text("Batal", color = Color.Gray)
                    }
                }
            )
        }

        if (showMoveSheet) {
            Dialog(onDismissRequest = { showMoveSheet = false }) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    colors = CardDefaults.cardColors(containerColor = cardBg),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Pindah ke Album",
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            fontSize = 16.sp
                        )

                        // Option "Tanpa Album"
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(darkBg, RoundedCornerShape(8.dp))
                                .border(1.dp, borderCol, RoundedCornerShape(8.dp))
                                .clickable {
                                    viewModel.bulkMoveSelected(null)
                                    showMoveSheet = false
                                }
                                .padding(12.dp)
                        ) {
                            Text(text = "Tanpa Album", color = Color.White, fontSize = 12.sp)
                        }

                        albumsList.forEach { a ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(darkBg, RoundedCornerShape(8.dp))
                                    .border(1.dp, borderCol, RoundedCornerShape(8.dp))
                                    .clickable {
                                        viewModel.bulkMoveSelected(a.id)
                                        showMoveSheet = false
                                    }
                                    .padding(12.dp)
                            ) {
                                Text(text = a.name, color = Color.White, fontSize = 12.sp)
                            }
                        }

                        TextButton(onClick = { showMoveSheet = false }, modifier = Modifier.align(Alignment.End)) {
                            Text("Tutup", color = Color.Gray)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SectionHeader(text: String) {
    Text(
        text = text,
        color = Color(0xFF6B6872),
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.5.sp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 6.dp, start = 8.dp)
    )
}

@Composable
fun StatItem(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .border(0.5.dp, Color(0xFF2A2A35))
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = value, color = Color(0xFFC9A84C), fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif)
        Text(text = label.uppercase(), color = Color(0xFF6B6872), fontSize = 8.sp, fontWeight = FontWeight.Light, letterSpacing = 1.sp)
    }
}

@Composable
fun FilterTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) Color(0xFFC9A84C).copy(alpha = 0.12f) else Color.Transparent)
            .border(1.dp, if (selected) Color(0xFFC9A84C) else Color(0xFF2A2A35), RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = if (selected) Color(0xFFC9A84C) else Color(0xFF6B6872),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun AlbumCard(
    album: Album,
    firstMedia: VaultMedia?,
    viewModel: VaultViewModel,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var expandedMenu by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF16161C))
            .border(1.dp, Color(0xFF2A2A35), RoundedCornerShape(8.dp))
            .clickable { onClick() }
    ) {
        if (firstMedia != null) {
            val context = LocalContext.current
            val model = remember(firstMedia.id, firstMedia.hasThumbnail) {
                val thumbFile = viewModel.repository.getThumbnailFile(firstMedia.id)
                val mainFile = viewModel.repository.getMediaFile(firstMedia.id)
                ImageRequest.Builder(context)
                    .data(if (firstMedia.hasThumbnail) thumbFile else mainFile)
                    .crossfade(true)
                    .size(250) // Force downscale to 250px square for album list
                    .bitmapConfig(Bitmap.Config.RGB_565) // Optimize memory footprint
                    .memoryCacheKey("album_${album.id}_${firstMedia.id}")
                    .diskCacheKey("album_${album.id}_${firstMedia.id}")
                    .build()
            }

            AsyncImage(
                model = model,
                contentDescription = album.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            // Semi-transparent dark overlay
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.3f))
            )

            // Elegant Folder Icon overlay at the top left
            Box(
                modifier = Modifier
                    .padding(8.dp)
                    .size(24.dp)
                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                    .align(Alignment.TopStart),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = Color(0xFFC9A84C),
                    modifier = Modifier.size(14.dp)
                )
            }
        } else {
            // Icon Folder Large Background Center
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = Color(0xFF2A2A35),
                    modifier = Modifier.size(64.dp)
                )
            }
        }

        // Menu trigger
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp)
        ) {
            IconButton(
                onClick = { expandedMenu = true },
                modifier = Modifier
                    .size(28.dp)
                    .background(if (firstMedia != null) Color.Black.copy(alpha = 0.4f) else Color.Transparent, CircleShape)
            ) {
                Icon(imageVector = Icons.Default.MoreVert, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(16.dp))
            }

            DropdownMenu(expanded = expandedMenu, onDismissRequest = { expandedMenu = false }) {
                DropdownMenuItem(
                    text = { Text("Ganti Nama") },
                    onClick = { expandedMenu = false; onRename() },
                    leadingIcon = { Icon(imageVector = Icons.Default.Edit, contentDescription = null) }
                )
                DropdownMenuItem(
                    text = { Text("Hapus Album", color = Color(0xFFC0392B)) },
                    onClick = { expandedMenu = false; onDelete() },
                    leadingIcon = { Icon(imageVector = Icons.Default.Delete, contentDescription = null, tint = Color(0xFFC0392B)) }
                )
            }
        }

        // Overlay Text Label at the bottom
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                    )
                )
                .align(Alignment.BottomCenter)
                .padding(8.dp)
        ) {
            Column {
                Text(
                    text = album.name,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaThumbnailCard(
    media: VaultMedia,
    isSelected: Boolean,
    isSelectMode: Boolean,
    viewModel: VaultViewModel,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val scale = if (isSelectMode) {
        val animScale by animateFloatAsState(
            targetValue = if (isSelected) 0.88f else 1.0f,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "selected_scale"
        )
        animScale
    } else {
        1.0f
    }

    val cornerRadius = if (isSelectMode) {
        val animCorner by animateDpAsState(
            targetValue = if (isSelected) 12.dp else 0.dp,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "selected_corner"
        )
        animCorner
    } else {
        0.dp
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(cornerRadius))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        // Thumbnail Image
        val context = LocalContext.current
        val model = remember(media.id, media.hasThumbnail) {
            val fileToLoad = if (media.hasThumbnail) {
                viewModel.repository.getThumbnailFile(media.id)
            } else {
                viewModel.repository.getMediaFile(media.id)
            }
            ImageRequest.Builder(context)
                .data(fileToLoad)
                .crossfade(false)
                .size(240) // Optimal downscale for smooth grid
                .bitmapConfig(Bitmap.Config.RGB_565) // Halves memory footprint
                .memoryCacheKey("thumb_${media.id}")
                .diskCacheKey("thumb_${media.id}")
                .build()
        }
        AsyncImage(
            model = model,
            contentDescription = media.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    if (cornerRadius > 0.dp) {
                        clip = true
                        shape = RoundedCornerShape(cornerRadius)
                    }
                }
        )

        // Type Badges (Video / GIF)
        if (media.type == "video") {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(text = "VIDEO", color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                }
            }
        } else if (media.type == "gif") {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .background(Color(0xFF6432C8).copy(alpha = 0.85f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Text(text = "GIF", color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Selection overlay checkmark
        if (isSelectMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (isSelected) Color(0xFFC9A84C).copy(alpha = 0.35f) else Color.Transparent)
            )

            Box(
                modifier = Modifier
                    .padding(6.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) Color(0xFFC9A84C) else Color.Black.copy(alpha = 0.4f))
                    .border(1.5.dp, Color.White, CircleShape)
                    .align(Alignment.TopStart),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(imageVector = Icons.Default.Check, contentDescription = null, tint = Color.Black, modifier = Modifier.size(12.dp))
                }
            }
        }

        // Favorite icon star
        if (media.isFavorite) {
            Icon(
                imageVector = Icons.Default.Star,
                contentDescription = null,
                tint = Color(0xFFC9A84C),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .size(14.dp)
            )
        }
    }
}
