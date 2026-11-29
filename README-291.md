# Edition 291 — Compare and approve competing doorway proposals

2026-11-29 · [Edition 290 single proposal](README-290.md) · [Offline walkthrough](docs/readmes/291/index.html) · [Full history](docs/readmes/INDEX.md)

A project can now retain several doorway-width proposals from the same original handoff. Spatial shows them in one table with the original width, clearances and native blockers. Java independently rebuilds and measures each proposed width before it enters the review. Approval saves the selected copy and keeps the other proposals available for inspection.

## Review a doorway

1. In **Spatial → Human scale and doorway clearance**, export the original scene and measurements. A recipient opens the handoff in a separate project and uses **Test and export proposal** for each width they want to return.
2. In the sender project, select the original scene and open **Doorway width revision**. Import the proposal files one at a time. Each verified proposal gets a row with its own digest and comparison. A repeated import rechecks the evidence and reuses the same row.
3. To return after restart, select the original and choose **Recheck saved proposals**. Compare the measurements and select the radio button for the desired width.
4. Choose **Approve and save revision**. The chosen width opens as a new scene through **Open approved scene**. The other reviewed options appear as **Not chosen**. Use the original scene to revisit the comparison.

![The original and three independently replayed proposals before selection](docs/readmes/291/sender-revision-pending.png)

## Measured results

| Opening | Side clearance per side | Overhead | Native verdict | Saved review |
| --- | --- | --- | --- | --- |
| 0.88 m | −44 cm | 29 cm | Both jambs blocked | Original |
| 1.70 m | −3 cm | 29 cm | Both jambs blocked | Not chosen |
| 1.90 m | +7 cm | 29 cm | Clear | Not chosen |
| 2.00 m | +12 cm | 29 cm | Clear | Approved |

The test imported an Edition 290 single-proposal checkpoint and verified that adding two proposals preserved it. All three comparisons reopened after one offline restart. The test selected a different row before choosing 2.00 m, saved exactly one new scene, and reopened it after another offline restart. The figure and unrelated objects matched the original field for field. Re-approving the same proposal reused the saved scene. Approving either alternative after the decision was refused.

Fourteen refusal cases covered bad widths, wrong sources, changed hashes and forged measurements. The same workflow passed with the 3D preview disabled. The existing Blender 5.3.0 scene exchange also passed locally. These measurements apply to the saved figure, pose and simulated path.

![The sender approves only the 2.00 m proposal and keeps both alternatives](docs/readmes/291/sender-revision-approved.png)

![The separately saved scene reopens in Spatial and the figure clears the doorway](docs/readmes/291/sender-revision-scene.png)

![The measured comparison is available even with the 3D preview disabled](docs/readmes/291/sender-no-preview.png)

[Pending comparison](docs/readmes/291/pending-doorway-review.json) · [Approved comparison](docs/readmes/291/approved-doorway-review.json) · [Implementation and reproduction](docs/publication291/plan.md)
