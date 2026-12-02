# Edition 311 — Interactive 3D Blocking Drag, Offline Visual Storyboard Sheet & Studio Hub Command Center (Phase 17)

2026-12-02 · [Edition 310 (Phase 16)](README-310.md) · [Offline walkthrough](docs/readmes/311/index.html) · [Install guide](docs/INSTALL.md) · [Full history](docs/readmes/INDEX.md)

Edition 311 adds **Phase 17** to **Fraynix Agent Workspace**, making the 100% offline creative production studio faster to direct visually and reachable in a single click from the main desktop workspace:

1. **Interactive Overhead `S`/`E` Waypoint Dragging + Inline `+ Prop` / `+ Beat`** — Inside `PrevisStudioV2`, directors can now grab any actor’s **`S` (start)** or **`E` (end)** waypoint handle directly on the Overhead map (`pointerdown` / `pointermove` / `pointerup`) and watch **Director**, **Actor A POV**, **Actor B POV**, and **Overhead** re-block simultaneously in real time, plus spawn extra stage props (`+ Prop`) and shot beats (`+ Beat`) directly from the toolbar without editing JSON.
2. **Offline Visual Storyboard & Cast-Sheet Generator (`StoryboardExporterV2`)** — Compiles any saved 3D Previs scene (`storyboard.generate` tool or `POST /api/v2/storyboard/generate`) into a self-contained, print-ready HTML + inline SVG production sheet featuring pillar cast silhouettes, per-beat overhead blocking trajectory diagrams, camera rigs, durations, and `480p → 1080p/4K` studio recipe tags (`cartoon-director`, `story-short`, `comic-strip`, `8bit`, `explainer`), verified by SHA-256 and opened directly on the Creation Canvas.
3. **STUDIO HUB Agency Command Center Strip** — Adds a compact, always-visible **STUDIO HUB** bar directly above the Autonomous Agent composer (`#v2-command-center`) giving one-click access to **Previs**, **Storyboard**, **5-Stage**, and **Probe Studios** — plus fixes the 4-tab alignment in the Agency Suite drawer (`Memory / Vault`, `Automations`, `Model Router`, `NOMAD & Packs`).

---

## Live Rendered Screenshots (Captured Directly via Electron)

### Interactive 3D Pillar Previs — Live `S`/`E` Waypoint Dragging & `+ Prop` / `+ Beat`
![Live Electron screenshot of Edition 311 3D Pillar Previs Studio showing draggable S/E waypoint handles in Overhead, + Prop and + Beat controls, and newly spawned Prop 4 across all 4 quad panels](docs/readmes/311/previs-draggable-blocking-live.png)

### Offline Visual Storyboard & Cast Sheet (HTML + Inline SVG Blocking Diagrams)
![Live Electron screenshot of Edition 311 StoryboardExporterV2 showing cast silhouette strip and 3 beat cards with inline SVG overhead blocking diagrams and 480p to 1080p/4K recipe badges](docs/readmes/311/storyboard-sheet-live.png)

---

## Key Phase 17 Modules & Controls

