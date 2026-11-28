"""Read only timing edits by comparing a native Blender project with a fresh bake."""
import json
import math
from pathlib import Path
import runpy
import sys

import bpy

BAKE = runpy.run_path(str(Path(__file__).with_name("blender-route-shot.py")))["bake"]
VISIBILITY = {"hide_render", "hide_viewport"}


def check(test, error):
    if not test:
        raise ValueError(error)


def curves(item):
    anim = item.animation_data
    if anim is None:
        return []
    check(not anim.drivers and not anim.nla_tracks and anim.action is not None,
          "Blender added drivers, NLA or an unbound action.")
    action = anim.action
    if getattr(action,"is_action_legacy",False):
        return list(action.fcurves)
    paired_camera=getattr(item,"type","")=="CAMERA" or isinstance(item,bpy.types.Camera)
    check(1<=len(action.slots)<=(2 if paired_camera else 1) and len(action.layers)==1
          and len(action.layers[0].strips)==1 and anim.action_slot,
          "Only the exported Blender keyframe tracks can be retimed.")
    bag = action.layers[0].strips[0].channelbag(anim.action_slot)
    check(bag is not None, "A Blender animation channel is missing.")
    return list(bag.fcurves)


def properties(item, *names):
    return {name:getattr(item,name) for name in names}


def animation(item):
    rows = []
    for curve in curves(item):
        keys = []
        for key in curve.keyframe_points:
            keys.append((tuple(key.co),key.interpolation,key.easing,tuple(key.handle_left),tuple(key.handle_right),
                         key.handle_left_type,key.handle_right_type,key.amplitude,key.back,key.period))
        check(not curve.modifiers and not curve.sampled_points,"The edit added animation modifiers or sampled curves.")
        rows.append((curve.data_path,curve.array_index,curve.mute,curve.extrapolation,tuple(keys)))
    return sorted(rows)


def window(obj, expected, end):
    channels = curves(obj)
    check(len(channels)==2 and {curve.data_path for curve in channels}==VISIBILITY,
          "A label may change only its two visibility channels.")
    observed=[]
    for curve in channels:
        check(not curve.mute and not curve.modifiers and not curve.sampled_points and curve.extrapolation=="CONSTANT"
              and curve.array_index==0,"A label visibility channel changed its evaluation.")
        keys=list(curve.keyframe_points)
        check(1<=len(keys)<=4,"Use a single on/off interval for each label.")
        positions=[]
        for key in keys:
            x,y=key.co
            check(math.isfinite(x) and x==int(x) and 1<=x<=end+1 and y in (0,1) and key.interpolation=="CONSTANT",
                  "Label timing must use whole-frame constant boolean keys.")
            positions.append(x)
        check(positions==sorted(set(positions)),"A label has overlapping visibility keys.")
        observed.append([frame for frame in range(1,end+1) if curve.evaluate(frame)<.5])
    check(observed[0]==observed[1],"A label's viewport and render timings disagree.")
    frames=observed[0]
    if not expected["style"]["enabled"]:
        check(not frames,"A disabled label cannot be enabled through a timing review.")
        return (expected["firstFrame"],expected["endExclusive"])
    check(frames and frames==list(range(frames[0],frames[-1]+1)),
          "An enabled label must have one contiguous on-screen interval.")
    return (frames[0]-1,frames[-1])


def material(item):
    if not item:
        return None
    check(not item.animation_data,"A protected material gained animation.")
    # Workbench uses diffuse color. Reject additional node edits even though they do not drive Workbench.
    nodes = None
    if item.node_tree:
        check(not item.node_tree.animation_data,"A protected shader gained animation.")
        nodes = [(node.name,node.bl_idname,[(sock.name,str(sock.default_value)) for sock in node.inputs
                  if hasattr(sock,"default_value")]) for node in item.node_tree.nodes]
        links = [(link.from_node.name,link.from_socket.name,link.to_node.name,link.to_socket.name)
                 for link in item.node_tree.links]
        nodes=(nodes,links)
    return (item.name,tuple(item.diffuse_color),item.use_nodes,item.roughness,item.metallic,nodes)


def mesh(item):
    return {"vertices":[tuple(vertex.co) for vertex in item.vertices],
            "faces":[(tuple(face.vertices),face.material_index,face.use_smooth) for face in item.polygons],
            "edges":[tuple(edge.vertices) for edge in item.edges],
            "materials":[material(mat) for mat in item.materials],
            "uvLayers":[(layer.name,[tuple(uv.vector) for uv in layer.uv]) for layer in item.uv_layers]}


def datablock(obj):
    data=obj.data
    if obj.type=="EMPTY":
        return None
    if obj.type=="MESH":
        check(data.shape_keys is None and not data.animation_data,"A protected mesh gained shape keys or animation.")
        return mesh(data)
    if obj.type=="CAMERA":
        return (properties(data,"type","lens","sensor_fit","sensor_width","sensor_height","clip_start","clip_end",
                           "shift_x","shift_y","ortho_scale","panorama_type"), data.dof.use_dof, animation(data))
    if obj.type=="FONT":
        check(not data.animation_data,"Protected label text gained animation.")
        return (properties(data,"body","align_x","align_y","size","space_character","space_word","space_line",
                           "offset_x","offset_y","extrude","bevel_depth","shear"),
                tuple(font.filepath if font else "" for font in (data.font,data.font_bold,data.font_italic,data.font_bold_italic)),
                [material(mat) for mat in data.materials])
    raise ValueError("The Blender file added an unsupported object type.")


