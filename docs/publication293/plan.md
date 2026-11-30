# Edition 293 verified worktop relocation

The version 1 proposal continues to encode width only. Version 2 adds a single absolute X coordinate in metres. The sender computes a lateral translation from its own source and applies it to the worktop, pedestal and toolbox. Other furniture, heights, depths, rotations, masses, figure and floor retain their source values. The revised jambs and header follow the existing width rule.

The engine checks that the assembly is supported and within the floor footprint. Bullet pair tests reject penetration into unrelated scene objects at the destination. The same native figure sweep then records blocking bodies and clearances. The approval names the exact proposal digest and replays the whole comparison before saving the selected scene. Rechecking the approved scene also verifies its destination and matches its saved measurement.

```mermaid
flowchart LR
    A["Exact original scene"] --> B["Width only or explicit worktop X"]
    B --> C["Check assembly support and destination"]
    C --> D["Sweep saved figure"]
    D --> E["Compare outcomes and confirm exact digest"]
    E --> F["Save separate scene and replay offline"]
```

## Reproduce

1. Build with `:workspace-engine:installDist`.
2. Run `node workspace-desktop/test/human-scale-worktop-integration.cjs build/doorway-relocation`. It uses offline Electron and separate sender and recipient projects. The source hash and latest approval survive both restarts.
3. Set `FRAYNIX_HUMAN_SCALE_NO_PREVIEW=1` for the display fallback. The older proposal and Blender regression remains in `workspace-desktop/test/human-scale-integration.cjs`.
4. Compare the original handoff, both width-only proposals, the move-only proposal and the combined approval. The test checks preserved geometry field by field.

Edition 292's full portable suite passed all eight jobs. The separate Windows packaging workflow hit its six-hour limit. The Java workspace engine ZIP for this edition built locally. [Portable regression](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46323517355) · [Separate packaging run](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46323517307)

## Next acceptance test

If the requested worktop destination is occupied, offer another bounded lateral position with a measured clearance. Keep the original request and alternative available for exact approval.
