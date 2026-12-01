# Edition 299 — Require minimum floor and obstacle margins for worktop approval

2026-12-01 · [Edition 298 obstacle gaps](README-298.md) · [Offline walkthrough](docs/readmes/299/index.html) · [Full history](docs/readmes/INDEX.md)

Spatial can require a minimum floor margin and a minimum obstacle gap when comparing worktop placements. Both limits travel with the exact comparison and are checked again at approval. A position below either limit stays visible with its shortfall when another option qualifies. If none qualifies, there is no comparison export.

## Try it in Spatial

1. Import the [sample recipient handoff](docs/readmes/299/staggered-handoff.json). Open **Doorway width revision**, then enable **Move worktop assembly**.
2. Set the doorway width to 1.82 m and the requested worktop position to X 1.85 m. Enter **12 cm** under **Minimum floor margin** and **3 cm** under **Minimum obstacle gap**.
3. Choose **Compare and export both directions**. Import the comparison into the original sender project, then select and approve the qualifying option.
4. After restarting offline, choose **Recheck saved proposals** and open the archived approved scene. The usable choice, declined option, and exact limits remain visible.

Leave either minimum blank to require zero for that measurement. Leaving both blank runs the comparison without minimums. The minimum is inclusive and can be set in whole millimetres using the centimetre fields.

![The sender sees the requirements and the specific shortfalls before approval](docs/readmes/299/staggered-review.png)

| Tested option | Floor margin | Obstacle gap | Result with 12 cm and 3 cm minimums |
| --- | ---: | ---: | --- |
| X 1.35 m | 63 cm | ≥ 5.4 cm | Eligible for exact approval |
| X 2.25 m | 7.5 cm | ≥ 1.4 cm | Below both minimums |

Both placements passed the native figure sweep. The comparison applies the minimums to the existing nearest clear position on each side. The obstacle test uses the conservative bound for the authored box colliders at their final positions. A direct request that already fits is checked with the same minimums.

![A 64 cm floor minimum refuses both options and produces no export](docs/readmes/299/staggered-refused.png)

At a 64 cm floor minimum neither side qualified and no export was written. The test also refused direct approval of the below-minimum option and rejected changes to its minimums and measured gap even after the file checksums were recalculated. Offline replay with and without the 3D preview recovered the selected X 1.35 m and the unchanged source.

![Offline replay retains the exact approval and the below-minimum option](docs/readmes/299/staggered-offline-replay.png)

[Verified comparison](docs/readmes/299/staggered-comparison.json) · [Exact approval](docs/readmes/299/staggered-approved.json) · [Design and reproduction](docs/publication299/plan.md)
