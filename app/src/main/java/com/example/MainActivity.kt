package com.example

import android.os.Bundle
import android.os.Build
import android.view.WindowManager
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import coil.Coil
import coil.ImageLoader
import coil.decode.ImageDecoderDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.room.Room
import com.example.data.local.AppDatabase
import com.example.data.model.VaultMedia
import com.example.data.repository.VaultRepository
import com.example.ui.screens.*
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.VaultViewModel
import com.example.ui.viewmodel.VaultViewModelFactory
import kotlinx.coroutines.flow.collectLatest

class MainActivity : FragmentActivity() {

  private val db by lazy {
    Room.databaseBuilder(
      applicationContext,
      AppDatabase::class.java,
      "vault_database"
    ).build()
  }

  private val repository by lazy {
    VaultRepository(applicationContext, db.vaultDao())
  }

  private val viewModel: VaultViewModel by viewModels {
    VaultViewModelFactory(repository)
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    // Initialize custom, highly optimized ImageLoader for fast thumbnail caching & downscaling
    val optimizedImageLoader = ImageLoader.Builder(applicationContext)
      .memoryCache {
        MemoryCache.Builder(applicationContext)
          .maxSizePercent(0.30) // Allocate 30% of available memory to active images
          .build()
      }
      .diskCache {
        DiskCache.Builder()
          .directory(applicationContext.cacheDir.resolve("image_cache"))
          .maxSizePercent(0.05) // Use up to 5% of available disk space
          .build()
      }
      .components {
        if (Build.VERSION.SDK_INT >= 28) {
          add(ImageDecoderDecoder.Factory())
        }
      }
      .crossfade(true)
      .build()
    Coil.setImageLoader(optimizedImageLoader)

    setContent {
      MyApplicationTheme {
        val snackbarHostState = remember { SnackbarHostState() }

        // Observe ViewModel flows
        val isUnlocked by viewModel.isUnlocked.collectAsState()
        val isTimeLockActive by viewModel.isTimeLockActive.collectAsState()

        val isProgressActive by viewModel.isProgressActive.collectAsState()
        val progressPercent by viewModel.progressPercent.collectAsState()
        val progressMessage by viewModel.progressMessage.collectAsState()

        val curAlbumId by viewModel.curAlbumId.collectAsState()
        val isMultiSelectMode by viewModel.isMultiSelectMode.collectAsState()

        // Navigation state machine
        var currentScreen by remember { mutableStateOf("gallery") } // "gallery" | "settings" | "lightbox"
        var lightboxInitialIndex by remember { mutableIntStateOf(0) }
        var lightboxMediaList by remember { mutableStateOf(emptyList<VaultMedia>()) }
        val galleryGridState = rememberLazyGridState()

        // Handle native back press
        BackHandler(enabled = isUnlocked) {
          if (currentScreen != "gallery") {
            currentScreen = "gallery"
          } else {
            if (isMultiSelectMode) {
              viewModel.cancelMultiSelect()
            } else if (curAlbumId != null) {
              viewModel.enterAlbum(null)
            } else {
              // Respect isAutoLockEnabled setting when exiting app via back gesture/button
              if (viewModel.isAutoLockEnabled.value) {
                viewModel.lockApp()
              }
              this@MainActivity.moveTaskToBack(true)
            }
          }
        }

        // Listen for toast/notifications via SharedFlow
        LaunchedEffect(Unit) {
          viewModel.toastFlow.collectLatest { msg ->
            snackbarHostState.showSnackbar(msg)
          }
        }

        Scaffold(
          modifier = Modifier.fillMaxSize(),
          snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
        ) { innerPadding ->
          Box(
            modifier = Modifier
              .fillMaxSize()
              .background(Color(0xFF0A0A0C))
              .padding(innerPadding)
          ) {
            when {
              // 1. Time Lock Screen takes absolute priority if active
              isTimeLockActive -> {
                TimeLockOverlay(viewModel = viewModel)
              }

              // 2. Lock Screen shown if vault is locked
              !isUnlocked -> {
                LockScreen(viewModel = viewModel)
              }

              // 3. Main Unlocked Vault Navigation
              else -> {
                when (currentScreen) {
                  "gallery" -> {
                    GalleryScreen(
                      viewModel = viewModel,
                      gridState = galleryGridState,
                      onOpenSettings = { currentScreen = "settings" },
                      onOpenLightbox = { index, list ->
                        lightboxInitialIndex = index
                        lightboxMediaList = list
                        currentScreen = "lightbox"
                      }
                    )
                  }
                  "settings" -> {
                    SettingsScreen(
                      viewModel = viewModel,
                      onBack = { currentScreen = "gallery" }
                    )
                  }
                  "lightbox" -> {
                    LightboxScreen(
                      viewModel = viewModel,
                      initialIndex = lightboxInitialIndex,
                      mediaList = lightboxMediaList,
                      onClose = { currentScreen = "gallery" }
                    )
                  }
                }
              }
            }

            // 4. Global Blocking Progress Indicator overlay (Backup/Restore/Uploads)
            if (isProgressActive) {
              Dialog(
                onDismissRequest = {},
                properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
              ) {
                Card(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                  colors = CardDefaults.cardColors(containerColor = Color(0xFF16161C)),
                  shape = RoundedCornerShape(12.dp)
                ) {
                  Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                  ) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalArrangement = Arrangement.SpaceBetween,
                      verticalAlignment = Alignment.CenterVertically
                    ) {
                      Text(
                        text = "Mohon Tunggu...",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                      )
                      Text(
                        text = "${(progressPercent * 100).toInt()}%",
                        color = Color(0xFFC9A84C),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                      )
                    }

                    LinearProgressIndicator(
                      progress = { progressPercent },
                      modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                      color = Color(0xFFC9A84C),
                      trackColor = Color(0xFF2A2A35)
                    )

                    Text(
                      text = progressMessage,
                      color = Color.LightGray,
                      fontSize = 12.sp,
                      textAlign = TextAlign.Center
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

  override fun onStop() {
    super.onStop()
    if (viewModel.isLaunchingExternalIntent) {
      viewModel.isLaunchingExternalIntent = false
      return
    }
    if (viewModel.isAutoLockEnabled.value && viewModel.isUnlocked.value) {
      viewModel.lockApp()
    }
  }
}
