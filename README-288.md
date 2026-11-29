# Edition 288 — Send a human-scale scene and replay its evidence

2026-11-29 · [Edition 287 capability guide](README-287.md) · [Offline walkthrough](docs/readmes/288/index.html) · [Full history](docs/readmes/INDEX.md)

Fraynix can send a human-scale scene and the exact measurements a receiver should reproduce. The receiver reconstructs the scene in its own project, measures the figure and doorway, runs a new native physics sweep and saves the scene once the result agrees. The receiver can return a replay receipt tied to the original handoff.

## Send and verify

1. On the sender, open **Spatial → Human scale and doorway clearance**. Build a scene or select an existing human-scale study. Select **Export scene and measurements** to save a handoff in the project exports folder.
2. Transfer the handoff JSON to the recipient. To try with a published test case, download the [sample sender handoff](docs/readmes/288/sender.fraynix-human-scale.json).
3. On the recipient, open a clean project and choose **Import and replay handoff** in the same Spatial panel. Review clearance and blockers. The **Native replay matched the handoff** message identifies the verified package.
4. Reopen offline, select the saved scene and choose **Recheck open scene**. Select **Export replay receipt** to return the independently observed measurements, platform and package digest to the sender.

![The sender scene offers an export of its authored geometry and measurements](docs/readmes/288/sender-handoff.png)

![A clean recipient replay measures the same blocked doorway](docs/readmes/288/recipient-replay.png)

## What the tests reproduced

| Check | Result |
| --- | --- |
| Windows sender and clean recipient | A 1.76 m arms-extended figure met both jambs of the 0.88 m opening. The minimum side clearance was −44 cm across the straight sweep, with 29 cm overhead. |
| Restart and duplicate import | The receiver reopened offline and reproduced the same measurements. Repeat import reused its scene ID. Re-export kept the exact package bytes. |
| Refusal | Six controls refused changed source bytes, changed claimed status, rehashed wrong blockers or clearance, a widened scene with stale measurements, and a number outside the supported bounds. The recipient stayed empty after those refusals. |
| Graphics fallback | A separate Windows test made WebGL unavailable. The app reported the unavailable viewport and still completed native replay, offline restart and receipt export. |
| Blender regression | Blender 5.3.0 and Fraynix rechecked the editable scene. Widening the opening to 2 m left 12 cm per side and preserved the figure geometry. |

![The saved handoff reopens offline and verifies again before exporting the receipt](docs/readmes/288/recipient-restart.png)

![Native replay and receipt controls remain available with the 3D preview unavailable](docs/readmes/288/recipient-no-preview.png)

The package is scoped to a human-scale Spatial scene and its straight-sweep measurement. Package and receipt hashes bind the data. Independent replay supplies the result for each receiver.

[Sample handoff](docs/readmes/288/sender.fraynix-human-scale.json) · [Sample replay receipt](docs/readmes/288/recipient.fraynix-human-replay.json) · [Build and test plan](docs/publication288/plan.md) · [Local acceptance results](docs/readmes/288/result.json)
