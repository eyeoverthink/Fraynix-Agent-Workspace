# Edition 289 — Verify returned human-scale receipts on the sender

2026-11-29 · [Edition 288 handoff](README-288.md) · [Offline walkthrough](docs/readmes/289/index.html) · [Full history](docs/readmes/INDEX.md)

The recipient returns the replay receipt it saved in Edition 288. The sender can now open it from the original scene. Fraynix checks the receipt and its source identities, reruns the original native doorway measurement, and compares the full result. A matching return gets a permanent entry in the sender’s project.

## Verify a returned receipt

1. Build or select a human-scale scene in **Spatial → Human scale and doorway clearance**. Use **Export scene and measurements**, then send the handoff file to your reviewer.
2. The reviewer uses **Import and replay handoff** in a separate project and sends back the file from **Export replay receipt**.
3. In the sender’s original project, select the original scene. Expand **Returned replay receipts** and choose **Import returned receipt**. The list shows the reported platform, replay time, measured outcome and receipt digest.
4. After restarting, select the scene and choose **Recheck saved returns**. That reruns the sender check and verifies the retained receipts. Repeat uploads reuse the same record.

![The receiving project runs the route and matches the original handoff](docs/readmes/289/recipient-replay.png)

![The original sender scene verifies and saves the returned receipt](docs/readmes/289/sender-first-return.png)

## What was measured

| Check | Result |
| --- | --- |
| Independent projects | The receiver and sender reproduced both blocked jambs for the arms-extended figure and the 0.88 m doorway. Both recorded −44 cm minimum side clearance and 29 cm overhead. |
| Repeat and restart | The sender retained two distinct replay receipts, deduplicated a repeated upload with different JSON formatting, and rechecked both receipts after an offline restart. |
| Refusal | Six returned files or contexts were refused, including a wrong originating handoff, an incorrect recipient ID, a changed checksum and rehashed incorrect measurements. Altered local history was refused even after the outer checksum was recalculated. |
| Original scene | The original source bytes and parsed scene record matched before and after importing the receipts. |
| Display fallback | A separate test deliberately made WebGL unavailable. It still checked, saved and reloaded the returns. |
| Blender regression | The existing native Blender 5.3.0 scene exchange still passed. |

![Two retained receipts recheck on the sender after an offline restart](docs/readmes/289/sender-returns-restart.png)

![The return history rechecks with the 3D preview unavailable](docs/readmes/289/sender-no-preview.png)

Each receipt records a run and its reported environment. The sender checks scene identity and measurements. A collaborator’s identity comes from your chosen transfer channel.

[Example sender handoff](docs/readmes/289/sender.fraynix-human-scale.json) · [Example receipt](docs/readmes/289/recipient.fraynix-human-replay.json) · [Saved return history](docs/readmes/289/sender-return-history.json) · [Implementation and reproduction](docs/publication289/plan.md)
