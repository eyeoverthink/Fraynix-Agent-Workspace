# Edition 309 — Local AI Creative Director, 3D Pillar Previs Studio & Multi-Studio Agency Hub (Phases 1–15)

2026-12-01 · [Edition 308](README-308.md) · [Offline walkthrough](docs/readmes/309/index.html) · [Install guide](docs/INSTALL.md) · [Full history](docs/readmes/INDEX.md)

Edition 309 turns **Fraynix Agent Workspace** into a complete, 100% offline **Private-Model Creative & Engineering Agency Hub** across **15 completed phases**. It pairs your local GPU models (**Ollama**, **llama.cpp**, **LM Studio**, **vLLM** on loopback) with a built-in **3D Pillar-Blockout Previs Studio**, a **Unified Multi-Studio Loopback Hub** (`fraymus-video-studio`, `fraymus-fly-io` Nodular Workspace, `chandra-fraymus`, and `fraymus-ultimate` / Project NOMAD), and a streamlined creative UX (**Quick-Start Mode Bar** + local **Brief Refiner**).

![Fraynix Agent Workspace Edition 309 — Offline Creative Agency Hub Architecture](docs/readmes/309/fraynix-ecosystem-architecture.jpg)

---

## 3D Pillar-Blockout Previs Studio (Movies, Shorts, Media & Games)

Inspired by proven AI filmmaking previs workflows — implemented **100% locally with zero SaaS credits**:

![Live rendered 2x2 Quad View of the Fraynix 3D Pillar-Blockout Previs Studio](docs/readmes/309/previs-studio-quad-live.png)

- **Clean Pill/Pillar Silhouettes (`previs.create`)**: Keeps 3D actor blockouts intentionally simple, color-coded capsules so downstream video/image generators inherit pure camera motion & staging without fighting over-detailed meshes.
- **Short 4–10s Beat Segments (`previs.addShot`)**: Automatically clamps shot durations (`≤ 12s`) so generative models stay rock-solid across cuts instead of drifting on 30s monolithic shots.
- **Multi-Angle Virtual Cameras & 2×2 Quad Split**: Scrub any shot live across **Director**, **Actor A POV**, **Actor B POV**, **Overhead Route**, and **2×2 Quad Split** directly on Fraynix’s Creation Canvas.
- **480p Proxy First → 1080p/4K Master (`previs.exportBrief`)**: Save 480p PNG proxies right from the Previs Studio to lock framing before dispatching final renders to `fraymus-video-studio` (`cartoon-director` / `story-short` Cast Sheets) or `fraymus-fly-io` (FLUX + upscaler workflows).
- **One-Click POV Re-Angling (`previs.reangle`)**: Clone any locked beat from a brand-new virtual camera perspective while keeping actor blocking and room layout identical.
- **Zero-Friction Creative UX**: Click **Movie / Previs**, **Game / 3D**, **Code & Build**, or **NOMAD Media** right above Chat to auto-enable Autonomous Agent (v2) with the matching skill playbook, and click **Refine** to turn messy rough/dictated notes into a structured beat-by-beat brief locally.

---

## Complete Phases 1–15 Roadmap & Modules

![Fraynix Offline Agency — Phases 1 to 15 Completed Milestone Roadmap](docs/readmes/309/phases-1-to-15-roadmap.jpg)

