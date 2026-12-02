# Edition 307 — Full Offline Private-Model Agency Platform

2026-12-01 · [Edition 306 verified Workspace handoffs](README-306.md) · [Offline walkthrough](docs/readmes/307/index.html) · [Install guide](docs/INSTALL.md) · [Full history](docs/readmes/INDEX.md)

Edition 307 upgrades **Fraynix Agent Workspace** into a complete, 100% offline **private-model agency platform** while preserving every [Edition 306](README-306.md) unified collider/Blender handoff, [Edition 305](README-305.md) worktop workflow, desktop integrity check, and local-only security invariant. Local models on **Ollama**, **llama.cpp**, **LM Studio**, or **vLLM** (loopback-only) now run on **GPU**, stream tokens and live agent traces over **Server-Sent Events (SSE)**, wield dynamic workspace tools with digest-bound human approvals, orchestrate parallel multi-model specialists, draft and execute `SKILL.md` playbooks and N-step tool workflows, inspect live browser/canvas/vision surfaces, retain long-term semantic memories and PDF knowledge offline, and run scheduled local automations with SHA-256 receipts.

---

## What's New in Edition 307 (Phases 1–9)

| Phase | Capability | Key Modules |
| :---: | --- | --- |
| **1** | **GPU Unlock, Local Compute Profiles, Multi-Provider & Live SSE** — Removes forced CPU-only / `keep_alive=0` throttling; adds loopback-only OpenAI-compatible client (`/v1/models`, streaming `/v1/chat/completions`, `/v1/embeddings`) alongside Ollama `/api/chat` + `/api/embed`; adds lease-gated `GET /api/v2/events` SSE event bus and **Compute** settings panel. | [LocalComputeConfig.java](workspace-engine/src/main/java/fraymus/workspace/LocalComputeConfig.java), [OpenAiCompatibleClient.java](fraynix-modules/factory-models/src/main/java/fraymus/factory/models/OpenAiCompatibleClient.java), [AgentChatProtocol.java](fraynix-modules/factory-models/src/main/java/fraymus/factory/models/AgentChatProtocol.java), [EventStreamBus.java](workspace-engine/src/main/java/fraymus/workspace/EventStreamBus.java), [compute-panel.js](workspace-desktop/renderer/compute-panel.js) |
| **2** | **Dynamic Tool Registry, Scoped FS/Git/Shell, Hybrid RAG & Local MCP** — Canonical workspace root enforcement (symlink & path-traversal rejection), `auto` / `approve` / `deny` permission tiers, digest-bound approvals, append-only `tool-audit.jsonl`, `tools.search`, `fs.{list,read,search,write,patch}`, `git.{status,diff}`, token-scrubbed `shell.exec`, hybrid dense + lexical RAG (`nomic-embed-text:v1.5`), and stdio JSON-RPC 2.0 MCP client. | [AgencyPermissionPolicy.java](workspace-engine/src/main/java/fraymus/workspace/AgencyPermissionPolicy.java), [ToolRegistryV2.java](workspace-engine/src/main/java/fraymus/workspace/ToolRegistryV2.java), [WorkspaceFsTools.java](workspace-engine/src/main/java/fraymus/workspace/WorkspaceFsTools.java), [SandboxedShellTool.java](workspace-engine/src/main/java/fraymus/workspace/SandboxedShellTool.java), [LocalRagStore.java](workspace-engine/src/main/java/fraymus/workspace/LocalRagStore.java), [LocalMcpClient.java](workspace-engine/src/main/java/fraymus/workspace/LocalMcpClient.java), [agency-tools-panel.js](workspace-desktop/renderer/agency-tools-panel.js) |
| **3** | **Autonomous Multi-Step ReAct Runtime & Persisted Sessions** — Native multi-step tool loop with parallel read-only tool calls, digest-bound approval pause/resume, automatic context compaction, restart-durable threads under `runtime-v2/sessions/`, `workspace.summary`, `agent.delegate`, live step-trace cards, thread history switcher, and transparent shortcut override. | [AgentRuntimeV2.java](workspace-engine/src/main/java/fraymus/workspace/AgentRuntimeV2.java), [agent-v2-panel.js](workspace-desktop/renderer/agent-v2-panel.js) |
| **4** | **Unified `SKILL.md` Playbooks & Declarative N-Step Workflows** — Bytecode-decoupled skills supporting markdown playbooks and deterministic N-step tool pipelines with `{{input.*}}` and `{{steps.*}}` interpolation, atomic persistence, agent self-drafting (`skills.v2.draft`) with human `promote`, and the **Skill Studio** desktop editor. | [SkillRegistryV2.java](workspace-engine/src/main/java/fraymus/workspace/SkillRegistryV2.java), [skills-v2-panel.js](workspace-desktop/renderer/skills-v2-panel.js) |
| **5** | **Interactive `Ctrl+K` Command Palette & Live Schema Tool Runner** — Search any registered Agency v2 tool or skill from `Ctrl+K`, inspect its JSON schema, fill typed arguments, and execute with approval badges and structured JSON output. | [tool-runner-v2.js](workspace-desktop/renderer/tool-runner-v2.js), [workspace-shell.js](workspace-desktop/renderer/workspace-shell.js) |
| **6** | **Live Browser, Canvas & Multimodal Vision Bridge** — SSE-pushed desktop bridge giving private models `browser.v2.{navigate,observe,click,type}`, `canvas.v2.{write,observe,test}`, and `vision.v2.capture`, plus multimodal `images` support in `AgentChatProtocol` and a `+ Img` chat attachment button. | [DesktopBridgeV2.java](workspace-engine/src/main/java/fraymus/workspace/DesktopBridgeV2.java), [AgentChatProtocol.java](fraynix-modules/factory-models/src/main/java/fraymus/factory/models/AgentChatProtocol.java), [agent-v2-panel.js](workspace-desktop/renderer/agent-v2-panel.js) |
| **7** | **Persistent Semantic Memory Vault & Offline PDF RAG** — Cross-session `memory.{remember,recall,list,forget}` backed by local dense embeddings (`nomic-embed-text:v1.5`) automatically injected into agent prompts, plus offline `.pdf` text extraction in `LocalRagStore`. | [MemoryVaultV2.java](workspace-engine/src/main/java/fraymus/workspace/MemoryVaultV2.java), [LocalRagStore.java](workspace-engine/src/main/java/fraymus/workspace/LocalRagStore.java) |
| **8** | **Offline Automation & Folder-Watch Scheduler** — Recurring `interval` and `folder_watch` jobs executing `rag_index`, `skill_workflow`, or `skill_playbook` actions locally with immutable SHA-256 receipts logged to `automation-runs.jsonl`. | [AutomationSchedulerV2.java](workspace-engine/src/main/java/fraymus/workspace/AutomationSchedulerV2.java) |
| **9** | **Multi-Model Role Router & Parallel Subagent Fan-Out** — Role-based routing (`planner`, `worker`, `coder`, `vision`, `embedding`) across installed local models, concurrent `agent.parallel` specialist fan-out with live `agency.v2.worker` trace cards, and the unified **Agency Suite** desktop panel. | [ModelRouterV2.java](workspace-engine/src/main/java/fraymus/workspace/ModelRouterV2.java), [AgentRuntimeV2.java](workspace-engine/src/main/java/fraymus/workspace/AgentRuntimeV2.java), [agency-suite-v2.js](workspace-desktop/renderer/agency-suite-v2.js) |

