# Tool and action inventory

Checked source b84627b19. Each count is a separate layer. Model admission chooses an eligible subset for each request.

| Layer | Count | Meaning |
| --- | ---: | --- |
| Workspace discovery | 31 | Opens or suggests workspace actions. The app also has manual controls. |
| Standard model tools | 118 | Java and desktop catalogs have the same dotted IDs. |
| Creation schemas | 2 | Artifact behavior contract and submission. |
| Specialized decision tools | 3 | Per-request Java selectors for chain, Ramp and local workflow. |

[Exact JSON inventory](../readmes/287/tool-inventory.json) · [Java tool schemas](../../workspace-engine/src/main/resources/tools-044.json) · [Desktop catalog](../../workspace-desktop/policy.cjs) · [Discovery source](../../workspace-desktop/renderer/workspace-capabilities.mjs)

## Workspace actions

| Action | What it exposes |
| --- | --- |
| Environment | Open an imported room or building and inspect its geometry. |
| Floor plans | Measure a horizontal section or build geometry from a scaled floor plan. |
| Height layers | Compare geometry across heights and review where its shape changes. |
| Desk recording mission | Resume a recording, verified preview, and draft calendar event. |
| Browser | Open the embedded browser for web pages and local files. |
| Inspect the current page | Read what is visible on the current browser page. |
| Motion media | Build video, audio, a poster, and a timeline from a completed motion recording. |
| Tile Workshop | Edit tile levels and inspect or replay recorded playtests. |
| Game Lab | Open the Java game workspace for playing and verifying levels. |
| 3D Lab | Open mechanics scenes to test motion, collisions, and forces. |
| Spatial | Inspect models, place objects, and review collision and geometry evidence. |
| Maps | Open or create a playable map from a reference image. |
| Perception | Open browser perception tools to observe and track a target. |
| Live preview | View the active project artifact and its checked result. |
| Source editor | Review or edit the source of the active project artifact. |
| Project files | Find saved artifacts, scenes, and project skills. |
| Data tasks | Import and analyze data, then review checked results. |
| World model | Review the learned model and its predictions against observed motion. |
| Java Brain | Inspect the local controller, training, and checked feedback. |
| Activity | See recent work, task status, and execution evidence. |
| Knowledge and tools | Inspect project knowledge, retained sources, and available tools. |
| Media timeline | Arrange clips, images, and audio and verify the edited timeline. |
| Avatar Studio | Turn an image into a talking portrait, game character and walk sheet. |
| Image to playable level | Build a playable course with the imported character, test it and export offline. |
| Sprite editor | Isolate a sprite and build a playable 2D scene. |
| Task history | Reopen finished work and recheck its original evidence. |
| Ramp setup | Choose or save the measured input for a ramp experiment. |
| Relay mission review | Review the checked Relay playtest mission. |
| Request workbench | Open and review durable work from natural-language requests. |
| Saved skills | Browse the project’s verified skills and procedures. |
| What can I ask? | Find a supported request or open a workspace tool. |

## Standard model tools

A question mark marks a field that is optional in the base schema. Java can narrow the schema per task. The JSON retains full definitions and bounds.

### agent

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| agent.read | None | Read actual continuing Java identity, independent clocks, shared sensory state, retained experience and integrity audit. No supplied facts or action authority. |
| agent.report | None | Open and verify a dated Java continuity report with exact identity, boot and source evidence. Does not prove consciousness, physical truth or policy improvement. |

### alignment

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| alignment.read | None | Read and pin the selected measured mat registration and manual trial, independent checks, source clocks and actual failures. No camera capture, supplied truth or native motion. |
| alignment.report | None | Open and check exact pinned numeric alignment/physical-trial evidence, source identities, landmark rows and Java views. No raw camera pixels or native action. |

### artifacts

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| artifacts.list | None | List saved artifacts and versions. |

### body

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| body.cancel | None | Cancel an owned manipulation, stop pending motion and remove its native constraint. |
| body.capture | None | Capture the actual final view of this task’s owned native body run. The host binds the observer and source. |
| body.grab | entityId | Attach a real native constraint to a visible dynamic Block within 6 m. Requires fresh observation; no current experiment. The host binds actual task ownership and a fresh source. |
| body.move | target | Move the held body toward a world-space target through native solver ticks, collisions and a bounded constraint. Read measured reached/blocked outcome. |
| body.release | None | Remove the native constraint, preserve velocity and simulate 0.5 s of actual gravity/contact response; settles this manipulation run. |

