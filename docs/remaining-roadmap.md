# Milton for Android · Handoff after v1.0.45

Start from local `main` in `D:\antigravityprojects\Milton`. The performance release is **1.0.45**, version code **48**. Its results are recorded at commit `1edac03`. Local commits were ahead of the remote at handoff. Check the current working tree before editing.

**Preserve brush feel.** Keep pressure curves, velocity response, smoothing, stroke prediction, tilt, dab spacing and existing preset defaults unchanged. Two earlier brush-response experiments were reverted. Keep new drawing aids optional and off by default.

The items below are proposals. The suggested next release is **v1.1, drawing workflow**, followed by **v1.2, Flipbook**. Start with the first small change and verify it on the tablet before expanding the scope.

## What already shipped

- Release code and resource shrinking, GPU-instanced dabs, partial undo readback, recent tile snapshots, safe eviction, adaptive texture allocation and shared paging limits.
- Fewer canvas UI updates, cached paper previews and batched brush preference saves.
- A separate `Milton Benchmark` app for device checks. Its projects are independent of regular Milton. **It contains real pen strokes. Preserve both installations and their data.** Use in-place updates. Never uninstall or clear storage to resolve a signing mismatch.
- The signed APK is in `archive/Milton-v1.0.45-performance-release.apk`. See [performance results and rerun instructions](performance-v1.0.45.md).

The TB520FU tablet produced matching RGBA checksums across all 15 tips in two paired runs. Mean dense-stroke time fell from 50.53 to 36.77 ms for 1,280 dabs. One small warm-cache edit read 3,600 bytes from the GPU. The signed APK was 4,646,061 bytes. These measurements cover specific workloads. End-to-end stylus latency, sustained frame pacing and subjective pen response still need separate checks.

## First task for the next session

> Implement a small v1.1 change in Milton. Show the active Sketch or Paint preset and the current layer in the bottom status bar. Tapping the preset opens the existing brush studio. Tapping the layer opens the existing Layers panel. Reuse the current panel state and actions. Preserve the flip indicator, zoom and rotation controls, narrow layouts, Zen mode, auto-hide and both rail positions. Keep a sensible tool-name fallback for Erase, Lasso and Liquify. Do not change brush dynamics, rendering or project storage. Test it, commit it separately and report the result.

Start at `ui/MiltonTabletUi.kt`, `ui/state/CanvasUiState.kt` and `ui/state/CanvasUiActions.kt`. Replace redundant text like `SKETCH // L1 LAYER 1` with something useful like `Soft Graphite · Layer 1`. Long names should truncate without pushing the viewport controls offscreen.

## v1.1 · Drawing workflow

| Priority | Feature | First useful version | Acceptance check |
|---|---|---|---|
| 1 | Brush favorites | Pin up to three presets on the existing tool rail. Allow replacing, unpinning and reordering them. | Pins survive restart, work on either side and recover gracefully when a custom preset is deleted. |
| 2 | Alpha lock | Add a per-layer lock for painting within existing opacity. Define eraser behavior explicitly. | Transparent pixels stay transparent and partially transparent edges retain alpha. Preview, commit, undo, redo and export agree. |
| 3 | Canvas bookmarks | Name and recall a view with its center, zoom, rotation and flip state. Add a small optional navigator for finding distant artwork. | Bookmarks survive project reload and split-screen resizing. Recalling a view leaves ink untouched. |
| 4 | Symmetry | Begin with a movable vertical or horizontal axis. Add radial repetition later. | Live preview and committed pixels agree. One undo removes the whole mirrored stroke. Test negative coordinates, rotated views and axis crossings. |
| 5 | Clipping masks | Let a layer use the alpha of the base layer below it. Define the behavior of a missing, hidden, reordered or deleted base. | Canvas, thumbnails, export and timelapse match after reorder, merge, undo and reopening. |
| 6 | Layer management | Duplicate a layer, then add collapsible groups with visibility and opacity. | Duplicates are independently editable. Group actions preserve stacking order and undo correctly. Respect the current 16-layer limit. |

### Brush studio and color

- Keep size, opacity, hardness, flow and spacing easy to reach. Group pressure curves, velocity curves, texture and paint physics under advanced controls. Remember opened sections and scroll position.
- Indicate which values differ from the selected preset. Offer a per-parameter reset and a whole-preset reset that preserves the saved custom preset.
- Add an optional thumb-side strip of recent colors. Reuse the existing recent-color history and support both handedness settings.
- Keep the current Alabaster and Charcoal themes. Review [existing canvas layout concepts](canvas-concepts.html) before adding another permanent toolbar.

### Motion worth trying

Use existing `MiltonMotion` tokens where practical. Treat these durations as starting values.

- Move the active tool highlight in about 120 ms. Switch the actual tool immediately.
- Crossfade the preset preview in about 150 ms. Reposition layer rows over about 180 ms after a reorder.
- Give undo and redo brief feedback near the controls. Avoid covering the artwork.
- Ease into a bookmarked view or reset. Cancel the transition immediately on touch or pen input and honor reduced-motion settings.
- Leave the live stroke path free of decorative animation. Recheck frame pacing while drawing with panels open.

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
