# Edition 288 handoff and cross-platform acceptance

The app sends the exact source scene text, source scene ID, source SHA-256 and a complete portable measurement record. The package has a version label, a 256 KiB limit and a checksum over canonical JSON. It carries the mesh identity, figure dimensions, path, doorway gaps, work surface and exact native blocker IDs. Project-local figure IDs are generated from the receiving scene.

The receiver verifies the package, validates the source scene, independently measures its mesh and runs a fresh native sweep. It compares the complete portable measurement record before committing the new scene. An imported scene retains its original package. The recipient scene ID derives from the package digest, so repeated imports reuse its record. A fresh receipt binds the original package, the receiver’s scene ID, measured result, platform and replay time.

The source and recipient can use unrelated local project directories. Transfer the selected package through the normal file-sharing workflow. A receiver can use the proof as a review artifact. A SHA-256 checksum establishes integrity against the expected data. The fresh native replay establishes agreement for this scene.

```mermaid
flowchart LR
    A["Sender authors and measures"] --> B["Export source and expected report"]
    B --> C["Receiver validates and runs a fresh sweep"]
    C --> D["Save matching native result"]
    D --> E["Reopen offline and rerun"]
    E --> F["Return replay receipt"]
```

## Reproduce

1. Build with the Gradle wrapper and `:workspace-engine:installDist`. Install the locked desktop dependencies.
2. Run `node workspace-desktop/test/human-scale-integration.cjs build/human-scale-handoff` in a new output directory. This exercises sender and recipient UI, the fixed Windows handoff fixture, refusal controls, repeat import and offline reopen. The hosted matrix replays the same fixed Windows file independently on each runner.
3. Use `FRAYNIX_HUMAN_SCALE_BLENDER=1` to also exercise the Blender edit. Use `FRAYNIX_HUMAN_SCALE_NO_PREVIEW=1` to exercise the actual fallback UI with WebGL unavailable.
4. Compare the receiver’s `handoffSha256` with the source package checksum, then inspect the independently measured blockers and clearances.

Earlier Intel Mac and Linux runs timed out waiting for the 3D canvas. The suite now requires either the actual viewport or the app’s explicit preview-unavailable notice. All native and offline replay assertions run in both cases. [Edition 287 baseline CI](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46241214844)
