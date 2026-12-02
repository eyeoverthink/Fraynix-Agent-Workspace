# Fraynix Agent Workspace

[Download and run on Mac, Linux or Windows](docs/INSTALL.md) · [Capability guide](README-287.md)

[Edition 307 — Full Offline Private-Model Agency Platform](README-307.md) · [Previous edition](README-306.md) · [Offline guide](docs/readmes/307/index.html) · [Full history](docs/readmes/INDEX.md)

Run private local models (**Ollama**, **llama.cpp**, **LM Studio**, **vLLM** over loopback) with full GPU acceleration, live SSE streaming, scoped workspace tools, autonomous multi-step & parallel subagents, declarative `SKILL.md` workflows, browser/canvas/vision control, persistent semantic memory, offline PDF RAG, and scheduled local automations — while keeping every [Edition 306](README-306.md) verified collider & Blender handoff intact.

## Quick Links

- **[Edition 307 Release Guide](README-307.md)** — Full walkthrough of Phases 1–9, security invariants, and verified test results
- **[Interactive Offline Guide](docs/readmes/307/index.html)** — Searchable module map and file inventory
- **[Install & Launch](docs/INSTALL.md)** — Run via `Launch-Agent-Workspace.bat` (Windows) or `./Launch-Agent-Workspace.sh` (macOS / Linux)
- **[Edition 306 — Verified Collider & Blender Handoffs](README-306.md)** · **[Edition History](docs/readmes/INDEX.md)**

## Core Offline Agency Capabilities

- **Local Compute & Streaming ([Compute](workspace-engine/src/main/java/fraymus/workspace/LocalComputeConfig.java) · [SSE Bus](workspace-engine/src/main/java/fraymus/workspace/EventStreamBus.java) · [OpenAI Loopback Client](fraynix-modules/factory-models/src/main/java/fraymus/factory/models/OpenAiCompatibleClient.java))**: GPU-enabled local inference, configurable `keep_alive`, Ollama + OpenAI-compatible loopback providers, and lease-authenticated `GET /api/v2/events`.
- **Scoped Tools, RAG & Local MCP ([Policy](workspace-engine/src/main/java/fraymus/workspace/AgencyPermissionPolicy.java) · [Tool Registry](workspace-engine/src/main/java/fraymus/workspace/ToolRegistryV2.java) · [FS/Git](workspace-engine/src/main/java/fraymus/workspace/WorkspaceFsTools.java) · [Shell](workspace-engine/src/main/java/fraymus/workspace/SandboxedShellTool.java) · [Hybrid/PDF RAG](workspace-engine/src/main/java/fraymus/workspace/LocalRagStore.java) · [MCP](workspace-engine/src/main/java/fraymus/workspace/LocalMcpClient.java))**: Canonical root guards, `auto`/`approve`/`deny` tiers, digest-bound approvals, `tool-audit.jsonl`, hybrid dense+lexical+PDF retrieval, and stdio JSON-RPC 2.0 MCP tools.
- **Autonomous ReAct & Multi-Model Parallel Agents ([Runtime](workspace-engine/src/main/java/fraymus/workspace/AgentRuntimeV2.java) · [Model Router](workspace-engine/src/main/java/fraymus/workspace/ModelRouterV2.java))**: Multi-step tool execution, parallel read-only calls, approval pause/resume, persisted sessions, role-based model routing, and concurrent `agent.parallel` fan-out.
- **Skill Studio & `Ctrl+K` Tool Runner ([Skill Registry](workspace-engine/src/main/java/fraymus/workspace/SkillRegistryV2.java) · [Skill Studio UI](workspace-desktop/renderer/skills-v2-panel.js) · [Tool Runner UI](workspace-desktop/renderer/tool-runner-v2.js))**: `SKILL.md` playbooks, declarative N-step tool pipelines, agent self-draft/promote, and schema-driven `Ctrl+K` tool execution.
- **Live Bridge, Memory Vault & Automations ([Desktop Bridge](workspace-engine/src/main/java/fraymus/workspace/DesktopBridgeV2.java) · [Memory Vault](workspace-engine/src/main/java/fraymus/workspace/MemoryVaultV2.java) · [Automations](workspace-engine/src/main/java/fraymus/workspace/AutomationSchedulerV2.java) · [Agency Suite UI](workspace-desktop/renderer/agency-suite-v2.js))**: Live browser/canvas/vision tools, multimodal `+ Img` attachments, cross-session semantic memory, and local interval/folder-watch jobs with SHA-256 receipts.
