# Edition 312 — Offline NLE Animatic & Multi-Track Cutlist Studio, Persistent Previs Sync & SHA-256 Studio/NOMAD Packager (Phase 18)

2026-12-02 · [Edition 311 (Phase 17)](README-311.md) · [Offline walkthrough](docs/readmes/312/index.html) · [Install guide](docs/INSTALL.md) · [Full history](docs/readmes/INDEX.md)

Edition 312 adds **Phase 18** to **Fraynix Agent Workspace**, completing the full offline creative pipeline from 3D blocking through an interactive multi-track NLE animatic editor, industry-standard **CMX 3600 `.edl`** export, and SHA-256 signed multi-studio & **Project NOMAD** production bundles:

1. **Offline NLE Animatic & Multi-Track Cutlist Studio (`CutlistStudioV2`)** — Compiles any saved 3D Previs scene (`cutlist.compile` or `POST /api/v2/cutlist/compile`) into an interactive, 24fps browser-native NLE Animatic Player opened directly on the Creation Canvas:
   - **4 Synchronized Tracks**: `V1 VIDEO` beats, `V2 CAMERA` rig cues, `A1 DIALOGUE` editable narration/caption cues, and `A2 FOLEY` procedural offline WebAudio SFX (`footsteps_gravel`, `whoosh_pass`, `dock_ambient_sting`, `synth_pulse` — 100% synthesized via Web Audio API with zero external sound files).
   - **Live 24fps SMPTE Timecode HUD & Viewfinder**: Rule-of-thirds guides, safe frame, live audio VU meter, beat scrubber, and clickable track clips.
   - **Genuine CMX 3600 `.edl` & Cutlist JSON Export**: Generates non-drop-frame `01:00:00:00` SMPTE Edit Decision Lists directly importable into **Blender VSE**, **DaVinci Resolve**, **Kdenlive**, or **Premiere Pro**.
2. **Persistent Previs Blocking Sync (`previs.update`)** — Persists director edits (dragged `S`/`E` waypoints, added props like `Laser Gate`, adjusted beat durations, and cast tweaks) back to `runtime-v2/previs/<id>.json` (`POST /api/v2/previs/update`), plus adds a one-click **`Export JSON`** button directly in the 3D Previs toolbar so updated scenes immediately flow into Storyboards, NLE Cutlists, and 5-Stage Pipelines.
3. **SHA-256 Multi-Studio & Project NOMAD Bundle Packager (`studio.exportBundle`, `studio.listBundles`)** — Packages the entire production into a verified offline bundle folder under `runtime-v2/bundles/<bundleId>/` containing:
   - `previs.json`, `storyboard.html`, `cutlist.html`, `timeline.edl`, `video-studio-recipe.json` (ready for `fraymus-video-studio :8790`), `nomad-production-bible.md` (formatted for **Project NOMAD FlatNotes :8085**), and `manifest.json` with per-file and top-level SHA-256 digests.
4. **Expanded STUDIO HUB Command Strip** — Adds one-click **`Cutlist`** and **`Bundle`** controls right alongside **`Previs`**, **`Storyboard`**, **`5-Stage`**, and **`Probe Studios`** above the Autonomous Agent composer.

---

## Live Rendered Screenshots (Captured Directly via Electron)

### Offline NLE Animatic & Multi-Track Cutlist Studio (24fps SMPTE + Procedural WebAudio Foley + CMX 3600 EDL)
![Live Electron screenshot of Edition 312 Offline NLE Animatic and Multi-Track Cutlist Studio with 24fps SMPTE HUD, Beat Cue Inspector, CMX 3600 EDL Preview, and V1/V2/A1/A2 timeline tracks](docs/readmes/312/nle-cutlist-studio-live.png)

### Persistent `previs.update` Blocking Sync & Live `Export JSON` Control
![Live Electron screenshot of Edition 312 3D Pillar Previs Studio showing the persisted Laser Gate prop, updated 4.5s Shot 1 beat, and Export JSON toolbar button](docs/readmes/312/previs-persisted-update-live.png)

---

## Key Phase 18 Modules & Controls

