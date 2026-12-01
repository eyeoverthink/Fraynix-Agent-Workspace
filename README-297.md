# Edition 297 — Verify a worktop comparison in a tight staggered scene

2026-11-30 · [Edition 296 worktop comparison](README-296.md) · [Offline walkthrough](docs/readmes/297/index.html) · [Full history](docs/readmes/INDEX.md)

The new test scene combines a 4.00 × 3.16 m floor, a 1.80 m doorway height, and three staggered obstructions at different depths and heights. The requested worktop X 1.85 m intersects the rear shelf bracket. Ten direct candidate checks establish what is possible before the test asks the automatic comparison to find both options.

## Measured comparison

| Verified position | Displacement from request | Floor margin | Passage clearance |
| --- | ---: | ---: | --- |
| Lower X at 1.35 m | 50 cm | 63.0 cm | 3 cm per side, 4 cm overhead |
| Higher X at 2.25 m | 40 cm | 7.5 cm | 3 cm per side, 4 cm overhead |

The shelf bracket and the offset upper rail reject different placements. The highest X candidate extends past the floor edge. Both retained options clear the native figure sweep at 1.82 m doorway width. The worktop checks use its final position. Reducing the width to 1.78 m leaves just 1 cm per side and the directional comparison refuses to export.

![Both worktop alternatives in the tight scene after reopening the pending review](docs/readmes/297/staggered-review.png)

## Replay the review

1. Import the [sample recipient handoff](docs/readmes/297/staggered-handoff.json) into Spatial.
2. Under **Doorway width revision**, enable **Move worktop assembly**, enter a width of 1.82 m and a target X of 1.85 m, then choose **Compare and export both directions**.
3. In the original sender project, import the comparison file. Select a specific option and choose **Approve and save revision**.
4. After restarting offline, choose **Recheck saved proposals**, open the approved scene, and run the native clearance check again. The test script in the reproduction guide sets up both projects.

The single-position search chooses the shorter move to 2.25 m. The sender chose 1.35 m for its additional floor margin. Offline replay recovered both options and the exact approval, refused a second approval, and confirmed the original scene, obstacles, and other geometry remained intact. The same decisions passed with the 3D preview disabled.

![The exact approval and unchosen option reappear after restarting offline](docs/readmes/297/staggered-offline-replay.png)

![The approved scene passes the native clearance check after restart](docs/readmes/297/staggered-approved-scene.png)

[All ten candidate checks](docs/readmes/297/staggered-result.json) · [Exact approval record](docs/readmes/297/staggered-approved.json) · [Design and reproduction](docs/publication297/plan.md)
