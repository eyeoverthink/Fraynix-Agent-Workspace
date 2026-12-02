# Edition 310 — 5-Stage Offline Production Pipeline, 480p WebM Proxy Recorder & Playable Vertical Slice Compiler (Phase 16)

2026-12-02 · [Edition 309 (Phases 1–15)](README-309.md) · [Offline walkthrough](docs/readmes/310/index.html) · [Install guide](docs/INSTALL.md) · [Full history](docs/readmes/INDEX.md)

Edition 310 adds **Phase 16** to **Fraynix Agent Workspace**, connecting ideation directly to deterministic multi-format production outputs in a single offline click or tool call (`pipeline.run`):

1. **Brief & Continuity Lock** — Locks genre, aspect ratio, short beat limits (`≤ 12s`), clean pillar silhouettes, and 480p-first proxy discipline.
2. **Upgraded 3D Pillar-Blockout Previs Studio** — Adds a live browser **480p WebM Proxy Video Recorder** (`MediaRecorder` via `canvas.captureStream(24)` — zero external FFmpeg needed for proxy clips) and a **2×2 Quad Quadrant Extractor** (`Extract Quad PNGs` saving Director, Actor A POV, Actor B POV, and Overhead separately).
3. **Verified Parametric 3D `.glb` Room** — Materializes the exact stage footprint into a mesh-verified binary glTF 2.0 `.glb` room inside `EnvironmentStore` (ready for 3D viewport inspection, 2D floor-plan slicing, and Height Layers).
4. **Playable HTML5 Vertical Slice Compiler** — Compiles the exact same Previs cast, props, collision obstacles, pursuing AI, and Dock Goal into a runnable WASD / Arrow-key game prototype on Fraynix’s Creation Canvas.
5. **Signed Multi-Studio Manifest (SHA-256)** — Exports a `fraymus-video-studio` Cast Sheet & recipe script (`cartoon-director` / `story-short` / `8bit`) alongside a SHA-256 verified production manifest persisted under `runtime-v2/pipelines/`.

---

## Live Rendered Screenshots (Captured Directly via Electron)

### Stage 2 — 3D Pillar Previs Studio (`Record 480p WebM` + `Extract Quad PNGs`)
![Live Electron screenshot of Edition 310 3D Pillar Previs Studio in 2x2 Quad Split mode with 480p WebM Recorder and Quadrant Extractor](docs/readmes/310/previs-quad-recorder-live.png)

### Stage 3 — Verified Parametric 3D `.glb` Room → 2D Floor Plan Cut (`1.2 m`)
![Live Electron screenshot of the Stage 3 verified parametric 3D room GLB sliced at 1.2m with 7 wall meshes, 2400 verified cells, and 0 open edges](docs/readmes/310/floorplan-stage3-verified-live.png)

### Stage 4 — Auto-Compiled Playable HTML5 Game Vertical Slice
![Live Electron screenshot of the Playable Game Vertical Slice compiled from the exact same Neon Harbor Escape Previs scene](docs/readmes/310/playable-game-vertical-slice-live.png)

---

## Key Phase 16 Modules & Controls

| Capability | Source Module | How to Trigger |
| --- | --- | --- |
| **5-Stage Production Pipeline** (`pipeline.run`, `pipeline.list`, `pipeline.read`) | [ProductionPipelineV2.java](workspace-engine/src/main/java/fraymus/workspace/ProductionPipelineV2.java) | Click **Memory, Automations, Router & NOMAD → NOMAD & Packs → Run 5-Stage Pipeline**, or ask Autonomous Agent (v2) to run `pipeline.run` |
| **Live 480p WebM Proxy Recorder & 2×2 Quadrant Extractor** | [PrevisStudioV2.java](workspace-engine/src/main/java/fraymus/workspace/PrevisStudioV2.java) | Open any Previs artifact on Creation Canvas and click **Record 480p WebM** or **Extract Quad PNGs** |
| **Playable Vertical Slice Compiler** | [ProductionPipelineV2.java](workspace-engine/src/main/java/fraymus/workspace/ProductionPipelineV2.java) | Generated automatically as Stage 4 (`Playable · <Title>`) and opened immediately on Creation Canvas |
| **Desktop IPC & Suite Controls** | [main.cjs](workspace-desktop/main.cjs), [agency-suite-v2.js](workspace-desktop/renderer/agency-suite-v2.js) | One-click **3D Previs** & **Run 5-Stage Pipeline** buttons right next to **Probe NOMAD & Studios** |
| **Phase 16 Automated Tests** | [Phase16ProductionPipelineTest.java](workspace-engine/src/test/java/fraymus/workspace/Phase16ProductionPipelineTest.java) | Verifies all 5 stages, verified `.glb` materialization, WebM/Quad HTML generation, Playable Game compilation, and SHA-256 manifest reload |

---

## Phases 1–16 Progress Summary

- **Phases 1–9** ([Edition 307](README-307.md)): GPU unlock, OpenAI-compatible loopback client, SSE bus, scoped FS/Git/Shell/MCP, ReAct runtime, Skill Studio, `Ctrl+K` tool runner, Browser/Canvas/Vision bridge, Semantic Memory Vault, PDF RAG, offline automations, and Multi-Model Role Router.
- **Phases 10–14** ([Edition 308](README-308.md)): Native 3D Spatial tools + sample loader, green/red visual diffs + undo checkpoints + live Ollama VRAM Unload, Critic/Verifier teams + 8B–14B tool repair, AST/Office RAG + loopback **Project NOMAD** bridge, vision pixel diff, 100% offline voice, Trust Profiles, and signed `.fraynix-pack` bundles.
- **Phase 15** ([Edition 309](README-309.md)): 3D Pillar-Blockout Previs Studio, Unified Multi-Studio Hub (`fraymus-video-studio :8790`, `fraymus-fly-io :3001`, `chandra-fraymus :3000`), Quick-Start Creative Mode Bar, and local Brief Refiner.
- **Phase 16 (Edition 310 — Current)**: End-to-end 5-stage `ProductionPipelineV2`, browser-native **480p WebM Proxy Recorder**, **2×2 Quadrant Extractor**, automatic **Previs → Verified `.glb` Room**, and **Previs → Playable HTML5 Game Vertical Slice**.

---

## Verification Matrix (Edition 310)

| Suite | Coverage | Result |
| --- | --- | --- |
| `npm.cmd --prefix workspace-desktop test` | 35 suites (renderer integrity manifest, policy, shell, Edition 306 handoffs, all v2 panels) | **192 / 192 passed** |
| `./gradlew verifySourceIsolation` | Module boundary & source isolation guardrails | **Passed** |
| `./gradlew :factory-models:verifyModels` | Ollama `/api/chat`, `/api/embed`, `/api/ps`, OpenAI-compatible loopback SSE | **Passed** |
| `./gradlew :workspace-engine:test` (Phases 1–16 + Core) | 15 test classes (`Phase1`–`Phase16`, `Agency043`, `CreationPlanner044`, `LocalModelAdmission`) | **43 / 43 passed** |
| Live Electron Captures | 3 live offscreen Electron renders (`previs-quad-recorder-live.png`, `floorplan-stage3-verified-live.png`, `playable-game-vertical-slice-live.png`) | **Verified** |

[Main README](README.md) · [Previous edition (309)](README-309.md) · [Offline walkthrough](docs/readmes/310/index.html) · [Full edition index](docs/readmes/INDEX.md)
