# Edition 282 — Review Blender timing and replay the approved cut

2026-11-28 · [Edition 281](README-281.md) · [Offline walkthrough](docs/readmes/282/index.html) · [Full history](docs/readmes/INDEX.md)

Fraynix can read visibility timing from an edited Blender shot, show the exact interval changes, and generate a new cut after approval. The import uses the original verified shot to independently rebuild the expected Blender scene. It checks the cameras, geometry, object attachments and styles before accepting a timing review.

## Edit and verify the round trip

1. Open a timed route shot in Spatial and select **Export Blender shot**. Keep that source shot available in Fraynix.
2. In Blender, choose **Primary shot**. For each label you want to retime, select its **Label** and **Text** objects in the Outliner. Move their paired visibility keys in the Dope Sheet so viewport and render timings agree. Keep constant interpolation, one visible interval and whole-frame keys. Blender frame 1 is Fraynix frame 0. The end key is the first hidden frame.
3. Save as a separate .blend. Open the source shot in Fraynix and select **Review Blender timing**. The review shows the old and new frame ranges. Use **Resume Blender timing review** if you restart.
4. Select **Approve timing and render**. Fraynix checks the original clean take and renders a separate annotated revision. The new cut can be reopened, exported as a portable shot or sent back to Blender.

![The two Blender timing changes waiting for exact approval after restart](docs/readmes/282/timing-review.png)

## What passed on Windows

| Check | Result |
| --- | --- |
| Actual Blender edit | CASE A17 moved from [11, 132) to [15, 128). BAY RESERVE moved from [12, 32) to [20, 29). |
| Exact approval | The pending review reopened after restart. A mismatched approval digest was refused. |
| Picture comparison | All 144 clean JPEGs matched. 11 annotated frames changed only at the retimed boundaries. |
| Refusals | A changed camera key, a changed shelf vertex and conflicting reserved-camera timing were independently refused. |
| Replay | The approved revision and receipt reopened after a second restart. Blender 5.3.0 independently checked both 144-frame scenes and 229 projected label-center rays. |

![Fraynix replays the approved revision after a second restart](docs/readmes/282/timing-replayed.png)

![Blender reopens the approved cut at the primary camera occlusion](docs/readmes/282/blender-primary-occluded.png)

![The reserved Blender camera shows CASE A17 on the same frame](docs/readmes/282/blender-reserved-reveal.png)

Use one visible interval per label. Fraynix reads timing from the primary Blender scene. The reserved scene can carry the original schedule or the same intentional change. The import retains the .blend hash in its local approval receipt.

[Test results](docs/readmes/282/result.json) · [Approval receipt](docs/readmes/282/approval.json) · [Blender readback](docs/readmes/282/blender-proof.json) · [Design and reproduction](docs/publication282/plan.md)
