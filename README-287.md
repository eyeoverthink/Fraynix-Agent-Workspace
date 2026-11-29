# Edition 287 — Fraynix capabilities and fresh-computer review

2026-11-29 · [Edition 286](README-286.md) · [Offline guide](docs/readmes/287/index.html) · [Edition history](docs/readmes/INDEX.md)

Fraynix Agent Workspace is a local-first desktop app for inspecting, building, simulating and verifying things in a project. Chat, a real embedded browser, a creation canvas, physics and media tools share that workspace. A request can use a selected source, propose work, collect measurements and save an editable result with evidence for another session.

**Start here on the new computer.** Follow the [installation guide](docs/INSTALL.md) and [reviewer handoff](docs/publication287/reviewer-handoff.md). Create a new project. In the default interface, open **Tools → Interface options → Show all manual controls**, then select **Run guided proof**. This checks the embedded browser, actual interactions in a generated counter and a saved recipe with zero local models selected.

![Fresh Windows guided proof with a tested counter, embedded browser and saved recipe](docs/readmes/287/guided-proof.png)

## What runs where

| Layer | What it owns |
| --- | --- |
| Electron desktop | Chat and workspace UI, isolated app browser and preview, capture controls, permissioned file dialogs, validated browser actions, visible evidence and export dialogs. |
| Java workspace | Input binding, typed tool checks, durable goals and workflows, local state, verification, approvals, recovery and procedure memory. Its HTTP API binds to the same machine. |
| Native runtimes | Bullet runs mechanics and spatial checks. Game Lab runs the Java game runtime through a native graphics context. Java controllers can test bounded actions and compare them with verified outcomes. |
| Optional local model | Ollama supplies text, admitted tool proposals and vision for supported tasks. Java and the corresponding host verifier own the decision that an action succeeded. |
| Optional Blender | A local installation exchanges supported editable scenes, props, character rigs or camera shots through their respective workflows. |

[Runtime, serialization and permissions in detail](docs/publication287/runtime-and-storage.md) · [Exact tools and workspace actions](docs/publication287/tools.md)

```mermaid
flowchart LR
    A["Chat or workspace action"] --> B["Java binds the source and admits a procedure"]
    C["Optional local model"] -->|Proposal| B
    B --> D["Choose or approve when required"]
    D --> E["Native engine or desktop tool"]
    E --> F["Verify the observed result"]
    F --> G["Save result and evidence"]
```

## Capabilities you can try

| Area | Current behavior | Evidence and instructions |
| --- | --- | --- |
| Chat and coordination | Supported plain-language routes open the right tool, request a missing selection, keep a pending review, resume a goal and surface the result and evidence. Selected real local models can route some requests. | [Unified workspace](README-264.md) · [Plain language](README-210.md) · [Local model collider test](README-246.md) |
| Browser and system control | Navigate, read visible page content, click and type within admitted workflows, capture a selected app-browser element, and observe or track a chosen region. The app also handles its preview, user-selected files and native exports. | [Browser and local models](README-126.md) · [Browser perception](docs/BROWSER_PERCEPTION.md) |
| Data and creation | Import supported data, validate or convert values, export routed rows in source order, compare rows by key and unit, chart a selected result, and build an offline briefing. The canvas edits HTML/CSS/JS and runs browser assertions. A saved tool can be checked against Java on fresh inputs. | [Teach a data tool](README-193.md) · [Compare rows](README-200.md) · [Source-bound charts](README-211.md) · [Two-source briefing](README-208.md) |
| Physics and persistent worlds | Run ramp studies, compare observed and simulated motion, grab/move/release native bodies, plan pushes and obstacle routes, and check the result. Supported rehearsals rebuild a saved starting state and compare bounded alternatives. | [World continuity](README-035.md) · [Obstacle routing](README-277.md) · [Route proof](README-279.md) |
| Game Lab and Maps | Play original courses, inspect fixed-step state, create supported levels from text or images, playtest and repair them, and export playable offline HTML. Tile Workshop manages sprites, layers, colliders and recorded runs. | [Tile Workshop](README-230.md) · [Image to level](README-267.md) · [Repair a course](README-269.md) · [Courier physics](README-273.md) |
| Environment and Spatial | Import GLB environments, derive floor sections and height layers, reconstruct supported geometry from registered images or depth, edit mesh components/colliders, and exchange compatible scenes with Blender. Build posed human references from measurements and check doorway passage. | [Floor plan round trip](README-261.md) · [Mesh editing](README-226.md) · [Held-out reconstruction](README-253.md) · [Human scale](README-286.md) |
| Cameras and observations | Work with an authorized camera or existing footage, retain tracking loss and occlusion, and carry calibrated measurements with uncertainty into supported tasks. App-surface screenshots provide dated evidence. An admitted vision model can describe supported images. | [Physical calibration](README-037.md) · [Occlusion study](README-149.md) · [From observation to action](README-158.md) |
| Media and characters | Edit picture, overlay and audio in a bounded 24 fps timeline, export checked media, and make audio-reactive portraits and sprites. A separate Blender rig is available for supported original characters. Two-camera shot review uses exact cuts and timed labels against an approved route. | [Timeline and file formats](README-255.md) · [Avatar Studio](README-265.md) · [Blender rig](README-270.md) · [Camera cuts](README-285.md) |
| Memory and verification | Reopen history, inspect skills and procedures, verify exact source and result bindings, retire/reactivate procedures, and compare selected controllers or workflows on held-out cases. | [Procedure lifecycle](README-127.md) · [Abrupt restart tests](README-094.md) · [Verified reuse](README-103.md) |

