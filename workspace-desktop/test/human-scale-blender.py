"""Independent Blender measurement and a native door edit for the Spatial acceptance test."""

import hashlib
import json
import sys
from pathlib import Path

import bpy

source, output = map(Path, sys.argv[sys.argv.index("--") + 1:])
definition = json.loads(source.read_text(encoding="utf-8"))
scene = bpy.context.scene
bodies = {obj.get("fraynix_source_id"): obj for obj in scene.objects if obj.get("fraynix_source_id")}
by_id = {row["sourceId"]: row for row in definition["objects"]}
assert scene.unit_settings.system == "METRIC" and scene.unit_settings.scale_length == 1
assert set(bodies) == set(by_id)
figure = bodies["human-reference"]
visible, = [child for child in figure.children if child.get("fraynix_visual") == "triangle-surface"]
assert figure.rigid_body.type == "PASSIVE" and figure.rigid_body.collision_shape == "BOX" and figure.hide_render
assert bodies["human-study-toolbox"].rigid_body.type == "ACTIVE"
bpy.context.view_layer.update()
points = [visible.matrix_world @ vertex.co for vertex in visible.data.vertices]
measure = [max(point[i] for point in points) - min(point[i] for point in points) for i in range(3)]
expected = by_id["human-reference"]["size"]
assert max(abs(a-b) for a,b in zip(measure, [expected[0], expected[2], expected[1]])) < 3e-6
assert abs(min(point.z for point in points)) < 2e-6
assert len(visible.data.vertices) > 1000 and all(len(face.vertices) == 3 for face in visible.data.polygons)
left, right, header = [bodies["human-study-" + name] for name in ("left", "right", "header")]
gap = right.location.x-right.dimensions.x/2-left.location.x-left.dimensions.x/2
opening = header.location.z-header.dimensions.z/2
assert abs(gap-.88) < 1e-6 and abs(opening-2.05) < 1e-6
blend = Path(bpy.data.filepath)
proof = {
    "passed": True, "version": bpy.app.version_string, "sourceBlendSha256": hashlib.sha256(blend.read_bytes()).hexdigest(),
    "widthM": measure[0], "heightM": measure[2], "depthM": measure[1], "vertices": len(visible.data.vertices),
    "triangles": len(visible.data.polygons), "openingWidthM": gap, "openingHeightM": opening, "editedWidthM": 2
}
left.location.x = -1.20
right.location.x = 1.20
header.scale.x *= 2.8/header.dimensions.x
bpy.context.preferences.filepaths.save_version = 0
bpy.ops.wm.save_as_mainfile(filepath=str(output/"human-scale-widened.blend"),compress=True)
(output/"blender-proof.json").write_text(json.dumps(proof,indent=2)+"\n",encoding="utf-8")