### browser

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| browser.click | observation, ref | Click a control from a fresh observation. |
| browser.navigate | url | Navigate the visible real browser to an http/https URL. |
| browser.observe | None | Read bounded page text and interactive controls, with observation ID. |
| browser.type | observation, ref, text | Fill a text control from a fresh observation. |

### calibration

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| calibration.apply | id | Apply only a completed accepted current fit; returns durable scene receipt. |
| calibration.cancel | id | Cancel an active native calibration. |
| calibration.read | id | Read real job progress, selection and validation metrics. Use this to wait for settlement. |
| calibration.report | id | Open and test a real host-rendered calibration report with original CSV and exact native evidence. |
| calibration.resume | id | Explicitly resume a cancelled or interrupted calibration using frozen inputs. |
| calibration.rollback | id | Restore the prior parameter only without intervening authored changes. |
| calibration.start | trainingSceneId, trainingSceneVersion, validationSceneId, validationSceneVersion, trainingDatasetId, trainingDatasetVersion, validationDatasetId, validationDatasetVersion, parameter, minimum, maximum, seconds, toleranceM, minImprovementM | Start a durable one-parameter native Bullet search. Training-only selection then separate validation. Does not edit authored scenes. |

### canvas

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| canvas.observe | None | Inspect the visible running artifact. |
| canvas.read | id | Read an existing artifact and current revision. |
| canvas.test | steps | Interact with the current artifact and check exact observable results. At least one assertion. Saves real receipt. |
| canvas.write | title, files, sources?, id?, expectedVersion? | Create or revise a real runnable web artifact. index.html required. Existing artifact requires expectedVersion. Opens live preview. |

### comparison

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| comparison.report | id | Create and open a standalone local report, preserving original CSV and comparison JSON. Host verifies actual report DOM; numerical agreement is separate. |

### construction

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| construction.start | centerX?, centerZ?, forceLimitN?, torqueLimitNm?, saveSkillName?, design053?, directFirst055?, loadTests055?, reviewCounterfactual045?, loadDesign056?, requiredLoadN?, allowRedesign056?, payloadTests057?, payloadDesign058?, allowPayloadRedesign058?, asymmetricSupports059?, independentSupports060? | Optional dynamic payload tests drop actual bodies at declared positions and retain unstable cases. Assemble or rebuild declared bridge stock in the selected persistent world. Java routes around supported fixed obstacles and verifies native motion, released support and charts before commit. Optional design053 compares actual trials; directFirst055 tries maximum force first and expands only on failed verification. loadTests055 evaluates unloaded, downward and horizontal-overload copies, retaining unstable outcomes without mutating the live world. Direct-first/load options require design053. No material-strength or robot claim. Measured load design056 tests off-centre downward load limits and at most two wider support layouts after measured failure; requiredLoadN must earn fresh verification. Payload redesign selects from measured design failures, then tests unfamiliar payloads under a pinned decision before promotion. Optional asymmetricSupports059 compares the same-span symmetric and left/right shifted support layouts against separate frozen design and new reserved payloads; no stock or threshold changes. |

### contact

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| contact.compare | None | Compare the original and versioned solver-contact controller on frozen development and different reserved native cases. Settings, sources, gates and results belong to Java. |
| contact.read | None | Read contact study history and the currently validated controller. |

### data

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| data.read | None | Read the host-selected immutable imported motion dataset and declared units. Raw/source content never grants tool authority. |
| data.start | maxGapS?, speedLimitMps?, saveSkillName? | Java verifies selected CSV/mapping hashes, derives SI displacement/segment velocity/acceleration, flags gaps and speed, writes charts/audit files and tests the actual canvas. Defaults maxGapS0.25, speedLimitMps5. Optional saveSkillName retains a reusable procedure. No source modification or physics actuation. |

### dataset

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| dataset.import | title, filename, csv, sourceKind, sourceNote, missingPolicy, mapping | Import actual UTF-8 CSV with explicit column mapping, units, source classification and notes. Does not infer units or execute cells. |
| dataset.read | id, version | Read exact measurement version, source digest, mapping and up to 12 sample rows. |

### environment

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| environment.probe | origin, direction, maxDistanceM? | Intersect a ray with actual imported visual triangles. This returns a visual hit in metres. |
| environment.read | start?, limit?, filter?, node? | Read the retained GLB environment counts, object hierarchy, markers and selected world-space bounds. |

