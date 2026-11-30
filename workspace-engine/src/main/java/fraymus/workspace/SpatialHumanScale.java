package fraymus.workspace;

import com.jme3.bullet.PhysicsSpace;
import com.jme3.bullet.collision.shapes.BoxCollisionShape;
import com.jme3.math.Quaternion;
import com.jme3.math.Transform;
import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static fraymus.workspace.ObserverGeometry.*;

/** Authored human proportions and a straight, upright passage check in a metric scene. */
final class SpatialHumanScale {
    private static final String FIGURE="human-reference";
    private static final String FLOOR="floor";
    private static final String LEFT="human-study-left";
    private static final String RIGHT="human-study-right";
    private static final String HEAD="human-study-header";
    static final String WORKTOP="human-study-worktop";
    private static final double TIGHT_MARGIN=.025;
    private static final double EPS=1e-5;

    private SpatialHumanScale() {}

    static JSONObject design(JSONObject input) {
        SpatialScene.keys(input,"heightM","shouldersM","armSpanM","pose","openingWidthM","openingHeightM","worktopHeightM","worktopInPath");
        double height=SpatialScene.number(input,"heightM",1.35,2.1);
        double shoulders=SpatialScene.number(input,"shouldersM",.19*height,.32*height);
        double armSpan=SpatialScene.number(input,"armSpanM",.9*height,1.12*height);
        String pose=input.getString("pose");
        if (!List.of("standing","arms-out").contains(pose)) throw new IllegalArgumentException("Choose standing or arms out.");
        double width=SpatialScene.number(input,"openingWidthM",.60,2.6);
        double opening=SpatialScene.number(input,"openingHeightM",1.45,2.65);
        double worktop=SpatialScene.number(input,"worktopHeightM",.60,1.25);
        boolean worktopInPath=input.has("worktopInPath") && input.getBoolean("worktopInPath");
        var shape=figure(height,shoulders,armSpan,pose.equals("arms-out"));
        var bounds=Bounds.of(shape);
        if (Math.abs(bounds.size()[1]-height)>EPS || pose.equals("arms-out") && Math.abs(bounds.size()[0]-armSpan)>EPS)
            throw new IllegalStateException("The visual mesh disagrees with its authored proportions.");
        var mesh=bounds.centered(shape);
        var center=bounds.center();
        center[2]+=1.25;
        String name=pose.equals("standing")?"Standing":"Arms out";
        // Leave the pedestal and toolbox just outside the sweep so the top is the witness.
        double worktopX=worktopInPath ? center[0]+bounds.size()[0]/2+.23 : 1.85;
        double worktopZ=worktopInPath ? -.65 : 1.03;
        String title=name+" reference · "+height+" m · "+width+" m doorway";
        if (worktopInPath) title+=" · worktop in path";
        var objects=new JSONArray()
                .put(box(FLOOR,"Floor",new double[]{0,-.08,0},new double[]{5.6,.16,5.2},0))
                .put(box(LEFT,"Left jamb",new double[]{-width/2-.20,opening/2,0},new double[]{.40,opening,.22},0))
                .put(box(RIGHT,"Right jamb",new double[]{width/2+.20,opening/2,0},new double[]{.40,opening,.22},0))
                .put(box(HEAD,"Door header",new double[]{0,opening+.10,0},new double[]{width+.8,.20,.22},0))
                .put(box(WORKTOP,"Work surface",new double[]{worktopX,worktop-.05,worktopZ},new double[]{.65,.10,.60},0))
                .put(box("human-study-pedestal","Worktop support",new double[]{worktopX,(worktop-.10)/2,worktopZ},
                        new double[]{.22,worktop-.10,.35},0))
                .put(box("human-study-toolbox","Movable toolbox",new double[]{worktopX,worktop+.075,worktopZ},
                        new double[]{.28,.15,.18},1.2))
                .put(box(FIGURE,name+" human reference",center,bounds.size(),0).put("visualMesh",mesh.key()));
        return new JSONObject().put("format","fraynix.spatial-scene").put("version",1).put("units","m")
                .put("frame","right-handed-y-up").put("title",title)
                .put("gravityMps2",9.81).put("source",new JSONObject().put("kind","synthetic").put("physicalProperties","declared")
                        .put("note","Parametric human reference. Authored height "+height+" m, shoulder joints "+shoulders+
                                " m, extended arm span "+armSpan+" m. The standing envelope uses the actual mesh."))
                .put("scaleReference",new JSONObject().put("a",new double[]{0,0,1.25}).put("b",new double[]{0,height,1.25})
                        .put("knownLengthM",height).put("toleranceM",EPS).put("basis","declared-test"))
                .put("objects",objects).put("visualMeshes",new JSONObject().put(mesh.key(),mesh.encoded()));
    }

