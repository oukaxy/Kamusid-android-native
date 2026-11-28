# Part A: Backup Export & Restore (v1) Optimization Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Optimize `exportBackup` and `importBackup` (restore) in `VaultRepository` and `VaultViewModel` while keeping 100% compatibility with `.vault` ZIP `version: 1`.

**Architecture:** Replace the 2-pass `restore_temp.zip` copy in `importBackup(streamProvider, ...)` with 1-pass `ZipInputStream` streaming (with instant `manifest.json` / password validation, bounded-memory parallel small-file workers + chunked large-file writer, and automatic fallback when `manifest.json` is not the first ZIP entry). Pipeline `exportBackup` with bounded read-ahead/encryption workers so disk reads, AES-CBC encryption, and SAF `ZipOutputStream` writes overlap safely without OOM.

**Tech Stack:** Kotlin, Coroutines (`Dispatchers.IO`, `Channel`, `Semaphore`, `async`), `java.util.zip` (`ZipInputStream`, `ZipOutputStream`, `ZipFile`), `javax.crypto.Cipher` (`AES/CBC/PKCS5Padding`), Room, JUnit4 + Robolectric.

**Spec:** `docs/superpowers/specs/2026-11-28-v1-backup-restore-optimization-design.md` (Bagian A)

## Global Constraints
- Preserve 100% `.vault` `version: 1` ZIP format (`manifest.json` first, `media/<id>`, `thumbnails/<id>`, `[16-byte IV][AES/CBC/PKCS5Padding]`).
- Bounded memory usage during both export and restore (<= 2 MB threshold for in-memory worker buffering; chunked `512 KB` streaming through bounded channels for larger files).
- Do not modify Room database schema or `SettingsScreen.kt`.

## Review Focus
- Encrypted & unencrypted streaming restore when `media/<id>` entries are `<= 2 MB` and `> 2 MB` (chunked path).
- Instant `PasswordRequired` and `InvalidPassword` on encrypted streaming restore without leaving `restore_temp.zip`.
- Smart deduplication skipping already-identical files in 1-pass streaming restore.
- Automatic fallback when `manifest.json` appears after other entries in an externally reordered ZIP.
- Safe closure of `outputStream` in `VaultViewModel.backupData` on failure or cancellation.

---

### Task 1: Shared Manifest Parsing, Counting Stream & 1-Pass Streaming Restore in `VaultRepository`

**Files:**
- Modify: `app/src/main/java/com/example/data/repository/VaultRepository.kt:693-1069`

**Interfaces:**
- Consumes: `VaultDao`, `CryptoUtils`, `BackupImportResult`
- Produces:
  - `private class CountingInputStream(input: InputStream)`
  - `private fun parseManifestJson(manifestText: String, password: String?): ManifestParseResult`
  - `private fun buildRestoredMediaList(rawMediaJsonArray: JSONArray): List<VaultMedia>`
  - Updated `suspend fun importBackup(backupFile: File, password: String? = null, onProgress: (Float, String) -> Unit): BackupImportResult`
  - Updated `suspend fun importBackup(streamProvider: () -> InputStream?, totalBytes: Long = -1L, password: String? = null, onProgress: (Float, String) -> Unit): BackupImportResult`

- [x] **Step 1:** Add `CountingInputStream`, `ParsedManifest`, `ManifestParseResult`, `parseManifestJson()`, and `buildRestoredMediaList()` to deduplicate manifest & DB list logic across `ZipFile` and `ZipInputStream` paths.
- [x] **Step 2:** Refactor `importBackup(backupFile, ...)` to reuse `parseManifestJson()`, `buildRestoredMediaList()`, and per-worker reusable `Cipher` instances.
- [x] **Step 3:** Replace `restore_temp.zip` pre-copy in `importBackup(streamProvider, ...)` with 1-pass `ZipInputStream` streaming (`BufferedInputStream(..., 1 MB)` + `CountingInputStream`), instant `manifest.json` + password check, smart deduplication, bounded parallel workers (`<= 2 MB`) + bounded chunked streaming (`> 2 MB`), progress based on `totalBytes`, and safe fallback to temp `ZipFile` only when `manifest.json` is not the first entry.

---

### Task 2: Pipelined Export & Safe Stream Closure in `VaultRepository` and `VaultViewModel`

**Files:**
- Modify: `app/src/main/java/com/example/data/repository/VaultRepository.kt:465-691`
- Modify: `app/src/main/java/com/example/ui/viewmodel/VaultViewModel.kt:846-880`

**Interfaces:**
- Produces:
  - Updated `suspend fun exportBackup(outputStream: OutputStream, password: String? = null, onProgress: (Float, String) -> Unit): Boolean`
  - Safe `outputStream.use { ... }` in `VaultViewModel.backupData()`

- [x] **Step 1:** Refactor `exportBackup` to use `BufferedOutputStream(outputStream, 1048576)` and a bounded lookahead producer–consumer pipeline (`Semaphore(4)` + ordered `Channel` for `<= 2 MB` entries, plus bounded `512 KB` chunked streaming channel for `> 2 MB` entries) with reusable `Cipher` instances.
- [x] **Step 2:** Update `VaultViewModel.backupData()` to wrap `outputStream` in `.use { ... }` so it is always closed on errors or coroutine cancellation.

---

### Task 3: Unit Tests for Part A in `VaultLogicTest.kt`

**Files:**
- Modify: `app/src/test/java/com/example/VaultLogicTest.kt`

- [x] **Step 1:** Add unit tests covering:
  - Unencrypted export + 1-pass streaming restore (verifying media, thumbnail, album, and absence of `restore_temp.zip`).
  - Encrypted export + 1-pass streaming restore (`PasswordRequired`, `InvalidPassword`, and `Success` without `restore_temp.zip`).
  - Smart deduplication in streaming restore.
  - Fallback when `manifest.json` is not the first ZIP entry.
  - Large (> 2 MB) file chunked export & streaming restore.
- [x] **Step 2:** Verify all edits by inspecting modified files and checking imports/signatures/syntax carefully.