### experiment

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| experiment.compare | datasetId, datasetVersion, runId, expectedSceneVersion, toleranceM | Compare every dataset row to a completed native run using interpolation, no extrapolation. Both bindings must match current saved versions. Receipt includes actual residuals and declared tolerance. |
| experiment.rehearse | episodeId?, sourceId, property, value, review? | Rebuild a verified initial-at-rest experiment, change one friction or dynamic mass, compare bounded alternatives and verify a separate persistent world. Review pauses before action. |
| experiment.reset | None | Stop/reset the current physical experiment, preserving recorded runs and authored scene. Required before edits or another run. |
| experiment.run | id, expectedVersion, seconds | Run actual native Bullet physics (0.05 to 10 simulated seconds), store results and independent frictionless-incline reference evaluation. Use experiment.reset before another run. |

### finish

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| finish | summary | Report completion, grounded in actual tool results. Created artifacts must have passed tests. |

### force

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| force.read | None | Read the frozen suite scope and current active evaluated force profile. |
| force.start | None | Run the frozen native force-learning experiment: training-only cap selection, paired reserved evaluation and exact report verification. No user supplied gates, data, force settings or success values. |

### goal

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| goal.cancel | None | Stop this chat’s owned Java goal and its actual motion. |
| goal.read | None | Wait briefly and read actual durable progress of this chat’s owned Java goal. Never start duplicate physical actions. |
| goal.resume | id | Explicitly resume an interrupted Java goal from verified state. Incomplete physics becomes a new recorded attempt. |
| goal.start | angleDeg?, friction?, gravityMps2?, massKg?, targetM?, disturbanceMps?, browserContext?, saveSkillName? | Java completes prediction, native target-reaching with a scheduled disturbance, physical checks, motion chart and actual canvas verification. Optionally retains a reusable skill. Current selected scene is bound by the host unless sceneId/version supplied. Defaults target 1.2 m, disturbance +0.35 m/s. |

### map

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| map.read | None | Inspect the selected original palette-map reference or compiled native world. User-declared passability, actual source hash and learned frequencies; host binds selection. |
| map.start | materials?, constraints?, seed?, width?, height?, cellSizeM?, friction?, disturbanceNs?, saveSkillName?, pins? | Java learns image adjacency, preserves hard pins, compiles real colliders, navigates a force-driven avatar with feedback and verifies actual trace/charts; optionally retain a skill. For selected existing maps omit generation fields. |

### memory

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| memory.search | query | Search existing project memory through the Fraynix kernel. |

### object

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| object.read | None | Read the selected durable human-associated object, original camera provenance and actual research history. Labels are human guidance, not visual recognition. |
| object.report | None | Open and test the actual cached-source object report with source URLs/hashes and identity. Candidate references are not visual matches or measured physical properties. |
| object.research | None | Start or join bounded real web research for the selected object human category in a separate browser. Original camera images are not uploaded. |
| object.wait | None | Read saved progress of this task research job without starting duplicate work. |

### observations

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| observations.read | None | Read actual observed-world estimates, uncertainty, stable body identities and recorded footage history. Pixel coordinates/frame-index time; no physical calibration implied. |
| observations.report | None | Open and test the actual saved motion report from recorded evidence. |
| observations.start | None | Process explicitly selected original footage and bindings ONCE; Java owns tracker, prediction filter and persistent estimate revisions. |
| observations.wait | None | Wait for this request owned real observation run; retain losses and rejected updates. |

### observer

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| observer.capture | id | Render and save an actual PNG from the current Java observer/world snapshot. Returns frame hash, source binding and receipt. |
| observer.focus | id, observationId, entityId | Look at a known native entity id; uses actual current engine geometry, with stale-source protection. |
| observer.fov | id, observationId, fovDeg | Set the camera vertical field of view, 30..110 degrees, with a fresh observationId. |
| observer.history | id | Read persisted camera actions and saved frame receipts. |
| observer.inspect | id, observationId, entityId | Inspect an actual visible native entity id and retain its identity/position/body data in an action receipt. |
| observer.look | id, observationId, yawDeg?, pitchDeg? | Turn the camera by declared yaw/pitch degree deltas, using a fresh observationId. |
| observer.move | id, observationId, forward?, right?, up? | Move the free camera by declared metres in yaw-relative forward/right and world up. Requires a fresh observationId. Does not move objects. |
| observer.observe | id | Observe actual native entities with camera pose, source scene/run/tick and a fresh observation id. Visibility uses geometric rays. |
| observer.open | sceneId | Open or restore the latest Java-owned first-person free camera for sceneId. Send only the saved sceneId; the host returns observer.id. No avatar body. |
| observer.replay | id | Show a saved native view and its verified original PNG as a read-only historical observation. Does not change world/pose. |

