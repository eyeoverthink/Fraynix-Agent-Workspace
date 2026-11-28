"""Read a camera-only Blender cut against an independently rebuilt Fraynix shot."""
import json
import math
from pathlib import Path
import runpy
import sys

import bpy
from mathutils import Vector

HELPERS=runpy.run_path(str(Path(__file__).with_name("blender-shot-timing.py")))
TO_WORKSPACE=runpy.run_path(str(Path(__file__).with_name("blender-exchange.py")))["TO_WORKSPACE"]


def camera_samples(end):
    scene=next(scene for scene in bpy.data.scenes if scene.get("fraynix_angle_role")=="primary")
    bpy.context.window.scene=scene
    rows=[]
    for i in range(end):
        scene.frame_set(i+1)
        camera=scene.camera.evaluated_get(bpy.context.evaluated_depsgraph_get())
        matrix=camera.matrix_world
        orientation=matrix.to_quaternion().normalized()
        row={"frame":i,"positionM":list(TO_WORKSPACE @ matrix.translation)}
        for key,axis in (("forward",(0,0,-1)),("right",(1,0,0)),("up",(0,1,0))):
            row[key]=list(TO_WORKSPACE @ (orientation @ Vector(axis)))
        row["fovDeg"]=math.degrees(2*math.atan(camera.data.sensor_height/(2*camera.data.lens)))
        rows.append(row)
    return rows


def protected_camera(state):
    check=HELPERS["check"]
    camera=state["objects"][state["camera"]]
    check(camera["type"]=="CAMERA" and camera["transform"][9]=="QUATERNION",
          "Keep the exported primary perspective camera and quaternion track.")
    camera["transform"][0:2]=[None,None]
    camera["animation"]=[row for row in camera["animation"] if row[0] not in ("location","rotation_quaternion")]
    settings,depth,curves=camera["data"]
    check(settings["type"]=="PERSP","Keep the exported perspective camera.")
    settings.pop("lens")
    camera["data"]=(settings,depth,[row for row in curves if row[0]!="lens"])


def changed(before,after):
    for a,b in zip(before,after):
        if abs(a["fovDeg"]-b["fovDeg"])>1e-5:
            return True
        for key in ("positionM","right","forward","up"):
            if (Vector(a[key])-Vector(b[key])).length>1e-5:
                return True
    return False


def read_camera(data,destination):
    check, capture, bake=(HELPERS[key] for key in ("check","capture","BAKE"))
    check(data["format"]=="fraynix.blender-route-shot-v1","Choose an approved Fraynix timed shot.")
    shot=data["shot"]
    definition=shot["definition"]
    actual,schedules=capture(definition)
    samples=camera_samples(definition["frameCount"])
    bake(data,None)
    expected,original_timing=capture(definition)
    expected_camera=camera_samples(definition["frameCount"])
    check(schedules==original_timing,"The camera edit also changed protected label timing.")
    for pair in (actual,expected):
        protected_camera(pair["primary"])
    for role in ("primary","reserved"):
        edited=actual[role].pop("objects")
        reference=expected[role].pop("objects")
        check(actual[role]==expected[role],"The Blender cut changed protected scene or camera settings.")
        check(edited.keys()==reference.keys(),"The Blender cut added or removed a protected object.")
        for name,item in edited.items():
            check(item==reference[name],f"The Blender cut changed protected object {name}.")
    check(changed(expected_camera,samples),"The Blender file contains no material camera change.")
    destination.write_text(json.dumps({"baseId":shot["id"],"blenderVersion":bpy.app.version_string,
                                      "cameraSamples":samples},allow_nan=False),encoding="utf8")


if __name__=="__main__":
    mode,source,out=sys.argv[sys.argv.index("--")+1:]
    if mode!="import-shot-camera":
        raise ValueError("Choose a Blender camera cut.")
    read_camera(json.loads(Path(source).read_text(encoding="utf8")),Path(out))
