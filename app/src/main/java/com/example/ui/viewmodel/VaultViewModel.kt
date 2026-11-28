package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.os.Vibrator
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.model.Album
import com.example.data.model.VaultMedia
import com.example.data.repository.VaultRepository
import com.example.util.DictionaryDisguise
import com.example.util.DictionaryWord
import com.example.util.TimeLockManager
import kotlinx.coroutines.Delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest

class VaultViewModel(val repository: VaultRepository) : ViewModel() {

    // PIN passcode secure state
    private val _isUnlocked = MutableStateFlow(false)
    val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    private val _isPinCreated = MutableStateFlow(true)
    val isPinCreated: StateFlow<Boolean> = _isPinCreated.asStateFlow()

    private val _pinEntry = MutableStateFlow("")
    val pinEntry: StateFlow<String> = _pinEntry.asStateFlow()

    private val _pinErrorTrigger = MutableSharedFlow<Unit>()
    val pinErrorTrigger: SharedFlow<Unit> = _pinErrorTrigger.asSharedFlow()

    // Rate limiting lockout states
    private var failedAttempts = 0
    private val _lockoutRemainingSeconds = MutableStateFlow(0)
    val lockoutRemainingSeconds: StateFlow<Int> = _lockoutRemainingSeconds.asStateFlow()
    private var lockoutJob: Job? = null

    private val _toastFlow = MutableSharedFlow<String>()
    val toastFlow: SharedFlow<String> = _toastFlow.asSharedFlow()

    // Database Flows
    val albums: StateFlow<List<Album>> = repository.allAlbums
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val rawMedia: StateFlow<List<VaultMedia>> = repository.allMedia
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Filter and sorting states
    private val _curFilter = MutableStateFlow("all") // "all", "fav", "photo", "video", "gif"
    val curFilter: StateFlow<String> = _curFilter.asStateFlow()

    private val _curSort = MutableStateFlow("newest") // "newest", "oldest", "largest", "name"
    val curSort: StateFlow<String> = _curSort.asStateFlow()

    private val _gridColumns = MutableStateFlow(3)
    val gridColumns: StateFlow<Int> = _gridColumns.asStateFlow()

    private val _curAlbumId = MutableStateFlow<String?>(null)
    val curAlbumId: StateFlow<String?> = _curAlbumId.asStateFlow()

