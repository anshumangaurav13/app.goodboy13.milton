# Milton for Android · Roadmap after v1.1.1

Start from local `main` in `D:\antigravityprojects\Milton`. **v1.1.1 · History and rendering** is version code **50**, following v1.1.0 at version code 49. Check the current working tree before editing.

**Preserve brush feel.** Keep pressure curves, velocity response, smoothing, stroke prediction, tilt, dab spacing and existing preset defaults unchanged. Two earlier brush-response experiments were reverted. Keep new drawing aids optional and off by default (note: `StudioOptions.showRailColors` defaults to `true` with a Studio toggle; `showNavigator` defaults to `false`).

The next major milestone is **v1.2 · Flipbook**.

## What already shipped

### v1.0.45 · Performance baseline
- Release code and resource shrinking, GPU-instanced dabs, partial undo readback, recent tile snapshots, safe eviction, adaptive texture allocation and shared paging limits.
- Fewer canvas UI updates, cached paper previews and batched brush preference saves.
- A separate `Milton Benchmark` app for device checks. Its projects are independent of regular Milton. **It contains real pen strokes. Preserve both installations and their data.** Use in-place updates. Never uninstall or clear storage to resolve a signing mismatch.
- The signed APK is in `archive/Milton-v1.0.45-performance-release.apk`. See [performance results and rerun instructions](performance-v1.0.45.md).

The TB520FU tablet produced matching RGBA checksums across all 15 tips in two paired runs. Mean dense-stroke time fell from 50.53 to 36.77 ms for 1,280 dabs. One small warm-cache edit read 3,600 bytes from the GPU. The signed APK was 4,646,061 bytes. These measurements cover specific workloads. End-to-end stylus latency, sustained frame pacing and subjective pen response still need separate checks.

### v1.1.0 · Drawing workflow (shipped, version code 49)
- Bottom status bar showing active Sketch/Paint preset (opens Brush Studio) and current layer (opens Layers), with tool-name fallback and truncation (`b7711bd`).
- Recent 4 stroke colors on the movable rail with a Studio toggle (`7b27345`), and up to 3 pinned Sketch/Paint favorite presets (`8e05d8b`).
- Per-layer Alpha Lock across preview, commit, undo/redo, storage, and export; eraser explicitly blocked with toast (`4506071`).
- World-space canvas bookmarks with hold-to-sweep delete and optional navigator minimap (`2cb675d`, `2ea7b78`).
- Movable vertical and horizontal world-space symmetry (`943f1e9`). Radial symmetry remains deferred.
- Clipping masks across live preview (exact `SRC_ATOP` clip-run partitioning), thumbnails, export, timelapse, eyedropper, merge-down, and history (`02f6a1b`, `7035c02`).
- Independent layer duplication and collapsible layer groups with visibility, opacity, undo/redo, and header-aware collapsed-group drag reordering (`be7c20b`).
- Reorganized Brush Studio with top-level core sliders, Advanced Controls, per-parameter and per-curve diff/reset controls, and session memory (`537ef1e`).
- v1.1 motion polish (tool highlight, preset preview crossfade, layer reorder, undo/redo feedback, interruptible view transitions, reduced-motion support) (`53cb293`).
- Signed release APK archived at `archive/Milton-v1.1.0-drawing-workflow-release.apk`.

### v1.1.1 · History and rendering (version code 50)
- Group edits share the 30-action undo limit with strokes and layer operations. New edits discard abandoned redo history and release its snapshots.
- Hidden groups and clipped layers with hidden bases no longer keep redraws running or block timelapse and thumbnail capture. Deferred tiles load when the layers become visible again.
- Layer previews and their clipping bases use the correct shader for both texture arrays and standalone textures. The device benchmark checks preview color and clipped opacity.
- Signed release APK archived at `archive/Milton-v1.1.1-history-and-rendering-release.apk`.

## v1.2 · Flipbook

The earlier swallow demo was a concept. Frame-by-frame animation is still unimplemented in Android. Existing timelapse records editing actions. Flipbook needs editable drawings with explicit playback durations.

**Keep the normal workspace unchanged until the artist opens Flipbook.** Reuse the bottom status area for a collapsible thumbnail strip. The concept used eight frames, 12 fps, one exposure per frame and onion skins enabled. Try 39% onion opacity as an adjustable preview value.

