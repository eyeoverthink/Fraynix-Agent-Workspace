# Edition 285 — Adjust Blender cut frames in Fraynix

2026-11-28 · [Edition 284](README-284.md) · [Offline walkthrough](docs/readmes/285/index.html) · [Full history](docs/readmes/INDEX.md)

Fraynix can move the existing switches in a two-camera Blender sequence. Before approval, it compares the edited cut with the preceding verified cut. The review shows gained and lost label-center frames, measured crate travel at each cut and a preview at a frame that illustrates the change.

## Adjust and review a cut

1. In Spatial, choose **Review Blender camera cut or sequence**, or select **Resume Blender camera review** to reopen a saved review.
2. Under **Adjust cut frames**, enter the new Blender frame numbers. The starting angle remains at frame 1. Switches use distinct, increasing whole frames.
3. Select **Verify cut changes**. Review the two comparison images, the visibility totals and **Exact camera switches and route continuity**.
4. Select **Approve exact camera cut**. After reopening Fraynix, resume the review and open the approved cut. **Recheck route and both takes** replays the approved motion and video. **Export Blender shot** restores both editable cameras and their native timeline markers.

![Fraynix with adjusted cut frames awaiting verification](docs/readmes/285/cut-editor.png)

![Verified comparison with the preceding cut](docs/readmes/285/cut-comparison.png)

## Verification on Windows

| Check | Result |
| --- | --- |
| Exact switches | Blender frames 49 and 105 moved to **41 and 113**. Java observed a different active camera on **16 frames**. |
| Label visibility | CASE A17 went from **82 to 90** visible centers, with 8 gained and 0 lost. BAY RESERVE went from 3 to 3. |
| Route | The crate matched all **144 frames**. Across the revised cuts it advanced 2.47 cm and 2.47 cm. All 11 route legs, the 1 m aisle and both shelves passed. |
| Refusal | Eight invalid or unchanged frame lists, a superseded approval and the wrong approval digest were refused. |
| Offline restart | The import review, adjusted review and approved sequence each reopened after a separate restart. Both video takes replayed, and the portable export reimported exactly. |
| Blender | Blender 5.3.0 reopened the approved export, checked both 144-frame views and 229 label-center rays, and rendered the first cut boundary. |

![Verified moving crate and label centers across the edited cuts](docs/readmes/285/cut-continuity.png)

![Blender frame 40 from the first camera](docs/readmes/285/blender-before-switch.png)

![Blender frame 41 from the second camera](docs/readmes/285/blender-at-switch.png)

Visibility counts measure the projected label center. The editor moves existing switches while retaining the recorded cameras, cue timing and route.

[Test results](docs/readmes/285/result.json) · [Approval receipt](docs/readmes/285/sequence-approval.json) · [Blender readback](docs/readmes/285/blender-proof.json) · [Design and reproduction](docs/publication285/plan.md)
