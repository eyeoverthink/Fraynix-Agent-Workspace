"""Generate actual Blender timing edits and isolated negative controls from a saved shot."""
import json
from pathlib import Path
import runpy
import sys

import bpy

source,out=(Path(v).resolve() for v in sys.argv[sys.argv.index("--")+1:])
rows=json.loads(source.read_text(encoding="utf8"))["shot"]["definition"]["overlays"]["labels"]
visibility=runpy.run_path(str(Path(__file__).parents[1]/"blender-route-shot.py"))["visibility"]
out.mkdir(parents=True,exist_ok=True)


def primary():
    return next(scene for scene in bpy.data.scenes if scene.get("fraynix_angle_role")=="primary")


def save(name):
    bpy.context.preferences.filepaths.save_version=0
    bpy.ops.wm.save_as_mainfile(filepath=str(out/name),compress=True)


scene=primary()
for cue,interval in zip(rows,((15,128),(20,29))):
    cue.update(firstFrame=interval[0],endExclusive=interval[1])
    for obj in scene.objects:
        if cue["id"] in (obj.get("fraynix_label_plate"),obj.get("fraynix_label_text")):
            obj.animation_data_clear()
            visibility(obj,cue,scene.frame_end)
save("edited-timing.blend")

camera=scene.camera
camera.location.x+=.20
camera.keyframe_insert(data_path="location",frame=scene.frame_current,group="Verified camera")
save("rejected-camera.blend")
bpy.ops.wm.open_mainfile(filepath=str(out/"edited-timing.blend"),load_ui=False,use_scripts=False)
scene=primary()
shelf=next(obj for obj in scene.objects if obj.get("fraynix_box_id")=="dispatch-shelf")
shelf.data.vertices[0].co.x+=.10
shelf.data.update()
save("rejected-mesh.blend")
bpy.ops.wm.open_mainfile(filepath=str(out/"edited-timing.blend"),load_ui=False,use_scripts=False)
scene=next(s for s in bpy.data.scenes if s.get("fraynix_angle_role")=="reserved")
cue=rows[0]
cue.update(firstFrame=29,endExclusive=100)
for obj in scene.objects:
    if cue["id"] in (obj.get("fraynix_label_plate"),obj.get("fraynix_label_text")):
        obj.animation_data_clear()
        visibility(obj,cue,scene.frame_end)
save("rejected-reserved.blend")
