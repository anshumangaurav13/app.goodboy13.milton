# Milton for Android

<p align="center">
  <img src="app/src/main/ic_launcher-playstore.png" width="128" height="128" alt="Milton Logo" />
</p>

<p align="center">
  <strong>Distraction-Free Infinite Canvas Sketching for Android Tablets</strong>
</p>

<p align="center">
  <a href="#features"><img src="https://img.shields.io/badge/Platform-Android%208.0%2B%20(API%2026%2B)-brightgreen.svg" alt="Platform" /></a>
  <a href="#features"><img src="https://img.shields.io/badge/Input-Active%20Stylus%20%2B%20Touch-orange.svg" alt="Input" /></a>
  <a href="https://github.com/anshumangaurav13/app.goodboy13.milton/releases/latest"><img src="https://img.shields.io/badge/Download_APK-Latest_Release-0969DA?style=flat-square&logo=android&logoColor=white" alt="Download Latest Release APK" /></a>
</p>

---

## Overview

**Milton** is a fast, distraction-free infinite canvas sketching app designed specifically for Android tablets and active styluses (S-Pen, Xiaomi Pen, Lenovo Precision Pen, and universal active styluses).

Never worry about canvas boundaries or fixed resolutions again. Just pick up your stylus and sketch freely across an endless workspace that lets you zoom, pan, and rotate smoothly at any scale without losing clarity.

<p align="center">
  <img src="docs/screenshot.png" alt="Milton Tablet Canvas Interface" width="90%" />
</p>

---

## Features

- **Infinite Sketching Canvas**:
  - Boundless workspace without borders, page edges, or fixed pixel boundaries.
  - Fluid multi-touch pan, smooth zoom, and continuous canvas rotation.
  - Instant horizontal canvas flip to check proportions and symmetry.

- **Natural Stylus Response**:
  - Ultra-low latency pen strokes via front-buffered rendering.
  - Strict hardware palm rejection: fingers navigate while your stylus exclusively sketches.
  - Pressure sensitivity with customizable Bézier response curves for both stroke size and opacity.

- **Focused Toolset**:
  - **Pencil, Pen, Paintbrush, & Eraser** tuned for sketching, linework, and shading.
  - **Lasso & Free Transform**: Draw around any part of your sketch to move, scale, or rotate it across single or multiple layers.
  - **Eyedropper** with real-time screen reticle sampling.

- **Layers & Focus**:
  - Clean multi-layer workflow with opacity adjustments and drag-and-drop reordering.
  - Zen Mode for a completely uncluttered, full-screen sketching experience.

- **Fast Export & Saving**:
  - High-resolution offscreen PNG export.
  - Lightweight `.milton` project files with debounced autosave.
  - Full hardware keyboard shortcut support for rapid desktop-grade workflows.

---

## Floating controls

- Tap the selected pencil or eraser for size and opacity. Drag either value on the rail to adjust it directly.
- Tap the grip to switch hands, or drag it to place the rail. Milton remembers the position.
- Tap the color swatch for the palette or hold it for the eyedropper. Tap zoom or rotation to cycle values, or hold to lock.
- The document menu offers **Dark theme** and **Hide while drawing**. Controls return after a short pause between strokes.

## Brush Studio

Hold a tool or tap the sliders icon in the quick panel to open Brush Studio. Start with **Hard Pencil** for construction lines, **Sketch Pencil** for contours and hatching, or **Soft Graphite** for broad shading. Tilt the stylus across the stroke to widen the mark.

Choose a preset, then tap a **Tip** thumbnail below the stroke preview to change its shape.

- For a non-round tip, drag **Tip angle** or tap it to enter a clockwise rotation. At 0° the stamp keeps its original cut. For example, 30° makes the Chisel horizontal.
- **Follow stylus** aligns the tip with the direction the pen leans. It defaults on for Sketch Pencil, Soft Graphite, Brush Pen, Charcoal, Marker, Watercolor and Painterly Oil. **Tip offset** adds a rotation to that direction. Near vertical, the tip holds its last reliable angle. A new stroke starts at the fixed angle if the pen is upright or lacks orientation data.
- **Save** stores the shape, angle and follow setting in a custom preset. Paper rotation stays independent. After an upgrade, tap a factory preset to load its new pressure curves and settings. Older custom presets keep the round tip.

[Compare all ten brush strokes and eight tips](docs/brush-strokes.png)

The comparison uses simulated pressure and tilt with the native stroke engine and OpenGL ES dab shader. The right column shows each tip at a fixed size and hardness. The samples omit the final wet paint compositing pass.

---

## Requirements

- **OS**: Android 8.0 (API 26) or newer (optimized for tablets)
- **Input**: Active pressure-sensitive stylus and multi-touch display

---

## License

Copyright (c) 2026. All rights reserved.
