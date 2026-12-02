# Edition 314 — Closed-Loop Canvas Sync, 5 Scene Templates, Muxed WebM/SRT/Blender Exports & 32-Tool Intent Routing (Phases 20–21)

2026-12-02 · [Edition 313 (Phase 19)](README-313.md) · [Offline walkthrough](docs/readmes/314/index.html) · [Install guide](docs/INSTALL.md) · [Full history](docs/readmes/INDEX.md)

Edition 314 implements **Phases 20 and 21** sequentially from an independent full-stack architecture & UX audit of **Fraynix Agent Workspace**:

### Phase 20 — Closed-Loop Studio Persistence, 5 Templates, CSP Audio Fix & Lean 2-Row STUDIO HUB
1. **Creation Canvas Audio CSP Fix (`WorkspaceServer.java`)** — Added `media-src 'self' data: blob:;` (and `img-src ... blob:`) to the `/artifact/` Content-Security-Policy header so offline PCM `.wav` stems and `<audio>` players work natively inside the isolated Creation Canvas.
2. **Zero-Trust Closed-Loop Canvas ↔ Java Persistence (`#fraynix-live-state` + `v2:canvasSyncPrevis`)** — Both `PrevisStudioV2` and `CutlistStudioV2` mirror live edits (dragged `S`/`E` waypoints, `+ Prop`, `+ Beat`, edited Dialogue & Foley cues, plus dynamic in-browser EDL rebuilds) into `<script id="fraynix-live-state">`. Clicking **Save Canvas** reads that DOM state from the trusted Electron host and persists it directly via `POST /api/v2/previs/update` so downstream Storyboards, Cutlists, WAV Stems, and Bundles inherit every edit — without granting untrusted artifacts any API authority.
3. **5 Built-In Offline Creative Templates & Project Lifecycle (`previs.create` + `previs.delete`)** — Shipped `market-chase`, `sci-fi-corridor`, `dialogue-two-shot`, `game-arena`, and `explainer-stage` templates plus full project deletion.
4. **Redesigned 2-Row STUDIO HUB & Live SSE Timeline (`agency-suite-v2.js`, `app.js`)** — Replaced the flat 8-button strip with a 2-row studio bar featuring an active **Project switcher**, **Recipe selector**, **`+ New` template creator**, **Save Canvas** sync button, live **green/gray health dots** (`NOMAD`, `Video`, `Fly`, `Chandra`), a **Saved Bundles & Pipelines** drawer with 1-click Re-Dispatch, and fixed `v2:agency.v2.*` SSE logging in `app.js`.

### Phase 21 — Pro Multi-Format Exports, 8-Palette Stereo WAV & Focused 32-Tool Local-Model Routing
5. **11-File Pro SHA-256 Bundles (`CutlistStudioV2.java`)** — Every exported bundle under `runtime-v2/bundles/<bundleId>/` now ships with:
   - **`subtitles.srt`** (SubRip captions synced to beat timestamps)
   - **`shotlist.csv`** (RFC 4180 production shotlist spreadsheet)
   - **`assemble-blender.py`** (pure-Java generated Blender 3.x/4.x `bpy` Python script reconstructing the stage floor, props, 24fps keyframed pillar cast, camera markers, and VSE `foley-mix.wav` track!)
   - Plus `previs.json`, `storyboard.html`, `cutlist.html`, `timeline.edl`, `foley-mix.wav`, `video-studio-recipe.json`, `nomad-production-bible.md`, and `manifest.json`.
6. **Muxed Audio+Video WebM Animatic Recorder & 8-Palette Stereo WAV (`CutlistStudioV2.java`, `OfflineAudioRendererV2.java`)** — Combines `canvas.captureStream(24)` + `AudioContext.createMediaStreamDestination()` into a single muxed `.webm` download right inside NLE Cutlist Studio, adds `Export .srt`, raises WAV stem duration cap to 120s, adds 4 new foley palettes (`alarm_klaxon`, `rain_ambience`, `door_slam`, `crowd_murmur`), and supports optional 2-channel stereo panning (`stereo: true`).
7. **Focused Local-Model Intelligence (`AgentRuntimeV2.java`, `SkillRegistryV2.java`, `agent-v2-panel.js`)** — Fixed dropped `skillSlug` forwarding on Creative Mode pills, updated seeded playbooks & `DEFAULT_SYSTEM_PROMPT` with Phases 16–20 tools, and refactored `selectModelTools()` to enforce **`<= 32` direct tool schemas** via lightweight intent-aware routing — cutting prompt overhead roughly in half for fast, accurate 8B–14B local models.

---

## Live Rendered Screenshots (Captured Directly via Electron)

### Phase 20 — `sci-fi-corridor` Template (`Station Alpha Escape` · `2.39:1` Cinemascope)
![Live Electron screenshot of Edition 314 Sci-Fi Corridor template showing Cryo Pod, Laser Barrier, Airlock Hatch, Pilot, and Drone Guard in 2.39:1](docs/readmes/314/scifi-corridor-template-live.png)

### Phase 21 — Upgraded Offline NLE Cutlist Studio (`Record Muxed WebM`, `Export .srt`, `alarm_klaxon` & `door_slam` Foley)
![Live Electron screenshot of Edition 314 Offline NLE Cutlist Studio with Record Muxed WebM, Export .srt, Sci-Fi Alarm Klaxon foley, and CMX 3600 EDL Preview](docs/readmes/314/muxed-nle-pro-exports-live.png)

---

## Verification Matrix (Edition 314 — Phases 1–21)

| Suite | Coverage | Result |
| --- | --- | --- |
| `npm.cmd --prefix workspace-desktop test` | 35 suites (77-file `source-integrity.cjs` manifest intact, policy, shell, Edition 306 handoffs, all v2 panels) | **192 / 192 passed** |
| `./gradlew verifySourceIsolation` | Module boundary & source isolation guardrails | **Passed** |
| `./gradlew :factory-models:verifyModels` | Ollama `/api/chat`, `/api/embed`, `/api/ps`, OpenAI-compatible loopback SSE | **Passed** |
| `./gradlew :workspace-engine:test` (Phases 1–21 + Core) | 20 test classes (`Phase1`–`Phase21`, `Agency043`, `CreationPlanner044`, `LocalModelAdmission`) | **50 / 50 passed** |
| Live Electron Captures | 2 live offscreen Electron renders (`scifi-corridor-template-live.png`, `muxed-nle-pro-exports-live.png`) | **Verified** |

[Main README](README.md) · [Previous edition (313)](README-313.md) · [Offline walkthrough](docs/readmes/314/index.html) · [Full edition index](docs/readmes/INDEX.md)
