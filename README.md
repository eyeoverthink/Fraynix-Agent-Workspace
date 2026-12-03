# Fraynix Agent Workspace

[Download and run on Mac, Linux or Windows](docs/INSTALL.md) · [Capability guide](README-287.md)

[Edition 315 — Unified 8-Stage Master Production Pipeline & Offline Control Room Hub](README-315.md) · [Previous edition](README-314.md) · [Offline guide](docs/readmes/315/index.html) · [Full history](docs/readmes/INDEX.md)

![Fraynix Agent Workspace — Offline Creative Agency Hub Architecture](docs/readmes/309/fraynix-ecosystem-architecture.jpg)

A 100% offline **Private-Model Creative & Engineering Agency Hub** across **22 completed phases**. Run local GPU models (**Ollama**, **llama.cpp**, **LM Studio**, **vLLM** on loopback) with intent-routed **`<= 32` direct tool schemas** + focused mode playbooks, an end-to-end **8-Stage Master Production Pipeline** + interactive **Offline Master Production Control Room Hub** (`Brief → 3D Pillar Previs → Verified 3D .glb Room → Playable HTML5 Game Vertical Slice → Studio Brief → Visual Storyboard + 24fps NLE Cutlist/EDL → Pure-Java PCM .wav Foley Stem → 11-File SHA-256 Pro Bundle w/ assemble-blender.py, subtitles.srt, shotlist.csv & Project NOMAD Bible`), zero-trust **Save Canvas** closed-loop persistence, 5 built-in offline scene templates, **Muxed Audio+Video WebM** animatic recording, a 2-row **STUDIO HUB** with Project/Recipe switchers & live companion health dots, visual diff & undo checkpoints, Critic/Verifier teams, AST/Office/PDF RAG, offline voice, and loopback bridges to **Project NOMAD (`fraymus-ultimate`)**, **`fraymus-video-studio`**, **`fraymus-fly-io`**, and **`chandra-fraymus`**.

![Live Electron screenshot of Edition 315 Master Production Control Room showing 8/8 verified stages, Blender assembly script, embedded WAV player, and SHA-256 bundle](docs/readmes/315/master-production-hub-live.png)

![Live Electron screenshot of Edition 314 Offline NLE Cutlist Studio with Record Muxed WebM, Export .srt, and Sci-Fi Alarm Klaxon foley](docs/readmes/314/muxed-nle-pro-exports-live.png)

## Quick Links

- **[Edition 315 Guide (Phase 22 — Unified 8-Stage Master Pipeline & Offline Control Room Hub)](README-315.md)**
- **[Edition 314 Guide (Phases 20–21 — Closed-Loop Sync, 5 Templates, Muxed WebM/SRT/Blender Exports & 32-Tool Routing)](README-314.md)**
- **[Edition 313 Guide (Phase 19 — Pure-Java PCM WAV Foley Stem, SHA-256 Bundles & Loopback Dispatch)](README-313.md)**
- **[Edition 312 Guide (Phase 18 — Offline NLE Cutlist Studio, CMX 3600 EDL, Previs Sync & NOMAD Packager)](README-312.md)**
- **[Edition 311 Guide (Phase 17 — Live Blocking Drag, Visual Storyboard Sheet & Studio Hub)](README-311.md)**
- **[Edition 310 Guide (Phase 16 — 5-Stage Pipeline, WebM Proxy Recorder & Playable Compiler)](README-310.md)**
- **[Edition 309 Guide (Phases 1–15 — Architecture, Expectations & Companion Studio Map)](README-309.md)**
- **[Interactive Offline Walkthrough](docs/readmes/315/index.html)** · **[Install & Launch](docs/INSTALL.md)** · **[Edition History](docs/readmes/INDEX.md)**

## Completed Roadmap (Phases 1–22)

![Fraynix Offline Agency — Phases 1 to 15 Completed Milestone Roadmap](docs/readmes/309/phases-1-to-15-roadmap.jpg)

