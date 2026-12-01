# Edition 300 — Search farther when worktop margins fall short

2026-12-01 · [Edition 299 minimum margins](README-299.md) · [Offline walkthrough](docs/readmes/300/index.html) · [Full history](docs/readmes/INDEX.md)

When a worktop placement misses your minimum floor margin or obstacle gap, Spatial can keep looking on that side. It checks 10 cm steps up to 50 cm from the requested X and offers the nearest qualifying position per side. If no position qualifies, it refuses the export.

## Try the 50 cm search

1. Import the [sample recipient handoff](docs/readmes/300/staggered-handoff.json). Open **Doorway width revision** and enable **Move worktop assembly**.
2. Enter **1.82 m** for the doorway, **1.85 m** for the requested X, **12 cm** for the floor minimum, and **6 cm** for the obstacle minimum.
3. Choose **Compare and export both directions**. In the original sender project, import the comparison and select the exact qualifying-option radio before approving.
4. After restarting offline, choose **Recheck saved proposals** to reproduce the decision and open the approved scene.

![The sender sees the nearer option that missed the minimum and the farther verified result](docs/readmes/300/staggered-review.png)

| Checked placement | Distance from request | Verified floor margin | Conservative obstacle gap |
| --- | ---: | ---: | ---: |
| X 1.35 m | 50 cm left | 63 cm | At least 5.4 cm |
| X 2.25 m | 40 cm right | 32.5 cm | At least 1.4 cm |
| X 2.35 m | 50 cm right | 22.5 cm | At least 6.4 cm |

X 2.35 m qualified on the fifth higher-X check. The other side stayed in the review with its shortfall. At a 6.5 cm obstacle minimum, the search refused to export even though a direct check at X 2.45 m qualified. That position is 60 cm from the original request.

![A 6.5 cm obstacle minimum finds no qualifying placement within 50 cm](docs/readmes/300/staggered-refused.png)

If the requested X already fits the scene but misses a minimum, that result can also start the search. The test verified X 2.25 m could proceed to X 2.35 m from a fresh request. The sender reapplied every check, refused changed search evidence and direct approval of the failed option, and recovered the exact selected scene offline. The same checks passed with the 3D preview disabled.

![Offline replay retains the exact approval and its five-position search evidence](docs/readmes/300/staggered-offline-replay.png)

[Verified farther comparison](docs/readmes/300/staggered-comparison.json) · [Exact approval and search evidence](docs/readmes/300/staggered-approved.json) · [Design and reproduction](docs/publication300/plan.md)
