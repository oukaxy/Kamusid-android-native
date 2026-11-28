# Rancangan Optimasi Performa & CI/CD: Backup/Restore (v1), UX Galeri/Lightbox, & GitHub Actions

**Tanggal:** 2026-11-28  
**Status:** Draft (Menunggu persetujuan sebelum implementasi)  
**Target Kode:**
- `app/src/main/java/com/example/data/repository/VaultRepository.kt`
- `app/src/main/java/com/example/data/local/VaultDao.kt`
- `app/src/main/java/com/example/ui/viewmodel/VaultViewModel.kt`
- `app/src/main/java/com/example/ui/screens/GalleryScreen.kt`
- `app/src/main/java/com/example/ui/screens/LightboxScreen.kt`
- `app/src/main/java/com/example/MainActivity.kt`
- `app/src/test/java/com/example/VaultLogicTest.kt`
- `.github/workflows/android-build.yml` *(baru)*

---

## Ringkasan Eksekutif

Dokumen ini menggabungkan tiga area kerja pada aplikasi **KamusID**:
1. **Bagian A — Optimasi Export & Restore Backup (v1 Compatible):** Mengurangi beban tulis Restore sebesar 50% (menghilangkan file sementara `restore_temp.zip`), mempercepat pengecekan password menjadi instan (< 1 detik), serta memparalelkan pipeline baca/enkripsi/tulis sambil menjaga RAM tetap terkendali.
2. **Bagian B — Optimasi UX, Scroll & Loading Media:** Menghilangkan disk I/O di Main Thread saat scroll, menghapus box pencarian yang tidak diperlukan, memindahkan komputasi filter/sort/album cover ke background thread, menghilangkan duplikasi cache Coil & `ImageLoader`, serta mengurangi *recomposition* berlebih di galeri dan Lightbox.
3. **Bagian C — GitHub Actions CI/CD Workflow:** Menyiapkan pipeline otomatis di GitHub Actions untuk menjalankan unit test serta membangun APK (`Debug` maupun `Release` bila secrets keystore tersedia) dengan hasil APK siap unduh di GitHub Artifacts / Releases.

---

## Bagian A: Optimasi Export & Restore Backup (v1 Compatible)

### A.1. Masalah Saat Ini
1. **Restore (`importBackup` via `streamProvider`) menyalin file 2 kali:**
   - `ActivityResultContracts.GetContent()` di `SettingsScreen.kt` mengembalikan `content://` URI.
   - `importBackup(streamProvider, ...)` menyalin **seluruh file cadangan** ke `cacheDir/restore_temp.zip`, baru membuka `ZipFile(tempZip)` untuk mengekstrak ke `vault_media/` dan `vault_thumbnails/`.
   - Untuk backup 8 GB, total tulis ke flash mencapai **16 GB** dan membutuhkan **~16 GB ruang kosong**.
   - Pengecekan password (`manifest.json`) baru berjalan **setelah** seluruh file 8 GB selesai disalin.
   - Parameter `totalBytes` sudah diambil di `VaultViewModel.restoreData()`, tetapi belum dipakai untuk menghitung persentase progress pembacaan stream.
2. **Export (`exportBackup`) berjalan single-thread:**
   - Pembacaan file dari `mediaDir`/`thumbDir`, enkripsi `AES/CBC/PKCS5Padding` (jika berpassword), kalkulasi CRC32/Deflater, dan penulisan ke `ZipOutputStream` berjalan berurutan di satu thread.
   - `Cipher.getInstance("AES/CBC/PKCS5Padding")` dipanggil ulang untuk setiap file media dan thumbnail.
   - Penutupan `outputStream` di `VaultViewModel.backupData()` belum dijamin aman dengan `.use { ... }` bila terjadi error/pembatalan sebelum `ZipOutputStream.use`.

### A.2. Rancangan Optimasi Backup & Restore

#### 1. Kompatibilitas Format `.vault` (`version: 1`)
Struktur arsip tetap identik 100% bolak-balik dengan versi sekarang:
- Entry pertama: `manifest.json` (`version: 1`, `isEncrypted`, metadata `albums` & `media`, atau `salt`, `iv`, `verifier`, `encryptedPayload`).
- Entry media: `media/<id>` (plain atau `[16-byte IV][AES/CBC/PKCS5Padding ciphertext]`).
- Entry thumbnail: `thumbnails/<id>` (plain atau `[16-byte IV][AES/CBC/PKCS5Padding ciphertext]`).

