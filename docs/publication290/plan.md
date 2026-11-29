# Edition 290 doorway width review

The recipient first replays the existing handoff. The portable version 1 proposal includes the exact handoff, sender and recipient scene IDs, source digest, requested width, revised source digest and measured outcome. Java checks the format and checksum, then reconstructs the proposed geometry from the sender’s own copy of the original. It moves the box jambs symmetrically and resizes the box header along X. Dimensions and native blocker IDs must match the forwarded report. The sender reruns both measurements before approval.

A checked review file retains the original proposal in the sender project. The approval references the exact proposal digest, replays the source and candidate, and writes a separate scene atomically. The scene ID is derived from the source and proposal. If the app restarts after saving the scene, Java finds that child, checks its stored lineage and reconstruction, and reports it as approved. A repeated approval resolves to the same scene.

```mermaid
flowchart LR
    A["Exact sender handoff"] --> B["Recipient verifies and proposes one width"]
    B --> C["Sender rebuilds and measures original and candidate"]
    C --> D["Save pending comparison"]
    D --> E["Approve exact proposal digest"]
    E --> F["Save separate scene with source evidence"]
    F --> G["Reopen and recheck offline"]
```

## Reproduce

1. Build with `:workspace-engine:installDist` and use the locked Electron dependencies.
2. Run `node workspace-desktop/test/human-scale-integration.cjs build/human-scale-revision`. The harness opens sender and recipient projects separately, tests an existing Windows handoff fixture, and exercises the proposal, approval and restart through the desktop.
3. Set `FRAYNIX_HUMAN_SCALE_NO_PREVIEW=1` to test the unavailable-viewport path. Set `FRAYNIX_HUMAN_SCALE_BLENDER=1` to also run the existing native Blender round trip.
4. Compare the proposal and approved record in the walkthrough. The harness rejects an unchanged or out-of-range width, incorrect source or role, wrong or stale digests, false measurements, and extra edit instructions. It compares the entire original scene and verifies exactly which geometry changed.

The Edition 289 handoff and returned-receipt step passed on Windows, Linux, Intel Mac and Apple Silicon. Later checks failed in that full workflow run. [Baseline CI](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46296551354)

## Next acceptance test

Review and replay more than one independently verified recipient revision from the same original, with explicit selection when proposed edits address the same object.
