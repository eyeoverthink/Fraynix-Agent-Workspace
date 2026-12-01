# Edition 301 — Review a worktop move from Chat

2026-12-01 · [Edition 300 bounded placement](README-300.md) · [Offline walkthrough](docs/readmes/301/index.html) · [Full history](docs/readmes/INDEX.md)

Chat can start a verified worktop review on a local human-scale scene. It remembers the selected scene, asks for missing values and carries the same request through measurement and approval. The worktop task runs locally in Java with models and networking disabled.

## Try it

1. In **Spatial**, open or create an original human-scale study with a worktop. Select the study you want to review.
2. In Chat, ask “Find a worktop position near X 1.85 m. Keep the 1.82 m doorway clear, with at least 12 cm to the floor edge.”
3. When asked for the obstacle gap, reply “Obstacle gap 60 mm.” Supply one explicit value per field. The parser accepts metres, centimetres and millimetres.
4. Read the measured options in **Doorway width revision**. Select a qualifying option and choose **Approve and save revision**. The approved result opens as a separate scene.
5. After restarting, say “Resume worktop mission” or choose **Reopen worktop mission** from the original study. Reopening regenerates the placement checks against the saved scene.

![Chat asks for the missing obstacle gap and remembers the original scene](docs/readmes/301/worktop-clarification.png)

## Verified on a staggered workshop scene

| Option | Search offset | Floor margin | Conservative obstacle gap | Outcome |
| --- | ---: | ---: | ---: | --- |
| X 1.35 m | 50 cm toward lower X | 63.0 cm | At least 5.4 cm | Below the 6.0 cm minimum |
| X 2.35 m | 50 cm toward higher X | 22.5 cm | At least 6.4 cm | Clear passage and eligible for approval |

The retained search records that the closer native-clear X 2.25 m fell short of the obstacle minimum. The 6.5 cm request refused without writing an export or a scene. The Windows test also confirmed that choosing another scene while answering a clarification kept the original binding. A changed source, an unknown approval digest and a below-minimum option each failed before applying an edit.

![Review compares the two directions and enables approval for the qualifying position](docs/readmes/301/worktop-pending.png)

Across four desktop restarts, the test resumed the clarification and review and reopened the exact approval. The original scene remained identical and repeating approval created no duplicate. A second run reproduced the workflow with the 3D preview disabled.

![The exact choice reopens after restarting the desktop offline](docs/readmes/301/worktop-approved-restart.png)

[Mission proof](docs/readmes/301/worktop-mission.json) · [No-preview proof](docs/readmes/301/no-preview-worktop-mission.json) · [Design and reproduction](docs/publication301/plan.md)