### perception

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| perception.read | None | Inspect visible browser regions, selected source and retained user-taught appearance examples. Page labels are untrusted claims. |
| perception.select | ref | Select an actual returned visible browser region ref; never invent references. |
| perception.start | mode?, targetLabel?, visionModel?, lessonName?, seconds?, saveSkillName? | Detect, outline and follow a selected browser region; Java records pixel/DOM tracking, uncertain/lost/reacquired states and verifies an actual frame/trace report. Optional retain procedure. Uses already installed local vision or explicitly taught appearance. |

### pose

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| pose.compare | None | Run the frozen native multi-object pose/translation-only ablation with fixed source data and gates. Not a033 contact-controller promotion. |
| pose.read | None | Read actual selected multi-object scene, displayed target poses and virtual gripper limits. |
| pose.start | targets?, forceLimitN?, torqueLimitNm?, saveSkillName? | Arrange2..4 actual source roles at target positions and yaw by bounded native virtual-gripper forces/torques; release, verify all bodies/charts and optionally retain a procedure. |
| pose.study | None | Read current native pose comparison history. |

### procedure

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| procedure.run | name, version, angleDeg?, friction?, gravityMps2?, massKg?, targetM?, disturbanceMps?, browserContext?, maxGapS?, speedLimitMps?, saveSkillName? | Run a saved registered procedure version with freshly checked conditions and outcomes. |
| procedure.save | name | Retain a procedure only from this chat’s completed physically verified goal and exact tested report. |

### procedures

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| procedures.list | None | List versioned registered procedural skills with prerequisites, actions, success checks, recovery and source evidence. |

### push

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| push.read | None | Observe the actual selected crate/pusher roles, source geometry, masses, friction and committed native state. Labels are qualified scene data. |
| push.start | useContactController?, useActiveProfile?, displacementM, initialForceN?, maxForceN?, saveSkillName? | Plan reachable standing poses and push the selected crate by bounded native pusher forces. Java owns collision timing, measured jam recovery, both-body checkpoints and exact report verification. No direct crate force or grip. |

### run

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| run.csv | id | Save actual recorded native position/velocity/contact samples as CSV. |
| run.export | id | Save a settled native run as JSON with actual samples, commands, source definition and results. |
| run.video | id | Render recorded native poses to a real silent WebM video, up to 30 s at nominal 30 fps. |

### runtime

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| runtime.project | view | Inspect an exact-source Java perspective/top/front/side projection. Game render layer is not physical depth; no geometry or poses can be supplied. |
| runtime.read | None | Read the user-selected shared spatial source, actual stable entity identities, source clocks/units and separately qualified observations. Pins exact data; cannot start or actuate a runtime. |
| runtime.report | None | Open and verify the exact pinned snapshot report, source/entity identity, camera projections and compact rows. Does not change the source. |

### scene

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| scene.clone | id | Create a new native scene with equivalent supported geometry/parameters, fresh entity IDs and import provenance. Reset active physics first. |
| scene.create | title, parameters? | Create a persistent actual 3D ramp scene with SI parameters, stable entity IDs and version. |
| scene.export | id | Save a portable native scene JSON file and return its validated data and file receipt. |
| scene.import | package | Validate and recreate a supported fraynix.scene package as a new scene. Data only, no code execution. |
| scene.read | id | Read the authored scene and its real 3D entities. |
| scene.update | id, expectedVersion, title, parameters | Revise bounded authored parameters after reset, with version conflict protection. |

### screen

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| screen.read | None | Read dated app-surface screenshots, local visual estimates, original hashes and retained routine matches. No supplied facts or capture of other desktop apps. |
| screen.report | None | Open and verify the actual saved visual witness report for a recorded Java task. Pixel differences and captions are not task success. |

### self

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| self.read | query? | Read current registered capabilities, actual host/network/camera state, persistent object and research counts, recent execution receipts. Network allowed is not proof of connectivity. |

### skill

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| skill.run | name | Recreate and test an existing verified recipe as a new artifact. |
| skill.save | name, description | Save the current artifact as a reusable recipe only after tests pass. |

### skills

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| skills.list | None | List verified reusable web-artifact recipes. |

### space

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| space.export | None | Save the completed owned procedural space as a real verified portable JSON package. Host binds goal identity. |
| space.start | type, dimensions, seed, samples?, iterations?, step?, influence?, kill?, side?, rooms?, saveSkillName? | Generate and verify actual Java procedural coordinates: colonization in2..16 dimensions or connected BSP dungeons in2..4 dimensions. Seeded, bounded, full source, actual projections and reusable procedure. No Processing dependency or physical-reality claim. |