#### 2. Optimasi Restore (`importBackup` & `restoreData`)
- **1-Pass Streaming (`ZipInputStream`) tanpa `restore_temp.zip`:**
  - Bungkus stream dari `streamProvider()` dengan `CountingInputStream` + `BufferedInputStream(..., 1 MB)` + `ZipInputStream`.
  - Karena `exportBackup` selalu menempatkan `manifest.json` di entry pertama, entry pertama langsung dibaca untuk validasi JSON, `PasswordRequired`, dan `InvalidPassword` dalam **< 1 detik** tanpa menyalin file 8 GB terlebih dahulu.
  - **Fallback aman:** Jika suatu arsip ZIP eksternal tidak menempatkan `manifest.json` di entry pertama, otomatis fallback menyalin ke file sementara dan memakai `ZipFile`.
- **Smart Deduplication (Tetap Aktif):**
  - Jika file target sudah ada dengan ukuran sesuai `expectedSize`, entry langsung dilewati tanpa menulis ke flash.
- **Pipeline Dekripsi & Penulisan Paralel (Bounded Memory):**
  - **Reader coroutine (1 thread):** Membaca entry dari `ZipInputStream`.
  - **File kecil/menengah (`<= 2 MB`, foto & thumbnail):** Dibaca ke buffer lalu dikirim ke worker pool (`2–4` coroutine di `Dispatchers.IO`) untuk dekripsi AES-CBC + penulisan atomik (`*.tmp` → `renameTo`) secara paralel.
  - **File besar (`> 2 MB`, video):** Di-stream per chunk `512 KB` melalui antrean berkapasitas terbatas (*bounded `Channel`*) agar pemakaian RAM tetap datar dan bebas `OutOfMemoryError`.
  - **Reuse `Cipher` instance** per worker (tidak memanggil `Cipher.getInstance` berulang di tiap file).
- **Progress Akurat & Transaksi DB:**
  - Progress `0.02f`–`0.92f` dihitung dari `countingStream.bytesRead / totalBytes` (fallback ke rasio item jika `totalBytes <= 0`).
  - Simpan album & media secara atomik lewat `vaultDao.restoreDatabaseTransaction(...)`.

#### 3. Optimasi Export (`exportBackup` & `backupData`)
- **Pipeline Baca & Enkripsi Ahead (Producer–Consumer):**
  - **Producer (`Dispatchers.IO`):** Membaca berkas dari `mediaDir`/`thumbDir` dengan buffer `512 KB` dan (jika `isEncrypted == true`) langsung melakukan enkripsi AES-CBC memakai **reusable `Cipher` instance** ke dalam chunk siap-tulis pada `Channel` berkapasitas terbatas.
  - **Writer (1 coroutine):** Menulis entry dan chunk ke `ZipOutputStream` yang dibungkus `BufferedOutputStream(outputStream, 1 MB)` dengan `Deflater.NO_COMPRESSION`.
  - Operasi baca flash, enkripsi CPU, dan tulis SAF `OutputStream` berjalan tumpang tindih (*overlap*).
- **Keamanan Resource:**
  - Pastikan `outputStream` di `VaultViewModel.backupData()` selalu ditutup aman via `.use { ... }`.

### A.3. Keuntungan Bagian A
- Ruang kosong yang dibutuhkan saat Restore turun **50%** (backup 8 GB cukup ~8 GB ruang kosong, bukan ~16 GB).
- Beban tulis ke flash saat Restore turun **50%** dan Export lebih cepat karena I/O + enkripsi berjalan tumpang tindih.
- Deteksi & validasi password saat Restore berlangsung instan (**< 1 detik**).
- Progress bar bergerak akurat dan aman untuk video bergiga-giga.

---

## Bagian B: Optimasi UX, Scroll & Loading Media

### B.1. Masalah Saat Ini
1. **Disk I/O di Main Thread saat Scroll Grid (`GalleryScreen.kt` & `VaultRepository.kt`):**
   - `MediaThumbnailCard` dan `AlbumCard` memanggil `getThumbnailFile()` / `getMediaFile()` di dalam `remember(...)` pada **Main Thread**.
   - Keduanya memanggil `isPlainMediaFile()`, yang membuka `FileInputStream` dan membaca 12 byte dari flash untuk **setiap item** yang masuk layar saat scroll.
   - `AlbumCard` bahkan memanggil **keduanya sekaligus** (`getThumbnailFile` dan `getMediaFile`) sebelum memeriksa `firstMedia.hasThumbnail`.
   - Jika item belum punya thumbnail dan terenkripsi, `getMediaFile()` bisa melakukan dekripsi penuh secara sinkron di Main Thread.
