# Edition 285 implementation and verification

The form sends the previous review identity and one whole Blender frame per existing switch. Java reconstructs the marker list against the retained camera tracks. It checks range and order while keeping the first camera bound to frame 1. A successful edit gets a new review identity and is compared with the previous cut. Approval checks the latest review and replays the native route and both takes.

The comparison checks every crate position, the label attachments and cue timing, the two exact angle tracks and the visibility measured at each switch. On restore the new review binds the previous review, source Blender file hash, retained angles and exact marker changes. Blender independently checks its evaluated cameras, the crate playback and label observations across both scenes.

```mermaid
flowchart LR
    A["Verified two-camera review"] --> B["Enter new cut frames"]
    B --> C["Compare old and new label visibility"]
    C --> D["Verify unchanged route and stored evidence"]
    D --> E["Approve the exact edited review"]
    E --> F["Restart and replay the export in Blender"]
```

## Reproduce

1. Build with the Gradle wrapper and `:workspace-engine:installDist`.
2. Use the approved camera seed from [edition 283](../../README-283.md). Enable `FRAYNIX_ROUTE_SHOT_BLENDER=1` with Blender installed.
3. Run `node workspace-desktop/test/route-shot-sequence-integration.cjs build/blender-cut-edit build/edition283-certified`. The test imports a real two-camera Blender file, moves its switches through the actual Fraynix controls and exports a new native Blender project after restart. Hosted runners exercise the Java review and desktop controls with explicitly generated camera input.
4. Compare `result.json`, `sequence-approval.json` and `blender-proof.json` in the output directory.

Edition 284's camera verification passed on Windows, Linux, Intel Mac and Apple Silicon. The broader workflow reported failures in the Windows chart-follow-up step and the Apple Silicon mesh/browser step. [Edition 284 CI](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46199361291)