### spatial

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| spatial.read | None | Read the explicitly selected imported box scene and dynamic object, scale and qualified source. |
| spatial.start | displacementM, saveSkillName? | Forecast finite native routes, actually grab/move/release the selected object, check outcomes and chart forecast versus actual. Host binds actual scene/object. Horizontal relative displacementM in metres is required. Optional saveSkillName. No real-room or universal learned-model claim. |

### tabletop

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| tabletop.answer | question | Ask a registered Java evidence question about selected tabletop position, motion, visibility, calibration, prediction or limits. No model-supplied measurements. |
| tabletop.read | None | Read the explicitly selected actual tabletop camera run, planar measurements, tape check, freshness and uncertainty. Human target labels are not recognition. |
| tabletop.report | None | Open and test the actual numeric tabletop report; no private camera image is included. |

### tile

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| tile.comparison | id? | Read a saved tile playtest comparison and its source-bound measured outcomes. |
| tile.image | runId?, tick?, assetId? | Save the exact PNG of a replayed tile tick or a verified level asset. |
| tile.level | start?, limit? | Inspect the selected saved tile level, layer depths, score rules, source image IDs and object geometry. |
| tile.pixels | runId?, tick?, assetId?, x, y, width?, height? | Read exact RGBA values from a bounded rectangle in a tile tick or verified level asset. |
| tile.replay | runId?, jumpTick, replacementTick? | Recreate the exact saved tick inputs and compare it to omitting or moving one recorded jump. Restricted to the same saved level and input window. |
| tile.ticks | runId?, start?, limit? | Read exact 120 Hz Tile Workshop rows and score events from a live or saved playtest. |

### tracking

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| tracking.read | None | Inspect explicitly selected tracking sequences, installed frozen profiles and recorded comparisons. Source split labels are declared. |
| tracking.report | None | Open and test the actual completed comparison report, including rejected candidates. |
| tracking.rollback | None | Restore the installed rgb-v1 baseline and retain the profile history. |
| tracking.start | autoPromote? | Compare the two installed frozen CPU tracker profiles on selected sequences. Java owns fixed accuracy/negative-control gates and optional promotion. Host binds dataset IDs. |
| tracking.wait | None | Wait for this chat’s one saved tracking comparison; no duplicate starts. |

### world

| Tool ID | Schema fields | Registry description |
| --- | --- | --- |
| world.arrange | targets?, forceLimitN?, torqueLimitNm?, saveSkillName?, selectiveMemory079? | Continue the current versioned world with bounded native forces/torques; verify all bodies and actual charts before advancing its head. Never reset the original source. Set selectiveMemory079 to use current-world procedures chosen by measured memory benefit, proof cost and uncertainty. Original checks remain mandatory. |
| world.model | None | Read the actual learned native world model, validation status and supported physical domain. |
| world.observe | None | Observe the selected persistent world current revision and all native body kinematics; explicitly refresh a stale request binding. |

## Special-purpose schemas

| Tool ID | Scope | Source |
| --- | --- | --- |
| creation.contract | Declare actual observable interactions and success checks before code generation. Source-derived counts use sourceRows:true or sourceCount, never hardcoded dataset counts. | [Creation schemas](../../workspace-engine/src/main/resources/creation-tools-044.json) |
| creation.submit | Return a complete runnable index.html document. Put CSS and JavaScript inline. Java owns source inputs, artifact identity and verification. | [Creation schemas](../../workspace-engine/src/main/resources/creation-tools-044.json) |
| chain.recommend | Choose or ask about an allowed two-procedure chain. | [Java schema](../../workspace-engine/src/main/java/fraymus/workspace/ChainRecommendation.java) |
| ramp.select | Select among admitted ramp inputs and procedures. | [Java schema](../../workspace-engine/src/main/java/fraymus/workspace/RampProcedure.java) |
| workflow.select | Select from a request-specific list of allowed local procedures. | [Java schema](../../workspace-engine/src/main/java/fraymus/workspace/LocalWorkflowSelection.java) |

Saved procedures use permitted actions and retained evidence. They have their own registry and lifecycle. Manual Human scale and the native Blender chooser use dedicated UI handlers.

[Capabilities and screenshots](../../README-287.md) · [Runtime and serialization](runtime-and-storage.md) · [Reviewer handoff](reviewer-handoff.md)
