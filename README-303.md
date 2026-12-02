# Edition 303 — Edit a verified worktop copy with fresh local approval

2026-12-01 · [Edition 302 worktop packages](README-302.md) · [Offline walkthrough](docs/readmes/303/index.html) · [Full history](docs/readmes/INDEX.md)

A recipient can turn a verified worktop package into a local Spatial scene. The copy starts from the sender’s recorded geometry and keeps the original package attached. Each new worktop placement and its requested doorway width are measured together before fresh local approval.

## Try it offline

1. Download the [workshop sample](docs/readmes/302/approved-worktop.fraynix-worktop-mission.json). Open **Spatial** → **Human scale and doorway clearance** → **Approved worktop packages** and choose **Replay worktop package**.
2. After verification, choose **Make editable copy**. Fraynix opens the copied scene with the original package identified above the viewport.
3. In Chat, ask “Move the worktop to X 2.45 m. Doorway width 1.82 m, floor margin 12 cm, obstacle gap 6 cm.” Inspect the native measurements and choose the exact placement before selecting **Approve and save revision**.
4. Restart offline and say “Resume worktop mission.” Open the locally approved scene and choose **Recheck original worktop evidence** to replay the sender’s choice alongside your local result.

![The recipient opens an editable copy at the sender’s recorded position](docs/readmes/303/recipient-editable-copy.png)

| Position | Floor margin | Conservative obstacle gap | Approval |
| --- | ---: | ---: | --- |
| X 2.35 m | 22.5 cm | At least 6.4 cm | Sender’s recorded choice |
| X 2.45 m | 12.5 cm | At least 11.5 cm | Fresh local approval |

The local position preserved a clear passage with 3 cm per side and 4 cm overhead. The new edit remained a proposal until approval. The sender’s approval digest was refused for that edit, and a corrupted copy of the original evidence blocked approval until the verified bytes were restored.

![Chat checks a new placement against the local copy before approval](docs/readmes/303/recipient-fresh-review.png)

The acceptance test reopened the approval after three offline desktop restarts. The original evidence could still be replayed after opening a different package, and a second proposed edit was tied to the locally approved scene. The test used the published Edition 302 file.

![After restart, the local revision reopens and independently rechecks the attached original evidence](docs/readmes/303/recipient-restart-evidence.png)

[Local approval and restart results](docs/readmes/303/recipient-worktop-result.json) · [Design and reproduction](docs/publication303/plan.md)