1. **Model and persistence.** Give each frame a stable ID, drawing reference and positive hold count. Store ordered frames, active frame ID, fps, playback mode, shared background and a fixed export rectangle in world coordinates. Keep frames independent of the 16-layer cap. Open old projects unchanged. Version the new project data and test round trips before editing real projects.
2. **Editing.** Start with add blank, duplicate, delete, reorder and tap or scrub to select. Keep at least one frame. Use copy-on-write tiles for duplicates so the first edit cannot alter a sibling. Track frame identity in undo and autosave. Commit pending ink before changing frames.
3. **Onion skins.** Tint the preceding frame warm and the following frame cool. Provide independent opacity and visibility. Exclude overlays from painting, color sampling, playback and export. Render the shared background once.
4. **Playback.** Use explicit editing, playing and exporting states. Stop playback on edit or lifecycle pause. Support loop, ping-pong and frame holds. Derive the frame from elapsed monotonic time so dropped display frames do not accumulate drift. A drawing held for three exposures at 12 fps lasts 250 ms.
5. **Memory.** Start with the active frame and its immediate neighbors resident. Cache thumbnails separately. Bound prefetching and preserve the device tile budget. Stress-test long sequences and shared-tile deletion.
6. **Export.** Start with transparent numbered PNGs and MP4. Reuse the existing encoder where appropriate and feed it animation exposures in order. Add GIF later. Verify crop, transparency, duration, orientation, cancellation and low-storage behavior.

**First milestone:** an eight-frame loop with blank and duplicate actions, one shared background, onion skinning, undo, playback and save/reopen. Prove independent edits and recovery before expanding export formats.

## Further performance work

Prioritize these by device traces. Do not repeat the v1.0.45 changes.

- **Measure real interaction latency.** Trace input arrival, front-buffer submission, GPU completion and frame presentation. Separate Compose frame timings from pen latency. Compare p50, p95 and p99 after warm-up on the same device and workload.
- **Stress-test paging.** Pan rapidly across a large multilayer drawing, toggle hidden layers and zoom far out. Check that tiles reappear, restoration finishes, memory stabilizes and the app stays responsive with timelapse enabled.
- **Investigate remaining synchronous readbacks.** Cold snapshots and large edits can still read whole tiles. If traces show stalls, prototype a bounded pixel-buffer queue with fences. Keep commit order, immediate undo and lifecycle flush correct. Use the existing timelapse capture code as a reference.
- **Profile lifecycle saves.** `MainActivity.onPause` waits for GL, timelapse and autosave. Measure the worst case before changing it. Move work earlier where possible and test immediate backgrounding, process death and recovery of the latest stroke.
- **Test the release on more GPUs.** Cover framebuffer-fetch fallback, wet paint, impasto, erasing, tile boundaries, long strokes and rapid tip changes. Compare memory under pressure and sustained drawing after the tablet warms up.

## Maintenance and later features

- Split preview rendering and preset editing out of `BrushParameterControls.kt`. Separate input routing in `MiltonCanvasView.kt`, document coordination in `CanvasViewModel.kt` and render passes in `GlSceneRenderer.kt`. Make each extraction independently testable.
- Remove the hardcoded signing fallback in `app/build.gradle.kts`. Keep the existing production certificate and verify upgrade compatibility. Keep secrets out of Git and fail clearly when release signing is unavailable.
- Later candidates include smudge and blending, rulers and perspective guides, PSD import/export and non-destructive adjustment layers. Evaluate each separately against pen latency, document compatibility and UI complexity.

## Repository and verification

Kotlin sources live under `app/src/main/java/app/goodboy13/milton/`. Rust lives under `native/milton_core/src/`. Inspect `core/gl`, `core/history`, `core/tile`, `core/layer`, `core/storage` and `core/timelapse` as needed.

- Follow the project instructions. With `.codegraph/` present, call `codegraph_explore` or `codegraph_node` before searching or reading source. The CLI equivalents are `codegraph explore` and `codegraph node`.
- Use focused interfaces and explicit states. Keep Git commits atomic. Preserve unrelated local changes.
- Build the host Rust library before JVM tests whenever JNI changes. The Android build also generates the tracked arm64 library. Verify any binary diff belongs to the source change.

```powershell
git status --short --branch
codegraph explore "MiltonTabletUi CanvasUiState CanvasUiActions"
cargo build --offline --manifest-path native/milton_core/Cargo.toml
cargo test --offline --manifest-path native/milton_core/Cargo.toml
.\gradlew.bat --offline :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleRelease
git diff --check
```

The v1.0.45 baseline passed **159 JVM tests in each build variant and 68 Rust tests**. Follow the [tablet benchmark instructions](performance-v1.0.45.md) for rendering changes. Use a fresh disposable project for drawing tests. Verify release signing and increment the version code before shipping a new release.
