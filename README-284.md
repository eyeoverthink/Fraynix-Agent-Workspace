# Edition 284 — Review exact two-camera Blender switches

2026-11-28 · [Edition 283](README-283.md) · [Offline walkthrough](docs/readmes/284/index.html) · [Full history](docs/readmes/INDEX.md)

Fraynix now reads two named cameras and explicit camera markers from a Blender shot. The pending review shows exact switch frames, label-center visibility on both sides of each switch, and the crate’s travel across the boundary. Both angles and the switch markers remain editable in the Blender export.

## Author and review the sequence

1. Open a timed shot in Spatial and select **Export Blender shot**. In Blender, keep **Primary camera**, duplicate it for a second perspective angle and edit that camera’s motion and lens.
2. In the primary Blender scene, bind a camera to a marker at frame 1. Bind the two cameras to distinct, alternating markers for subsequent switches. The demo uses **Primary camera → Shelf camera → Primary camera** at Blender frames **1, 49, 105**.
3. In Fraynix, reopen the source shot and select **Review Blender camera cut or sequence**. Expand **Exact camera switches and route continuity** to see the boundary frames and visible labels.
4. Select **Approve exact camera cut** after reviewing the evidence. After restart, **Resume Blender camera review** reopens the decision and **Recheck route and both takes** verifies the result. You can export the approved sequence as a portable shot or Blender project.

![The pending Blender sequence with label visibility and route evidence](docs/readmes/284/sequence-review.png)

![Fraynix reports each exact cut and brackets the first switch](docs/readmes/284/sequence-switches.png)

## Verification on Windows

| Check | Result |
| --- | --- |
| Exact cuts | Fraynix 48 and 104, corresponding to Blender 49 and 105. Every evaluated frame used the expected camera. |
| Visibility | CASE A17 increased from 51 to 82 visible centers. Its center entered view at the first cut and left view at the second. BAY RESERVE had 3 visible centers. |
| Continuity | The crate matched its original sampled route on all 144 frames. It advanced 2.47 cm across the first cut and 2.47 cm across the second. |
| Native route | 11 legs, a 1 m aisle and two protected shelves were verified before review. |
| Refusal | Duplicate Blender markers, missing initial or duplicate frame declarations, a changed shelf and a mismatched approval digest were refused. |
| Restart and Blender | The pending and approved reviews each survived an offline restart. The portable export reimported exactly. Blender 5.3.0 verified both 144-frame views and 229 label-center rays. |

![Blender render of frame 48, the final frame from camera A](docs/readmes/284/blender-before-switch.png)

![Blender render of frame 49, the first frame from camera B](docs/readmes/284/blender-at-switch.png)

The review covers a two-angle primary sequence and an independently reserved camera scene. Each cut takes effect on its bound marker's frame.

[Test results](docs/readmes/284/result.json) · [Approval receipt](docs/readmes/284/sequence-approval.json) · [Blender readback](docs/readmes/284/blender-proof.json) · [Design and reproduction](docs/publication284/plan.md)
