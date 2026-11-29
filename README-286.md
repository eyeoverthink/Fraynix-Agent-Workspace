# Edition 286 — Build and measure human-scale scenes

2026-11-28 · [Edition 285](README-285.md) · [Offline walkthrough](docs/readmes/286/index.html) · [Full history](docs/readmes/INDEX.md)

Spatial builds an adjustable human reference figure in a metric scene. Choose stature, shoulder joint spacing, arm span and either a standing or arms-extended pose. The scene includes a doorway, a work surface and a movable toolbox. Java derives the collision box from the actual human mesh, checks a straight upright passage with the physics engine, and compares the work surface height with the figure’s stature.

## Build, review and edit

1. In Spatial, open **Human scale and doorway clearance**. Enter the figure and room dimensions, select a pose, then choose **Build scene and check clearance**.
2. Read the closest side clearance, head clearance and any objects that blocked the sweep. Edit the dimensions and build a second scene to compare poses or openings. Both scenes remain available in the scene picker.
3. After restart, select the scene and choose **Recheck open scene**. For an independent edit, use **Export Blender**, change the doorway and import the edited project. The same recheck measures the new scene geometry.
4. You can also download the [editable Spatial JSON](docs/readmes/286/human-scale-scene.json) and use **Import JSON**. Open **Human scale and doorway clearance** to measure it.

![The standing figure clears the 88 cm doorway](docs/readmes/286/standing-clearance.png)

![Extending both arms blocks the same doorway](docs/readmes/286/arms-out-blocked.png)

## Measured results on Windows

| Scene | Result |
| --- | --- |
| 1.76 m standing figure, 0.88 m door | Clear. 9.2 cm at the closest side, 29 cm overhead. |
| Same figure with arms extended | Blocked by both jambs. The 1.76 m arm span exceeds the opening by 88 cm. |
| 1.97 m figure, 1.85 m opening | Blocked by the header. The figure exceeded the height by 12 cm. |
| Opening with 2 cm above the figure | Tight. The sweep found no obstacle. Fraynix marks gaps under 2.5 cm as tight for this study. |
| 1.52 m figure, 1.61 m arm span, 1.82 m door | Clear with 10.5 cm per side. |
| Cart placed on the clear route | The sweep hit the cart even though the doorway itself still fit. |
| Blender revision widened to 2.00 m | Same arms-extended mesh. Clear with 12 cm per side after reimport. |

![Fraynix rechecks the wider door imported from Blender](docs/readmes/286/blender-widened.png)

The two initial scenes rechecked identically after an offline restart. Blender 5.3.0 independently measured the reopened mesh against its separate collider and confirmed 1,640 vertices and 3,200 triangles. The round trip preserved all triangle indices and matched the original vertex positions within 2 micrometres.

This workflow uses posed reference meshes and box colliders. It checks a straight, upright sweep through the study’s axis-aligned doorway using authored dimensions.

[Measurements and refusal checks](docs/readmes/286/result.json) · [Blender proof](docs/readmes/286/blender-proof.json) · [Design and reproduction](docs/publication286/plan.md)