    // Precomputed O(M) album cover map (oldest item per album) computed off the Main thread
    val albumCovers: StateFlow<Map<String, VaultMedia>> = rawMedia
        .map { mediaList ->
            val covers = HashMap<String, VaultMedia>()
            for (m in mediaList) {
                val aid = m.albumId ?: continue
                val existing = covers[aid]
                if (existing == null || m.timestamp < existing.timestamp) {
                    covers[aid] = m
                }
            }
            covers
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    // Reactive filtered and sorted media list computed on Dispatchers.Default
    val filteredMedia: StateFlow<List<VaultMedia>> = combine(
        rawMedia, _curFilter, _curSort, _curAlbumId
    ) { mediaList, filter, sort, albumId ->
        var list = if (albumId != null) {
            mediaList.filter { it.albumId == albumId }
        } else {
            mediaList.filter { it.albumId == null }
        }

        list = when (filter) {
            "fav" -> list.filter { it.isFavorite }
            "photo" -> list.filter { it.type == "photo" }
            "video" -> list.filter { it.type == "video" }
            "gif" -> list.filter { it.type == "gif" }
            else -> list
        }

        when (sort) {
            "newest" -> list.sortedByDescending { it.timestamp }
            "oldest" -> list.sortedBy { it.timestamp }
            "largest" -> list.sortedByDescending { it.size }
            "name" -> list.sortedBy { it.name.lowercase() }
            else -> list
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Statistics computed on Dispatchers.Default
    val statsRow: StateFlow<Stats> = rawMedia.combine(albums) { mediaList, albumList ->
        val totalSize = mediaList.sumOf { it.size }
        Stats(
            mediaCount = mediaList.size,
            albumCount = albumList.size,
            favCount = mediaList.count { it.isFavorite },
            sizeString = formatFileSize(totalSize)
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Stats())

    fun getFastThumbnailFile(id: String): File = repository.getFastThumbnailFile(id)

    suspend fun resolveMediaFile(id: String): File = repository.resolveMediaFile(id)

    // Disguise Dictionary state
    private val _currentDictionaryWord = MutableStateFlow(DictionaryDisguise.defaultWord)
    val currentDictionaryWord: StateFlow<DictionaryWord> = _currentDictionaryWord.asStateFlow()

    // Multiselect state
    private val _selectedIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedIds: StateFlow<Set<String>> = _selectedIds.asStateFlow()

    private val _isMultiSelectMode = MutableStateFlow(false)
    val isMultiSelectMode: StateFlow<Boolean> = _isMultiSelectMode.asStateFlow()

    // Backup & restore progress states
    private val _progressPercent = MutableStateFlow(0f)
    val progressPercent: StateFlow<Float> = _progressPercent.asStateFlow()

    private val _progressMessage = MutableStateFlow("")
    val progressMessage: StateFlow<String> = _progressMessage.asStateFlow()

    private val _isProgressActive = MutableStateFlow(false)
    val isProgressActive: StateFlow<Boolean> = _isProgressActive.asStateFlow()

    // Time-Lock states
    private val _timeLockUnlockTime = MutableStateFlow<Long?>(null)
    val timeLockUnlockTime: StateFlow<Long?> = _timeLockUnlockTime.asStateFlow()

    private val _timeLockStartTime = MutableStateFlow<Long?>(null)
    val timeLockStartTime: StateFlow<Long?> = _timeLockStartTime.asStateFlow()

    private val _isTimeLockActive = MutableStateFlow(false)
    val isTimeLockActive: StateFlow<Boolean> = _isTimeLockActive.asStateFlow()

    // Countdown UI Strings
    private val _tlDays = MutableStateFlow("00")
    val tlDays: StateFlow<String> = _tlDays.asStateFlow()

    private val _tlHours = MutableStateFlow("00")
    val tlHours: StateFlow<String> = _tlHours.asStateFlow()

    private val _tlMins = MutableStateFlow("00")
    val tlMins: StateFlow<String> = _tlMins.asStateFlow()

    private val _tlSecs = MutableStateFlow("00")
    val tlSecs: StateFlow<String> = _tlSecs.asStateFlow()

    private val _tlProgressPercent = MutableStateFlow(0f)
    val tlProgressPercent: StateFlow<Float> = _tlProgressPercent.asStateFlow()

    private var timeLockJob: Job? = null

    // Biometric Settings
    private val _isBiometricEnabled = MutableStateFlow(false)
    val isBiometricEnabled: StateFlow<Boolean> = _isBiometricEnabled.asStateFlow()

    // Shared preferences for synchronous preferences loading
    private val prefs = repository.context.getSharedPreferences("vault_prefs", Context.MODE_PRIVATE)

    // Auto Lock on Exit Settings - initialized synchronously from prefs to prevent race conditions
    private val _isAutoLockEnabled = MutableStateFlow(prefs.getBoolean("auto_lock_enabled", true))
    val isAutoLockEnabled: StateFlow<Boolean> = _isAutoLockEnabled.asStateFlow()

    // Flag indicating an external system intent/picker is open to avoid auto-locking during picker
    var isLaunchingExternalIntent = false

    init {
        checkInitialPinState()
        checkTimeLockActive()
        loadBiometricPreference()
        loadAutoLockPreference()
        loadGridColumnsPreference()
        loadSortPreference()
    }

    private fun loadGridColumnsPreference() {
        viewModelScope.launch {
            val savedCols = repository.getSetting("grid_columns")?.toIntOrNull()
            if (savedCols != null && savedCols in 2..4) {
                _gridColumns.value = savedCols
            }
        }
    }

    private fun loadSortPreference() {
        viewModelScope.launch {
            val savedSort = repository.getSetting("sort_order")
            if (!savedSort.isNullOrBlank()) {
                _curSort.value = savedSort
            }
        }
    }

    private fun checkInitialPinState() {
        viewModelScope.launch {
            val pin = repository.getSetting("pin")
            _isPinCreated.value = !pin.isNullOrEmpty()
        }
    }

    private suspend fun getOrGenerateSalt(): String {
        var salt = repository.getSetting("pin_salt")
        if (salt.isNullOrEmpty()) {
            val randomBytes = ByteArray(16)
            java.security.SecureRandom().nextBytes(randomBytes)
            salt = randomBytes.joinToString("") { "%02x".format(it) }
            repository.saveSetting("pin_salt", salt)
        }
        return salt
    }

    // PBKDF2 SHA-256 salted hash
    fun hashPIN(pin: String, saltHex: String): String {
        return try {
            val saltBytes = saltHex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            val spec = javax.crypto.spec.PBEKeySpec(pin.toCharArray(), saltBytes, 10000, 256)
            val skf = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val key = skf.generateSecret(spec).encoded
            key.joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            val bytes = ("vault:$saltHex:$pin").toByteArray()
            val md = MessageDigest.getInstance("SHA-256")
            val digest = md.digest(bytes)
            digest.joinToString("") { "%02x".format(it) }
        }
    }

    // Legacy un-salted SHA-256 for backward compatibility migration
    fun hashPINLegacy(pin: String): String {
        val bytes = ("vault:" + pin).toByteArray()
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun startLockoutTimer(durationSecs: Int) {
        lockoutJob?.cancel()
        _lockoutRemainingSeconds.value = durationSecs
        lockoutJob = viewModelScope.launch {
            while (_lockoutRemainingSeconds.value > 0) {
                delay(1000)
                _lockoutRemainingSeconds.value -= 1
            }
        }
    }

    private fun loadBiometricPreference() {
        viewModelScope.launch {
            val enabledStr = repository.getSetting("biometric_enabled")
            // Default to false if biometric has not been explicitly registered/enabled by user
            _isBiometricEnabled.value = (enabledStr == "true")
        }
    }

    private fun loadAutoLockPreference() {
        viewModelScope.launch {
            val dbVal = repository.getSetting("auto_lock_enabled")
            if (dbVal != null) {
                val enabled = (dbVal != "false")
                _isAutoLockEnabled.value = enabled
                prefs.edit().putBoolean("auto_lock_enabled", enabled).apply()
            } else {
                val fromPrefs = prefs.getBoolean("auto_lock_enabled", true)
                _isAutoLockEnabled.value = fromPrefs
                repository.saveSetting("auto_lock_enabled", fromPrefs.toString())
            }
        }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.saveSetting("biometric_enabled", enabled.toString())
            _isBiometricEnabled.value = enabled
            _toastFlow.emit(if (enabled) "✅ Sidik jari diaktifkan" else "❌ Sidik jari dinonaktifkan")
        }
    }

    fun setAutoLockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("auto_lock_enabled", enabled).apply()
        _isAutoLockEnabled.value = enabled
        viewModelScope.launch {
            repository.saveSetting("auto_lock_enabled", enabled.toString())
            _toastFlow.emit(if (enabled) "✅ Kunci otomatis diaktifkan" else "❌ Kunci otomatis dinonaktifkan")
        }
    }

    fun unlockWithBiometrics() {
        _isUnlocked.value = true
        _pinEntry.value = ""
        _currentDictionaryWord.value = DictionaryDisguise.defaultWord
        checkAndRepairThumbnails()
    }

    fun checkAndRepairThumbnails() {
        viewModelScope.launch(Dispatchers.IO) {
            val list = repository.getAllMediaList()
            if (list.any { !it.hasThumbnail }) {
                repository.repairMissingThumbnails(list)
            }
        }
    }

    // Hash passcode helper
    fun hashPIN(pin: String): String {
        val bytes = ("vault:" + pin).toByteArray()
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest(bytes)
        return digest.fold("") { str, it -> str + "%02x".format(it) }
    }

    // Anti-Tamper Time Lock System
    private suspend fun cleanUpTimeLock() {
        repository.deleteSetting("tl_unlock")
        repository.deleteSetting("tl_start")
        repository.deleteSetting("tl_duration")
        repository.deleteSetting("tl_remaining")
        repository.deleteSetting("tl_last_boot")
        repository.deleteSetting("tl_last_wall")
    }

    private fun checkTimeLockActive() {
        viewModelScope.launch {
            val durationStr = repository.getSetting("tl_duration")
            val remainingStr = repository.getSetting("tl_remaining")
            val lastBootStr = repository.getSetting("tl_last_boot")
            val lastWallStr = repository.getSetting("tl_last_wall")
            val startStr = repository.getSetting("tl_start")

            // Backward compatibility with legacy tl_unlock if tl_remaining not saved yet
            if (remainingStr == null && durationStr == null) {
                val legacyUnlockStr = repository.getSetting("tl_unlock")
                if (legacyUnlockStr != null && startStr != null) {
                    val unlockTime = legacyUnlockStr.toLongOrNull() ?: 0L
                    val startTime = startStr.toLongOrNull() ?: 0L
                    val currentWall = System.currentTimeMillis()
                    val diff = unlockTime - currentWall
                    if (diff > 0) {
                        activateTimeLock(diff)
                        return@launch
                    } else {
                        cleanUpTimeLock()
                        _isTimeLockActive.value = false
                        return@launch
                    }
                } else {
                    _isTimeLockActive.value = false
                    return@launch
                }
            }

            var remainingMs = remainingStr?.toLongOrNull() ?: 0L
            val totalDuration = durationStr?.toLongOrNull() ?: remainingMs
            val lastBoot = lastBootStr?.toLongOrNull() ?: SystemClock.elapsedRealtime()
            val lastWall = lastWallStr?.toLongOrNull() ?: System.currentTimeMillis()
            val startWall = startStr?.toLongOrNull() ?: System.currentTimeMillis()

            if (remainingMs <= 0L) {
                cleanUpTimeLock()
                _isTimeLockActive.value = false
                return@launch
            }

            // Secure monotonic & network elapsed time calculation
            val networkTime = TimeLockManager.fetchTrustedNetworkTime()
            val (elapsed, _) = TimeLockManager.computeSecureElapsed(lastBoot, lastWall, networkTime)

            remainingMs = (remainingMs - elapsed).coerceAtLeast(0L)

            val currentBoot = SystemClock.elapsedRealtime()
            val currentWall = System.currentTimeMillis()

            repository.saveSetting("tl_remaining", remainingMs.toString())
            repository.saveSetting("tl_last_boot", currentBoot.toString())
            repository.saveSetting("tl_last_wall", currentWall.toString())

            if (remainingMs > 0L) {
                val displayUnlockTime = currentWall + remainingMs
                _timeLockUnlockTime.value = displayUnlockTime
                _timeLockStartTime.value = startWall
                _isTimeLockActive.value = true
                startTimeLockCountdown(totalDuration, remainingMs, startWall)
            } else {
                cleanUpTimeLock()
                _isTimeLockActive.value = false
            }
        }
    }

    private fun startTimeLockCountdown(totalDuration: Long, initialRemaining: Long, startTime: Long) {
        timeLockJob?.cancel()
        timeLockJob = viewModelScope.launch {
            var remainingMs = initialRemaining
            var lastBoot = SystemClock.elapsedRealtime()
            var lastWall = System.currentTimeMillis()
            var ticksSinceLastSave = 0
            var ticksSinceNetworkCheck = 0

            while (true) {
                if (remainingMs <= 0L) {
                    cleanUpTimeLock()
                    _isTimeLockActive.value = false
                    _timeLockUnlockTime.value = null
                    _timeLockStartTime.value = null
                    _toastFlow.emit("🔓 Waktu Time-Lock selesai! Vault siap dibuka.")
                    break
                }

                val days = remainingMs / 86400000L
                val hours = (remainingMs % 86400000L) / 3600000L
                val mins = (remainingMs % 3600000L) / 60000L
                val secs = (remainingMs % 60000L) / 1000L

                _tlDays.value = "%02d".format(days)
                _tlHours.value = "%02d".format(hours)
                _tlMins.value = "%02d".format(mins)
                _tlSecs.value = "%02d".format(secs)

                val passed = totalDuration - remainingMs
                val pct = if (totalDuration > 0) (passed.toFloat() / totalDuration.toFloat()) else 0f
                _tlProgressPercent.value = pct.coerceIn(0f, 1f)

                // The display unlock date updates based on actual remaining time
                _timeLockUnlockTime.value = System.currentTimeMillis() + remainingMs

                delay(1000)

                val currentBoot = SystemClock.elapsedRealtime()
                val currentWall = System.currentTimeMillis()

                // Monotonic delta: Cannot be altered by modifying system settings date/time
                val monotonicDelta = if (currentBoot >= lastBoot) {
                    currentBoot - lastBoot
                } else {
                    currentBoot
                }

                remainingMs = (remainingMs - monotonicDelta).coerceAtLeast(0L)
                lastBoot = currentBoot
                lastWall = currentWall

                ticksSinceLastSave++
                if (ticksSinceLastSave >= 5 || remainingMs <= 0L) {
                    ticksSinceLastSave = 0
                    repository.saveSetting("tl_remaining", remainingMs.toString())
                    repository.saveSetting("tl_last_boot", currentBoot.toString())
                    repository.saveSetting("tl_last_wall", currentWall.toString())
                    repository.saveSetting("tl_unlock", (currentWall + remainingMs).toString())
                }

                ticksSinceNetworkCheck++
                if (ticksSinceNetworkCheck >= 60) {
                    ticksSinceNetworkCheck = 0
                    launch {
                        TimeLockManager.fetchTrustedNetworkTime()
                    }
                }
            }
        }
    }

    fun activateTimeLock(durationMs: Long) {
        viewModelScope.launch {
            val startWall = System.currentTimeMillis()
            val startBoot = SystemClock.elapsedRealtime()
            val unlockWall = startWall + durationMs

            repository.saveSetting("tl_duration", durationMs.toString())
            repository.saveSetting("tl_remaining", durationMs.toString())
            repository.saveSetting("tl_last_boot", startBoot.toString())
            repository.saveSetting("tl_last_wall", startWall.toString())
            repository.saveSetting("tl_start", startWall.toString())
            repository.saveSetting("tl_unlock", unlockWall.toString())

            _timeLockUnlockTime.value = unlockWall
            _timeLockStartTime.value = startWall
            _isTimeLockActive.value = true

            _toastFlow.emit("🔒 Time-Lock aktif! Vault terkunci aman.")
            startTimeLockCountdown(durationMs, durationMs, startWall)
            lockApp()
        }
    }

    fun removeTimeLock() {
        viewModelScope.launch {
            timeLockJob?.cancel()
            cleanUpTimeLock()
            _isTimeLockActive.value = false
            _timeLockUnlockTime.value = null
            _timeLockStartTime.value = null
            _toastFlow.emit("🔓 Time-Lock dihapus.")
        }
    }

    // PIN operations
    fun inputPinDigit(digit: String, context: Context) {
        if (_isTimeLockActive.value || _lockoutRemainingSeconds.value > 0) return // Block if timelocked or locked out
        if (_pinEntry.value.length >= 4) return

        val newVal = _pinEntry.value + digit
        _pinEntry.value = newVal
        _currentDictionaryWord.value = DictionaryDisguise.getWordForCode(newVal)

        if (newVal.length == 4) {
            viewModelScope.launch {
                delay(120)
                if (!_isPinCreated.value) {
                    // First time creation flow
                    val salt = getOrGenerateSalt()
                    val newHash = hashPIN(newVal, salt)
                    repository.saveSetting("pin", newHash)
                    _isPinCreated.value = true
                    _isUnlocked.value = true
                    _pinEntry.value = ""
                    _currentDictionaryWord.value = DictionaryDisguise.defaultWord
                    failedAttempts = 0
                    _toastFlow.emit("✅ PIN Vault Berhasil Dibuat!")
                    return@launch
                }

                val salt = getOrGenerateSalt()
                val storedPinHash = repository.getSetting("pin")
                val enteredHash = hashPIN(newVal, salt)
                val legacyHash = hashPINLegacy(newVal)

                val isMatch = (storedPinHash != null && (enteredHash == storedPinHash || legacyHash == storedPinHash))

                if (isMatch) {
                    if (legacyHash == storedPinHash && enteredHash != storedPinHash) {
                        // Automatically migrate legacy unsalted hash to PBKDF2 salted hash!
                        repository.saveSetting("pin", enteredHash)
                    }
                    _isUnlocked.value = true
                    _pinEntry.value = ""
                    _currentDictionaryWord.value = DictionaryDisguise.defaultWord
                    failedAttempts = 0
                    checkAndRepairThumbnails()
                } else {
                    // Not the PIN: Keep dictionary definition displayed naturally!
                    failedAttempts++
                    // Subtle haptic feedback like a standard keyboard press
                    val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                    vibrator?.vibrate(30)

                    if (failedAttempts >= 10) {
                        _toastFlow.emit("⛔ Penelusuran dibatasi sementara (30 detik).")
                        startLockoutTimer(30)
                        clearPinEntry()
                    }
                }
            }
        }
    }

    fun deletePinDigit() {
        if (_pinEntry.value.isNotEmpty()) {
            val newVal = _pinEntry.value.dropLast(1)
            _pinEntry.value = newVal
            _currentDictionaryWord.value = DictionaryDisguise.getWordForCode(newVal)
        }
    }

    fun clearPinEntry() {
        _pinEntry.value = ""
        _currentDictionaryWord.value = DictionaryDisguise.defaultWord
    }

    fun selectDictionaryCode(code: String, context: Context) {
        if (_isTimeLockActive.value || _lockoutRemainingSeconds.value > 0) return
        _pinEntry.value = ""
        for (char in code) {
            inputPinDigit(char.toString(), context)
        }
    }

    fun lockApp() {
        _isUnlocked.value = false
        _pinEntry.value = ""
        _currentDictionaryWord.value = DictionaryDisguise.defaultWord
        cancelMultiSelect()
    }

    // Filter/Sort setters
    fun setFilter(filter: String) {
        _curFilter.value = filter
    }

    fun setSort(sort: String) {
        _curSort.value = sort
        viewModelScope.launch {
            repository.saveSetting("sort_order", sort)
        }
    }

    fun setGridColumns(cols: Int) {
        val validCols = cols.coerceIn(2, 4)
        _gridColumns.value = validCols
        viewModelScope.launch {
            repository.saveSetting("grid_columns", validCols.toString())
        }
    }

    fun cycleGridColumns() {
        val next = when (_gridColumns.value) {
            2 -> 3
            3 -> 4
            else -> 2
        }
        setGridColumns(next)
    }

    fun enterAlbum(albumId: String?) {
        _curAlbumId.value = albumId
        _curFilter.value = "all"
    }

    // Album manipulation
    fun createAlbum(name: String) {
        viewModelScope.launch {
            repository.createAlbum(name)
            _toastFlow.emit("Album \"$name\" dibuat")
        }
    }

    fun renameAlbum(albumId: String, newName: String) {
        viewModelScope.launch {
            repository.renameAlbum(albumId, newName)
            _toastFlow.emit("Album diganti nama menjadi \"$newName\"")
        }
    }

    fun deleteAlbum(albumId: String) {
        viewModelScope.launch {
            repository.deleteAlbum(albumId)
            _toastFlow.emit("Album berhasil dihapus")
        }
    }

    // Media manipulation
    fun toggleFavorite(id: String) {
        viewModelScope.launch {
            val item = repository.getMediaById(id)
            repository.toggleFavorite(id)
            if (item != null) {
                if (item.isFavorite) {
                    _toastFlow.emit("Dihapus dari Favorit")
                } else {
                    _toastFlow.emit("⭐ Ditambahkan ke Favorit")
                }
            }
        }
    }

    fun deleteMedia(id: String) {
        viewModelScope.launch {
            repository.deleteMedia(id)
            _toastFlow.emit("Berkas dihapus")
        }
    }

    fun addMediaFromUris(uris: List<Uri>, albumId: String?) {
        _isProgressActive.value = uris.size > 1
        viewModelScope.launch(Dispatchers.IO) {
            var successCount = 0
            var failCount = 0
            uris.forEachIndexed { index, uri ->
                _progressPercent.value = index.toFloat() / uris.size.toFloat()
                _progressMessage.value = "Memproses berkas ${index + 1}/${uris.size}..."

                val success = repository.addMediaFromUri(uri, albumId)
                if (success) successCount++ else failCount++
            }
            _isProgressActive.value = false
            if (successCount > 0) {
                _toastFlow.emit("$successCount berkas berhasil ditambahkan")
            }
            if (failCount > 0) {
                _toastFlow.emit("❌ $failCount berkas gagal ditambahkan")
            }
        }
    }

    // Multi select logic
    fun toggleSelectId(id: String) {
        if (!_isMultiSelectMode.value) {
            _isMultiSelectMode.value = true
            _selectedIds.value = setOf(id)
            return
        }

        val current = _selectedIds.value.toMutableSet()
        if (current.contains(id)) {
            current.remove(id)
        } else {
            current.add(id)
        }

        if (current.isEmpty()) {
            cancelMultiSelect()
        } else {
            _selectedIds.value = current
        }
    }

    fun selectAllVisible(visibleIds: List<String>) {
        val current = _selectedIds.value
        if (current.size == visibleIds.size && current.containsAll(visibleIds)) {
            cancelMultiSelect()
        } else {
            _isMultiSelectMode.value = true
            _selectedIds.value = visibleIds.toSet()
        }
    }

    fun cancelMultiSelect() {
        _isMultiSelectMode.value = false
        _selectedIds.value = emptySet()
    }

    fun bulkMoveSelected(albumId: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            val ids = _selectedIds.value.toList()
            repository.moveMediaToAlbum(ids, albumId)
            cancelMultiSelect()
            val albumName = if (albumId != null) {
                albums.value.find { it.id == albumId }?.name ?: "Album"
            } else {
                "Tanpa Album"
            }
            _toastFlow.emit("${ids.size} berkas dipindah ke $albumName")
        }
    }

    fun bulkDeleteSelected() {
        viewModelScope.launch(Dispatchers.IO) {
            val ids = _selectedIds.value.toList()
            ids.forEach { id ->
                repository.deleteMedia(id)
            }
            cancelMultiSelect()
            _toastFlow.emit("${ids.size} berkas dihapus")
        }
    }

    // Save/Export media to Public Gallery
    fun exportMediaToGallery(id: String, deleteFromVault: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            _isProgressActive.value = true
            _progressPercent.value = 0.5f
            _progressMessage.value = "Menyimpan ke Galeri HP..."

            val (success, fail) = repository.exportMediaToPublicGallery(
                mediaIds = listOf(id),
                deleteFromVaultAfterExport = deleteFromVault
            )

            _isProgressActive.value = false
            if (success > 0) {
                _toastFlow.emit(if (deleteFromVault) "✅ Berkas dipulihkan ke Galeri HP" else "✅ Berkas tersimpan di Galeri HP")
            } else {
                _toastFlow.emit("❌ Gagal menyimpan berkas ke Galeri")
            }
        }
    }

    fun bulkExportSelected(deleteFromVault: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            val ids = _selectedIds.value.toList()
            if (ids.isEmpty()) return@launch

            _isProgressActive.value = true
            _progressPercent.value = 0.05f
            _progressMessage.value = "Menyimpan ${ids.size} berkas ke Galeri HP..."

            val (success, fail) = repository.exportMediaToPublicGallery(
                mediaIds = ids,
                deleteFromVaultAfterExport = deleteFromVault,
                onProgress = { pct, msg ->
                    _progressPercent.value = pct
                    _progressMessage.value = msg
                }
            )

            _isProgressActive.value = false
            cancelMultiSelect()

            if (success > 0 && fail == 0) {
                _toastFlow.emit(if (deleteFromVault) "✅ $success berkas berhasil dipulihkan ke Galeri HP" else "✅ $success berkas tersimpan di Galeri HP")
            } else if (success > 0) {
                _toastFlow.emit("✅ $success disimpan, ⚠️ $fail gagal")
            } else {
                _toastFlow.emit("❌ Gagal menyimpan berkas ke Galeri")
            }
        }
    }

