# Edition 298 — Compare conservative obstacle gaps before worktop approval

2026-12-01 · [Edition 297 staggered scene](README-297.md) · [Offline walkthrough](docs/readmes/298/index.html) · [Full history](docs/readmes/INDEX.md)

Spatial now shows an **Obstacle gap** on each verified worktop option. It identifies the worktop part and surrounding collider that limit the reported clearance. The Java engine recalculates the gap from the verified candidate scene on both sides of the handoff and when the sender reopens the review offline.

| Verified position | Move from request | Floor margin | Obstacle gap | Limiting obstacle |
| --- | ---: | ---: | ---: | --- |
| X 1.35 m | 50 cm | 63 cm | ≥ 5.4 cm | Rear shelf bracket |
| X 2.25 m | 40 cm | 7.5 cm | ≥ 1.4 cm | Lower support post |

The work surface is the limiting assembly part in both options. Both clear the same modeled doorway with 3 cm per side and 4 cm overhead. The longer move leaves a larger margin around the assembly and the supporting floor.

![Both options show their conservative obstacle gaps in the sender review](docs/readmes/298/staggered-review.png)

## Review both positions

1. Import the [sample recipient handoff](docs/readmes/298/staggered-handoff.json) in Spatial.
2. Enable **Move worktop assembly**, enter width 1.82 m and requested X 1.85 m, then choose **Compare and export both directions**.
3. Import the comparison into the sender project. Compare the obstacle, floor, and figure clearances, then approve a specific position.
4. After restarting offline, use **Recheck saved proposals** to reproduce the figures and open the approved scene.

The obstacle gap is a lower bound for the authored box colliders at the final worktop position. Java rounds it down to whole millimetres. Floor support and the synthetic walking figure have their own checks. The existing native collision and passage checks still govern whether an option can be offered.

![The sender approves the option with the wider floor and obstacle margins](docs/readmes/298/staggered-approval.png)

![The approval and obstacle gaps reappear after offline restart](docs/readmes/298/staggered-offline-replay.png)

The sender approved X 1.35 m, then reopened both candidates and the exact choice offline. The same results passed with the 3D preview disabled. Geometry tests covered a diagonal gap, a rotated rail and touching colliders.

[Comparison file](docs/readmes/298/staggered-comparison.json) · [Exact approval and reproduced gaps](docs/readmes/298/staggered-approved.json) · [Design and reproduction](docs/publication298/plan.md)