    static JSONObject measure(JSONObject scene,Path nativeDir) throws Exception {
        return measure(scene, nativeDir, false);
    }

    static JSONObject measure(JSONObject scene, Path nativeDir, boolean checkRelocation) throws Exception {
        var person=body(scene,FIGURE);
        var floor=body(scene,FLOOR);
        var left=body(scene,LEFT);
        var right=body(scene,RIGHT);
        var header=body(scene,HEAD);
        var desk=body(scene,WORKTOP);
        var mesh=SpatialGlb.asset(scene,person);
        var bounds=Bounds.of(mesh);
        var envelope=v(person.getJSONArray("size"));
        var start=v(person.getJSONArray("position"));
        var position=v(header.getJSONArray("position"));
        for (int axis=0;axis<3;axis++) {
            if (!near(bounds.center()[axis],0) || !near(bounds.size()[axis],envelope[axis]))
                throw new IllegalArgumentException("The figure's collision envelope no longer matches its visual bounds.");
        }
        double minX=edge(left,0,1),maxX=edge(right,0,-1),floorY=edge(floor,1,1),ceilingY=edge(header,1,-1);
        double width=maxX-minX, opening=ceilingY-floorY;
        double[] end={start[0],start[1],2*position[2]-start[2]};
        double nearZ=Math.min(start[2],end[2]), farZ=Math.max(start[2],end[2]);
        double side=Math.min(start[0]-envelope[0]/2-minX,maxX-start[0]-envelope[0]/2);
        double headroom=ceilingY-start[1]-envelope[1]/2;
        if (width<=0 || opening<=0 || !near(edge(person,1,-1),floorY) || !(minX<start[0] && start[0]<maxX) ||
                !(nearZ+envelope[2]/2<edge(header,2,-1) && farZ-envelope[2]/2>edge(header,2,1)) ||
                !near(edge(left,1,-1),floorY) || !near(edge(right,1,-1),floorY) ||
                edge(left,1,1)<ceilingY-EPS || edge(right,1,1)<ceilingY-EPS || edge(header,0,-1)>minX+EPS ||
                edge(header,0,1)<maxX-EPS || !near(v(left.getJSONArray("position"))[2],position[2]) ||
                !near(v(right.getJSONArray("position"))[2],position[2]) ||
                edge(floor,0,-1)>start[0]-envelope[0]/2 || edge(floor,0,1)<start[0]+envelope[0]/2 ||
                edge(floor,2,-1)>nearZ-envelope[2]/2 || edge(floor,2,1)<farZ+envelope[2]/2)
            throw new IllegalArgumentException("The standing figure, doorway or supporting floor no longer matches the passage check.");
        var blockers=new JSONArray();
        var previous=PhysicsSpace.getPhysicsSpace();
        try (var world=new SpatialPhysics(scene,nativeDir)) {
            PhysicsSpace.setLocalThreadPhysicsSpace(world.space);
            if (checkRelocation) HumanScaleWorktop.checkDestination(scene, world);
            var box=new BoxCollisionShape((float)(envelope[0]/2),(float)(envelope[1]/2),(float)(envelope[2]/2));
            // Raise the probe just enough to avoid intentional floor contact.
            double[] liftedStart={start[0],start[1]+.001,start[2]};
            double[] liftedEnd={end[0],end[1]+.001,end[2]};
            var hits=world.space.sweepTest(box,new Transform(SpatialPhysics.vec(liftedStart),new Quaternion()),
                    new Transform(SpatialPhysics.vec(liftedEnd),new Quaternion()));
            for (Object raw:scene.getJSONArray("objects")) {
                var object=(JSONObject)raw;
                var key=object.getString("sourceId");
                if (!key.equals(FIGURE) && !key.equals(FLOOR) && hits.stream().anyMatch(
                        hit->hit.getCollisionObject()==world.bodies.get(object.getString("id"))))
                    blockers.put(key);
            }
        } finally {
            PhysicsSpace.setLocalThreadPhysicsSpace(previous);
        }
        boolean blocked=side< -EPS || headroom< -EPS || !blockers.isEmpty();
        String status=blocked?"blocked":Math.min(side,headroom)<TIGHT_MARGIN?"tight":"clear";
        return new JSONObject().put("sceneId",scene.getString("id")).put("sourceSha256",scene.getString("sourceSha256"))
                .put("figureId",person.getString("id")).put("meshSha256",mesh.key()).put("meshVertices",mesh.vertexCount())
                .put("figureSizeM",envelope).put("openingWidthM",width).put("openingHeightM",opening)
                .put("worktopHeightM",edge(desk,1,1)-floorY).put("worktopToStatureRatio",(edge(desk,1,1)-floorY)/envelope[1])
                .put("sideClearanceM",side).put("headClearanceM",headroom).put("tightMarginM",TIGHT_MARGIN)
                .put("pathStartM",start).put("pathEndM",end).put("nativeBlockers",blockers).put("status",status);
    }