| Capability | Source Module | How to Trigger |
| --- | --- | --- |
| **Offline NLE Cutlist Studio & CMX 3600 EDL** (`cutlist.compile`) | [CutlistStudioV2.java](workspace-engine/src/main/java/fraymus/workspace/CutlistStudioV2.java) | Click **STUDIO HUB → Cutlist**, or **NOMAD & Packs → Cutlist NLE**, or invoke `cutlist.compile` |
| **SHA-256 Studio & Project NOMAD Bundle Packager** (`studio.exportBundle`, `studio.listBundles`) | [CutlistStudioV2.java](workspace-engine/src/main/java/fraymus/workspace/CutlistStudioV2.java) | Click **STUDIO HUB → Bundle**, or **NOMAD & Packs → Export Bundle**, or invoke `studio.exportBundle` |
| **Persistent Previs Blocking Update** (`previs.update` + `Export JSON`) | [PrevisStudioV2.java](workspace-engine/src/main/java/fraymus/workspace/PrevisStudioV2.java) | Click **Export JSON** inside 3D Previs, or invoke `previs.update` / `POST /api/v2/previs/update` |
| **Server Routes, Agent Tools & Desktop IPCs** | [WorkspaceServer.java](workspace-engine/src/main/java/fraymus/workspace/WorkspaceServer.java), [AgentRuntimeV2.java](workspace-engine/src/main/java/fraymus/workspace/AgentRuntimeV2.java), [main.cjs](workspace-desktop/main.cjs), [agency-suite-v2.js](workspace-desktop/renderer/agency-suite-v2.js) | `/api/v2/previs/update`, `/api/v2/cutlist/compile`, `/api/v2/studio/exportBundle`, `/api/v2/studio/bundles` |
| **Phase 18 Automated Tests** | [Phase18CutlistAndBundleTest.java](workspace-engine/src/test/java/fraymus/workspace/Phase18CutlistAndBundleTest.java) | Verifies `previs.update` disk persistence, 24fps SMPTE & CMX 3600 EDL generation, WebAudio NLE HTML, and 7-file SHA-256 bundle export |

---

## Phases 1–18 Progress Summary

- **Phases 1–9** ([Edition 307](README-307.md)): GPU unlock, OpenAI-compatible loopback client, SSE bus, scoped FS/Git/Shell/MCP, ReAct runtime, Skill Studio, `Ctrl+K` tool runner, Browser/Canvas/Vision bridge, Semantic Memory Vault, PDF RAG, offline automations, and Multi-Model Role Router.
- **Phases 10–14** ([Edition 308](README-308.md)): Native 3D Spatial tools + sample loader, green/red visual diffs + undo checkpoints + live Ollama VRAM Unload, Critic/Verifier teams + 8B–14B tool repair, AST/Office RAG + loopback **Project NOMAD** bridge, vision pixel diff, 100% offline voice, Trust Profiles, and signed `.fraynix-pack` bundles.
- **Phase 15** ([Edition 309](README-309.md)): 3D Pillar-Blockout Previs Studio, Unified Multi-Studio Hub (`fraymus-video-studio :8790`, `fraymus-fly-io :3001`, `chandra-fraymus :3000`), Quick-Start Creative Mode Bar, and local Brief Refiner.
- **Phase 16** ([Edition 310](README-310.md)): End-to-end 5-stage `ProductionPipelineV2`, browser-native **480p WebM Proxy Recorder**, **2×2 Quadrant Extractor**, automatic **Previs → Verified `.glb` Room**, and **Previs → Playable HTML5 Game Vertical Slice**.
- **Phase 17** ([Edition 311](README-311.md)): Interactive Overhead `S`/`E` Waypoint Dragging + inline `+ Prop`/`+ Beat`, offline **Visual Storyboard & Cast-Sheet Generator** (`StoryboardExporterV2`), and the **STUDIO HUB** desktop Command Center strip.
- **Phase 18 (Edition 312 — Current)**: **Offline NLE Animatic & Multi-Track Cutlist Studio** (24fps SMPTE HUD, procedural WebAudio Foley, CMX 3600 `.edl` export), persistent **`previs.update`** blocking sync, and **SHA-256 Multi-Studio & Project NOMAD Production Bundle Packager**.

---

## Verification Matrix (Edition 312)

| Suite | Coverage | Result |
| --- | --- | --- |
| `npm.cmd --prefix workspace-desktop test` | 35 suites (renderer integrity manifest, policy, shell, Edition 306 handoffs, all v2 panels) | **192 / 192 passed** |
| `./gradlew verifySourceIsolation` | Module boundary & source isolation guardrails | **Passed** |
| `./gradlew :factory-models:verifyModels` | Ollama `/api/chat`, `/api/embed`, `/api/ps`, OpenAI-compatible loopback SSE | **Passed** |
| `./gradlew :workspace-engine:test` (Phases 1–18 + Core) | 17 test classes (`Phase1`–`Phase18`, `Agency043`, `CreationPlanner044`, `LocalModelAdmission`) | **45 / 45 passed** |
| Live Electron Captures | 2 live offscreen Electron renders (`nle-cutlist-studio-live.png`, `previs-persisted-update-live.png`) | **Verified** |

[Main README](README.md) · [Previous edition (311)](README-311.md) · [Offline walkthrough](docs/readmes/312/index.html) · [Full edition index](docs/readmes/INDEX.md)
