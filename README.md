# Fraynix Agent Workspace

[Download and run on Mac, Linux or Windows](docs/INSTALL.md) · [Capability guide](README-287.md)

[Edition 308 — Offline Private-Model Agency Suite & Project NOMAD Bridge](README-308.md) · [Previous edition](README-307.md) · [Offline guide](docs/readmes/308/index.html) · [Full history](docs/readmes/INDEX.md)

Run private local models (**Ollama**, **llama.cpp**, **LM Studio**, **vLLM** over loopback) with full GPU acceleration, live VRAM monitoring, visual diff & undo checkpoints, Planner → Parallel Workers → Critic/Verifier teams, first-class 3D/spatial & parametric room tools, next-gen AST/Office/PDF RAG, a loopback **Project NOMAD** connector (Kiwix, Qdrant, FlatNotes), vision pixel diffing, offline voice, trust profiles, and signed `.fraynix-pack` bundles — while keeping every [Edition 306](README-306.md) & [Edition 307](README-307.md) capability intact.

## Quick Links

- **[Edition 308 Release Guide (Phases 10–14)](README-308.md)** — Spatial tools, visual diffs/rollback, VRAM meter, Critic teams, AST/Office RAG, Project NOMAD bridge, offline voice & `.fraynix-pack`
- **[Edition 307 Release Guide (Phases 1–9)](README-307.md)** — Core offline private-model agency platform
- **[Interactive Offline Guide](docs/readmes/308/index.html)** · **[Install & Launch](docs/INSTALL.md)** · **[Edition History](docs/readmes/INDEX.md)**

## Core Offline Agency Capabilities

- **Local Compute, Live VRAM & Streaming ([Compute](workspace-engine/src/main/java/fraymus/workspace/LocalComputeConfig.java) · [VRAM & Ollama](fraynix-modules/factory-models/src/main/java/fraymus/OllamaIntegration.java) · [SSE Bus](workspace-engine/src/main/java/fraymus/workspace/EventStreamBus.java))**: GPU-enabled local inference, live `/api/ps` VRAM monitor + one-click Unload, loopback OpenAI-compatible providers, and lease-authenticated `GET /api/v2/events`.
- **Visual Diffs, Checkpoints & Trust Profiles ([Checkpoints](workspace-engine/src/main/java/fraymus/workspace/CheckpointStoreV2.java) · [Policy](workspace-engine/src/main/java/fraymus/workspace/AgencyPermissionPolicy.java) · [FS/Git](workspace-engine/src/main/java/fraymus/workspace/WorkspaceFsTools.java) · [Sandboxed Shell](workspace-engine/src/main/java/fraymus/workspace/SandboxedShellTool.java))**: Unified green/red approval diffs, atomic pre-edit rollback (`fs.revert`), session rules, Trust Profiles (`read_only`, `supervised`, `autonomous_sandbox`), and child process-tree cleanup.
- **Autonomous ReAct, Critic Teams & Tool Repair ([Runtime](workspace-engine/src/main/java/fraymus/workspace/AgentRuntimeV2.java) · [Model Router](workspace-engine/src/main/java/fraymus/workspace/ModelRouterV2.java))**: Schema-guided repair for 8B–14B models, role routing, concurrent `agent.parallel`, and `agent.team` Planner → Parallel Workers → Critic/Verifier loops with optional `git worktree` isolation.
- **3D/Spatial Tools & Sample Library ([Spatial Tools](workspace-engine/src/main/java/fraymus/workspace/SpatialAgencyToolsV2.java) · [Environment UI](workspace-desktop/renderer/environment.js))**: Parametric `env.createRoom`, 2D↔3D floor-plan slicing/extrusion, vertical height layers, and one-click sample GLB/floor-plan loading.
- **Next-Gen RAG, Project NOMAD Bridge, Vision, Voice & Packs ([RAG](workspace-engine/src/main/java/fraymus/workspace/LocalRagStore.java) · [NOMAD Bridge](workspace-engine/src/main/java/fraymus/workspace/NomadBridgeV2.java) · [Desktop Bridge](workspace-engine/src/main/java/fraymus/workspace/DesktopBridgeV2.java) · [Offline Voice](workspace-engine/src/main/java/fraymus/workspace/LocalVoiceServiceV2.java) · [Agency Packs](workspace-engine/src/main/java/fraymus/workspace/AgencyPackServiceV2.java))**: Pure-Java `.pdf`/`.docx`/`.xlsx`/`.epub`/`.html` + AST code chunking & reranking, loopback Kiwix/Qdrant/FlatNotes tools, `vision.v2.diff`, offline TTS/STT, and SHA-256 verified `.fraynix-pack` bundles.