    private static boolean near(double a,double b) { return Math.abs(a-b)<EPS; }

    private static JSONObject body(JSONObject scene,String key) {
        for (Object raw:scene.getJSONArray("objects")) {
            var value=(JSONObject)raw;
            if (!key.equals(value.getString("sourceId"))) continue;
            var rotation=value.getJSONArray("rotation");
            if (value.getDouble("massKg")!=0 || !near(rotation.getDouble(0),0) || !near(rotation.getDouble(1),0)
                    || !near(rotation.getDouble(2),0) || !near(Math.abs(rotation.getDouble(3)),1)
                    || key.equals(FIGURE) && !value.has("visualMesh"))
                throw new IllegalArgumentException("Passage checks require an upright static figure and axis-aligned doorway geometry.");
            return value;
        }
        throw new IllegalArgumentException("Select a Human scale scene with its figure, doorway, floor and work surface.");
    }

    private static double edge(JSONObject body,int axis,int direction) {
        return body.getJSONArray("position").getDouble(axis)+direction*body.getJSONArray("size").getDouble(axis)/2;
    }

    private static JSONObject box(String id,String label,double[] p,double[] size,double mass) {
        return new JSONObject().put("sourceId",id).put("label",label).put("shape","box").put("position",p).put("size",size)
                .put("rotation",new int[]{0,0,0,1}).put("massKg",mass).put("friction",.7).put("restitution",0);
    }

    private static SpatialVisualMesh figure(double h,double s,double span,boolean armsOut) {
        var surface=new Surface();
        surface.ellipsoid(0,.934*h,0,.056*h,.066*h,.048*h,0,1);
        surface.ellipsoid(0,.920*h,.042*h,.014*h,.016*h,.019*h,0,1);
        surface.ellipsoid(0,.866*h,0,.034*h,.047*h,.038*h,0,1);
        surface.ellipsoid(0,.762*h,0,s*.49,.112*h,.066*h,0,1);
        surface.ellipsoid(0,.659*h,0,s*.39,.110*h,.054*h,0,1);
        surface.ellipsoid(0,.555*h,0,s*.43,.083*h,.063*h,0,1);
        double arm=(span-s)/2;
        double dx=armsOut?1:.17,dy=armsOut?0:-Math.sqrt(1-dx*dx);
        for (int side:new int[]{-1,1}) {
            double hip=side*s*.25;
            double foot=side*s*.28;
            surface.segment(hip,.552*h,foot,.305*h,.046*h,.048*h,.023*h);
            surface.segment(foot,.313*h,foot,.066*h,.032*h,.034*h,.020*h);
            surface.ellipsoid(foot,.026*h,.036*h,.034*h,.026*h,.071*h,0,1);
            double shoulder=side*s*.5, direction=side*dx;
            surface.ellipsoid(shoulder,.815*h,0,.032*h,.038*h,.035*h,0,1);
            limb(surface,shoulder,.815*h,direction,dy,arm,0,.44,.026*h,.017*h);
            limb(surface,shoulder,.815*h,direction,dy,arm,.44,.81,.022*h,.014*h);
            limb(surface,shoulder,.815*h,direction,dy,arm,.81,1,.025*h,0);
        }
        return surface.mesh();
    }

