# Edition 290 — Review and approve a returned doorway revision

2026-11-29 · [Edition 289 receipt verification](README-289.md) · [Offline walkthrough](docs/readmes/290/index.html) · [Full history](docs/readmes/INDEX.md)

A collaborator can now propose a new doorway width from a verified handoff. Fraynix checks the edit in the recipient’s project. The sender independently builds the candidate from its own original scene, measures both versions, and shows what changed before asking for approval. The approved edit saves as a separate scene with the proposal and source identities attached.

## Send, test and review

1. In **Spatial → Human scale and doorway clearance**, select your original scene and choose **Export scene and measurements**. Send the handoff file to the reviewer.
2. In a clean project, the reviewer opens **Import and replay handoff**. The imported scene gains **Doorway width revision**. Enter a width in metres and choose **Test and export proposal**. Send that JSON file back.
3. Select the original scene in the sender project. Under **Doorway width revision**, choose **Import doorway proposal**. Read the original and proposed widths, native blockers, and side and head clearances. **Recheck saved proposal** restores the comparison after restart.
4. Choose **Approve and save revision** to explicitly save the reviewed proposal. Then choose **Open approved scene** or select the new scene in Spatial. The original and its prior receipts are still available.

![The sender compares original and proposed clearances before approving](docs/readmes/290/sender-revision-pending.png)

![The sender approves the checked proposal and can open the separate scene](docs/readmes/290/sender-revision-approved.png)

## Measured result

| Case | Opening | Side clearance per side | Overhead | Native result |
| --- | --- | --- | --- | --- |
| Original arms-extended route | 0.88 m | −44 cm | 29 cm | Both jambs blocked |
| Narrow alternative | 1.70 m | −3 cm | 29 cm | Blocked |
| Approved revision | 2.00 m | +12 cm | 29 cm | Clear, no native blockers |

The sender independently rechecked the comparison after one offline restart and reopened the approved scene after another. Repeat approval reused the same scene. The test verified the exact original record and the revised geometry field by field. It also exercised ten refusal cases and ran the suite again with WebGL disabled. The existing Blender 5.3.0 scene round trip passed as a regression.

![The approved two-metre doorway opens and rechecks as clear in Spatial](docs/readmes/290/sender-revision-scene.png)

![The pending proposal rechecks with the 3D preview unavailable](docs/readmes/290/sender-no-preview.png)

This revision control covers the built-in rectangular doorway with box jambs and a box header. The recipient specifies a width from 0.60 m through 2.60 m. The clearance result applies to the saved figure, pose, and tested path.

[Example sender handoff](docs/readmes/290/sender.fraynix-human-scale.json) · [Recipient proposal](docs/readmes/290/recipient-doorway-proposal.json) · [Approved sender record](docs/readmes/290/approved-doorway-review.json) · [Implementation and reproduction](docs/publication290/plan.md)