2. **Scan Ulang `rawMediaList` untuk Setiap Album (`GalleryScreen.kt`):**
   - Di dalam `items(albumsList)`, tiap `AlbumCard` menjalankan `rawMediaList.filter { it.albumId == alb.id }.minByOrNull { it.timestamp }` di Main Thread (`O(N * M)`).
3. **Filter, Sort, Search & Stats di Main Thread (`VaultViewModel.kt`):**
   - `filteredMedia` (`combine`) dan `statsRow` belum memakai `.flowOn(Dispatchers.Default)`.
   - Box pencarian di `GalleryScreen.kt` (`"Cari berkas rahasia..."`) dan state `searchQuery` di `VaultViewModel.kt` dinilai tidak terlalu berguna dan hanya memakan ruang layar serta menambah beban filter string.
4. **Duplikasi Disk Cache & `ImageLoader` (`GalleryScreen.kt` & `LightboxScreen.kt`):**
   - `MediaThumbnailCard` memuat thumbnail JPEG lokal (200x200) tetapi tetap menyetel `diskCacheKey`, sehingga Coil menulis salinan kedua ke `cacheDir/image_cache`.
   - `LightboxScreen.kt` membuat `ImageLoader` baru setiap dibuka, mengabaikan `Coil.setImageLoader(optimizedImageLoader)` global di `MainActivity.kt`.
5. **Overhead Recomposition & Clipping di `LazyVerticalGrid` (`GalleryScreen.kt`):**
   - `SectionHeader` dan tombol `"ALBUM BARU"` belum memakai `key` dan `contentType`.
   - `MediaThumbnailCard` & `AlbumCard` menerima `viewModel` langsung (unstable parameter) dan menerapkan `.clip(RoundedCornerShape(cornerRadius))` ganda meski saat `cornerRadius == 0.dp`.
   - `repairMissingThumbnails()` memperbarui Room satu-per-satu dalam loop, memicu `allMedia` re-emit & grid recompose berulang kali.
6. **Lightbox Gambar Resolusi Tinggi & Video (`LightboxScreen.kt`):**
   - `LightboxPageItem` juga memanggil `getMediaFile()` di Main Thread saat initial `remember`.
   - `ZoomableImage` belum membatasi ukuran maksimal decode untuk foto kamera sangat besar (24–50 MP).
   - `VideoPlayerWidget` belum menampilkan thumbnail poster saat `VideoView` sedang bersiap.

### B.2. Rancangan Optimasi UX & Guard Pencegahan Bug

1. **Resolusi & Dekripsi Media Non-Blocking (Zero Disk I/O di Main Thread):**
   - Pindahkan pengecekan magic bytes / dekripsi ke background (`Dispatchers.IO` via `produceState` atau Coil `Fetcher` khusus).
   - Di `AlbumCard`, hanya resolve file thumbnail jika `hasThumbnail == true` (tidak menyentuh `getMediaFile` sama sekali bila thumbnail tersedia).
   - **Pencegahan bug:** File plain maupun file lama yang terenkripsi tetap melewati logika deteksi/dekripsi yang sama persis, hanya dipindahkan ke thread background.

2. **Hapus Box Pencarian & Pindahkan Komputasi List ke `Dispatchers.Default` (`GalleryScreen.kt` & `VaultViewModel.kt`):**
   - Hapus `TextField` pencarian (`"Cari berkas rahasia..."`), state `lastSearchQuery`, serta teks/tombol empty-state khusus pencarian di `GalleryScreen.kt` (ganti ikon empty state dengan ikon galeri yang sesuai).
   - Hapus `_searchQuery`, `searchQuery`, `setSearchQuery()`, dan filter string dari `filteredMedia` di `VaultViewModel.kt`.
   - Tambahkan `.flowOn(Dispatchers.Default)` pada `filteredMedia` dan `statsRow`.
   - Tambahkan `albumCovers: StateFlow<Map<String, VaultMedia>>` yang dihitung satu kali di `Dispatchers.Default` menggunakan `groupBy` / loop tunggal (`O(M)`), bukan `O(N * M)` di Compose.

