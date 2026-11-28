"""Author a two-camera sequence with real Blender timeline camera markers."""
from pathlib import Path
import sys

import bpy
from mathutils import Vector

out=Path(sys.argv[sys.argv.index("--")+1]).resolve()
out.mkdir(parents=True,exist_ok=True)


def save(name):
    bpy.context.preferences.filepaths.save_version=0
    bpy.ops.wm.save_as_mainfile(filepath=str(out/name),compress=True)


scene=next(s for s in bpy.data.scenes if s.get("fraynix_angle_role")=="primary")
bpy.context.window.scene=scene
a=scene.camera
b=a.copy()
b.data=a.data.copy()
b.animation_data_clear()
b.data.animation_data_clear()
b.name="Shelf camera"
scene.collection.objects.link(b)
crate=next(obj for obj in scene.objects if obj.get("fraynix_box_id")=="flight-case")
for frame in range(1,145):
    scene.frame_set(frame)
    eye=a.matrix_world.translation+Vector((0,0,2.0))
    aim=crate.matrix_world.translation+Vector((0,0,.17))
    b.location=eye
    b.rotation_quaternion=(aim-eye).to_track_quat('-Z','Y')
    b.data.lens=b.data.sensor_height/1.05
    b.keyframe_insert(data_path="location",frame=frame,group="Shelf angle")
    b.keyframe_insert(data_path="rotation_quaternion",frame=frame,group="Shelf angle")
    b.data.keyframe_insert(data_path="lens",frame=frame,group="Shelf angle lens")
for frame,camera in ((1,a),(49,b),(105,a)):
    marker=scene.timeline_markers.new("Cut "+str(frame),frame=frame)
    marker.camera=camera
scene.frame_set(1)
save("two-camera-sequence.blend")

shelf=next(obj for obj in scene.objects if obj.get("fraynix_box_id")=="dispatch-shelf")
shelf.data.vertices[0].co.x+=.10
shelf.data.update()
save("sequence-mesh-change.blend")

bpy.ops.wm.open_mainfile(filepath=str(out/"two-camera-sequence.blend"),load_ui=False,use_scripts=False)
scene=next(s for s in bpy.data.scenes if s.get("fraynix_angle_role")=="primary")
marker=scene.timeline_markers.new("Duplicate switch",frame=49)
marker.camera=scene.objects["Primary camera"]
save("sequence-duplicate-marker.blend")