| Phase | Milestone | Key Capabilities & Source Modules |
| :---: | --- | --- |
| **1** | **GPU Unlock, Local Compute & Live SSE** | Unlocks GPU offloading + configurable `keep_alive`; adds loopback OpenAI-compatible client (`/v1/models`, SSE `/v1/chat/completions`, `/v1/embeddings`) and lease-gated `GET /api/v2/events`. ([LocalComputeConfig.java](workspace-engine/src/main/java/fraymus/workspace/LocalComputeConfig.java), [OpenAiCompatibleClient.java](fraynix-modules/factory-models/src/main/java/fraymus/factory/models/OpenAiCompatibleClient.java), [EventStreamBus.java](workspace-engine/src/main/java/fraymus/workspace/EventStreamBus.java)) |
| **2** | **Dynamic Tools, Scoped FS/Git/Shell, RAG & MCP** | Canonical root isolation, `auto`/`approve`/`deny` tiers, digest-bound approvals, `tool-audit.jsonl`, `fs.*`, `git.*`, `shell.exec`, hybrid dense+lexical RAG, and local stdio MCP host. ([AgencyPermissionPolicy.java](workspace-engine/src/main/java/fraymus/workspace/AgencyPermissionPolicy.java), [ToolRegistryV2.java](workspace-engine/src/main/java/fraymus/workspace/ToolRegistryV2.java), [LocalMcpClient.java](workspace-engine/src/main/java/fraymus/workspace/LocalMcpClient.java)) |
| **3** | **Autonomous Multi-Step ReAct & Persisted Threads** | Concurrent read-only tool calls, approval pause/resume, automatic context compaction, persisted sessions (`runtime-v2/sessions/`), live trace cards & thread history. ([AgentRuntimeV2.java](workspace-engine/src/main/java/fraymus/workspace/AgentRuntimeV2.java), [agent-v2-panel.js](workspace-desktop/renderer/agent-v2-panel.js)) |
| **4** | **Skill Studio (`SKILL.md`) & Declarative Workflows** | Bytecode-decoupled markdown playbooks & N-step tool pipelines with `{{input.*}}` / `{{steps.*}}` interpolation, atomic saves, agent drafting & human promotion. ([SkillRegistryV2.java](workspace-engine/src/main/java/fraymus/workspace/SkillRegistryV2.java), [skills-v2-panel.js](workspace-desktop/renderer/skills-v2-panel.js)) |
| **5** | **`Ctrl+K` Schema Tool Runner** | Search any Agency v2 tool or skill from `Ctrl+K`, fill a live auto-generated JSON-schema form, and invoke with approval badges. ([tool-runner-v2.js](workspace-desktop/renderer/tool-runner-v2.js)) |
| **6** | **Live Browser, Canvas & Multimodal Vision Bridge** | SSE-pushed desktop bridge for `browser.v2.*`, `canvas.v2.*`, and `vision.v2.capture`, plus multimodal `images` protocol & `+ Img` chat attachment button. ([DesktopBridgeV2.java](workspace-engine/src/main/java/fraymus/workspace/DesktopBridgeV2.java), [AgentChatProtocol.java](fraynix-modules/factory-models/src/main/java/fraymus/factory/models/AgentChatProtocol.java)) |
| **7** | **Semantic Memory Vault & Offline PDF RAG** | Cross-session `memory.{remember,recall,list,forget}` backed by `nomic-embed-text:v1.5` auto-injected into prompts, plus offline `.pdf` ingestion. ([MemoryVaultV2.java](workspace-engine/src/main/java/fraymus/workspace/MemoryVaultV2.java), [LocalRagStore.java](workspace-engine/src/main/java/fraymus/workspace/LocalRagStore.java)) |
| **8** | **Offline Automation & Folder-Watch Scheduler** | Local `interval` and `folder_watch` triggers executing RAG indexing, playbooks, or workflows with SHA-256 receipts in `automation-runs.jsonl`. ([AutomationSchedulerV2.java](workspace-engine/src/main/java/fraymus/workspace/AutomationSchedulerV2.java)) |
| **9** | **Multi-Model Role Router & Parallel Subagents** | Role routing (`planner`, `worker`, `coder`, `vision`, `embedding`) and concurrent `agent.parallel` fan-out with live worker cards. ([ModelRouterV2.java](workspace-engine/src/main/java/fraymus/workspace/ModelRouterV2.java), [agency-suite-v2.js](workspace-desktop/renderer/agency-suite-v2.js)) |
| **10** | **3D Spatial v2 Tools, Parametric Rooms & Samples** | `env.createRoom`, `env.floorplanCut`, `env.extrudePlan`, `env.heightLayers`, `env.importGlb`, and one-click **Load sample…** / **Generate 6×4.5m room** controls. ([SpatialAgencyToolsV2.java](workspace-engine/src/main/java/fraymus/workspace/SpatialAgencyToolsV2.java), [environment.js](workspace-desktop/renderer/environment.js)) |
| **11** | **Visual Diffs, Rollback Checkpoints & Live VRAM** | Green/red line diffs on approval cards, atomic pre-edit snapshots (`fs.revert` / **Undo edit**), session rules, Ollama `/api/ps` VRAM Unload & context budget meter. ([CheckpointStoreV2.java](workspace-engine/src/main/java/fraymus/workspace/CheckpointStoreV2.java), [OllamaIntegration.java](fraynix-modules/factory-models/src/main/java/fraymus/OllamaIntegration.java), [compute-panel.js](workspace-desktop/renderer/compute-panel.js)) |
| **12** | **Critic/Verifier Teams & Schema Tool Repair** | `agent.team` Planner → Parallel Workers → Independent Critic revision loop (with optional `git worktree` isolation) + 8B–14B argument coercion & schema hints. ([AgentRuntimeV2.java](workspace-engine/src/main/java/fraymus/workspace/AgentRuntimeV2.java), [Phase12CriticAndRepairTest.java](workspace-engine/src/test/java/fraymus/workspace/Phase12CriticAndRepairTest.java)) |
| **13** | **Next-Gen AST/Office RAG & Project NOMAD Bridge** | Pure-Java `.docx`/`.xlsx`/`.epub`/`.html` extraction, AST/symbol-aware code chunking, two-stage reranking, and loopback **Project NOMAD** tools (Kiwix, Qdrant, FlatNotes). ([LocalRagStore.java](workspace-engine/src/main/java/fraymus/workspace/LocalRagStore.java), [NomadBridgeV2.java](workspace-engine/src/main/java/fraymus/workspace/NomadBridgeV2.java)) |
| **14** | **Vision Pixel Diff, Offline Voice, Trust Profiles & Packs** | `vision.v2.diff` bounding-box pixel diff, 100% offline TTS/STT (`LocalVoiceServiceV2`), Trust Profiles (`read_only` / `supervised` / `autonomous_sandbox`), child-process cleanup, and SHA-256 verified `.fraynix-pack.json` export/import. ([LocalVoiceServiceV2.java](workspace-engine/src/main/java/fraymus/workspace/LocalVoiceServiceV2.java), [AgencyPackServiceV2.java](workspace-engine/src/main/java/fraymus/workspace/AgencyPackServiceV2.java)) |
| **15** | **3D Pillar Previs Studio, Multi-Studio Hub & Creative UX** | Interactive 3D Pillar Previs (`previs.*` + 2×2 Quad View + POV re-angling), loopback Studio Hub (`fraymus-video-studio :8790`, `fraymus-fly-io :3001`, `chandra-fraymus :3000`), Quick-Start Creative Mode Bar, local Brief Refiner, and 3 built-in production playbooks. ([PrevisStudioV2.java](workspace-engine/src/main/java/fraymus/workspace/PrevisStudioV2.java), [CreativeStudioBridgeV2.java](workspace-engine/src/main/java/fraymus/workspace/CreativeStudioBridgeV2.java)) |

