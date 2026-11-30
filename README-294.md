# Edition 294 — Offer a verified nearby worktop position

2026-11-30 · [Edition 293 explicit relocation](README-293.md) · [Offline walkthrough](docs/readmes/294/index.html) · [Full history](docs/readmes/INDEX.md)

A recipient can ask Fraynix to find a nearby worktop position when their requested destination is occupied. Spatial keeps the requested position, the blocker, and the tested alternative with the proposal. The sender reruns the same search against its original scene and chooses whether to approve the exact result.

## Try it in Spatial

1. Open a verified human-scale handoff and expand **Doorway width revision**.
2. Set the width, select **Move worktop assembly**, and set **Target worktop X**. Select **Find nearby position if occupied**, then choose **Test and export proposal**.
3. Import the proposal into the original project. The comparison shows the requested coordinate and the collision alongside the verified destination. Select the alternate row explicitly and choose **Approve and save revision**.
4. After restarting, use **Recheck saved proposals** on the original to replay the search. Open the approved scene to recheck the tested passage.

![The recipient requests X 1.85 m and enables the bounded search](docs/readmes/294/alternative-request.png)

## Measured result

| Case | Outcome |
| --- | --- |
| Requested X 1.85 m | Native collision with the relocation obstacle |
| Verified alternative | X 2.15 m, 30 cm from the request, found on the fifth candidate |
| Passage at the alternative | 2.00 m doorway, 12 cm each side, 29 cm overhead, zero native blockers |
| Fully occupied search window | Ten candidates tested within 50 cm. The export was refused. |

![The sender reopens the original request and alternative beside a direct proposal for the same destination](docs/readmes/294/alternative-after-restart.png)

A direct proposal at X 2.15 m produced identical geometry and had its own approval identity. The sender chose the alternate with the recorded reason, saved one scene, and recovered the approval offline. Changed requests and targets were refused after recalculating their checksums. An exact target that was already clear stayed exact with the search option on.

![The sender approves the exact alternative while preserving the other proposal](docs/readmes/294/alternative-approved.png)

![The approved scene reopens offline and the checked route remains clear](docs/readmes/294/alternative-scene.png)

The search is limited to 10 cm steps along X within 50 cm of the request. It checks final authored geometry and the existing native figure sweep. The display-disabled test and the earlier explicit proposal and Blender 5.3.0 regression also passed locally.

[Portable proposal](docs/readmes/294/nearby-proposal.json) · [Approved result](docs/readmes/294/nearby-approved.json) · [Design and reproduction](docs/publication294/plan.md)