| Capability | Source Module | How to Trigger |
| --- | --- | --- |
| **Offline Visual Storyboard & Cast Sheet** (`storyboard.generate`) | [StoryboardExporterV2.java](workspace-engine/src/main/java/fraymus/workspace/StoryboardExporterV2.java) | Click **STUDIO HUB → Storyboard**, or **NOMAD & Packs → Storyboard**, or invoke `storyboard.generate` from Autonomous Agent (v2) |
| **Interactive `S`/`E` Dragging + `+ Prop` / `+ Beat`** | [PrevisStudioV2.java](workspace-engine/src/main/java/fraymus/workspace/PrevisStudioV2.java) | Open any 3D Previs artifact on Creation Canvas, drag any `S`/`E` dot in Overhead, or click **+ Prop** / **+ Beat** |
| **STUDIO HUB Command Center & 4-Tab Suite Fix** | [agency-suite-v2.js](workspace-desktop/renderer/agency-suite-v2.js), [agency-suite-v2.css](workspace-desktop/renderer/agency-suite-v2.css), [main.cjs](workspace-desktop/main.cjs) | Visible directly above the **Autonomous Agent (v2)** bar (`Previs`, `Storyboard`, `5-Stage`, `Probe Studios`) |
| **HTTP Endpoint & Core Tool Wiring** | [WorkspaceServer.java](workspace-engine/src/main/java/fraymus/workspace/WorkspaceServer.java), [AgentRuntimeV2.java](workspace-engine/src/main/java/fraymus/workspace/AgentRuntimeV2.java) | `POST /api/v2/storyboard/generate` and `v2:storyboardGenerate` desktop IPC |
| **Phase 17 Automated Tests** | [Phase17StoryboardAndCommandCenterTest.java](workspace-engine/src/test/java/fraymus/workspace/Phase17StoryboardAndCommandCenterTest.java) | Verifies interactive `S`/`E` drag & `+ Prop`/`+ Beat` hooks, `storyboard.generate` SVG beat panels, cast sheet, and SHA-256 verification |

---

## Phases 1–17 Progress Summary

- **Phases 1–9** ([Edition 307](README-307.md)): GPU unlock, OpenAI-compatible loopback client, SSE bus, scoped FS/Git/Shell/MCP, ReAct runtime, Skill Studio, `Ctrl+K` tool runner, Browser/Canvas/Vision bridge, Semantic Memory Vault, PDF RAG, offline automations, and Multi-Model Role Router.
- **Phases 10–14** ([Edition 308](README-308.md)): Native 3D Spatial tools + sample loader, green/red visual diffs + undo checkpoints + live Ollama VRAM Unload, Critic/Verifier teams + 8B–14B tool repair, AST/Office RAG + loopback **Project NOMAD** bridge, vision pixel diff, 100% offline voice, Trust Profiles, and signed `.fraynix-pack` bundles.
- **Phase 15** ([Edition 309](README-309.md)): 3D Pillar-Blockout Previs Studio, Unified Multi-Studio Hub (`fraymus-video-studio :8790`, `fraymus-fly-io :3001`, `chandra-fraymus :3000`), Quick-Start Creative Mode Bar, and local Brief Refiner.
- **Phase 16** ([Edition 310](README-310.md)): End-to-end 5-stage `ProductionPipelineV2`, browser-native **480p WebM Proxy Recorder**, **2×2 Quadrant Extractor**, automatic **Previs → Verified `.glb` Room**, and **Previs → Playable HTML5 Game Vertical Slice**.
- **Phase 17 (Edition 311 — Current)**: Interactive **Overhead `S`/`E` Waypoint Dragging** + inline **`+ Prop`/`+ Beat`**, offline **Visual Storyboard & Cast-Sheet Generator** (`StoryboardExporterV2`), and the one-click **STUDIO HUB** desktop Agency Command Center strip.

---

## Verification Matrix (Edition 311)

| Suite | Coverage | Result |
| --- | --- | --- |
| `npm.cmd --prefix workspace-desktop test` | 35 suites (renderer integrity manifest, policy, shell, Edition 306 handoffs, all v2 panels) | **192 / 192 passed** |
| `./gradlew verifySourceIsolation` | Module boundary & source isolation guardrails | **Passed** |
| `./gradlew :factory-models:verifyModels` | Ollama `/api/chat`, `/api/embed`, `/api/ps`, OpenAI-compatible loopback SSE | **Passed** |
| `./gradlew :workspace-engine:test` (Phases 1–17 + Core) | 16 test classes (`Phase1`–`Phase17`, `Agency043`, `CreationPlanner044`, `LocalModelAdmission`) | **44 / 44 passed** |
| Live Electron Captures | 2 live offscreen Electron renders (`previs-draggable-blocking-live.png`, `storyboard-sheet-live.png`) | **Verified** |

[Main README](README.md) · [Previous edition (310)](README-310.md) · [Offline walkthrough](docs/readmes/311/index.html) · [Full edition index](docs/readmes/INDEX.md)
