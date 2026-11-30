# Edition 294 nearby worktop alternative

The recipient opts into a search when the exact worktop destination intersects a scene object. The requested width stays fixed. Java checks the two sides of each 10 cm increment before testing a greater distance, with positive X first at equal distances. At most ten candidates are checked through 50 cm. Each considered destination must pass the existing assembly and floor tests and produce a clear native passage.

Version 3 retains the requested X, blocker identity and label, checked candidate count, and exact resulting X and measurements. The sender reconstructs the blocked request and runs the same search before approval. Direct version 2 proposals retain their identities. The alternative has its own identity even when both result in the same geometry.

```mermaid
flowchart LR
    A["Requested destination"] --> B["Native destination check"]
    B --> C["Occupied with search enabled"]
    C --> D["Replay bounded candidates in distance order"]
    D --> E["Retain requested position and first clear result"]
    E --> F["Sender replays and approves the exact proposal"]
    F --> G["Reopen original and approved evidence offline"]
```

## Reproduce

1. Build with `:workspace-engine:installDist`.
2. Run `node workspace-desktop/test/human-scale-worktop-integration.cjs build/doorway-alternatives`. It uses separate offline projects and real desktop controls.
3. Set `FRAYNIX_HUMAN_SCALE_NO_PREVIEW=1` to exercise the display fallback. The older proposal and Blender regression stays in `workspace-desktop/test/human-scale-integration.cjs`.
4. Compare the exact request in the portable proposal with the saved approval. The test also exercises an occupied search window, a direct proposal at the same final position, and changes to the retained request.

The preceding full portable suite passed all eight jobs. The separate Windows build was still compiling and packaging when checked. [Edition 293 portable CI](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46455752070) · [Separate Windows workflow](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46455751928)

## Next acceptance test

Use fresh scenes that force the search toward negative X and near a floor edge. Compare how often the nearest clear alternative exists within the current limit.
