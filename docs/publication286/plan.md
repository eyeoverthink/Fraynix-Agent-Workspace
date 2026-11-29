# Edition 286 implementation and verification

Java generates a triangulated mesh from rounded head, torso and limb segments. The named measurements drive the figure and pose. The mesh’s extrema define a separate static box. Scene JSON records the declared metre scale, bound mesh, native boxes and movable toolbox using the existing Spatial contract.

The verification reads the figure, supporting floor, jambs, header and work surface from the selected scene. It measures the actual clearances and sweeps the box through the opening in an isolated native physics world. It checks other objects along the same path. A bad figure envelope, a rotated jamb or proportions outside the supported range are rejected. The Blender exchange uses the existing parent collider and editable visual mesh. Blender reports world-space mesh dimensions, then moves the jambs and widens the header before saving a separate revision. [Blender Object API](https://docs.blender.org/api/current/bpy.types.Object.html)

```mermaid
flowchart LR
    A["Stature, shoulder spacing and arm span"] --> B["Posed mesh and measured collision box"]
    B --> C["Door and work surface in Spatial"]
    C --> D["Measure gaps and sweep for blockers"]
    D --> E["Save and reopen scene offline"]
    E --> F["Edit in Blender and recheck revised geometry"]
```

## Reproduce

1. Build with the Gradle wrapper and `:workspace-engine:installDist`.
2. Run `node workspace-desktop/test/human-scale-integration.cjs build/human-scale` with a new output directory.
3. Set `FRAYNIX_HUMAN_SCALE_BLENDER=1` to include the independent Blender measurement, new doorway revision and reimport.
4. Compare the measured widths, blocker IDs, world coordinates, triangle indices and geometric deltas in `result.json` and `blender-proof.json`.

Edition 285’s camera edit passed on all four hosted runners. Separate mesh, collider and browser-trace checks failed on Windows and Apple Silicon. [Edition 285 portable CI](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46204629793)