    // Settings actions
    fun changePIN(oldPin: String, newPin: String): Boolean {
        if (newPin.length != 4 || !newPin.all { it.isDigit() }) {
            viewModelScope.launch { _toastFlow.emit("❌ PIN harus 4 angka") }
            return false
        }

        viewModelScope.launch {
            val salt = getOrGenerateSalt()
            val stored = repository.getSetting("pin")
            val oldCalculated = hashPIN(oldPin, salt)
            val oldLegacy = hashPINLegacy(oldPin)

            if (stored != null && oldCalculated != stored && oldLegacy != stored) {
                _toastFlow.emit("❌ PIN lama salah")
            } else {
                val newHash = hashPIN(newPin, salt)
                repository.saveSetting("pin", newHash)
                _toastFlow.emit("✅ PIN berhasil diubah")
            }
        }
        return true
    }

    fun backupData(context: Context, uri: Uri, password: String? = null) {
        _isProgressActive.value = true
        _progressPercent.value = 0f
        _progressMessage.value = "Menyiapkan berkas backup..."

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val outputStream = context.contentResolver.openOutputStream(uri)
                if (outputStream == null) {
                    _toastFlow.emit("❌ Gagal membuka lokasi penyimpanan")
                    _isProgressActive.value = false
                    return@launch
                }

                val success = outputStream.use { stream ->
                    repository.exportBackup(stream, password) { progress, message ->
                        _progressPercent.value = progress
                        _progressMessage.value = message
                    }
                }

                if (success) {
                    _progressPercent.value = 1.0f
                    _progressMessage.value = "Selesai mengemas & menyimpan cadangan!"
                    delay(400)
                    _toastFlow.emit(if (!password.isNullOrBlank()) "✅ Backup terenkripsi selesai!" else "✅ Backup selesai!")
                } else {
                    _toastFlow.emit("❌ Backup gagal")
                }
            } catch (e: Exception) {
                _toastFlow.emit("❌ Gagal membuat cadangan: ${e.localizedMessage}")
            } finally {
                _isProgressActive.value = false
            }
        }
    }

    fun restoreData(
        context: Context,
        uri: Uri,
        password: String? = null,
        onPasswordRequired: () -> Unit = {}
    ) {
        _isProgressActive.value = true
        _progressPercent.value = 0f
        _progressMessage.value = "Membaca berkas backup..."

        viewModelScope.launch(Dispatchers.IO) {
            try {
                var totalBytes = -1L
                try {
                    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { totalBytes = it.length }
                } catch (e: Exception) {}
                if (totalBytes <= 0L) {
                    try {
                        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                            val sizeIndex = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                            if (sizeIndex != -1 && cursor.moveToFirst()) {
                                totalBytes = cursor.getLong(sizeIndex)
                            }
                        }
                    } catch (e: Exception) {}
                }
                if (totalBytes <= 0L && uri.scheme == "file" && uri.path != null) {
                    val f = java.io.File(uri.path!!)
                    if (f.exists()) totalBytes = f.length()
                }

                val result = if (uri.scheme == "file" && uri.path != null && java.io.File(uri.path!!).exists()) {
                    repository.importBackup(
                        backupFile = java.io.File(uri.path!!),
                        password = password
                    ) { progress, message ->
                        _progressPercent.value = progress
                        _progressMessage.value = message
                    }
                } else {
                    repository.importBackup(
                        pfdProvider = {
                            try {
                                context.contentResolver.openFileDescriptor(uri, "r")
                            } catch (e: Exception) {
                                null
                            }
                        },
                        streamProvider = { context.contentResolver.openInputStream(uri) },
                        totalBytes = totalBytes,
                        password = password
                    ) { progress, message ->
                        _progressPercent.value = progress
                        _progressMessage.value = message
                    }
                }

                when (result) {
                    is com.example.data.repository.BackupImportResult.PasswordRequired -> {
                        _isProgressActive.value = false
                        withContext(Dispatchers.Main) {
                            onPasswordRequired()
                        }
                    }
                    is com.example.data.repository.BackupImportResult.InvalidPassword -> {
                        _isProgressActive.value = false
                        _toastFlow.emit("❌ Kata sandi cadangan salah!")
                    }
                    is com.example.data.repository.BackupImportResult.Success -> {
                        clearTempRestoreFile(context)
                        _toastFlow.emit("✅ Pemulihan selesai! Memuat ulang...")
                        delay(1000)
                        lockApp()
                    }
                    is com.example.data.repository.BackupImportResult.Error -> {
                        clearTempRestoreFile(context)
                        _toastFlow.emit("❌ ${result.message}")
                    }
                }
            } catch (e: Exception) {
                clearTempRestoreFile(context)
                _toastFlow.emit("❌ Gagal memulihkan: ${e.localizedMessage}")
            } finally {
                _isProgressActive.value = false
                repository.clearDecryptedCache()
            }
        }
    }

    fun clearTempRestoreFile(context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            val tempZip = java.io.File(context.cacheDir, "restore_temp.zip")
            if (tempZip.exists()) tempZip.delete()
            repository.clearDecryptedCache()
        }
    }

    fun resetAllData() {
        viewModelScope.launch {
            repository.resetAllData()
            repository.clearDecryptedCache()
            lockApp()
            _toastFlow.emit("✅ Semua data berhasil di-reset")
        }
    }

    fun showToast(msg: String) {
        viewModelScope.launch {
            _toastFlow.emit(msg)
        }
    }
}

// Stats helper
data class Stats(
    val mediaCount: Int = 0,
    val albumCount: Int = 0,
    val favCount: Int = 0,
    val sizeString: String = "0.0 MB"
)

fun formatFileSize(bytes: Long): String {
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> "%.2f GB".format(bytes.toDouble() / gb)
        bytes >= mb -> "%.1f MB".format(bytes.toDouble() / mb)
        bytes >= kb -> "%.1f KB".format(bytes.toDouble() / kb)
        else -> "$bytes B"
    }
}

class VaultViewModelFactory(private val repository: VaultRepository) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(VaultViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return VaultViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