---

## Try It from the Workspace

1. **Launch the desktop workspace** (see [docs/INSTALL.md](docs/INSTALL.md)):
   - Windows: run `Launch-Agent-Workspace.bat`
   - macOS / Linux: run `./Launch-Agent-Workspace.sh`
2. **Verify Local Compute & GPU** — Open the **Compute** panel (`⚙️`) to choose `gpu_fast`, `balanced`, or `low_ram`, confirm local Ollama or an OpenAI-compatible loopback provider (`llama.cpp`, LM Studio, vLLM), and verify live SSE streaming.
3. **Grant Workspace Roots & Tools** — Open **Agency Tools**, add a project folder via the native folder picker, inspect permission tiers (`auto`, `approve`, `deny`), connect local stdio MCP servers, or index markdown/code/PDF documents into local hybrid RAG.
4. **Run Autonomous Agent v2** — Enable the **Autonomous Agent** toggle in Chat. Ask the private model to inspect files, propose edits, recall memories, attach an image (`+ Img`), or run parallel specialists via `agent.parallel`. Mutating tools (`fs.write`, `fs.patch`, `shell.exec`, `browser.v2.click`, `canvas.v2.write`) pause on a digest-bound approval card before executing.
5. **Author Skills & Automations** — Open **Skill Studio** to create or promote `SKILL.md` playbooks and N-step tool workflows, or open the **Agency Suite** (`Memory Vault`, `Automations`, `Model Router`, `Live Bridge`) to pin persistent facts, schedule local folder watches, and assign specialist models per role.
6. **Quick Tool Runner (`Ctrl+K`)** — Press `Ctrl+K` anywhere in the workspace to search and invoke any registered tool or skill with an auto-generated schema form.

