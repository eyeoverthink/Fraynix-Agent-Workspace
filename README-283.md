# Edition 283 — Review a Blender camera cut against the verified route

2026-11-28 · [Edition 282](README-282.md) · [Offline walkthrough](docs/readmes/283/index.html) · [Full history](docs/readmes/INDEX.md)

Fraynix can review a primary camera cut edited in Blender. Before approval it samples the 144 frame-center poses, checks object geometry and label timing, replays the native route, and shows the same frame from the original and proposed camera.

## Edit and review the cut

1. Open a timed route shot in Spatial and use **Export Blender shot**.
2. In Blender, edit the **Primary camera** location, quaternion rotation or perspective lens keys. The demo raises the camera over the dispatch shelf for Fraynix frames 48–103. Save the cut as a separate .blend.
3. Open the exact source shot in Fraynix and select **Review Blender camera cut**. Inspect the side-by-side preview, gained and lost label-center counts, and measured aisle and shelf evidence. **Resume Blender camera review** restores a saved pending review after restart.
4. Select **Approve exact camera cut**. The engine replays the exact candidate before selecting the revision. You can reopen the result offline, export its portable package or send its sampled camera back to Blender.

![Before and proposed views with label visibility and route evidence before approval](docs/readmes/283/camera-review.png)

## Verification on Windows

| Check | Result |
| --- | --- |
| Camera samples | 56 of 144 evaluated poses changed. |
| CASE A17 | Visible label centers increased from 26 to 51, with 25 gained and 0 lost. |
| BAY RESERVE | 3 visible label centers, with its cue and attachment preserved. |
| Route | 11 legs checked, a 1 m aisle and 2 protected shelves. The reserved view stayed at least 59.7° from the candidate. |
| Refusal | Changed shelf geometry, a changed reserved camera, a no-op cut, a cut that loses a previously visible label for the entire cue and a mismatched approval digest were refused. |
| Restarts | The pending review survived the first offline restart. The approved cut and both takes survived the second. The portable package reimport matched. |
| Blender | Blender 5.3.0 independently evaluated both 144-frame views and 229 in-frame label-center rays. |

![The approved sampled camera replayed after an offline restart](docs/readmes/283/camera-replayed.png)

![Blender reopens the approved primary view at a shelf occlusion](docs/readmes/283/blender-primary-occluded.png)

![The independent Blender view sees CASE A17 at that same frame](docs/readmes/283/blender-reserved-reveal.png)

A reviewed cut uses the evaluated camera pose at each frame. Use Blender for subsequent camera edits. Fraynix retains the source route, label cues and original cut for review.

[Test results](docs/readmes/283/result.json) · [Exact approval receipt](docs/readmes/283/camera-approval.json) · [Blender readback](docs/readmes/283/blender-proof.json) · [Design and reproduction](docs/publication283/plan.md)