    private static void limb(Surface surface,double x,double y,double dx,double dy,double length,
                             double start,double end,double radius,double overlap) {
        double midpoint=(start+end)*length/2;
        surface.ellipsoid(x+dx*midpoint,y+dy*midpoint,0,radius,(end-start)*length/2+overlap,radius*.78,dx,dy);
    }

    private record Bounds(double[] center,double[] size) {
        static Bounds of(SpatialVisualMesh mesh) {
            double[] min={20,20,20}, max={-20,-20,-20};
            var vertices=mesh.positions();
            for (int i=0;i<vertices.length;i++) {
                int axis=i%3;
                min[axis]=Math.min(min[axis],vertices[i]);
                max[axis]=Math.max(max[axis],vertices[i]);
            }
            return new Bounds(mul(add(min,max),.5),sub(max,min));
        }
        SpatialVisualMesh centered(SpatialVisualMesh mesh) {
            var points=mesh.positions().clone();
            for (int i=0;i<points.length;i++) points[i]=(float)(points[i]-center[i%3]);
            return new SpatialVisualMesh(points,mesh.indices());
        }
    }

    private static final class Surface {
        private static final int SIDES=16, STACKS=6;
        private final List<Float> points=new ArrayList<>();
        private final List<Integer> indices=new ArrayList<>();

        void segment(double x,double y,double endX,double endY,double radius,double depth,double overlap) {
            double length=Math.hypot(endX-x,endY-y);
            ellipsoid((x+endX)/2,(y+endY)/2,0,radius,length/2+overlap,depth,(endX-x)/length,(endY-y)/length);
        }

        void ellipsoid(double x,double y,double z,double rx,double ry,double rz,double dx,double dy) {
            int north=vertex(x+dx*ry,y+dy*ry,z);
            for (int stack=1;stack<STACKS;stack++) {
                double angle=Math.PI*stack/STACKS, along=ry*Math.cos(angle), ring=Math.sin(angle);
                for (int side=0;side<SIDES;side++) {
                    double theta=2*Math.PI*side/SIDES, cross=rx*ring*Math.cos(theta);
                    vertex(x+dx*along+dy*cross,y+dy*along-dx*cross,z+rz*ring*Math.sin(theta));
                }
            }
            int south=vertex(x-dx*ry,y-dy*ry,z);
            for (int side=0;side<SIDES;side++) {
                int next=(side+1)%SIDES;
                triangle(north,north+1+next,north+1+side);
                for (int band=0;band<STACKS-2;band++) {
                    int upper=north+1+band*SIDES;
                    triangle(upper+side,upper+next,upper+SIDES+side);
                    triangle(upper+next,upper+SIDES+next,upper+SIDES+side);
                }
                triangle(south-SIDES+side,south-SIDES+next,south);
            }
        }

        int vertex(double x,double y,double z) {
            int index=points.size()/3;
            points.add((float)x); points.add((float)y); points.add((float)z);
            return index;
        }

        void triangle(int a,int b,int c) {
            indices.add(a); indices.add(b); indices.add(c);
        }

        SpatialVisualMesh mesh() {
            float[] coordinates=new float[points.size()];
            for (int i=0;i<coordinates.length;i++) coordinates[i]=points.get(i);
            return new SpatialVisualMesh(coordinates,indices.stream().mapToInt(Integer::intValue).toArray());
        }
    }
}
