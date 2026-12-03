# Graph Report - DocTruyenApp  (2026-12-03)

## Corpus Check
- 79 files · ~45,960 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 180 file(s) not represented in the graph (top: .smali 132, .zip 18, .xml 11)
- WARNING: 180 of 270 files seen (67%) have no supported extractor and are missing from this graph entirely. It may look complete while representing only part of the codebase.

## Summary
- 378 nodes · 715 edges · 63 communities (8 shown, 55 thin omitted)
- Extraction: 99% EXTRACTED · 1% INFERRED · 0% AMBIGUOUS · INFERRED: 5 edges (avg confidence: 0.95)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `0cdb3012`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- apktool.yml
- WebBrowseActivity.kt
- Dự Án: Đọc Truyện (DocTruyen App)
- LocalBookParser.kt
- AppDatabase
- app/assets/extensions/README.md
- BookItem
- apptruyenchu/src/genre.js
- apptruyenchu/src/home.js
- metruyenchu/src/genre.js
- metruyenchu/src/home.js
- decompiled/assets/extensions/README.md
- MainActivity.kt
- TtsPlaybackService
- MainActivity
- ReaderActivity
- ExtensionEngine.kt
- main/assets/extensions/README.md

## God Nodes (most connected - your core abstractions)
1. `ReaderActivity` - 36 edges
2. `MainActivity` - 30 edges
3. `LocalBookParser` - 22 edges
4. `TtsPlaybackService` - 22 edges
5. `WebBrowseActivity` - 21 edges
6. `BookItem` - 19 edges
7. `AppDatabase` - 17 edges
8. `ExtensionEngine` - 12 edges
9. `ParsedBook` - 10 edges
10. `BookScanner` - 8 edges

## Surprising Connections (you probably didn't know these)
- `🛠️ Chi Tiết Kỹ Thuật` --references--> `AppDatabase`  [INFERRED]
  RELEASE_NOTES.md → app/src/main/java/com/doctruyen/data/local/AppDatabase.kt
- `LỘ TRÌNH NÂNG CẤP: DocTruyenApp v2.1.0` --references--> `MainActivity`  [INFERRED]
  PLAN.md → app/src/main/java/com/doctruyen/ui/main/MainActivity.kt
- `LỘ TRÌNH NÂNG CẤP: DocTruyenApp v2.1.0` --references--> `ReaderActivity`  [INFERRED]
  PLAN.md → app/src/main/java/com/doctruyen/ui/reader/ReaderActivity.kt
- `1. Tóm Tắt Thành Quả Kỹ Thuật` --references--> `WebBrowseActivity`  [INFERRED]
  CHECKPOINT.md → app/src/main/java/com/doctruyen/ui/web/WebBrowseActivity.kt
- `LỘ TRÌNH NÂNG CẤP: DocTruyenApp v2.1.0` --references--> `BookScanner`  [INFERRED]
  PLAN.md → app/src/main/java/com/doctruyen/data/local/BookScanner.kt

## Import Cycles
- None detected.

## Communities (63 total, 55 thin omitted)

### Community 0 - "apktool.yml"
Cohesion: 0.13
Nodes (14): apkFileName, doNotCompress, resourcesInfo, keepRawValues, packageId, sdkInfo, minSdkVersion, targetSdkVersion (+6 more)

### Community 1 - "WebBrowseActivity.kt"
Cohesion: 0.08
Nodes (7): AdBlocker, WebBrowseActivity, WebChromeClient, WebViewClient, 1. Tóm Tắt Thành Quả Kỹ Thuật, 2. Các Bước Kế Tiếp Khi Mở Phiên Mới, CHECKPOINT - DocTruyenApp (Phiên Bản Android Native Rewrite v2.0.0)

### Community 2 - "Dự Án: Đọc Truyện (DocTruyen App)"
Cohesion: 0.40
Nodes (4): 1. Mục Tiêu & Điểm Nhấn Cốt Lõi, 2. Cấu Trúc Dự Án, 3. Lịch Sử Phiên Bản & Mốc Phát Triển, Dự Án: Đọc Truyện (DocTruyen App)

### Community 3 - "LocalBookParser.kt"
Cohesion: 0.13
Nodes (3): LocalBookParser, ParsedBook, ParsedChapter

### Community 4 - "AppDatabase"
Cohesion: 0.12
Nodes (8): AppDatabase, ChapterItem, 1. Trải Nghiệm Giao Diện Người Dùng (UI/UX) Đột Phá, 2. Trình Duyệt Nguồn Truyện Thông Minh (WebBrowseActivity), 3. Trình Đọc Truyện Toàn Diện (ReaderActivity), 🌟 Bước Nhảy Vọt: Tái Thiết Kế Toàn Diện Sang Android Native (Kotlin & Material 3), 🛠️ Chi Tiết Kỹ Thuật, Nhật Ký Phát Hành: DocTruyen v2.0.0 (Android Native Rewrite)

### Community 6 - "BookItem"
Cohesion: 0.15
Nodes (3): BookScanner, BookItem, LỘ TRÌNH NÂNG CẤP: DocTruyenApp v2.1.0

### Community 57 - "TtsPlaybackService"
Cohesion: 0.10
Nodes (3): LocalBinder, TtsPlaybackService, UtteranceProgressListener

### Community 60 - "ExtensionEngine.kt"
Cohesion: 0.11
Nodes (7): ExtensionSource, ReadingTheme, DARK, LIGHT, SEPIA, ExtensionEngine, ExtractedChapter

## Knowledge Gaps
- **3 isolated node(s):** `DARK`, `LIGHT`, `SEPIA`
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 142 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **55 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `ReaderActivity` connect `ReaderActivity` to `WebBrowseActivity.kt`, `LocalBookParser.kt`, `BookItem`, `MainActivity.kt`, `TtsPlaybackService`?**
  _High betweenness centrality (0.112) - this node is a cross-community bridge._
- **What connects `DARK`, `LIGHT`, `SEPIA` to the rest of the system?**
  _3 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `apktool.yml` be split into smaller, more focused modules?**
  _Cohesion score 0.13333333333333333 - nodes in this community are weakly interconnected._
- **Why does `TtsPlaybackService` connect `TtsPlaybackService` to `MainActivity.kt`, `ReaderActivity`?**
  _High betweenness centrality (0.078) - this node is a cross-community bridge._
- **Should `WebBrowseActivity.kt` be split into smaller, more focused modules?**
  _Cohesion score 0.0797872340425532 - nodes in this community are weakly interconnected._
- **Why does `AppDatabase` connect `AppDatabase` to `MainActivity.kt`, `MainActivity`?**
  _High betweenness centrality (0.076) - this node is a cross-community bridge._
- **Should `LocalBookParser.kt` be split into smaller, more focused modules?**
  _Cohesion score 0.1337126600284495 - nodes in this community are weakly interconnected._