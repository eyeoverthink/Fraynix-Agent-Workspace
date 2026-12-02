# Edition 308 — Offline Private-Model Agency Suite & Project NOMAD Bridge (Phases 10–14)

2026-12-01 · [Edition 307 (Phases 1–9)](README-307.md) · [Offline walkthrough](docs/readmes/308/index.html) · [Install guide](docs/INSTALL.md) · [Full history](docs/readmes/INDEX.md)

Edition 308 extends **Fraynix Agent Workspace** with **Phases 10–14**, unifying Fraynix’s verified 3D/spatial engines with the autonomous offline private-model runtime and adding a 100% loopback **Project NOMAD** connector (Kiwix `.ZIM` offline archives, Qdrant vector DB, FlatNotes, and Command Center) — turning an air-gapped knowledge hub into an active multi-agent engineering workbench.

---

## What's New in Edition 308 (Phases 10–14)

| Phase | Upgrade | Key Modules |
| :---: | --- | --- |
| **10** | **Native 3D/Spatial v2 Tools, Parametric Room Generator & Built-In Sample Loader** — Registers `env.inspect`, `env.createRoom` (parametric exterior walls, doorways, interior partitions → verified `.glb`), `env.floorplanCut`, `env.extrudePlan`, `env.heightLayers`, `env.importGlb`, and `env.samplesList`/`Load` in `ToolRegistryV2`; adds one-click **Load sample…** and **Generate 6×4.5m room** controls to the Environment toolbar with live SSE auto-refresh. | [SpatialAgencyToolsV2.java](workspace-engine/src/main/java/fraymus/workspace/SpatialAgencyToolsV2.java), [environment.js](workspace-desktop/renderer/environment.js), [Phase10SpatialToolsTest.java](workspace-engine/src/test/java/fraymus/workspace/Phase10SpatialToolsTest.java) |
| **11** | **Visual Diff Cards, Automatic Rollback Checkpoints & Live Ollama VRAM / Context Meter** — Pre-edit atomic snapshots (`runtime-v2/checkpoints/`), green/red unified line diffs on `fs.write`/`fs.patch` approval cards, one-click **Undo edit** & `fs.revert`, session approval rules, live Ollama `/api/ps` resident VRAM monitor with one-click **Unload**, and live context-window budget meter (`~tokens / num_ctx`). | [CheckpointStoreV2.java](workspace-engine/src/main/java/fraymus/workspace/CheckpointStoreV2.java), [OllamaIntegration.java](fraynix-modules/factory-models/src/main/java/fraymus/OllamaIntegration.java), [compute-panel.js](workspace-desktop/renderer/compute-panel.js), [agency-tools-panel.js](workspace-desktop/renderer/agency-tools-panel.js), [agent-v2-panel.js](workspace-desktop/renderer/agent-v2-panel.js) |
| **12** | **Planner → Parallel Workers → Critic/Verifier Teams & Schema-Guided Tool Repair** — Adds `agent.team` running concurrent specialist workers through an independent Critic/Verifier with automatic `VERDICT: REVISE` revision loops and optional detached `git worktree` isolation, plus automatic primitive type coercion & schema-guided repair hints for 8B–14B local models. | [AgentRuntimeV2.java](workspace-engine/src/main/java/fraymus/workspace/AgentRuntimeV2.java), [Phase12CriticAndRepairTest.java](workspace-engine/src/test/java/fraymus/workspace/Phase12CriticAndRepairTest.java) |
| **13** | **Next-Gen Offline RAG & Loopback Project NOMAD Bridge** — Upgrades `LocalRagStore` with pure-Java `.docx`/`.xlsx`/`.epub`/`.html` text extraction, AST/symbol-aware code chunking, IDF-weighted lexical scoring, and two-stage phrase+coverage reranking. Adds `NomadBridgeV2` (`nomad.status`, `nomad.kiwixSearch`, `nomad.kiwixRead`, `nomad.qdrantSearch`, `nomad.notesSearch`) enforcing strict loopback-only URLs. | [LocalRagStore.java](workspace-engine/src/main/java/fraymus/workspace/LocalRagStore.java), [NomadBridgeV2.java](workspace-engine/src/main/java/fraymus/workspace/NomadBridgeV2.java), [Phase13RagAndNomadTest.java](workspace-engine/src/test/java/fraymus/workspace/Phase13RagAndNomadTest.java) |
| **14** | **Vision Pixel Diff, 100% Offline Voice, Trust Profiles, Process-Tree Sandboxing & Signed `.fraynix-pack` Bundles** — Adds `vision.v2.diff` pixel-level before/after bounding-box comparator; `LocalVoiceServiceV2` (`voice.status`, `voice.speak` via Windows SAPI/macOS `say`/Piper, `voice.transcribe` via local `whisper-cli`); selectable **Trust Profiles** (`read_only`, `supervised`, `autonomous_sandbox`) with full child-process cleanup & credential scrubbing; and SHA-256 verified `.fraynix-pack.json` export/import in the **NOMAD & Packs** tab. | [DesktopBridgeV2.java](workspace-engine/src/main/java/fraymus/workspace/DesktopBridgeV2.java), [LocalVoiceServiceV2.java](workspace-engine/src/main/java/fraymus/workspace/LocalVoiceServiceV2.java), [AgencyPackServiceV2.java](workspace-engine/src/main/java/fraymus/workspace/AgencyPackServiceV2.java), [AgencyPermissionPolicy.java](workspace-engine/src/main/java/fraymus/workspace/AgencyPermissionPolicy.java), [SandboxedShellTool.java](workspace-engine/src/main/java/fraymus/workspace/SandboxedShellTool.java), [agency-suite-v2.js](workspace-desktop/renderer/agency-suite-v2.js) |

---

## Using Fraynix with Project NOMAD

1. Open **Memory, Automations, Router & NOMAD** → **NOMAD & Packs** tab.
2. Confirm your local loopback ports (defaults: Kiwix `http://127.0.0.1:8090`, Qdrant `http://127.0.0.1:6333`, FlatNotes `http://127.0.0.1:8085`, Command Center `http://127.0.0.1:8080`) and click **Save & probe NOMAD**.
3. Toggle **Autonomous Agent (v2)** on in Chat: your private local model can now search offline Wikipedia/WikiMed/iFixit via `nomad.kiwixSearch` / `nomad.kiwixRead`, run vector retrieval on `nomad.qdrantSearch`, inspect FlatNotes via `nomad.notesSearch`, synthesize findings with `agent.team`, edit workspace code with visual diffs & undo checkpoints, generate verified 3D rooms/floor plans, and speak summaries aloud offline.

---

## Verification Matrix

| Suite | Coverage | Result |
| --- | --- | --- |
| `npm.cmd --prefix workspace-desktop test` | 35 suites (integrity manifest, policy, shell, Edition 306 handoffs, all v2 panels) | **192 / 192 passed** |
| `./gradlew verifySourceIsolation` | Module boundary & source isolation guardrails | **Passed** |
| `./gradlew :factory-models:verifyModels` | Ollama `/api/chat`, `/api/embed`, `/api/ps`, OpenAI-compatible loopback SSE | **Passed** |
| `./gradlew :workspace-engine:test` (Phases 1–14 + Core) | 13 test classes (`Phase1`..`Phase14`, `Agency043`, `CreationPlanner044`, `LocalModelAdmission`) | **40 / 40 passed** |

[Main README](README.md) · [Previous edition (307)](README-307.md) · [Offline walkthrough](docs/readmes/308/index.html) · [Full edition index](docs/readmes/INDEX.md)
