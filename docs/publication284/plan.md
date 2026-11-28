# Edition 284 implementation and verification

## Binding cameras and markers

Blender reads two linked primary cameras, sorts the marker frames, verifies exact identities and checks that the evaluated camera matches the marker on every frame. The importer compares protected geometry, labels, their timing and the reserved camera with a fresh Fraynix bake. A newly duplicated camera may change its pose and lens. An exported sequence also carries the named angle identities and its current markers for later review.

Java persists the two complete pose tracks and the exact marker list. It selects the effective camera at each frame and verifies marker-to-audit agreement, label geometry and the original crate positions. A fresh native route replay binds the reviewed visibility changes to the 11-leg route proof. Approval replays the exact candidate and verifies both exported takes.

The Blender export restores both cameras and native timeline markers. Label orientation is baked from the approved active camera at each frame. The independent Blender reader checks every evaluated camera, camera pose, timed label and in-view ray, then renders the two frames around the first switch.

```mermaid
flowchart LR
    A["Original route and timed labels"] --> B["Read both Blender cameras and markers"]
    B --> C["Check all 144 camera selections"]
    C --> D["Review exact boundary frames and route evidence"]
    D --> E["Approve and replay after restart"]
    E --> F["Reopen both editable angles in Blender"]
```

## Reproduce

1. Build with the Gradle wrapper and `:workspace-engine:installDist`.
2. Enable `FRAYNIX_ROUTE_SHOT_BLENDER=1` and generate the approved single-camera seed using the fixture workflow from [edition 283](../../README-283.md).
3. Run `node workspace-desktop/test/route-shot-sequence-integration.cjs build/blender-sequence build/blender-camera-cut` with the seed files in the second directory. The output contains the actual native edit, refusal controls, portable shot, verified Blender export, reviewed switch frames and receipt.
4. Hosted CI uses a generated seed and runs the Java switch, approval and replay test across platforms. The native Blender import/export checks run when Blender is explicitly enabled. The full local run used Blender 5.3.0 on Windows.

Edition 283's camera-review test passed on Windows, Linux, Intel Mac and Apple Silicon. [Edition 283 CI](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46197848741)

## Next design test

Review a longer sequence with several changes to the camera timing. Compare each new cut against label visibility and the same measured motion, then verify which changes improve the finished cut.
