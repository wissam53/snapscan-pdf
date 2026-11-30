# SnapScan PDF

Android app: scan documents with the camera, auto-crop, adjust, and export/manage as PDF/JPG. CamScanner-inspired document scanner.

## Stack

- **Language:** Kotlin
- **UI:** Jetpack Compose + Material 3 (light + dark schemes)
- **Camera/scanning:** ML Kit Document Scanner API (Google Play services required)
- **Scan enhancement:** custom illumination-flattening (shadow removal) + A4 letterboxing in `util/DocumentEnhance.kt`
- **Manual re-crop:** custom Compose overlay (corner handles + drag-to-move)
- **Image filters:** brightness/contrast/grayscale via ColorMatrix; live preview at ~1000px in review grid
- **PDF output/edit:** `android.graphics.pdf.PdfDocument`; `PdfRenderer` for re-editing saved docs (capped at 50 pages)
- **Storage:** `filesDir/documents/` + `index.json` (DocumentStore); FileProvider for open/share; folder import via SAF (`ACTION_OPEN_DOCUMENT_TREE`, max 100 images, depth 3)
- **Release:** upload keystore `snapscan.keystore` + `keystore.properties` (gitignored); `./gradlew bundleRelease` → signed AAB

## Conventions

- minSdk 26, target/compileSdk 35, AGP 8.7.3, Kotlin 2.0.21, Gradle 8.9 (wrapper checked in)
- Package: `com.pdfscanner.app`; app label "SnapScan PDF"
- Image processing always on `Dispatchers.Default`; never hold full-res filtered bitmaps in Compose state — review grid uses downscaled previews
- `ScanSession` = active scan pages + `editingDoc`/`appendMode` flags; `DocumentStore` = persisted library

## Architecture

- Screens: `home` (doc list, select/delete, edit, convert, FAB scan) → `scanner` (ML Kit) → `review` (grid, drag-reorder, filters, selection) → `crop/{index}`; `convert` imports JPGs/folders into the same review flow
- Editing a saved PDF loads pages via PdfRenderer into ScanSession with `editingDoc` set; "Save changes" calls `DocumentStore.updatePdf`

## Roadmap

- **v1 (current):** scan → enhance → review/edit → named PDF; document manager; JPG/folder→PDF
- **v2:** duplicate/merge PDFs, password-protected PDFs (needs iText), OCR text layer
- **v3:** watermark option, Play Store release (icon done, AAB signed — needs listing assets + privacy policy + closed testing)

## Notes

- "Unselectable" text = rasterization, not security. Real protection = watermark + permissions encryption.
- Upload keystore: `snapscan.keystore`, alias `upload`, creds in `keystore.properties` — back it up; loss is recoverable via Play App Signing but painful.