---

## Security & Offline Guarantees

- **100% Loopback / Offline**: Provider endpoints in `OpenAiCompatibleClient` and `OllamaIntegration` strictly enforce loopback hosts (`127.0.0.1`, `localhost`, `::1`).
- **Session Lease & Token Auth**: All `/api/v2/*` routes, including `GET /api/v2/events`, require the per-session bearer token and active `X-Fraynix-Interface` lease.
- **Canonical Workspace Isolation**: `AgencyPermissionPolicy` resolves real paths (`toRealPath`), blocks symlink escapes and `..` traversal, scrubs workspace/auth tokens from shell environments, and binds approvals to a SHA-256 digest of tool name + arguments.
- **XSS-Safe Renderer & Integrity Manifest**: All new v2 panels build DOM via `createElement` / `textContent`, and the renderer inventory is verified by [source-integrity.cjs](workspace-desktop/source-integrity.cjs) and [policy.test.cjs](workspace-desktop/test/policy.test.cjs).

---

## Verification Matrix

| Suite | Scope | Result |
| --- | --- | --- |
| `npm.cmd --prefix workspace-desktop test` | 35 test suites (integrity manifest, policy, shell, bridge, Edition 306 handoffs, v2 panels) | **192 / 192 passed** |
| `./gradlew verifySourceIsolation` | Module boundary & source isolation guardrails | **Passed** |
| `./gradlew :factory-runtime:verifyRuntime :factory-runtime:verifyTransactions` | Factory runtime & transaction integrity | **Passed** |
| `./gradlew :factory-kernel:verifyJournal :factory-kernel:verifySkills :factory-kernel:verifyIntegration` | Kernel journal, legacy skills & integration | **Passed** |
| `./gradlew :factory-models:verifyModels` | Ollama, OpenAI-compatible loopback client & `AgentChatProtocol` | **Passed** |
| `./gradlew :workspace-engine:test` | `Phase1EngineTest`, `Phase2AgencyToolsTest`, `Phase3AgentRuntimeTest`, `Phase4SkillsTest`, `Phase6To9EngineTest`, `Agency043Test`, `CreationPlanner044Test`, `LocalModelAdmissionTest` | **Passed** |
| Electron E2E Integrations | `workspace-shell-integration.cjs`, `startup-canvas-retry-integration.cjs`, `worktop-forwarded-copy-integration.cjs` | **Passed** |
| Live Local GPU Ollama Assay | `llama3.1:8b` GPU streaming + multi-step `fs.list -> fs.read -> fs.write` approval pause/resume + `nomic-embed-text:v1.5` (`768d`) hybrid RAG | **Passed** |

[Main README](README.md) · [Previous edition (306)](README-306.md) · [Offline walkthrough](docs/readmes/307/index.html) · [Full edition index](docs/readmes/INDEX.md)