**Tools** and **Ctrl+K** or **Cmd+K** open the launcher. This audit counted 31 discovery actions and 118 matching standard IDs across the Java and desktop catalogs. Two creation schemas and three task-specific decision tools have their own paths. Each request only receives the eligible tools for its state. The [inventory](docs/publication287/tools.md) links the complete definitions and a machine-readable snapshot.

![Tools searches workspace actions and registered tool entries](docs/readmes/287/tools-launcher.png)

![The local model routes a collider question into a saved mission with a verified outcome](docs/readmes/287/model-mission.png)

## What persists and travels

| Record | What it contains |
| --- | --- |
| Internal checkpoints | Versioned .fworld entity/component snapshots, plus workflow-specific JSON and logs. Checkpoints and saved reviews retain IDs, source and result hashes, and revision or approval bindings. |
| Authored scenes | Spatial JSON carries source IDs, scale, units, transforms, collider properties and optional triangle surfaces. Supported GLB and Blender exports use the workflow’s exchange contract. |
| Portable evidence | Selected shots, recipient revisions, avatars and levels have versioned JSON bundles. Import and replay with the feature documented for that format. |
| Data and media | CSV and JSON for supported data workflows, standalone HTML and editable source, PNG frames/sprites, and AVI/WAV/PNG plus timeline JSON for supported media. |
| Verification | Receipts retain identifiers, hashes and outcomes. A hash confirms byte identity against an expected value. An outcome also needs the relevant browser, native, held-out or measurement check. |

[Field-level formats, permissions and recovery](docs/publication287/runtime-and-storage.md)

![The offline routing dashboard keeps length and temperature summaries separate](docs/readmes/287/data-dashboard.png)

![A floor-plan request shows the room result beside chat](docs/readmes/287/environment-plan.png)

![A human reference and measured clearance after importing a revised Blender doorway](docs/readmes/287/human-scale.png)

## Local models and offline operation

The first dependency setup and model download need internet access. The prepared app can run its guided proof and supported deterministic workflows offline. Ollama runs separately, normally at loopback port 11434. Choose the installed tag under **Your agent**. Structured planning requires a tool-capable model where the workflow asks for one. Vision has a separate check. The historical collider routing run used `gpt-oss:20b`. Use `ollama list` for installed models and `ollama ps` for active residency. [Ollama hardware support](https://docs.ollama.com/gpu) · [Ollama local FAQ](https://docs.ollama.com/faq)

The app checks fresh loopback model metadata. The app’s offline setting blocks external browser requests while retaining loopback. The separate Ollama process and OS still have their own network controls. [Exact admission and control scope](docs/publication287/runtime-and-storage.md)

![The 24 fps media timeline with picture, overlay and audio tracks](docs/readmes/287/media-timeline.png)

![A comparison of label visibility before approval of an edited Blender camera cut](docs/readmes/287/camera-cut.png)

## How your computers and agents can work together

Use more CPU and GPU capacity by running **independent jobs in parallel**. Keep one machine responsible for the shared integration branch. Give the GPU PC a local model and private test project for inference, Blender and larger fixtures. Use a Mac or another PC for a clean installation and offline replay in its own project. Claude or Grok can independently review the public code and a specific workflow. Pass branches, receipts and portable artifacts between machines. Fraynix runs each project locally. Pooling GPUs for a single inference job or dispatching one Fraynix task across hosts would require a separate implementation.

A first shared goal could be **one human-scale scene built on Windows and rechecked on the Mac**, with a separate agent reviewing the tool and evidence boundary. The fourth participant can produce an input that challenges the claimed result. [Roles, exact setup and review packet](docs/publication287/reviewer-handoff.md)

Claude and Grok subscriptions can support separate review sessions. Their programmable APIs have separate billing. [Claude API billing](https://support.claude.com/en/articles/9876003-why-is-claude-api-usage-billed-separately-from-my-paid-claude-plan) · [Grok and xAI API accounts](https://docs.x.ai/console/faq/accounts)

![Fresh Relay Garden game frame produced by the Windows native smoke test](docs/readmes/287/game-frame.png)

## What this edition checked

The guide audits **edition 286 source at `b84627b19`**. A fresh isolated Windows x64 project passed the guided proof, a native Bullet incline reference, real fixed-step Relay Garden rendering and a reopen under its persistent Java owner. A separate fresh launch verified the exact guided-proof menu path from the default interface. The other screenshots carry their original editions and context. [Fresh smoke receipt](docs/readmes/287/fresh-smoke.json) · [Screenshot source index](docs/readmes/287/screenshot-sources.json)

The edition 286 hosted human-scale step passed on Windows x64 and Apple silicon. Intel Mac and Linux timed out waiting for the Spatial viewport canvas. Separate mesh/collider/browser-trace failures also left the full portable workflow red. Edition 286 records the native Blender round trip on Windows. [Hosted results](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46223636705) · [Blender evidence](README-286.md)

[Open the fresh reviewer handoff](docs/publication287/reviewer-handoff.md) · [Exact tools](docs/publication287/tools.md) · [Offline companion](docs/readmes/287/index.html)
