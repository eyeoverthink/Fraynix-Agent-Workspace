# Edition 313 — Pure-Java Offline PCM WAV Foley Stem Synthesizer, 8-File SHA-256 Bundles & Loopback NOMAD/Video Studio Dispatch (Phase 19)

2026-12-02 · [Edition 312 (Phase 18)](README-312.md) · [Offline walkthrough](docs/readmes/313/index.html) · [Install guide](docs/INSTALL.md) · [Full history](docs/readmes/INDEX.md)

Edition 313 adds **Phase 19** to **Fraynix Agent Workspace**, completing the end-to-end 100% offline audio & companion-studio handoff pipeline with zero external binaries or cloud APIs:

1. **Pure-Java Offline PCM `.wav` Foley Stem Synthesizer & Waveform Audition Deck (`OfflineAudioRendererV2`)** — Synthesizes real 16-bit 22,050Hz mono RIFF/WAVE `.wav` audio stems directly from any saved Previs / Cutlist timeline (`audio.renderWav` or `POST /api/v2/audio/renderWav`):
   - **Beat-Synchronized Procedural Foley**: Synthesizes rhythmic gravel footsteps (`footsteps_gravel`), cinematic pass whooshes (`whoosh_pass`), harmonic harbor stings (`dock_ambient_sting`), tension synth pulses (`synth_pulse`), cut-boundary transients, and ambient room tone with a soft `tanh` limiter.
   - **Interactive Waveform Audition Deck**: Opens live on the Creation Canvas with an embedded base64 HTML5 `<audio>` player, peak-accurate waveform visualization with SMPTE beat dividers, clickable cue cards, SHA-256 checksum, and one-click **Download `.wav` Stem**.
2. **8-File SHA-256 Signed Multi-Studio & Project NOMAD Bundles** — Upgrades `CutlistStudioV2.exportBundle` so every exported bundle under `runtime-v2/bundles/<bundleId>/` now ships with a real playable `foley-mix.wav` alongside `previs.json`, `storyboard.html`, `cutlist.html`, `timeline.edl`, `video-studio-recipe.json`, `nomad-production-bible.md`, and `manifest.json`.
3. **One-Click Loopback Companion Dispatch (`studio.dispatchBundle`)** — Pushes `nomad-production-bible.md` directly to a running local **Project NOMAD FlatNotes (`http://127.0.0.1:8085/api/notes`)** and submits `video-studio-recipe.json` to **`fraymus-video-studio` (`http://127.0.0.1:8790/api/render`)** while strictly refusing any non-loopback target and gracefully reporting `"offline_saved"` with exact local paths when companion studios are stopped.
4. **Expanded STUDIO HUB Command Strip** — Adds one-click **`WAV Stem`** and **`Dispatch`** buttons directly into **STUDIO HUB** and `NOMAD & Packs`.

---

## Live Rendered Screenshot (Captured Directly via Electron)

### Offline PCM WAV Foley Stem & Waveform Audition Deck (`22,050 Hz · 16-bit Mono · Zero External Binaries`)
![Live Electron screenshot of Edition 313 Offline PCM WAV Foley Stem and Waveform Audition Deck showing beat-synced footsteps, whoosh swell, and harbor sting waveforms with embedded HTML5 audio player and SHA-256 digest](docs/readmes/313/wav-foley-waveform-deck-live.png)

---

## Key Phase 19 Modules & Controls

| Capability | Source Module | How to Trigger |
| --- | --- | --- |
| **Pure-Java Offline `.wav` Foley Stem Synthesizer** (`audio.renderWav`) | [OfflineAudioRendererV2.java](workspace-engine/src/main/java/fraymus/workspace/OfflineAudioRendererV2.java) | Click **STUDIO HUB → WAV Stem**, or **NOMAD & Packs → WAV Foley Stem**, or invoke `audio.renderWav` |
| **8-File SHA-256 Bundle w/ `foley-mix.wav` & Loopback Dispatch** (`studio.exportBundle`, `studio.dispatchBundle`) | [CutlistStudioV2.java](workspace-engine/src/main/java/fraymus/workspace/CutlistStudioV2.java) | Click **STUDIO HUB → Bundle** or **STUDIO HUB → Dispatch**, or invoke `studio.dispatchBundle` |
| **Server Routes, Agent Tools & Desktop IPCs** | [WorkspaceServer.java](workspace-engine/src/main/java/fraymus/workspace/WorkspaceServer.java), [AgentRuntimeV2.java](workspace-engine/src/main/java/fraymus/workspace/AgentRuntimeV2.java), [main.cjs](workspace-desktop/main.cjs), [agency-suite-v2.js](workspace-desktop/renderer/agency-suite-v2.js) | `/api/v2/audio/renderWav`, `/api/v2/studio/dispatchBundle`, `v2:audioRenderWav`, `v2:studioDispatchBundle` |
| **Phase 19 Automated Tests** | [Phase19AudioAndDispatchTest.java](workspace-engine/src/test/java/fraymus/workspace/Phase19AudioAndDispatchTest.java) | Verifies RIFF/WAVE header & PCM synthesis, Waveform Deck HTML, `foley-mix.wav` inside SHA-256 bundles, live loopback HTTP dispatch, and strict refusal of external URLs |

