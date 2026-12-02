# Fraynix Agent Workspace

[Download and run on Mac, Linux or Windows](docs/INSTALL.md) · [Capability guide](README-287.md)

[Edition 309 — Local AI Creative Director, 3D Pillar Previs & Multi-Studio Agency Hub](README-309.md) · [Previous edition](README-308.md) · [Offline guide](docs/readmes/309/index.html) · [Full history](docs/readmes/INDEX.md)

![Fraynix Agent Workspace Edition 309 — Offline Creative Agency Hub Architecture](docs/readmes/309/fraynix-ecosystem-architecture.jpg)

A 100% offline **Private-Model Creative & Engineering Agency Hub** across **15 completed phases**. Run local GPU models (**Ollama**, **llama.cpp**, **LM Studio**, **vLLM** on loopback) with an interactive **3D Pillar-Blockout Previs Studio**, visual diff & undo checkpoints, Planner → Parallel Workers → Critic/Verifier teams, next-gen AST/Office/PDF RAG, offline voice, signed `.fraynix-pack` bundles, and loopback bridges to **Project NOMAD (`fraymus-ultimate`)**, **`fraymus-video-studio`**, **`fraymus-fly-io`**, and **`chandra-fraymus`** — while preserving every [Edition 306](README-306.md)–[308](README-308.md) capability.

![Live rendered 2x2 Quad View of the Fraynix 3D Pillar-Blockout Previs Studio](docs/readmes/309/previs-studio-quad-live.png)

## Quick Links

- **[Edition 309 Full Guide — Expectations, Images & Phases 1–15](README-309.md)**
- **[Interactive Offline Walkthrough](docs/readmes/309/index.html)** · **[Install & Launch](docs/INSTALL.md)**
- **[Edition 308 (Phases 10–14)](README-308.md)** · **[Edition 307 (Phases 1–9)](README-307.md)** · **[Edition History](docs/readmes/INDEX.md)**

## Completed Roadmap (Phases 1–15)

![Fraynix Offline Agency — Phases 1 to 15 Completed Milestone Roadmap](docs/readmes/309/phases-1-to-15-roadmap.jpg)

- **Phases 1–5 (Foundation)**: GPU unlock & live SSE ([LocalComputeConfig](workspace-engine/src/main/java/fraymus/workspace/LocalComputeConfig.java), [OpenAiCompatibleClient](fraynix-modules/factory-models/src/main/java/fraymus/factory/models/OpenAiCompatibleClient.java)), scoped FS/Git/Shell/MCP ([ToolRegistryV2](workspace-engine/src/main/java/fraymus/workspace/ToolRegistryV2.java)), ReAct runtime ([AgentRuntimeV2](workspace-engine/src/main/java/fraymus/workspace/AgentRuntimeV2.java)), Skill Studio ([SkillRegistryV2](workspace-engine/src/main/java/fraymus/workspace/SkillRegistryV2.java)), and `Ctrl+K` schema tool runner.
- **Phases 6–10 (Autonomy & 3D Spatial)**: Live Browser/Canvas/Vision bridge ([DesktopBridgeV2](workspace-engine/src/main/java/fraymus/workspace/DesktopBridgeV2.java)), Semantic Memory Vault & PDF RAG ([MemoryVaultV2](workspace-engine/src/main/java/fraymus/workspace/MemoryVaultV2.java)), offline automations ([AutomationSchedulerV2](workspace-engine/src/main/java/fraymus/workspace/AutomationSchedulerV2.java)), Multi-Model Role Router ([ModelRouterV2](workspace-engine/src/main/java/fraymus/workspace/ModelRouterV2.java)), and native 3D/Spatial v2 tools + built-in sample loader ([SpatialAgencyToolsV2](workspace-engine/src/main/java/fraymus/workspace/SpatialAgencyToolsV2.java)).
- **Phases 11–15 (Studio Suite & Creative Hub)**: Visual green/red diff approvals, rollback checkpoints & live Ollama VRAM Unload ([CheckpointStoreV2](workspace-engine/src/main/java/fraymus/workspace/CheckpointStoreV2.java)), Critic/Verifier teams & 8B–14B schema tool repair, AST/Office RAG + loopback **Project NOMAD** bridge ([LocalRagStore](workspace-engine/src/main/java/fraymus/workspace/LocalRagStore.java), [NomadBridgeV2](workspace-engine/src/main/java/fraymus/workspace/NomadBridgeV2.java)), vision pixel diff + offline voice + Trust Profiles + signed `.fraynix-pack` bundles ([LocalVoiceServiceV2](workspace-engine/src/main/java/fraymus/workspace/LocalVoiceServiceV2.java), [AgencyPackServiceV2](workspace-engine/src/main/java/fraymus/workspace/AgencyPackServiceV2.java)), and **3D Pillar-Blockout Previs Studio + Multi-Studio Hub** ([PrevisStudioV2](workspace-engine/src/main/java/fraymus/workspace/PrevisStudioV2.java), [CreativeStudioBridgeV2](workspace-engine/src/main/java/fraymus/workspace/CreativeStudioBridgeV2.java)).
