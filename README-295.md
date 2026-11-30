# Edition 295 — Verify worktop alternatives on both sides and at floor edges

2026-11-30 · [Edition 294 nearby worktop search](README-294.md) · [Offline walkthrough](docs/readmes/295/index.html) · [Full history](docs/readmes/INDEX.md)

Fraynix now shows how far and in which direction a verified alternate moved from the requested worktop position. The test compares the automatic choice with sixty individual placement checks across six authored scenes. Five had a clear alternate on the 10 cm grid. The sixth still blocked the passage at every otherwise valid position.

## Try it in Spatial

1. Import a [lower-X handoff](docs/readmes/295/lower-x-handoff.json) or a [floor-edge handoff](docs/readmes/295/near-edge-handoff.json) into a recipient project.
2. In **Doorway width revision**, set the width to 2.00 m. Select **Move worktop assembly** and **Find nearby position if occupied**. Use X −1.85 m or X 2.17 m for the matching handoff. Choose **Test and export proposal**.
3. In the sender project with the original scene, import the resulting proposal. Check the requested coordinate, obstacle, offset and measured passage. Select the exact proposal and approve it. The reproduction test below exercises both projects if you started from a downloaded sample.
4. Restart. Use **Recheck saved proposals**, open the approved scene and rerun the clearance check.

![The sender reviews the 30 cm move toward lower X after restarting](docs/readmes/295/lower-x-review.png)

## Measured results

| Authored scene | Requested X | Verified choice | Candidate checks |
| --- | ---: | --- | ---: |
| Lower X only | −1.85 m | −2.15 m | 6 |
| Near the right edge | 2.17 m | 2.47 m, with 5 mm inside the floor footprint | 5 |
| Floor edge forces an inward move | 2.40 m | 2.10 m, after skipping off-floor positions | 6 |
| Equal-distance options | 1.95 m | 2.35 m. The direct check also cleared 1.55 m. | 7 |
| Clear only at the search limit | −1.80 m | −2.30 m | 10 |
| Worktop still in the passage | 1.50 m | Refused. Two positions fit on the floor and still blocked the native sweep. | 10 |

All five selected proposals were replayed and explicitly approved offline after restart. The original scenes remained intact. Each approved route measured 12 cm per side and 29 cm overhead with zero native blockers. The 5 mm is an authored floor-footprint margin in the digital fixture. The test checks final placement and the figure’s passage.

![The sender reviews the 30 cm move toward higher X with its original blocked request](docs/readmes/295/near-edge-review.png)

![The approved near-edge worktop and clear passage reopened offline](docs/readmes/295/near-edge-reopened.png)

The same results passed with the 3D preview disabled. The earlier exact-approval and Blender 5.3.0 exchange regression passed locally.

[Full candidate results](docs/readmes/295/placement-matrix.json) · [Approved floor-edge record](docs/readmes/295/near-edge-approved.json) · [Design and reproduction](docs/publication295/plan.md)
