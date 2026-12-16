# Listok Android source map

- `Main`: Android lifecycle, permission prompts, reader controls, search, navigation and gesture coordination.
- `AboutActivity`: standalone information screen. Its GitHub, APK and support links open in external apps; Listok itself does not request internet access.
- `HomeScreen`: recent documents and home actions. `ReadingHistory` owns the existing preference format, file permissions, position restore and stale-entry checks.
- `DocumentLoader`: opens a selected URI, reads metadata and initializes the format parser or PDF renderer on the reader's serial I/O executor. `SharedFiles` is the read-only fallback for previously opened files from shared storage.
- `ReaderDocument`: document state and in-memory reader caches. `ReaderPages`: the list adapter and recyclable views for text, figures, tables and PDF pages.
- `PdfPageStructure`, `PdfPageViews`, `DocumentAccessibility`: PDF accessibility structure and native view metadata. `PdfSelection` handles native PDF text selection.
- `Book`, `Legacy`, `Rich`, `PdfTags` and `Refs`: parsing and document metadata, kept independent of Android UI.

## Threading and tests

The Activity owns view changes and history writes on the main thread. The serial reader executor opens, renders and closes PDF pages and handles selection/search work; do not introduce a second concurrent path into a renderer. History availability probes use a separate worker and run only while the home screen is in the foreground. Navigation or pausing the Activity invalidates the probe before it can change history.

For the reproducible parser, link, and contents checks, see the **Test document parsing, navigation and links** step in `.github/workflows/build.yml`. On Android, also exercise a persisted system-picker file and a temporary external URI before and after the shared-storage permission is revoked. For rendering changes, check both PDF modes, text selection and accessibility tree headings/tables on real fixtures.

### Document lifetime and storage

- `DocumentWork` drops queued jobs when a document is closed. An in-flight job can finish its current call, but stops before its next expensive step or UI delivery. Cleanup runs on the same thread, before the next document load.
- The active reader keeps parsed rows and bounded image/text/structure caches in memory. Closing it detaches the old page list, releases the PDF renderer and empties the caches. Unpublished stale page bitmaps are disposed of; bitmaps already handed to Android views are not explicitly recycled.
- The loader stages non-PDF formats and non-seekable PDFs to an app-cache file. The loader unlinks it even on a failed or cancelled open; the first load after a process restart also removes orphaned Listok staging files. The app does not cache whole documents permanently. History, position and preferences are stored separately and are not cleared.

### Text selection

- `DocumentRange` stores a pair of document-order positions and streams selected text in reading order. Neither endpoint depends on an attached Android view.
- `DocumentSelection` maps visible text back to those positions, draws selection over existing rows, and uses the Android floating action menu. It does not replace accessibility headings, collections or table cells. TalkBack can access Select all and Copy from the focused text node's actions.
- The original PDF view still uses Android's native page selection. In reading mode, extraction works across pages and can include pages that have not been opened. Oversized clipboard and share requests return an explicit message instead of truncating the selection.
- `tests/reopen_memory.py` measures Java and native memory after repeated opens on a dedicated test emulator.
