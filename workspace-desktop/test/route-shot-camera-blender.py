"""Author a cut in Blender and save unrelated change controls from the same file."""
from pathlib import Path
import sys

import bpy
from mathutils import Vector

out=Path(sys.argv[sys.argv.index("--")+1]).resolve()
out.mkdir(parents=True,exist_ok=True)


def view(role):
    return next(scene for scene in bpy.data.scenes if scene.get("fraynix_angle_role")==role)


def save(name):
    bpy.context.preferences.filepaths.save_version=0
    bpy.ops.wm.save_as_mainfile(filepath=str(out/name),compress=True)


def reset():
    bpy.ops.wm.open_mainfile(filepath=str(out/"camera-cut.blend"),load_ui=False,use_scripts=False)


scene=view("primary")
bpy.context.window.scene=scene
camera=scene.camera
crate=next(obj for obj in scene.objects if obj.get("fraynix_box_id")=="flight-case")
for frame in range(49,105):
    scene.frame_set(frame)
    eye=camera.matrix_world.translation+Vector((0,0,2.1))
    aim=crate.matrix_world.translation+Vector((0,0,.17))
    camera.location=eye
    camera.rotation_quaternion=(aim-eye).to_track_quat('-Z','Y')
    camera.data.lens=camera.data.sensor_height/1.05
    camera.keyframe_insert(data_path="location",frame=frame,group="Verified camera")
    camera.keyframe_insert(data_path="rotation_quaternion",frame=frame,group="Verified camera")
    camera.data.keyframe_insert(data_path="lens",frame=frame,group="Vertical field of view")
scene.frame_set(49)
save("camera-cut.blend")

shelf=next(obj for obj in scene.objects if obj.get("fraynix_box_id")=="dispatch-shelf")
shelf.data.vertices[0].co.x+=.10
shelf.data.update()
save("camera-with-mesh-change.blend")
reset()
scene=view("reserved")
bpy.context.window.scene=scene
scene.frame_set(60)
scene.camera.location.z+=.20
scene.camera.keyframe_insert(data_path="location",frame=60,group="Verified camera")
save("camera-with-reserved-change.blend")
