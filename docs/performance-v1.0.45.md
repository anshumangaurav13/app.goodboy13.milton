# Milton 1.0.45 performance checks

On the TB520FU tablet, the mean of 30 paired per-tip medians fell from **50.53 ms to 36.77 ms** for a 1,280-dab stroke, a 27.2% reduction. All 15 tips produced the same RGBA tile CRC32 values across the two renderers in both runs. These are dense offscreen stroke timings. They do not measure end-to-end pen latency, display refresh rate or sustained FPS.

## How to rerun the device check

The benchmark has its own app ID, storage and launcher. The benchmark activity uses a 1×1 EGL pbuffer and renders into a disposable 512×512 tile. OpenGL ES 3 and the arm64 native library are required. Run with a single authorized tablet connected, or set ANDROID_SERIAL.

```powershell
.\gradlew.bat :app:assembleBenchmark
adb install -r app/build/outputs/apk/benchmark/app-benchmark.apk
adb shell am start -W -n app.goodboy13.milton.benchmark/app.goodboy13.milton.RenderBenchmark
adb logcat -d -s MiltonBench:I
```

Check the newest run for PASS. It prints each checksum, median and p90 in microseconds and the small-edit GPU readback count. The standalone benchmark discards two of 13 samples. It checks that each rendered tile contains ink, compares decompressed autosave pixels with the actual GPU tile, and exercises erase, a second small edit, consecutive undo, redo and disk eviction/restore. Its scratch tiles live under the benchmark app's probe directory. The normal launcher of this build uses separate projects from regular Milton.

## Paired measurements

For this release comparison only, the test build included the old `GlSceneRenderer` and `DabShader` from `0df3c61` alongside the optimized renderer. Both used the same GL context, tile pool, dab stream and device. Each pair alternated which renderer went first. We discarded four warm-up pairs and took the median of the remaining eleven for each tip. Timing started after clearing the tile and waiting for the GPU. It ended after stamping the whole ring and calling `glFinish`. Checksums, history operations and disk swap were outside the timer. The shipping app and the standalone benchmark omit the reference implementation.

| Tip | Old 1 (ms) | New 1 (ms) | Old 2 (ms) | New 2 (ms) |
|---|---:|---:|---:|---:|
| Round | 52.374 | 39.285 | 57.242 | 45.818 |
| Graphite | 61.116 | 47.432 | 58.538 | 45.052 |
| Flat lead | 58.410 | 40.875 | 60.786 | 41.839 |
| Charcoal | 52.118 | 43.563 | 53.798 | 44.146 |
| Pointed | 58.704 | 41.809 | 57.210 | 39.600 |
| Chisel | 57.860 | 38.445 | 59.615 | 43.090 |
| Filbert | 28.468 | 20.318 | 28.596 | 19.242 |
| Bristle | 45.415 | 32.743 | 48.013 | 31.162 |
| Ballpoint | 47.601 | 32.558 | 49.781 | 33.424 |
| Flat brush | 49.915 | 32.349 | 49.465 | 35.998 |
| Round bristle | 52.226 | 37.228 | 51.856 | 36.688 |
| Palette knife | 50.608 | 36.620 | 47.483 | 37.044 |
| Fountain nib | 45.555 | 32.710 | 46.250 | 32.500 |
| Stub nib | 46.269 | 35.117 | 46.809 | 35.206 |
| Rough chalk | 45.788 | 34.984 | 47.891 | 36.335 |

The 12 px radius follow-up mark read a 30×30 RGBA8 patch including padding, or **3,600 bytes**. The prior implementation would read two 512×512 RGBA8 images, or 2,097,152 bytes, for a populated tile. Savings depend on cache hits and how much of the tile changes. A cold capture, large change or full-tile operation can still require a full read.

The tablet requested 384 array slices instead of 512, reducing nominal array capacity by 128 MiB. Device memory accounting can differ from the requested storage. Visible tiles remain protected from eviction, so the working set can exceed this target.

## Other release checks

- 159 Android unit tests passed in each of debug and release. All 68 Rust tests passed.
- The signed release APK was 4,646,061 bytes. The earlier unshrunk 1.0.44 comparison APK was 14,699,460 bytes.
- On the separate test canvas, a simulated stylus stroke changed the sampled ink count from 1,017 to 1,928. Undo restored 1,017 and redo restored 1,928. A final undo removed the test mark.
- The tablet accepted the production update in place. Version 48 initialized the texture array, framebuffer fetch, multiply MRT and paint MRT shaders. Physical pen feel remains a subjective check.