3. **Optimasi Coil Cache & `ImageLoader`:**
   - Gunakan `Coil.imageLoader(context)` global di `LightboxScreen.kt` (menghapus pembuatan `gifImageLoader` terpisah).
   - Matikan `diskCachePolicy(CachePolicy.DISABLED)` khusus untuk thumbnail lokal yang sudah pre-generated (`hasThumbnail == true`), dan gunakan key memori `thumb_${media.id}_${media.hasThumbnail}` agar thumbnail yang baru di-repair langsung tampil segar tanpa cache usang.
   - **Pencegahan bug:** Karena `VaultMedia.id` menggunakan UUID unik dan status `hasThumbnail` masuk ke cache key, tidak ada risiko menampilkan gambar yang salah/usang.

4. **Optimasi `LazyVerticalGrid`, Recomposition & Batch Repair:**
   - Beri `key` ber-prefix unik dan `contentType` pada semua item `LazyVerticalGrid`: `"header_albums"`, `"album_${alb.id}"` (`contentType = "album"`), `"btn_new_album"`, `"header_untagged"`, `"empty_state"`, dan `"media_${media.id}"` (`contentType = "media"`).
   - Ubah parameter `AlbumCard` dan `MediaThumbnailCard` agar tidak bergantung langsung pada objek `VaultViewModel` (pakai callback/lambda & resolver stabil) agar Compose bisa *skip recomposition* saat mode pilih banyak (*multi-select*).
   - Hanya pasang `.clip(RoundedCornerShape(cornerRadius))` saat `cornerRadius > 0.dp` (hindari clip ganda saat mode normal).
   - Di `repairMissingThumbnails()`, kumpulkan hasil repair dan update Room per **batch kecil** (misal setiap 10–15 item dan sisa di `finally`) via `@Transaction` di `VaultDao`, sehingga progress tetap tersimpan aman jika aplikasi ditutup tapi tidak memicu re-emit galeri terus-menerus.

5. **Optimasi Lightbox (`LightboxScreen.kt`):**
   - Hapus pemanggilan `getMediaFile()` sinkron di `remember` `LightboxPageItem`; selesaikan di `LaunchedEffect(..., Dispatchers.IO)` (atau cek cepat tanpa blocking bila path langsung tersedia via cache status).
   - Pada `ZoomableImage`, tetapkan batas wajar ukuran decode maksimal (misal `2560px` pada sisi terpanjang) agar tetap tajam saat *pinch-to-zoom* namun aman dari lag/OOM pada foto 50 MP.
   - Pada `VideoPlayerWidget`, tampilkan thumbnail poster media sebagai placeholder sampai `MediaPlayer.OnPreparedListener` siap memutar frame pertama.

### B.3. Keuntungan Bagian B
- Scroll galeri terasa jauh lebih mulus (*smooth*) karena Main Thread bebas dari ratusan panggilan `FileInputStream`.
- Tampilan galeri lebih lega (~48–60 dp ekstra ruang vertikal untuk grid media) karena box pencarian dihapus, sekaligus menyederhanakan `filteredMedia`.
- Ganti filter/sort dan buka album tetap responsif meski koleksi mencapai ribuan file.
- Swipe gambar dan buka video di Lightbox lebih cepat, bebas layar hitam sesaat, dan lebih hemat RAM/storage cache.

---

## Bagian C: GitHub Actions Workflow (Build & Test Otomatis)

### C.1. Temuan Kondisi Proyek Saat Ini
Berdasarkan pemeriksaan konfigurasi Gradle proyek (`app/build.gradle.kts`, `gradle/libs.versions.toml`, dan `.gitignore`):
1. **Belum ada Gradle Wrapper (`gradlew` & `gradle/wrapper/*`):** Saat ini folder `gradle/` hanya berisi `libs.versions.toml`. Jika workflow langsung memanggil `./gradlew`, build akan gagal.
2. **Kebutuhan JDK & AGP:** Proyek memakai **AGP `9.1.1`**, **Kotlin `2.2.10`**, dan **`compileSdk = 36` (minor 1)** yang membutuhkan **JDK 17+** (disarankan JDK 21) dan Gradle versi kompatibel (Gradle 9.x via `gradle/actions/setup-gradle@v4`).
3. **Keystore Signing (`app/build.gradle.kts`):**
   - Build `debug` memakai `signingConfigs.debugConfig` yang mengarah ke `${rootDir}/debug.keystore` (`storePassword = "android"`, `keyAlias = "androiddebugkey"`, `keyPassword = "android"`). Karena `debug.keystore` di-ignore oleh `.gitignore`, file ini belum ada di repo GitHub.
   - Build `release` memakai `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD` (`keyAlias = "upload"`).
