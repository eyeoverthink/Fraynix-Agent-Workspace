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


def primary():
    return next(scene for scene in bpy.data.scenes if scene.get("fraynix_angle_role")=="primary")


def pose(camera, index):
    camera=camera.evaluated_get(bpy.context.evaluated_depsgraph_get())
    matrix=camera.matrix_world
    orientation=matrix.to_quaternion().normalized()
    row={"frame":index,"positionM":list(TO_WORKSPACE @ matrix.translation)}
    for key,axis in (("forward",(0,0,-1)),("right",(1,0,0)),("up",(0,1,0))):
        row[key]=list(TO_WORKSPACE @ (orientation @ Vector(axis)))
    row["fovDeg"]=math.degrees(2*math.atan(camera.data.sensor_height/(2*camera.data.lens)))
    return row


def camera_samples(end):
    scene=primary()
    bpy.context.window.scene=scene
    rows=[]
    for i in range(end):
        scene.frame_set(i+1)
        rows.append(pose(scene.camera,i))
    return rows


def read_sequence(definition):
    check=HELPERS["check"]
    scene=primary()
    bpy.context.window.scene=scene
    end=definition["frameCount"]
    existing=definition.get("cameraSequence")
    if not scene.timeline_markers:
        check(not existing,"Restore the camera sequence's first marker and switches.")
        return None
    cameras={obj.name:obj for obj in scene.objects if obj.type=="CAMERA"}
    check(len(cameras)==2,"Bind exactly two cameras in the primary scene.")
    if existing:
        names=[row["name"] for row in existing["angles"]]
        check(set(names)==cameras.keys(),"The two verified camera identities changed.")
    else:
        check("Primary camera" in cameras,"Keep the original Primary camera and add one camera.")
        names=["Primary camera",next(n for n in cameras if n!="Primary camera")]
    ids=dict(zip(names,("a","b")))
    markers=sorted(scene.timeline_markers,key=lambda marker:marker.frame)
    check(2<=len(markers)<=16,"Use a starting camera marker and up to 15 switches.")
    cuts=[]
    last_frame,last_angle=-1,""
    for marker in markers:
        frame=marker.frame-1
        check(marker.camera is not None and marker.camera.name in ids and marker.camera==cameras[marker.camera.name],
              "A marker is not bound to one of the two primary-scene cameras.")
        angle=ids[marker.camera.name]
        check(0<=frame<end and frame>last_frame and angle!=last_angle,
              "Camera markers must alternate on distinct increasing frames.")
        cuts.append({"frame":frame,"angle":angle})
        last_frame,last_angle=frame,angle
    check(cuts[0]["frame"]==0,"The first camera marker must be at Blender frame 1.")
    angles=[{"name":name,"id":ids[name],"poses":[]} for name in names]
    current=0
    for i in range(end):
        scene.frame_set(i+1)
        if current+1<len(cuts) and cuts[current+1]["frame"]==i:
            current+=1
        check(scene.camera is not None and ids.get(scene.camera.name)==cuts[current]["angle"],
              "The evaluated Blender camera disagrees with its cut marker.")
        for angle in angles:
            angle["poses"].append(pose(cameras[angle["name"]],i))
    return {"angles":angles,"cuts":cuts}


def protected_camera(state,name=None):
    check=HELPERS["check"]
    camera=state["objects"][name or state["camera"]]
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


def remove_member(tree,name):
    collection,hide_render,hide_viewport,members,children=tree
    return (collection,hide_render,hide_viewport,[item for item in members if item!=name],
            [remove_member(child,name) for child in children])


def compare_sequence(actual,expected,sequence,is_existing):
    check=HELPERS["check"]
    a,b=(angle["name"] for angle in sequence["angles"])
    actual,expected=actual["primary"],expected["primary"]
    for state in (actual,expected):
        state["camera"]=a
        state.pop("markers")
        protected_camera(state,a)
    protected_camera(actual,b)
    if is_existing:
        protected_camera(expected,b)
    else:
        inserted=actual["objects"].pop(b)
        check(inserted==expected["objects"][a],
              "Duplicate the original camera to retain its protected settings on the new angle.")
        actual["collections"]=remove_member(actual["collections"],b)


def read_camera(data,destination):
    check, capture, bake=(HELPERS[key] for key in ("check","capture","BAKE"))
    check(data["format"]=="fraynix.blender-route-shot-v1","Choose an approved Fraynix timed shot.")
    shot=data["shot"]
    definition=shot["definition"]
    actual,schedules=capture(definition)
    sequence=read_sequence(definition)
    samples=camera_samples(definition["frameCount"])
    bake(data,None)
    expected,original_timing=capture(definition)
    expected_camera=camera_samples(definition["frameCount"])
    check(schedules==original_timing,"The camera edit also changed protected label timing.")
    if sequence:
        compare_sequence(actual,expected,sequence,"cameraSequence" in definition)
    else:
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
    output={"baseId":shot["id"],"blenderVersion":bpy.app.version_string}
    if sequence:
        output["cameraSequence"]=sequence
    else:
        output["cameraSamples"]=samples
    destination.write_text(json.dumps(output,allow_nan=False),encoding="utf8")


if __name__=="__main__":
    mode,source,out=sys.argv[sys.argv.index("--")+1:]
    if mode!="import-shot-camera":
        raise ValueError("Choose a Blender camera cut.")
    read_camera(json.loads(Path(source).read_text(encoding="utf8")),Path(out))
