# Edition 296 — Compare both verified worktop positions

2026-11-30 · [Edition 295 placement tests](README-295.md) · [Offline walkthrough](docs/readmes/296/index.html) · [Full history](docs/readmes/INDEX.md)

Spatial can compare the nearest clear position on either side of a blocked worktop request. Both options carry the exact requested coordinate, the original obstruction, the verified placement, and the measured floor margin and passage clearance. The recipient can export one comparison file for the sender to replay.

## Try it in Spatial

1. Open a verified recipient handoff. Expand **Doorway width revision** and select **Move worktop assembly**.
2. Set the doorway width and the requested worktop X, then choose **Compare and export both directions**. The sample uses a 2.00 m doorway and X 1.95 m.
3. In the original sender project, select **Import doorway proposal** and open the comparison file. Review the alternatives side by side, select the exact option you want, and choose **Approve and save revision**.
4. After restarting offline, use **Recheck saved proposals** and **Open approved scene** to revisit the result. The other tested position stays in the comparison.

![Both verified positions await the sender’s choice after restart](docs/readmes/296/worktop-comparison-review.png)

## Measured in the test scene

| Option | Adjustment | Floor margin | Passage clearance |
| --- | ---: | ---: | --- |
| Lower X at 1.55 m | 40 cm | 92.5 cm | 12 cm per side, 29 cm overhead |
| Higher X at 2.35 m | 40 cm | 12.5 cm | 12 cm per side, 29 cm overhead |

The floor margin is the shortest horizontal distance from the worktop footprint to an edge of the authored floor. Both positions passed the native doorway sweep. The test selected the lower-X option and recovered the approval and the unchosen option after restarting.

![The lower-X option is approved and the other remains in the record](docs/readmes/296/worktop-comparison-approved.png)

![The approved and unchosen options reopen together offline](docs/readmes/296/worktop-comparison-restart.png)

The Java search remains on the 10 cm lateral grid within 50 cm. With one clear direction, the comparison exports one option. With zero clear directions, it refuses. A request that already fits uses the existing exact proposal. The test also refused incomplete, altered and wrong-scene transfers, then repeated the valid approval with the 3D preview disabled. The legacy Blender 5.3.0 exchange passed locally.

[Sample handoff](docs/readmes/296/comparison-handoff.json) · [Comparison file](docs/readmes/296/worktop-comparison.json) · [Approval evidence](docs/readmes/296/worktop-comparison-approved.json) · [Design and verification](docs/publication296/plan.md)