4. **Plugin Pendukung:** `secrets-gradle-plugin` sudah aman dengan `.env.example`, dan `google-services` memakai `MissingGoogleServicesStrategy.WARN` sehingga tidak memblokir build meski tanpa `google-services.json`.

### C.2. Rancangan Workflow (`.github/workflows/android-build.yml`)
1. **Trigger Otomatis & Manual:**
   - `push` ke branch `main`
   - `pull_request` ke branch `main`
   - `workflow_dispatch` (tombol *Run workflow* manual di tab Actions GitHub, dengan pilihan input `build_type`: `debug` / `release` / `both`).
2. **Lingkungan Runner (`ubuntu-latest`):**
   - `actions/checkout@v4`
   - `actions/setup-java@v4` dengan `distribution: 'temurin'`, `java-version: '21'`
   - `android-actions/setup-android@v3` (menyiapkan Android SDK + platform 36 bila belum terpasang)
   - `gradle/actions/setup-gradle@v4` dengan `gradle-version: '9.3.1'` (atau versi Gradle 9.x yang kompatibel penuh dengan AGP 9.1.1) + caching otomatis dependensi Gradle agar build berikutnya jauh lebih cepat.
3. **Penanganan Keystore Otomatis (Anti-Gagal di CI):**
   - **Untuk `debug`:** Jika `${{ github.workspace }}/debug.keystore` tidak ada, workflow otomatis men-generate sementara dengan `keytool -genkeypair` (`androiddebugkey` / `android`) sebelum Gradle berjalan.
   - **Untuk `release`:** Jika GitHub Secrets (`RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD`) sudah diisi oleh pemilik repo, decode ke `release.jks` dan bangun `assembleRelease`; jika belum diisi dan user memilih `release`, beri pesan jelas atau fallback hanya ke `debug` saat `push`.
4. **Langkah Build, Test & Upload APK:**
   - Jalankan unit test: `gradle testDebugUnitTest`
   - Bangun APK Debug: `gradle assembleDebug`
   - (Opsional / jika secret release tersedia) Bangun APK Release: `gradle assembleRelease`
   - Upload hasil APK (`app/build/outputs/apk/debug/*.apk` dan `release/*.apk`) menggunakan `actions/upload-artifact@v4` agar bisa langsung diunduh dari halaman GitHub Actions (dan opsional rilis ke GitHub Releases saat tag `v*` di-push).

### C.3. Keuntungan Bagian C
- Tidak perlu mengompilasi Android Studio / Gradle secara lokal di HP/PC yang berat.
- Setiap update kode otomatis dicek unit test (`VaultLogicTest`) dan menghasilkan APK siap pasang di tab **Actions → Artifacts**.
- Aman terhadap missing `gradlew` dan missing `debug.keystore` di repo bersih.

---

## Batasan Umum (Non-Goals)
- Tidak mengubah schema Room (`VaultMedia`, `Album`, `Setting`) maupun memaksa migrasi database.
- Tidak mengubah alur navigasi utama di `GalleryScreen.kt`, `SettingsScreen.kt`, maupun `LightboxScreen.kt` (selain penghapusan box pencarian di `GalleryScreen.kt`).

---

## Rencana Pengujian & Verifikasi
1. Menjalankan seluruh unit test di `app/src/test/java/com/example/VaultLogicTest.kt`.
2. Menambah unit test untuk Bagian A:
   - Export & 1-pass streaming restore (tanpa password & dengan password).
   - Deteksi instan `PasswordRequired` & `InvalidPassword` tanpa `restore_temp.zip`.
   - Smart deduplication di mode streaming & fallback jika `manifest.json` bukan entry pertama.
3. Menambah unit test untuk Bagian B:
   - Verifikasi `albumCovers` mapping pada `VaultViewModel` (memilih media terlama per album).
   - Verifikasi batch update thumbnail di `VaultDao` / `repairMissingThumbnails`.
4. Verifikasi sintaks & alur workflow `.github/workflows/android-build.yml` (serta uji kompilasi Gradle jika toolchain tersedia / via GitHub Actions saat di-push).