---

## System Expectations & Operating Boundaries

Understanding what works **out of the box** versus what unlocks when companion local services are running keeps expectations crisp and reliable:

### Works 100% Out-of-the-Box (Single Machine, Air-Gapped)
- **Desktop & Core Engine**: Requires JDK 21 + Node.js LTS + local Ollama (or loopback llama.cpp / LM Studio / vLLM). Launches via `Launch-Agent-Workspace.bat` (Windows) or `./Launch-Agent-Workspace.sh` (macOS / Linux).
- **3D Pillar Previs & Spatial Studio**: Generates verified `.glb` rooms, 2D↔3D floor plans, and interactive 2×2 Quad View previs dashboards with **zero external dependencies or internet**.
- **Local Coding, RAG, Memory, Voice TTS & Rollback**: `fs.*`, `git.*`, `shell.exec`, `.pdf`/`.docx`/`.xlsx`/`.epub`/code RAG, Memory Vault, visual diffs, undo checkpoints, Trust Profiles, Windows SAPI / macOS `say` offline TTS, and signed `.fraynix-pack` export/import all work immediately offline.
- **Edition 305/306 Guarantees Preserved**: Every legacy worktop handoff, unified collider/Blender workflow, renderer integrity check (`source-integrity.cjs`), and bearer+lease auth boundary remains 100% intact.

