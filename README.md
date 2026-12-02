# Fraynix Agent Workspace

[Download and run on Mac, Linux or Windows](docs/INSTALL.md) · [Capability guide](README-287.md)

[Edition 311 — Interactive 3D Blocking Drag, Visual Storyboard Sheet & Studio Hub Command Center](README-311.md) · [Previous edition](README-310.md) · [Offline guide](docs/readmes/311/index.html) · [Full history](docs/readmes/INDEX.md)

![Fraynix Agent Workspace — Offline Creative Agency Hub Architecture](docs/readmes/309/fraynix-ecosystem-architecture.jpg)

A 100% offline **Private-Model Creative & Engineering Agency Hub** across **17 completed phases**. Run local GPU models (**Ollama**, **llama.cpp**, **LM Studio**, **vLLM** on loopback) with an interactive **3D Pillar Previs Studio** (live draggable Overhead `S`/`E` waypoints, `+ Prop`/`+ Beat`, 480p WebM Recorder & 2×2 Quadrant Extractor), an offline **Visual Storyboard & Cast-Sheet Generator** (HTML + inline SVG blocking diagrams), a one-click **STUDIO HUB** Command Center, a **5-stage offline production pipeline** (`Brief → 3D Previs → Verified Parametric 3D .glb Room → Playable HTML5 Game Vertical Slice → Signed Multi-Studio Manifest`), visual diff & undo checkpoints, Planner → Parallel Workers → Critic/Verifier teams, AST/Office/PDF RAG, offline voice, signed `.fraynix-pack` bundles, and loopback bridges to **Project NOMAD (`fraymus-ultimate`)**, **`fraymus-video-studio`**, **`fraymus-fly-io`**, and **`chandra-fraymus`**.

![Live Electron screenshot of Edition 311 3D Pillar Previs Studio with draggable S/E waypoints and + Prop / + Beat controls](docs/readmes/311/previs-draggable-blocking-live.png)

![Live Electron screenshot of Edition 311 Offline Visual Storyboard and Cast Sheet](docs/readmes/311/storyboard-sheet-live.png)

## Quick Links

- **[Edition 311 Guide (Phase 17 — Live Blocking Drag, Visual Storyboard Sheet & Studio Hub)](README-311.md)**
- **[Edition 310 Guide (Phase 16 — 5-Stage Pipeline, WebM Proxy Recorder & Playable Compiler)](README-310.md)**
- **[Edition 309 Guide (Phases 1–15 — Architecture, Expectations & Companion Studio Map)](README-309.md)**
- **[Interactive Offline Walkthrough](docs/readmes/311/index.html)** · **[Install & Launch](docs/INSTALL.md)** · **[Edition History](docs/readmes/INDEX.md)**

## Completed Roadmap (Phases 1–17)

![Fraynix Offline Agency — Phases 1 to 15 Completed Milestone Roadmap](docs/readmes/309/phases-1-to-15-roadmap.jpg)

- **Phases 1–5 (Foundation)**: GPU unlock & live SSE ([LocalComputeConfig](workspace-engine/src/main/java/fraymus/workspace/LocalComputeConfig.java), [OpenAiCompatibleClient](fraynix-modules/factory-models/src/main/java/fraymus/factory/models/OpenAiCompatibleClient.java)), scoped FS/Git/Shell/MCP ([ToolRegistryV2](workspace-engine/src/main/java/fraymus/workspace/ToolRegistryV2.java)), ReAct runtime ([AgentRuntimeV2](workspace-engine/src/main/java/fraymus/workspace/AgentRuntimeV2.java)), Skill Studio ([SkillRegistryV2](workspace-engine/src/main/java/fraymus/workspace/SkillRegistryV2.java)), and `Ctrl+K` schema tool runner.
- **Phases 6–10 (Autonomy & 3D Spatial)**: Live Browser/Canvas/Vision bridge ([DesktopBridgeV2](workspace-engine/src/main/java/fraymus/workspace/DesktopBridgeV2.java)), Semantic Memory Vault & PDF RAG ([MemoryVaultV2](workspace-engine/src/main/java/fraymus/workspace/MemoryVaultV2.java)), offline automations ([AutomationSchedulerV2](workspace-engine/src/main/java/fraymus/workspace/AutomationSchedulerV2.java)), Multi-Model Role Router ([ModelRouterV2](workspace-engine/src/main/java/fraymus/workspace/ModelRouterV2.java)), and native 3D/Spatial v2 tools + built-in sample loader ([SpatialAgencyToolsV2](workspace-engine/src/main/java/fraymus/workspace/SpatialAgencyToolsV2.java)).
- **Phases 11–17 (Studio Suite, NOMAD, Production Pipeline & Storyboard Hub)**: Visual green/red diff approvals, rollback checkpoints & live Ollama VRAM Unload ([CheckpointStoreV2](workspace-engine/src/main/java/fraymus/workspace/CheckpointStoreV2.java)), Critic/Verifier teams & 8B–14B schema tool repair, AST/Office RAG + loopback **Project NOMAD** bridge ([LocalRagStore](workspace-engine/src/main/java/fraymus/workspace/LocalRagStore.java), [NomadBridgeV2](workspace-engine/src/main/java/fraymus/workspace/NomadBridgeV2.java)), vision pixel diff + offline voice + Trust Profiles + signed `.fraynix-pack` bundles ([LocalVoiceServiceV2](workspace-engine/src/main/java/fraymus/workspace/LocalVoiceServiceV2.java), [AgencyPackServiceV2](workspace-engine/src/main/java/fraymus/workspace/AgencyPackServiceV2.java)), 3D Pillar-Blockout Previs Studio w/ live `S`/`E` waypoint drag + Multi-Studio Hub ([PrevisStudioV2](workspace-engine/src/main/java/fraymus/workspace/PrevisStudioV2.java), [CreativeStudioBridgeV2](workspace-engine/src/main/java/fraymus/workspace/CreativeStudioBridgeV2.java)), **5-Stage Offline Production Pipeline + 480p WebM Recorder + Playable Vertical Slice Compiler** ([ProductionPipelineV2](workspace-engine/src/main/java/fraymus/workspace/ProductionPipelineV2.java)), and **Offline Visual Storyboard & Cast-Sheet Generator + STUDIO HUB Command Center** ([StoryboardExporterV2](workspace-engine/src/main/java/fraymus/workspace/StoryboardExporterV2.java)).