def object_state(obj, timed):
    check(not obj.modifiers and not obj.particle_systems and obj.rigid_body is None and not obj.vertex_groups,
          "The Blender edit added an object modifier, rigid body or particle effect.")
    constraints=[]
    for constraint in obj.constraints:
        check(constraint.type=="COPY_ROTATION","The Blender edit added an unsupported object constraint.")
        constraints.append((properties(constraint,"type","owner_space","target_space","use_x","use_y","use_z",
                                     "invert_x","invert_y","invert_z","mix_mode","euler_order","influence","mute"),
                            constraint.target.name if constraint.target else None))
    return {
        "type":obj.type,"parent":obj.parent.name if obj.parent else None,
        "transform":[tuple(obj.location),tuple(obj.rotation_quaternion),tuple(obj.rotation_euler),tuple(obj.scale),
                     tuple(obj.delta_location),tuple(obj.delta_rotation_euler),tuple(obj.delta_rotation_quaternion),
                     tuple(obj.delta_scale),tuple(tuple(row) for row in obj.matrix_parent_inverse),obj.rotation_mode,obj.parent_type],
        "identity":dict(obj.items()),"data":datablock(obj), "constraints":constraints,
        "view":[obj.hide_get(),obj.hide_select,obj.visible_camera] if timed else
                [obj.hide_get(),obj.hide_select,obj.visible_camera,obj.hide_render,obj.hide_viewport],
        "animation":None if timed else animation(obj),
    }


def collections(root):
    return (root.name,root.hide_render,root.hide_viewport,sorted(obj.name for obj in root.objects),
            sorted((collections(child) for child in root.children),key=lambda row:row[0]))


def layer_state(root):
    return (root.name,root.exclude,root.hide_viewport,root.holdout,root.indirect_only,
            sorted((layer_state(child) for child in root.children),key=lambda row:row[0]))


def capture(definition):
    check(not bpy.data.libraries and not bpy.data.texts and not bpy.data.images,
          "The Blender file added linked data, scripts or images.")
    cues={cue["id"]:cue for cue in definition["overlays"]["labels"]}
    scene_state,timings={},{}
    for scene in bpy.data.scenes:
        role=scene.get("fraynix_angle_role")
        check(role in ("primary","reserved") and role not in scene_state,
              "The Blender file changed or duplicated the exported cameras.")
        check((scene.sequence_editor is None or not scene.sequence_editor.strips) and len(scene.view_layers)==1,
              "The Blender file changed the exported scene structure.")
        bpy.context.window.scene=scene
        scene.frame_set(1)
        objects={}
        windows={key:[] for key in cues}
        for obj in scene.objects:
            markers=[obj.get(name) for name in ("fraynix_label_plate","fraynix_label_text") if name in obj]
            check(len(markers)<=1 and (not markers or markers[0] in cues),"The Blender label identities changed.")
            if markers:
                windows[markers[0]].append(window(obj,cues[markers[0]],definition["frameCount"]))
            objects[obj.name]=object_state(obj,bool(markers))
        check(all(len(rows)==2 and rows[0]==rows[1] for rows in windows.values()),
              "A label's text and plate timings disagree.")
        timings[role]={key:rows[0] for key,rows in windows.items()}
        scene_state[role]={
            "name":scene.name,"camera":scene.camera.name if scene.camera else None,
            "layout":properties(scene,"frame_start","frame_end","use_preview_range","frame_preview_start","frame_preview_end"),
            "render":properties(scene.render,"engine","fps","fps_base","resolution_x","resolution_y",
                                "resolution_percentage","pixel_aspect_x","pixel_aspect_y","film_transparent"),
            "shading":properties(scene.display.shading,"light","color_type","show_shadows","show_object_outline","background_type"),
            "world":tuple(scene.world.color) if scene.world else None,"identity":dict(scene.items()),
            "collections":collections(scene.collection),"viewLayer":layer_state(scene.view_layers[0].layer_collection),
            "markers":[(m.name,m.frame,m.camera.name if m.camera else None) for m in scene.timeline_markers],
            "objects":objects,
        }
    check(set(scene_state)=={"primary","reserved"},"The Blender file must retain both exported views.")
    return scene_state,timings


def read_timing(data, destination):
    check(data["format"]=="fraynix.blender-route-shot-v1","Choose an approved Fraynix timed shot.")
    shot=data["shot"]
    definition=shot["definition"]
    actual, schedules=capture(definition)
    BAKE(data,None)
    expected, original=capture(definition)
    for role in ("primary","reserved"):
        live_objects=actual[role].pop("objects")
        expected_objects=expected[role].pop("objects")
        check(actual[role]==expected[role],"The Blender edit changed protected scene or camera settings.")
        check(live_objects.keys()==expected_objects.keys(),"The Blender edit added or removed a protected object.")
        for name,value in live_objects.items():
            check(value==expected_objects[name],f"The Blender edit changed protected object {name}.")
    changes=[]
    for cue in definition["overlays"]["labels"]:
        key=cue["id"]
        before=original["primary"][key]
        primary=schedules["primary"][key]
        reserved=schedules["reserved"][key]
        check(reserved==before or reserved==primary,"The reserved camera has a conflicting timing edit.")
        if before!=primary:
            changes.append({"labelId":key,"firstFrame":primary[0],"endExclusive":primary[1]})
    check(changes,"No primary label timing changed in the Blender file.")
    destination.write_text(json.dumps({"baseId":shot["id"],"blenderVersion":bpy.app.version_string,"changes":changes}),
                           encoding="utf8")


if __name__=="__main__":
    mode,source,destination=sys.argv[sys.argv.index("--")+1:]
    if mode!="import-shot-timing":
        raise ValueError("Choose a Blender timing import.")
    read_timing(json.loads(Path(source).read_text(encoding="utf8")),Path(destination))
