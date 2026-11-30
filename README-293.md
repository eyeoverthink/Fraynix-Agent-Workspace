# Edition 293 — Compare doorway widening with a verified worktop move

2026-11-30 · [Edition 292 worktop obstruction](README-292.md) · [Offline walkthrough](docs/readmes/293/index.html) · [Full history](docs/readmes/INDEX.md)

A recipient can now include a worktop move in a doorway proposal. Spatial compares the width, worktop X coordinate, clearances and blockers side by side. The sender reconstructs each edit from its own original and checks the new furniture position and the full passage before accepting approval.

## Try the comparison

1. In **Spatial → Human scale and doorway clearance**, build an arms-extended scene with **Place the work surface in the tested path**, then export the handoff.
2. In a recipient project, import the handoff. In **Doorway width revision**, try a 2.00 m width. Then check **Move worktop assembly**, set **Target worktop X** to **1.85 m**, and export the combined proposal.
3. In the sender project, import the proposals into the original scene. Review the worktop's starting and proposed X coordinates, then select the exact row and choose **Approve and save revision**.
4. After restart, open **Recheck saved proposals** to replay the comparison. Choose **Open approved scene** to inspect and recheck the result.

![The recipient sets the worktop X target before testing the combined proposal](docs/readmes/293/relocation-offer.png)

## What changed the outcome

| Proposal from the same original | Side clearance per side | Native blockers |
| --- | --- | --- |
| 2.00 m width only | +12 cm | Worktop |
| 2.35 m width only | +29.5 cm | Worktop |
| Move worktop 74 cm, keep 0.88 m opening | −44 cm | Both jambs |
| 2.00 m width and move worktop 74 cm | +12 cm | None |

![Four proposals from the same original reopen in one offline comparison](docs/readmes/293/relocation-after-restart.png)

The worktop, pedestal and toolbox moved together from **X 1.11 m to X 1.85 m**. Overhead clearance stayed **29 cm**. Exactly one new scene was saved. Both the review and approved scene survived offline restarts. The sender rejected a rehashed position change, a misleading clearance claim, an occupied destination and a destination beyond the floor. The earlier width-only proposals still replay, and the existing Blender 5.3.0 exchange passed locally.

![The sender approves the exact combined proposal](docs/readmes/293/relocation-approval.png)

![The approved scene reopens with a clear checked passage](docs/readmes/293/relocated-worktop-scene.png)

The experiment checks the final authored furniture layout and a straight sweep of the saved upright collision envelope. The same native review passed with the 3D preview disabled.

[Reviewed proposals](docs/readmes/293/relocation-reviewed.json) · [Exact approval](docs/readmes/293/relocation-approved-review.json) · [Design and reproduction](docs/publication293/plan.md)