- **Phases 1–5 (Foundation)**: GPU unlock & live SSE ([LocalComputeConfig](workspace-engine/src/main/java/fraymus/workspace/LocalComputeConfig.java), [OpenAiCompatibleClient](fraynix-modules/factory-models/src/main/java/fraymus/factory/models/OpenAiCompatibleClient.java)), scoped FS/Git/Shell/MCP ([ToolRegistryV2](workspace-engine/src/main/java/fraymus/workspace/ToolRegistryV2.java)), ReAct runtime ([AgentRuntimeV2](workspace-engine/src/main/java/fraymus/workspace/AgentRuntimeV2.java)), Skill Studio ([SkillRegistryV2](workspace-engine/src/main/java/fraymus/workspace/SkillRegistryV2.java)), and `Ctrl+K` schema tool runner.
- **Phases 6–10 (Autonomy & 3D Spatial)**: Live Browser/Canvas/Vision bridge ([DesktopBridgeV2](workspace-engine/src/main/java/fraymus/workspace/DesktopBridgeV2.java)), Semantic Memory Vault & PDF RAG ([MemoryVaultV2](workspace-engine/src/main/java/fraymus/workspace/MemoryVaultV2.java)), offline automations ([AutomationSchedulerV2](workspace-engine/src/main/java/fraymus/workspace/AutomationSchedulerV2.java)), Multi-Model Role Router ([ModelRouterV2](workspace-engine/src/main/java/fraymus/workspace/ModelRouterV2.java)), and native 3D/Spatial v2 tools + built-in sample loader ([SpatialAgencyToolsV2](workspace-engine/src/main/java/fraymus/workspace/SpatialAgencyToolsV2.java)).
- **Phases 11–19 (Studio Suite, NOMAD, Pipeline, Storyboard, NLE Cutlist & Offline WAV Audio)**: Visual diff checkpoints & VRAM Unload ([CheckpointStoreV2](workspace-engine/src/main/java/fraymus/workspace/CheckpointStoreV2.java)), Critic/Verifier teams, AST/Office RAG + **Project NOMAD** bridge ([LocalRagStore](workspace-engine/src/main/java/fraymus/workspace/LocalRagStore.java), [NomadBridgeV2](workspace-engine/src/main/java/fraymus/workspace/NomadBridgeV2.java)), offline voice + Trust Profiles + `.fraynix-pack` ([LocalVoiceServiceV2](workspace-engine/src/main/java/fraymus/workspace/LocalVoiceServiceV2.java), [AgencyPackServiceV2](workspace-engine/src/main/java/fraymus/workspace/AgencyPackServiceV2.java)), 3D Previs Studio + Multi-Studio Hub ([PrevisStudioV2](workspace-engine/src/main/java/fraymus/workspace/PrevisStudioV2.java), [CreativeStudioBridgeV2](workspace-engine/src/main/java/fraymus/workspace/CreativeStudioBridgeV2.java)), Visual Storyboard ([StoryboardExporterV2](workspace-engine/src/main/java/fraymus/workspace/StoryboardExporterV2.java)), NLE Cutlist + Loopback Dispatch ([CutlistStudioV2](workspace-engine/src/main/java/fraymus/workspace/CutlistStudioV2.java)), and Pure-Java PCM WAV Foley Synthesizer ([OfflineAudioRendererV2](workspace-engine/src/main/java/fraymus/workspace/OfflineAudioRendererV2.java)).
- **Phases 20–22 (Editions 314–315 — Closed-Loop Studio, Pro Multi-Format Exports & 8-Stage Master Control Room)**: Creation Canvas `media-src` CSP fix for native WAV playback, zero-trust **Save Canvas** sync, 5 built-in templates, 2-row **STUDIO HUB**, **11-file SHA-256 bundles** (`subtitles.srt`, `shotlist.csv`, **`assemble-blender.py`**), **Muxed Audio+Video WebM Recorder**, 8-palette stereo WAV, **`<= 32` intent-aware tool routing**, and the unified **8-Stage Master Production Pipeline + Offline Control Room Hub** ([ProductionPipelineV2](workspace-engine/src/main/java/fraymus/workspace/ProductionPipelineV2.java)).
