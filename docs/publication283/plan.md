# Edition 283 implementation and verification

## Camera-only round trip

Blender evaluates the primary perspective camera at every frame. It compares the opened file with a freshly baked source and protects the scene, mesh data, label properties, label timing and reserved camera. The permitted changes are primary translation, quaternion rotation and the lens. Camera identities and the original Blender file hash are bound to the pending review.

Java bounds each pose, checks a right-handed camera basis, rejects a viewpoint inside a scene object and replays the route. It compares the label anchors, active windows and depth-tested center visibility on all frames. The reserved camera check keeps its minimum separation. The exact review binds both shots, the route evidence and the measured visibility outcome. Approval regenerates the candidate before it selects the result.

```mermaid
flowchart LR
    A["Verified source shot"] --> B["Fresh Blender reference"]
    C["Edited Blender camera"] --> D["Protect route, meshes and labels"]
    B --> D
    D --> E["Evaluate 144 camera poses"]
    E --> F["Native route and label visibility review"]
    F --> G["Exact approval and offline replay"]
```

## Reproduce

1. Build the Java distribution with the Gradle wrapper and `:workspace-engine:installDist`.
2. Enable `FRAYNIX_ROUTE_SHOT_BLENDER=1`. Generate the timed seed and then the edition 282 Blender-retiming outputs using the linked tests from [edition 282](../../README-282.md).
3. Run `node workspace-desktop/test/route-shot-camera-integration.cjs build/blender-camera-cut build/blender-retime`. The output contains the actual edited .blend, refusal controls, exact approval receipt, rebuilt Blender file, portable shot and four captures.
4. Hosted CI checks the Java camera admission and replay with the retiming fixture. The native Blender checks run when Blender is explicitly enabled. This local run used Blender 5.3.0 on Windows.

Edition 282's timing-review steps passed on all four hosted runners. Its full workflow later failed in the separate mesh and browser-trace step on Windows and Apple Silicon. [Edition 282 CI](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46172648879)

## Next design test

Review an intentional two-camera sequence from Blender. Bind each angle and exact cut frame, then verify continuity and protected geometry across the edit.
