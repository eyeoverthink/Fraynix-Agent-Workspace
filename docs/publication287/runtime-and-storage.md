# Runtime, local models, authority and serialized state

This reference describes the audited Java Agent Workspace. Studio and earlier architecture experiments have their own documentation.

## Execution and authority

1. Electron opens the local project and starts or reconnects to its Java owner. Desktop calls use a bearer token on a loopback endpoint.
2. Java binds the input and workflow, then checks typed tool arguments and applicable approval or task-specific prerequisites. Model proposals use the same controls. A task can pause for a choice or review.
3. Java executes deterministic and native actions. Desktop effects use the authorized dispatcher. The browser and canvas run in isolated Electron sessions. Screen tools observe app-owned surfaces. Camera access and file selection use their explicit controls.
4. Verification can replay native state, validate the exact source or run real preview assertions on a visible result. Supported approvals bind a specific review. Durable tasks can reopen at a retained stage.
5. Browser, native simulation, renderer and stored project records have distinct state. Evidence joins them through identities, source hashes and clocks.

Workspace control covers the app browser, project files, canvas and supported world/physics/game actions. Arbitrary OS shell commands, desktop-wide control, a public MCP server and a LAN execution endpoint are outside the current workspace interface. The app’s processes and local Blender/Ollama still operate under their OS user. Offline is an app policy, with external OS and daemon traffic managed separately. [Java server](../../workspace-engine/src/main/java/fraymus/workspace/WorkspaceServer.java) · [Desktop dispatcher](../../workspace-desktop/main.cjs) · [Surface isolation](../../workspace-desktop/surfaces.cjs) · [Offline policy](../../workspace-desktop/network-policy.cjs)

## Model paths

| Path | Behavior |
| --- | --- |
| Model-free | Guided proof, deterministic request routes, supported file edits/exchanges/replays, physics, Game Lab and many artifact builds run with zero models selected. |
| Ollama text/tools | Java discovers loopback stores. It checks the advertised name, weight digest, positive size and fresh metadata. Tools are required for eligible planning paths. Remote proxy metadata, cloud tags and redirects are refused. |
| Optional local vision | Browser perception and app-screenshot observation require an admitted vision model. The screenshot observer also requires completion and checks its own 12 GB advertised-size bound. That observer uses the primary local endpoint. |
| Other local stores | The catalog can add loopback Ollama stores. It uses `FRAYNIX_LOCAL_MODEL_CATALOG` or the corresponding Java property. Its default metadata path is `$HOME/.fraynix-studio/models/local-model-catalog.json`. Actual tags and availability come from the service. |
| Hosted review | Claude and Grok can work in separate sessions today. Direct provider integration would need explicit credential storage, budgets, source sharing and verification. |

The daemon reports model metadata. `ollama ps` shows active residency. Benchmark on the target machine with the chosen model, context and concurrency. The Java Brain’s CPU/GPU experiments and Ollama inference use different runtimes and measurements. [Local admission](../../workspace-engine/src/main/java/fraymus/workspace/LocalModelAdmission.java) · [Catalog routing](../../fraynix-modules/factory-models/src/main/java/fraymus/llm/LocalModelCatalog.java) · [Ollama API](https://docs.ollama.com/api/introduction) · [Java Brain runtime](../JAVA_BRAIN_RUNTIME.md)

## Serialized state and exchange

| Record | Representation | What can be recovered |
| --- | --- | --- |
| Entity/component checkpoints | .fworld uses a binary envelope with magic, version, payload length and SHA-256. UUID entities have typed, versioned components with validated values. The store considers one previous generation on load failure. | Validated world or task state through the supporting reader. |
| Checked Java records | JSON envelopes with format, SHA-256 and data. The checked-file helper forces staged bytes and atomically replaces the file. Individual stores define their own limits and recovery. | Applicable approvals, reviews, requests and other checkpointed evidence. |
| Authored Spatial | `fraynix.spatial-scene` v1 JSON, right-handed Y-up, explicit source units, scale reference, gravity, source IDs, positions, quaternions, box dimensions, friction, restitution and mass. Optional checked triangle assets use float32 positions and 16-bit indices. | Source geometry, selectable objects and collider state. Human references keep an editable visual surface and a separate upright box. |
| Geometry and shots | Supported GLB or Blender plus workflow-specific shot/revision packages. Camera shots carry a route binding, frame-indexed poses, markers, labels and audit data. Recipient bundles can retain the original evidence and the new approval. | Editable exports and any results replayable through their documented importer and proof. |
| Datasets and artifacts | Original CSV/JSON and source bytes, artifact files and browser test receipts. Media and motion records include source identities, frames or ticks and units. | Supported charts, briefings, rendered outputs, source or replay. Timeline media specifically reads PNG, supported MJPEG AVI and mono PCM WAV. |
| Export and journal evidence | JSON/JSONL receipts with hash, size, source and result. Certain kernel journals link their entries. Bounded native exports may carry gzip data plus independently checked raw size and hash. | Identity and audit trail. Checking an outcome also requires the appropriate native, browser or measurement verifier. |

[World checkpoint](../../fraynix-modules/factory-runtime/src/main/java/fraymus/factory/WorldCheckpointStore.java) · [Checked files](../../workspace-engine/src/main/java/fraymus/workspace/AgentFiles042.java) · [Spatial schema](../../workspace-engine/src/main/java/fraymus/workspace/SpatialScene.java) · [Mesh encoding](../../workspace-engine/src/main/java/fraymus/workspace/SpatialVisualMesh.java) · [Shot store](../../workspace-engine/src/main/java/fraymus/workspace/RouteShotStore.java) · [Export receipts](../../workspace-desktop/exports.cjs)

The desktop project defaults to the user’s .fraynix-agent-workspace/projects/default directory. Set `FRAYNIX_WORKSPACE_PROJECT` before launch for a clean project. Startup failures are recorded in the project logs. Use a stopped project backup for complete local state and the documented export/import pair for portable replay. [Install and recover](../INSTALL.md) · [Portable shot](../../README-280.md) · [Recipient revision](../../README-239.md) · [Timeline codec and size limits](../../README-255.md)

## Memory and evidence scope

- A saved recipe or procedure retains a validated method and source bindings. Some workflows qualify reuse on fresh inputs, compare observed cost and rerun outcome checks. Retirement preserves the original evidence.
- Java Brain, contact controllers and tracking studies measure specific tasks and evaluation cases. Their records support a claim about that test. They do not establish LLM weight updates.
- App screenshots, physical camera measurements and synthetic geometry have different sources of truth. The doorway study measures authored geometry. Physical scale requires independent measurements. Held-out views test only the geometry observable from those views.

[Procedure lifecycle](../../README-127.md) · [Controlled Courier evaluation](../../README-273.md) · [Camera scale calibration](../../README-037.md) · [Reviewer guide](reviewer-handoff.md)
