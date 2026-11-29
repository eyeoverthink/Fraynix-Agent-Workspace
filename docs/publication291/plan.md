# Edition 291 proposal review

The sender keeps the original portable proposal documents in one checked project record per scene. Existing single-proposal checkpoints open directly. Adding a distinct proposal stores the expanded list atomically. The transport documents use the existing format, so a prior recipient can still create one. Up to 32 competing proposals can be retained per original.

Java replays the preserved source and each candidate using the native checks. The radio choice supplies the full digest. The new revision scene records that exact proposal and serves as the durable approval. Its deterministic identity makes a repeated approval idempotent. The other proposals still replay, and a later attempt to approve another is refused for that original. Earlier already-approved scenes stay readable.

```mermaid
flowchart LR
    A["Original scene and exact handoff"] --> B["Receive alternative widths"]
    B --> C["Replay every proposal and compare"]
    C --> D["Choose exact proposal digest"]
    D --> E["Save one approved scene"]
    D --> F["Retain the other measured proposals"]
    E --> G["Reopen approval and alternatives offline"]
    F --> G
```

## Reproduce

1. Build with `:workspace-engine:installDist` and use the locked Electron dependencies.
2. Run `node workspace-desktop/test/human-scale-integration.cjs build/doorway-proposal-review`. The harness imports a legacy checkpoint, adds two real proposals, and uses the visible controls to select and approve.
3. Set `FRAYNIX_HUMAN_SCALE_NO_PREVIEW=1` for the comparison without WebGL. Set `FRAYNIX_HUMAN_SCALE_BLENDER=1` to include the existing Blender round trip.
4. Compare the pending and approved records in the walkthrough. The criteria include duplicate import with different formatting, stale or unknown digests, rehashed false measurements, no revision before selection, one exact approval, and offline recovery.

The prior long portable run found a clipped crop in the registered-view test on Windows and Apple Silicon. The corrected crop passed on all four hosted platforms. Linux also exposed a collider test tied to old button text. That test now uses the working Send control and passed the full local approval and restart flow. [Original full rerun](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46314916630) · [Registered-view retest](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46316910159)

## Next acceptance test

Compare a proposed width against an additional fixture or worktop obstruction while preserving the original doorway evidence and explicit approval.
