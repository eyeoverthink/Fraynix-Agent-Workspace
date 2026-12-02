# Edition 304 — Forward verified worktop revisions with their original evidence

2026-12-01 · [Edition 303 editable recipient copy](README-303.md) · [Offline walkthrough](docs/readmes/304/index.html) · [Full history](docs/readmes/INDEX.md)

A locally approved worktop revision can travel as one file with the original package and every approved edit on its path. The receiving project reconstructs the scenes in order and independently measures the original decision and each later one.

## Try the handoff

1. Download the [forwarded workshop package](docs/readmes/304/workshop-recipient.fraynix-worktop-revision.json). To create your own, open a locally approved worktop revision and choose **Export locally approved revision**.
2. In a clean project, open **Spatial** → **Human scale and doorway clearance** → **Recipient worktop revisions**.
3. Choose **Replay worktop revision package** and inspect the recorded approvals, measurements, requests, and follow-ups. The panel presents a read-only replay.
4. After restart, say “Replay saved worktop revision package” in Chat or select **Recheck saved revision package**.

![The locally approved scene opens with the verified revision export available](docs/readmes/304/worktop-revision-export.png)

| Replayed decision | Worktop X | Floor margin | Conservative obstacle gap |
| --- | ---: | ---: | ---: |
| Sender’s recorded choice | 2.35 m | 22.5 cm | At least 6.4 cm |
| First local approval | 2.45 m | 12.5 cm | At least 11.5 cm |
| Second local approval | 2.40 m | 17.5 cm | At least 7.9 cm |

All three reproduced a clear passage. The clean project matched the exact final scene identity and source digest. The test verified that a package with an omitted or reordered step is refused, even with a recomputed checksum. It also refused a changed sender choice, reused local approval, changed request, and false margin.

![A clean project independently reproduces the sender’s choice and two local approvals](docs/readmes/304/worktop-revision-independent.png)

A failed import leaves the last verified package available. The same evidence reopened from Chat after an offline restart with models disabled.

![Chat reopens the complete verified chain after an offline restart](docs/readmes/304/worktop-revision-restart.png)

[Independent replay report](docs/readmes/304/worktop-revision-replay.json) · [Design and reproduction](docs/publication304/plan.md)