### Optional Loopback Companion Services (Unlocks Full Multi-Studio Pipeline)
All companion bridges enforce **loopback-only URLs (`127.0.0.1` / `localhost` / `::1`)** by design and degrade cleanly with explicit status indicators when a companion service is stopped:

| Companion System | Default Loopback Port | What It Adds Inside Fraynix |
| --- | :---: | --- |
| **Project NOMAD / `fraymus-ultimate`** | Kiwix `:8090` · Qdrant `:6333` · FlatNotes `:8085` · Center `:8080` | Offline Wikipedia/WikiMed/iFixit `.ZIM` search & article reading, Qdrant vector retrieval, and FlatNotes access via `nomad.*` |
| **`fraymus-video-studio`** | `:8790` (`studio serve --port 8790`) | 11 free video/short/comic/8-bit/music-video recipes, Cast Sheet consistency, Piper/Kokoro voices, 480p proxy → 1080p master rendering via `videoStudio.render` |
| **`fraymus-fly-io` (Nodular Workspace)** | `:3001` (`npm start` / Docker) | Nodular FLUX image/upscaler workflows, Story Shorts, Library, and Ed25519 FRAYMUS Logic Chain via `nodular.*` |
| **`chandra-fraymus`** | `:3000` | Autonomous agent pipelines & skill dispatch via `chandra.dispatch` |
| **Local `whisper-cli`** | On `PATH` (or Voice config) | 100% offline audio-to-text transcription via `voice.transcribe` |

### Hardware & Local Model Expectations
- **8B Models** (`llama3.1:8b`, `hermes3:8b`, `qwen3:8b`, `fraynix-ultimate:8b-64k`): Fast interactive tool use (`~5–7 GB VRAM`), boosted by Phase 12 schema-guided argument coercion & repair hints. Ideal for `worker` role and rapid iteration.
- **14B–32B Models** (`qwen3:14b`, `gpt-oss:20b`, `qwen3:32b`, `qwen3-careful:30b`): Ideal for `planner`, `coder`, and `agent.team` Critic/Verifier roles. Use the **Compute → Check VRAM → Unload** strip when switching heavy models on 12–16 GB GPUs.
- **Embeddings** (`nomic-embed-text:v1.5`): Lightweight (`~0.3 GB VRAM`), powers hybrid dense+lexical RAG, Memory Vault recall, and Project NOMAD Qdrant vector queries.

---

## Verification Matrix (Edition 309)

| Suite | Coverage | Result |
| --- | --- | --- |
| `npm.cmd --prefix workspace-desktop test` | 35 suites (renderer integrity manifest, policy, shell, Edition 306 handoffs, all v2 panels) | **192 / 192 passed** |
| `./gradlew verifySourceIsolation` | Module boundary & source isolation guardrails | **Passed** |
| `./gradlew :factory-models:verifyModels` | Ollama `/api/chat`, `/api/embed`, `/api/ps`, OpenAI-compatible loopback SSE | **Passed** |
| `./gradlew :workspace-engine:test` (Phases 1–15 + Core) | 14 test classes (`Phase1`–`Phase15`, `Agency043`, `CreationPlanner044`, `LocalModelAdmission`) | **42 / 42 passed** |
| Live Electron Previs Capture | Offscreen Electron render of `PrevisStudioV2` 2×2 Quad View (`previs-studio-quad-live.png`) | **Verified** |

[Main README](README.md) · [Previous edition (308)](README-308.md) · [Offline walkthrough](docs/readmes/309/index.html) · [Full edition index](docs/readmes/INDEX.md)
