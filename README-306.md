# Edition 306 — Open verified collider and Blender handoffs from Workspace

2026-12-01 · [Edition 305 worktop handoffs](README-305.md) · [Offline walkthrough](docs/readmes/306/index.html) · [Full history](docs/readmes/INDEX.md)

**Verified handoffs** gives collider archives and portable route shots one entry through Workspace Tools and Chat. The picker uses the file’s declared format to select the existing verifier, so the displayed filename can be anything.

## Open and resume a handoff

1. Search for **Verified handoffs** in **Tools** or ask Chat to “Open verified handoffs.”
2. Choose **Open and verify handoff**. Try the [Raised Switchyard collider package](docs/readmes/245/raised-switchyard-reviewed.fraynix-recipient.json) or export a [portable route shot](README-281.md). A collision bundle opens the native replay viewer. A portable shot opens both checked takes and the Blender controls.
3. To import a Blender camera file, open or resume the shot it was exported from and choose **Review Blender camera file**. Review the measured differences before approving the exact cut.
4. After restarting, ask “Resume the saved collider mission,” “Resume the saved Blender camera review,” or “Resume the Blender timing review.” Continue in the review that owns approval and export.

![Search Workspace Tools for portable collider evidence](docs/readmes/306/handoff-workspace-tools.png)

## What passed

- **Raised Switchyard** reopened its collision archive through Tools, replayed it locally, and retained the collider mission and exact export after restart. The five probes measured four earlier contacts and one later contact for the resized collider.
- **Blender camera review** opened through the same file chooser. The approved two-camera sequence reopened in Chat and replayed all **144 frames per take**. Blender reopened the editable export independently.
- The tests used misleading filenames, refused invalid JSON and changed protected Blender geometry, and exercised the existing exact approval and export checks.

![The shared picker opens the collision viewer and replays the archive in local physics](docs/readmes/306/handoff-collider-replayed.png)

![Chat reopens the approved Blender camera review after restart](docs/readmes/306/handoff-blender-resumed.png)

[Collider test results](docs/readmes/306/workspace-collider-handoff.json) · [Blender test results](docs/readmes/306/workspace-blender-handoff.json) · [Design and reproduction](docs/publication306/plan.md)
