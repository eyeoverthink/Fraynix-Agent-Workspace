# Edition 305 — Continue verified worktop handoffs across projects

2026-12-01 · [Edition 304 forwarded packages](README-304.md) · [Offline walkthrough](docs/readmes/305/index.html) · [Full history](docs/readmes/INDEX.md)

A recipient can open the verified final scene of a forwarded worktop package as a new editable copy. Each recipient approves their own changes, and the next export carries those approvals and the evidence they build on.

## Try it from the Workspace

1. Choose **Tools** and search for **Worktop handoffs**, or ask Chat to “Open worktop handoffs.” Load the [Edition 304 workshop package](docs/readmes/304/workshop-recipient.fraynix-worktop-revision.json).
2. After the checks pass, choose **Make editable copy of final scene**. In the sample, the new scene opens at X 2.40 m.
3. Ask Chat to “Move the worktop to X 2.43 m. Doorway width 1.82 m, floor margin 12 cm, obstacle gap 6 cm.” Review the measurements and approve the exact option.
4. Open the locally approved scene. Use **Recheck original worktop evidence** to replay the attached package or **Export locally approved revision** to forward the new result.
5. In another offline project, replay the exported file. After restarting that project, ask “Replay saved worktop revision package.”

![The main Tools launcher finds Worktop handoffs by its purpose](docs/readmes/305/forwarded-copy-workspace-tools.png)

| New local approval | Worktop X | Floor margin | Conservative obstacle gap |
| --- | ---: | ---: | ---: |
| First recipient | 2.43 m | 14.5 cm | At least 9.9 cm |
| Second recipient | 2.42 m | 15.5 cm | At least 9.1 cm |

The final viewer replayed the original recorded choice and four later approvals, including the two new ones. Tests refused an earlier approval on a fresh edit, damaged pinned evidence, and changed or missing copy points. They also verified that the second copy began at the first recipient’s approved position.

![Chat checks a proposed edit against the copied final scene](docs/readmes/305/forwarded-copy-local-review.png)

![A clean project reopens the entire chain after offline restart](docs/readmes/305/forwarded-copy-clean-replay.png)

## Workspace reliability

The desktop recovers from a transient loopback socket error while opening the newly saved welcome canvas. The regression injects one failure, verifies the real preview loads, and checks that only one welcome artifact was saved. Workspace navigation, browser inspection, floor-plan creation, route-shot rendering, and the earlier worktop workflows passed their offline regressions.

[Final sample package](docs/readmes/305/workshop-forwarded-twice.fraynix-worktop-revision.json) · [Replay results](docs/readmes/305/forwarded-copy-result.json) · [Design and next integrations](docs/publication305/plan.md)
