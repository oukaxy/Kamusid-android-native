package com.example.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import android.widget.VideoView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.data.model.VaultMedia
import com.example.ui.viewmodel.VaultViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LightboxScreen(
    viewModel: VaultViewModel,
    initialIndex: Int,
    mediaList: List<VaultMedia>,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = initialIndex, pageCount = { mediaList.size })

    var uiVisible by remember { mutableStateOf(true) }
    var isLandscape by remember { mutableStateOf(false) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    var showSaveToGalleryDialog by remember { mutableStateOf(false) }
    var isVideoFullView by remember { mutableStateOf(false) }

    val activity = context as? Activity

    // Lock orientation to unspecified on leave
    DisposableEffect(Unit) {
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    LaunchedEffect(isLandscape) {
        activity?.requestedOrientation = if (isLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    var isCurrentPageZoomed by remember { mutableStateOf(false) }

    LaunchedEffect(pagerState.currentPage) {
        isCurrentPageZoomed = false
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Main swipable pager for media viewing
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !isCurrentPageZoomed,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val media = mediaList.getOrNull(page)
            if (media != null) {
                LightboxPageItem(
                    media = media,
                    viewModel = viewModel,
                    isPlaying = page == pagerState.currentPage,
                    uiVisible = uiVisible,
                    onToggleUi = { uiVisible = !uiVisible },
                    isVideoFullView = isVideoFullView,
                    onZoomChange = { zoomed ->
                        if (page == pagerState.currentPage) {
                            isCurrentPageZoomed = zoomed
                        }
                    }
                )
            }
        }

        val currentMedia = mediaList.getOrNull(pagerState.currentPage)

        // Overlay top controls
        if (uiVisible && currentMedia != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .align(Alignment.TopCenter),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${pagerState.currentPage + 1} / ${mediaList.size}",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Landscape Rotation Button
                    if (currentMedia.type == "video") {
                        IconButton(
                            onClick = { isLandscape = !isLandscape },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.RotateRight,
                                contentDescription = "Rotate",
                                tint = Color(0xFFC9A84C),
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(
                            onClick = { 
                                isVideoFullView = !isVideoFullView 
                                isLandscape = isVideoFullView
                            },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AspectRatio,
                                contentDescription = "Full View",
                                tint = if (isVideoFullView) Color(0xFFC9A84C) else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Move to Album icon
                    IconButton(
                        onClick = {
                            viewModel.toggleSelectId(currentMedia.id)
                            viewModel.bulkMoveSelected(null) // trigger selection moves
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = "Move",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Export / Save to Public Gallery
                    IconButton(
                        onClick = {
                            showSaveToGalleryDialog = true
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = "Save to Gallery",
                            tint = Color(0xFFC9A84C),
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Delete
                    IconButton(
                        onClick = {
                            showDeleteConfirmation = true
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Delete",
                            tint = Color(0xFFFF6B6B),
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Close
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // Bottom info metadata overlay
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .navigationBarsPadding()
                    .padding(16.dp)
                    .align(Alignment.BottomCenter),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = currentMedia.name,
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = currentMedia.date,
                            color = Color(0xFFC9A84C),
                            fontSize = 11.sp
                        )
                    }

                    // Favorite toggler
                    val favScale by animateFloatAsState(
                        targetValue = if (currentMedia.isFavorite) 1.25f else 1.0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioHighBouncy,
                            stiffness = Spring.StiffnessMedium
                        ),
                        label = "FavScale"
                    )
                    IconButton(onClick = { viewModel.toggleFavorite(currentMedia.id) }) {
                        Icon(
                            imageVector = if (currentMedia.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                            contentDescription = "Favorite",
                            tint = Color(0xFFC9A84C),
                            modifier = Modifier
                                .size(28.dp)
                                .graphicsLayer(
                                    scaleX = favScale,
                                    scaleY = favScale
                                )
                        )
                    }
                }

                // Metadata Info Row
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val sizeString = com.example.ui.viewmodel.formatFileSize(currentMedia.size)
                    MetadataBadge(sizeString)
                    MetadataBadge(currentMedia.type.uppercase())
                }
            }
        }

        if (showSaveToGalleryDialog && currentMedia != null) {
            AlertDialog(
                onDismissRequest = { showSaveToGalleryDialog = false },
                title = { Text("Simpan ke Galeri HP", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Pilih bagaimana Anda ingin menyimpan berkas ini ke galeri publik perangkat:")
                        Text(
                            text = "• Salin: Berkas disimpan ke galeri publik & tetap ada di dalam Vault.\n• Pindahkan/Pulihkan: Berkas dipulihkan ke galeri publik & dihapus dari Vault.",
                            fontSize = 12.sp,
                            color = Color.LightGray
                        )
                    }
                },
                confirmButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                showSaveToGalleryDialog = false
                                viewModel.exportMediaToGallery(currentMedia.id, deleteFromVault = false)
                            }
                        ) {
                            Text("Salin ke Galeri")
                        }
                        Button(
                            onClick = {
                                showSaveToGalleryDialog = false
                                viewModel.exportMediaToGallery(currentMedia.id, deleteFromVault = true)
                                if (mediaList.size <= 1) {
                                    onClose()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC9A84C))
                        ) {
                            Text("Pulihkan", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showSaveToGalleryDialog = false }) {
                        Text("Batal", color = Color.Gray)
                    }
                }
            )
        }

        if (showDeleteConfirmation && currentMedia != null) {
            AlertDialog(
                onDismissRequest = { showDeleteConfirmation = false },
                title = { Text("Hapus File?", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold) },
                text = { Text("Apakah Anda yakin ingin menghapus file ini secara permanen dari galeri rahasia?") },
                confirmButton = {
                    Button(
                        onClick = {
                            showDeleteConfirmation = false
                            viewModel.deleteMedia(currentMedia.id)
                            if (mediaList.size <= 1) {
                                onClose()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC0392B))
                    ) {
                        Text("Hapus", color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteConfirmation = false }) {
                        Text("Batal", color = Color.Gray)
                    }
                }
            )
        }
    }
}

@Composable
fun MetadataBadge(text: String) {
    Box(
        modifier = Modifier
            .background(Color(0xFF16161C), RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(text = text, color = Color.Gray, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun ZoomableImage(
    mediaFile: File,
    onToggleUi: () -> Unit,
    onZoomChange: (Boolean) -> Unit = {}
) {
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    val scaleAnim = remember { Animatable(1f) }
    val offsetXAnim = remember { Animatable(0f) }
    val offsetYAnim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    // Reset when media changes
    LaunchedEffect(mediaFile.absolutePath) {
        scale = 1f
        offset = androidx.compose.ui.geometry.Offset.Zero
        scaleAnim.snapTo(1f)
        offsetXAnim.snapTo(0f)
        offsetYAnim.snapTo(0f)
        onZoomChange(false)
    }

    // Sync non-animated updates with Animatable
    LaunchedEffect(scale) {
        scaleAnim.snapTo(scale)
        onZoomChange(scale > 1.05f)
    }
    LaunchedEffect(offset) {
        offsetXAnim.snapTo(offset.x)
        offsetYAnim.snapTo(offset.y)
    }

    suspend fun animateToTarget(targetScale: Float, targetOffset: androidx.compose.ui.geometry.Offset) {
        kotlinx.coroutines.coroutineScope {
            launch {
                scaleAnim.animateTo(
                    targetValue = targetScale,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                ) {
                    scale = this.value
                }
            }
            launch {
                offsetXAnim.animateTo(
                    targetValue = targetOffset.x,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                ) {
                    offset = offset.copy(x = this.value)
                }
            }
            launch {
                offsetYAnim.animateTo(
                    targetValue = targetOffset.y,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                ) {
                    offset = offset.copy(y = this.value)
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .pointerInput(mediaFile.absolutePath) {
                var lastTapTime = 0L
                var lastTapOffset = androidx.compose.ui.geometry.Offset.Zero

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downTime = System.currentTimeMillis()
                    val downOffset = down.position

                    var isMultiTouch = false
                    var totalPan = androidx.compose.ui.geometry.Offset.Zero
                    var pointerCount = 1

                    do {
                        val event = awaitPointerEvent()
                        pointerCount = event.changes.size

                        if (pointerCount > 1) {
                            isMultiTouch = true
                        }

                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        totalPan += panChange

                        // Only consume pointer events if multi-touch (pinch-to-zoom) or already zoomed in
                        if (isMultiTouch || scale > 1.05f) {
                            if (zoomChange != 1f || panChange != androidx.compose.ui.geometry.Offset.Zero) {
                                val oldScale = scale
                                var newScale = (scale * zoomChange).coerceIn(1f, 5f)

                                val newOffset = if (newScale <= 1.01f) {
                                    newScale = 1f
                                    androidx.compose.ui.geometry.Offset.Zero
                                } else {
                                    val maxOffsetX = (containerSize.width.toFloat() * (newScale - 1f) / 2f).coerceAtLeast(0f)
                                    val maxOffsetY = (containerSize.height.toFloat() * (newScale - 1f) / 2f).coerceAtLeast(0f)

                                    val newX = (offset.x * (newScale / oldScale) + panChange.x).coerceIn(-maxOffsetX, maxOffsetX)
                                    val newY = (offset.y * (newScale / oldScale) + panChange.y).coerceIn(-maxOffsetY, maxOffsetY)
                                    androidx.compose.ui.geometry.Offset(newX, newY)
                                }

                                scale = newScale
                                offset = newOffset

                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    val upTime = System.currentTimeMillis()
                    val moveDistance = totalPan.getDistance()

                    if (!isMultiTouch && moveDistance < 20f && (upTime - downTime) < 300L) {
                        val timeSinceLastTap = downTime - lastTapTime
                        val distFromLastTap = (downOffset - lastTapOffset).getDistance()

                        if (timeSinceLastTap in 40L..350L && distFromLastTap < 120f) {
                            lastTapTime = 0L

                            val targetScale = if (scale > 1.1f) 1f else 2.5f
                            val targetOffset = if (targetScale == 1f) {
                                androidx.compose.ui.geometry.Offset.Zero
                            } else {
                                val centerX = containerSize.width / 2f
                                val centerY = containerSize.height / 2f
                                val dx = centerX - downOffset.x
                                val dy = centerY - downOffset.y
                                val rawX = dx * (targetScale - 1f)
                                val rawY = dy * (targetScale - 1f)

                                val maxOffsetX = (containerSize.width.toFloat() * (targetScale - 1f) / 2f).coerceAtLeast(0f)
                                val maxOffsetY = (containerSize.height.toFloat() * (targetScale - 1f) / 2f).coerceAtLeast(0f)

                                androidx.compose.ui.geometry.Offset(
                                    rawX.coerceIn(-maxOffsetX, maxOffsetX),
                                    rawY.coerceIn(-maxOffsetY, maxOffsetY)
                                )
                            }

                            scope.launch {
                                animateToTarget(targetScale, targetOffset)
                            }
                        } else {
                            lastTapTime = downTime
                            lastTapOffset = downOffset

                            scope.launch {
                                delay(280L)
                                if (lastTapTime == downTime) {
                                    onToggleUi()
                                }
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val context = LocalContext.current
        val imageRequest = remember(mediaFile.absolutePath) {
            ImageRequest.Builder(context)
                .data(mediaFile)
                .size(2560)
                .precision(Precision.INEXACT)
                .build()
        }
        AsyncImage(
            model = imageRequest,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scaleAnim.value,
                    scaleY = scaleAnim.value,
                    translationX = offsetXAnim.value,
                    translationY = offsetYAnim.value
                )
        )
    }
}

@Composable
fun LightboxPageItem(
    media: VaultMedia,
    viewModel: VaultViewModel,
    isPlaying: Boolean,
    uiVisible: Boolean,
    onToggleUi: () -> Unit,
    isVideoFullView: Boolean,
    onZoomChange: (Boolean) -> Unit
) {
    val decryptedFile by produceState<File?>(initialValue = null, key1 = media.id) {
        value = viewModel.resolveMediaFile(media.id)
    }
    val posterFile = remember(media.id, media.hasThumbnail) {
        if (media.hasThumbnail) viewModel.getFastThumbnailFile(media.id) else null
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        if (decryptedFile == null) {
            if (posterFile != null) {
                AsyncImage(
                    model = posterFile,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            CircularProgressIndicator(
                color = Color(0xFFC9A84C),
                modifier = Modifier.size(40.dp)
            )
        } else {
            val file = decryptedFile!!
            when (media.type) {
                "video" -> {
                    VideoPlayerWidget(
                        mediaFile = file,
                        posterFile = posterFile,
                        isPlaying = isPlaying,
                        uiVisible = uiVisible,
                        onToggleUi = onToggleUi,
                        isFullView = isVideoFullView,
                        onZoomChange = onZoomChange
                    )
                }
                else -> {
                    ZoomableImage(
                        mediaFile = file,
                        onToggleUi = onToggleUi,
                        onZoomChange = onZoomChange
                    )
                }
            }
        }
    }
}

@Composable
fun VideoPlayerWidget(
    mediaFile: File,
    posterFile: File? = null,
    isPlaying: Boolean,
    uiVisible: Boolean,
    onToggleUi: () -> Unit,
    isFullView: Boolean,
    onZoomChange: (Boolean) -> Unit = {}
) {
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var isVideoPaused by remember { mutableStateOf(false) }
    var isVideoPathSet by remember { mutableStateOf(false) }
    var isVideoReady by remember(mediaFile.absolutePath) { mutableStateOf(false) }
    var hasVideoError by remember(mediaFile.absolutePath) { mutableStateOf(false) }
    var lastPosition by rememberSaveable(mediaFile.absolutePath) { mutableStateOf(0) }

    var currentPosition by remember { mutableStateOf(0) }
    var duration by remember { mutableStateOf(0) }
    var isDragging by remember { mutableStateOf(false) }

    var videoWidth by remember { mutableStateOf(0) }
    var videoHeight by remember { mutableStateOf(0) }

    // Interactive Zoom & Pan States
    var userScale by remember { mutableStateOf(1f) }
    var userOffset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    val scaleAnim = remember { Animatable(1f) }
    val offsetXAnim = remember { Animatable(0f) }
    val offsetYAnim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(mediaFile.absolutePath) {
        userScale = 1f
        userOffset = androidx.compose.ui.geometry.Offset.Zero
        hasVideoError = false
        isVideoReady = false
        scaleAnim.snapTo(1f)
        offsetXAnim.snapTo(0f)
        offsetYAnim.snapTo(0f)
        onZoomChange(false)
    }

    LaunchedEffect(userScale) {
        scaleAnim.snapTo(userScale)
        onZoomChange(userScale > 1.05f)
    }
    LaunchedEffect(userOffset) {
        offsetXAnim.snapTo(userOffset.x)
        offsetYAnim.snapTo(userOffset.y)
    }

    suspend fun animateToTarget(targetScale: Float, targetOffset: androidx.compose.ui.geometry.Offset) {
        kotlinx.coroutines.coroutineScope {
            launch {
                scaleAnim.animateTo(
                    targetValue = targetScale,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                ) {
                    userScale = this.value
                }
            }
            launch {
                offsetXAnim.animateTo(
                    targetValue = targetOffset.x,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                ) {
                    userOffset = userOffset.copy(x = this.value)
                }
            }
            launch {
                offsetYAnim.animateTo(
                    targetValue = targetOffset.y,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                ) {
                    userOffset = userOffset.copy(y = this.value)
                }
            }
        }
    }

    // Save position on pager scroll or exit
    DisposableEffect(mediaFile.absolutePath) {
        onDispose {
            videoViewRef?.let { videoView ->
                if (isVideoPathSet) {
                    lastPosition = videoView.currentPosition
                    videoView.stopPlayback()
                }
            }
            videoViewRef = null
        }
    }

    // Load and play video ONLY when isPlaying is true and videoViewRef is available.
    // Releases native player when isPlaying is false to prevent leaks and lag.
    LaunchedEffect(isPlaying, videoViewRef) {
        val videoView = videoViewRef ?: return@LaunchedEffect
        if (isPlaying) {
            hasVideoError = false
            isVideoReady = false
            videoView.setVideoPath(mediaFile.absolutePath)
            isVideoPathSet = true
            if (lastPosition > 0) {
                videoView.seekTo(lastPosition)
            }
            videoView.start()
            isVideoPaused = false
        } else {
            isVideoReady = false
            if (isVideoPathSet) {
                if (videoView.isPlaying || isVideoPaused) {
                    lastPosition = videoView.currentPosition
                }
                videoView.pause()
                videoView.stopPlayback()
                isVideoPathSet = false
                isVideoPaused = true
            }
        }
    }

    // Polling progress bar updates only when playing
    LaunchedEffect(isPlaying, isVideoPaused) {
        if (isPlaying && !isVideoPaused) {
            while (true) {
                videoViewRef?.let { videoView ->
                    if (videoView.isPlaying) {
                        if (!isVideoReady) {
                            isVideoReady = true
                        }
                        if (!isDragging) {
                            currentPosition = videoView.currentPosition
                        }
                        duration = videoView.duration
                        lastPosition = videoView.currentPosition
                    }
                }
                delay(300)
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .pointerInput(mediaFile.absolutePath) {
                var lastTapTime = 0L
                var lastTapOffset = androidx.compose.ui.geometry.Offset.Zero

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downTime = System.currentTimeMillis()
                    val downOffset = down.position

                    var isMultiTouch = false
                    var totalPan = androidx.compose.ui.geometry.Offset.Zero
                    var pointerCount = 1

                    do {
                        val event = awaitPointerEvent()
                        pointerCount = event.changes.size

                        if (pointerCount > 1) {
                            isMultiTouch = true
                        }

                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        totalPan += panChange

                        // Only handle and consume gesture if multi-touch or zoomed in
                        if (isMultiTouch || userScale > 1.05f) {
                            if (zoomChange != 1f || panChange != androidx.compose.ui.geometry.Offset.Zero) {
                                val oldScale = userScale
                                var newScale = (userScale * zoomChange).coerceIn(1f, 5f)

                                val newOffset = if (newScale <= 1.01f) {
                                    newScale = 1f
                                    androidx.compose.ui.geometry.Offset.Zero
                                } else {
                                    val maxOffsetX = (containerSize.width.toFloat() * (newScale - 1f) / 2f).coerceAtLeast(0f)
                                    val maxOffsetY = (containerSize.height.toFloat() * (newScale - 1f) / 2f).coerceAtLeast(0f)

                                    val newX = (userOffset.x * (newScale / oldScale) + panChange.x).coerceIn(-maxOffsetX, maxOffsetX)
                                    val newY = (userOffset.y * (newScale / oldScale) + panChange.y).coerceIn(-maxOffsetY, maxOffsetY)
                                    androidx.compose.ui.geometry.Offset(newX, newY)
                                }

                                userScale = newScale
                                userOffset = newOffset

                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    val upTime = System.currentTimeMillis()
                    val moveDistance = totalPan.getDistance()

                    if (!isMultiTouch && moveDistance < 20f && (upTime - downTime) < 300L) {
                        val timeSinceLastTap = downTime - lastTapTime
                        val distFromLastTap = (downOffset - lastTapOffset).getDistance()

                        if (timeSinceLastTap in 40L..350L && distFromLastTap < 120f) {
                            lastTapTime = 0L

                            val targetScale = if (userScale > 1.1f) 1f else 2.5f
                            val targetOffset = if (targetScale == 1f) {
                                androidx.compose.ui.geometry.Offset.Zero
                            } else {
                                val centerX = containerSize.width / 2f
                                val centerY = containerSize.height / 2f
                                val dx = centerX - downOffset.x
                                val dy = centerY - downOffset.y
                                val rawX = dx * (targetScale - 1f)
                                val rawY = dy * (targetScale - 1f)

                                val maxOffsetX = (containerSize.width.toFloat() * (targetScale - 1f) / 2f).coerceAtLeast(0f)
                                val maxOffsetY = (containerSize.height.toFloat() * (targetScale - 1f) / 2f).coerceAtLeast(0f)

                                androidx.compose.ui.geometry.Offset(
                                    rawX.coerceIn(-maxOffsetX, maxOffsetX),
                                    rawY.coerceIn(-maxOffsetY, maxOffsetY)
                                )
                            }

                            scope.launch {
                                animateToTarget(targetScale, targetOffset)
                            }
                        } else {
                            lastTapTime = downTime
                            lastTapOffset = downOffset

                            scope.launch {
                                delay(280L)
                                if (lastTapTime == downTime) {
                                    onToggleUi()
                                }
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // Compute required scale to crop/fill the screen if isFullView is active
        val baseScale = if (isFullView && videoWidth > 0 && videoHeight > 0 && constraints.maxWidth > 0 && constraints.maxHeight > 0) {
            val containerW = constraints.maxWidth.toFloat()
            val containerH = constraints.maxHeight.toFloat()
            val scaleToFill = maxOf(containerW / videoWidth.toFloat(), containerH / videoHeight.toFloat())
            val scaleToFit = minOf(containerW / videoWidth.toFloat(), containerH / videoHeight.toFloat())
            scaleToFill / scaleToFit
        } else {
            1f
        }

        val totalScale = baseScale * scaleAnim.value

        AndroidView(
            factory = { context ->
                VideoView(context).apply {
                    setOnPreparedListener { mp ->
                        mp.isLooping = true
                        videoWidth = mp.videoWidth
                        videoHeight = mp.videoHeight
                        mp.setOnInfoListener { _, what, _ ->
                            if (what == android.media.MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                                isVideoReady = true
                            }
                            false
                        }
                        if (lastPosition > 0) {
                            seekTo(lastPosition)
                        }
                    }
                    setOnErrorListener { _, what, extra ->
                        android.util.Log.e("VideoPlayerWidget", "Video error: what=$what, extra=$extra")
                        hasVideoError = true
                        true // Suppress system "Tidak dapat memutar video ini" popup
                    }
                    videoViewRef = this
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = totalScale,
                    scaleY = totalScale,
                    translationX = offsetXAnim.value,
                    translationY = offsetYAnim.value
                ),
            update = { videoView ->
                // Empty - kept extremely lightweight to prevent recomposition bottlenecks
            }
        )

        if (!isVideoReady && !hasVideoError && posterFile != null) {
            AsyncImage(
                model = posterFile,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = totalScale,
                        scaleY = totalScale,
                        translationX = offsetXAnim.value,
                        translationY = offsetYAnim.value
                    )
            )
        }

        if (hasVideoError) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF16161C)),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF2A2A35)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.padding(24.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = Color(0xFFFF9800),
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = "Format Video Tidak Didukung",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Text(
                        text = "Video ini menggunakan codec atau enkapsulasi yang tidak didukung secara bawaan oleh pemutar Android HP Anda.",
                        color = Color.LightGray,
                        fontSize = 12.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Button(
                        onClick = {
                            hasVideoError = false
                            videoViewRef?.setVideoPath(mediaFile.absolutePath)
                            videoViewRef?.start()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC9A84C))
                    ) {
                        Text("Coba Muat Ulang", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Custom Overlay Video Controls Play/Pause
        if (uiVisible) {
            IconButton(
                onClick = {
                    val view = videoViewRef ?: return@IconButton
                    if (view.isPlaying) {
                        view.pause()
                        isVideoPaused = true
                        lastPosition = view.currentPosition
                    } else {
                        view.start()
                        isVideoPaused = false
                    }
                },
                modifier = Modifier
                    .size(64.dp)
                    .background(Color.Black.copy(alpha = 0.4f), shape = androidx.compose.foundation.shape.CircleShape)
            ) {
                Icon(
                    imageVector = if (isVideoPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                    contentDescription = "Play/Pause",
                    tint = Color.White,
                    modifier = Modifier.size(36.dp)
                )
            }

            val isLandscapeMode = androidx.compose.ui.platform.LocalConfiguration.current.orientation == 
                android.content.res.Configuration.ORIENTATION_LANDSCAPE

            // Beautiful Video Progress Bar Row at the bottom of the video, inside safe area padding
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (isLandscapeMode) 80.dp else 145.dp) // place it beautifully above the bottom metadata overlay card
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = formatTime(currentPosition),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )

                Slider(
                    value = currentPosition.toFloat(),
                    onValueChange = { newValue ->
                        isDragging = true
                        currentPosition = newValue.toInt()
                    },
                    onValueChangeFinished = {
                        videoViewRef?.seekTo(currentPosition)
                        isDragging = false
                    },
                    valueRange = 0f..duration.toFloat().coerceAtLeast(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFFC9A84C),
                        activeTrackColor = Color(0xFFC9A84C),
                        inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                        activeTickColor = Color.Transparent,
                        inactiveTickColor = Color.Transparent
                    ),
                    modifier = Modifier.weight(1f)
                )

                Text(
                    text = formatTime(duration),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

fun formatTime(ms: Int): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%02d:%02d".format(minutes, seconds)
}