---

## Phases 1–19 Complete Summary

- **Phases 1–9** ([Edition 307](README-307.md)): GPU unlock, OpenAI-compatible loopback client, SSE bus, scoped FS/Git/Shell/MCP, ReAct runtime, Skill Studio, `Ctrl+K` tool runner, Browser/Canvas/Vision bridge, Semantic Memory Vault, PDF RAG, offline automations, and Multi-Model Role Router.
- **Phases 10–14** ([Edition 308](README-308.md)): Native 3D Spatial tools + sample loader, green/red visual diffs + undo checkpoints + live Ollama VRAM Unload, Critic/Verifier teams + 8B–14B tool repair, AST/Office RAG + loopback **Project NOMAD** bridge, vision pixel diff, 100% offline voice, Trust Profiles, and signed `.fraynix-pack` bundles.
- **Phase 15** ([Edition 309](README-309.md)): 3D Pillar-Blockout Previs Studio, Unified Multi-Studio Hub (`fraymus-video-studio :8790`, `fraymus-fly-io :3001`, `chandra-fraymus :3000`), Quick-Start Creative Mode Bar, and local Brief Refiner.
- **Phase 16** ([Edition 310](README-310.md)): End-to-end 5-stage `ProductionPipelineV2`, browser-native **480p WebM Proxy Recorder**, **2×2 Quadrant Extractor**, automatic **Previs → Verified `.glb` Room**, and **Previs → Playable HTML5 Game Vertical Slice**.
- **Phase 17** ([Edition 311](README-311.md)): Interactive Overhead `S`/`E` Waypoint Dragging + inline `+ Prop`/`+ Beat`, offline **Visual Storyboard & Cast-Sheet Generator** (`StoryboardExporterV2`), and the **STUDIO HUB** desktop Command Center strip.
- **Phase 18** ([Edition 312](README-312.md)): **Offline 24fps NLE Animatic & Multi-Track Cutlist Studio**, genuine **CMX 3600 `.edl`** export, persistent **`previs.update`** blocking sync, and SHA-256 Multi-Studio & Project NOMAD bundle packaging.
- **Phase 19 (Edition 313 — Current)**: **Pure-Java Offline PCM `.wav` Foley Stem Synthesizer & Waveform Audition Deck**, **8-file SHA-256 bundles** (embedding `foley-mix.wav`), and **one-click loopback dispatch** to Project NOMAD FlatNotes (`:8085`) & `fraymus-video-studio` (`:8790`).

---

## Verification Matrix (Edition 313)

| Suite | Coverage | Result |
| --- | --- | --- |
| `npm.cmd --prefix workspace-desktop test` | 35 suites (renderer integrity manifest, policy, shell, Edition 306 handoffs, all v2 panels) | **192 / 192 passed** |
| `./gradlew verifySourceIsolation` | Module boundary & source isolation guardrails | **Passed** |
| `./gradlew :factory-models:verifyModels` | Ollama `/api/chat`, `/api/embed`, `/api/ps`, OpenAI-compatible loopback SSE | **Passed** |
| `./gradlew :workspace-engine:test` (Phases 1–19 + Core) | 18 test classes (`Phase1`–`Phase19`, `Agency043`, `CreationPlanner044`, `LocalModelAdmission`) | **46 / 46 passed** |
| Live Electron Capture | Live offscreen Electron render (`wav-foley-waveform-deck-live.png`) | **Verified** |

[Main README](README.md) · [Previous edition (312)](README-312.md) · [Offline walkthrough](docs/readmes/313/index.html) · [Full edition index](docs/readmes/INDEX.md)
