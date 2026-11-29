# Edition 292 — Test doorway proposals against a worktop

2026-11-29 · [Edition 291 competing proposals](README-291.md) · [Offline walkthrough](docs/readmes/292/index.html) · [Full history](docs/readmes/INDEX.md)

An opening can have enough clearance while a worktop still blocks the path through it. Spatial now provides a worktop-in-path setup and shows the specific obstruction under **Doorway width revision**. A width proposal stays in the review when the worktop blocks approval.

## Reproduce the comparison in Spatial

1. Open **Human scale and doorway clearance**, select **Arms extended**, and check **Place the work surface in the tested path**. Build the scene and export its measured handoff.
2. In a recipient project, import the handoff and export width proposals. In the sender project, select the original scene and import each proposal under **Doorway width revision**.
3. Check the width and side clearance beside the native blockers. **Recheck saved proposals** restores the saved measurements after restart. Proposals blocked by the worktop remain visible with an explanation and approval disabled.
4. Build the matching clear-path scene with the checkbox cleared. Repeat the handoff to compare its 2.00 m proposal. Select its exact row and choose **Approve and save revision**.

![The original authored scene places the worktop in the tested path](docs/readmes/292/worktop-scene.png)

## What the native sweep measured

| Scene and opening | Side clearance per side | Overhead | Native result |
| --- | --- | --- | --- |
| Obstructed original, 0.88 m | −44 cm | 29 cm | Both jambs and the worktop |
| Obstructed proposal, 2.00 m | +12 cm | 29 cm | Worktop only, approval refused |
| Obstructed proposal, 2.35 m | +29.5 cm | 29 cm | Worktop only, approval refused |
| Clear-path control, 2.00 m | +12 cm | 29 cm | Clear, exact proposal approved |

![Both wider proposals still show the worktop as the only blocker after offline restart](docs/readmes/292/worktop-after-restart.png)

After two offline restarts, both blocked proposals and the one approved scene replayed from their saved evidence. The matching 2.00 m cases used the same figure, doorway dimensions and path. The check rejected a proposal with a forged clear result even after its checksum was recalculated. Both originals matched their saved records, and the approved edit kept its furniture and figure. The test also passed with WebGL disabled, and the preceding three-proposal workflow and Blender 5.3.0 round trip passed locally.

![The matched 2.00 m clear-path proposal receives exact approval and can open as a separate scene](docs/readmes/292/clear-approval.png)

![The native obstruction comparison works with the 3D preview disabled](docs/readmes/292/worktop-no-preview.png)

These are native simulations of authored geometry using an upright envelope. The worktop-specific approval gate applies to the worktop in the tested scene.

[Blocked comparison](docs/readmes/292/worktop-review.json) · [Clear approval](docs/readmes/292/clear-approved-review.json) · [Implementation and reproduction](docs/publication292/plan.md)
