# Part B: UX, Scroll & Media Loading Optimization Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Eliminate Main Thread disk I/O during gallery scroll, remove the unused search bar, move list filtering/sorting/album-cover computation to `Dispatchers.Default`, remove duplicate Coil disk caching and duplicate Lightbox `ImageLoader`, reduce grid recompositions, batch thumbnail repair DB updates, and improve Lightbox high-res image & video loading.

**Architecture:** Precompute `albumCovers` and run `filteredMedia` / `statsRow` on `Dispatchers.Default` in `VaultViewModel`. Keep Main Thread free of `FileInputStream` calls by exposing `getFastThumbnailFile(id)` (plain JPEG path) and resolving fallback/encrypted media files asynchronously on `Dispatchers.IO`. Reuse the global Coil `ImageLoader` configured in `MainActivity`.

**Tech Stack:** Kotlin, Jetpack Compose, Coroutines (`Dispatchers.Default`, `Dispatchers.IO`, `flowOn`), Room `@Query` batch updates, Coil 2.7.

**Spec:** `docs/superpowers/specs/2026-11-28-v1-backup-restore-optimization-design.md` (Bagian B)

---

### Task 1: Batch Thumbnail Updates & Fast Path Helpers (`VaultDao.kt`, `VaultRepository.kt`)
- [x] Add `updateMediaThumbnailsBatch(ids: List<String>, hasThumbnail: Boolean)` to `VaultDao.kt`.
- [x] Add `getFastThumbnailFile(id: String): File = File(thumbDir, id)` to `VaultRepository.kt` (zero Main Thread disk I/O).
- [x] Update `repairMissingThumbnails()` in `VaultRepository.kt` to batch DB updates every 15 repaired items and flush any remainder in `finally`.

### Task 2: Offload Computations & Remove Search State (`VaultViewModel.kt`)
- [x] Remove `_searchQuery`, `searchQuery`, `setSearchQuery()`, and string search filtering from `filteredMedia`.
- [x] Add `.flowOn(Dispatchers.Default)` to `filteredMedia` and `statsRow`.
- [x] Add `albumCovers: StateFlow<Map<String, VaultMedia>>` computed in `O(M)` on `Dispatchers.Default`.
- [x] Expose `getFastThumbnailFile(id)` and `suspend fun resolveMediaFile(id): File` helpers for UI screens without leaking Main Thread I/O.

### Task 3: Optimize Gallery Grid, Remove Search Bar & Unify Coil Cache (`GalleryScreen.kt`, `LightboxScreen.kt`)
- [x] Remove search `TextField`, `lastSearchQuery`, and search empty-state UI in `GalleryScreen.kt`.
- [x] Use `viewModel.albumCovers` instead of per-card `rawMediaList.filter(...).minByOrNull(...)`.
- [x] Add explicit prefixed `key` and `contentType` to all `LazyVerticalGrid` items (`header_albums`, `album_*`, `btn_new_album`, `header_untagged`, `empty_state`, `media_*`).
- [x] Decouple `AlbumCard` and `MediaThumbnailCard` from `VaultViewModel` (pass stable callbacks), avoid Main Thread disk I/O when `hasThumbnail == true`, resolve `hasThumbnail == false` asynchronously via `produceState` on `Dispatchers.IO`, disable duplicate Coil `diskCachePolicy` for pre-generated local thumbnails, and skip `.clip(...)` when `cornerRadius == 0.dp`.
- [x] In `LightboxScreen.kt`: reuse global `Coil.imageLoader(context)`, resolve `getMediaFile` strictly on `Dispatchers.IO`, cap `ZoomableImage` decode size to `2560px` (`Precision.INEXACT`), and display thumbnail poster in `VideoPlayerWidget` until video frames start rendering.

### Task 4: Unit Tests for Part B (`VaultLogicTest.kt`)
- [x] Add tests verifying `albumCovers` selects the oldest media per album and updates cleanly, `filteredMedia` works without search state, and `updateMediaThumbnailsBatch` / `repairMissingThumbnails` batch-updates Room.
