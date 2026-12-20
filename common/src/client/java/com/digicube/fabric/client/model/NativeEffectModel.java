package com.digicube.fabric.client.model;
import com.digicube.Constants;
import com.digicube.entity.TectonicWave;
import com.digicube.fabric.client.render.NativeEffectState;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.builders.LayerDefinition;

/** Original cuboids and flat pixel sheets, including native scale and visibility curves. */
public final class NativeEffectModel extends EntityModel<NativeEffectState> {
    private final NativeAnimationSet animation;
    private final ModelPart rootPart;
    private final java.util.Map<String,ModelPart> cells=new java.util.HashMap<>();
    private final ModelPart[] spikes=new ModelPart[6];
    /** The mesh's own top part: an effect that follows its caster's body takes the body's root pose there. */
    private ModelPart top;
    public static ModelLayerLocation layer(String name) {return new ModelLayerLocation(Constants.id(name),"main");}
    public static LayerDefinition createLayer(String name) {return NativeModelGeometry.createLayer(Constants.id("models/entity/"+name+".mesh.json"));}
    public NativeEffectModel(ModelPart root,String name) {
        super(NativeModelGeometry.apply(root,Constants.id("models/entity/"+name+".mesh.json")));
        rootPart=root;
        animation=new NativeAnimationSet(root,Constants.id("models/entity/"+name+".animation.json"));
        for(var p:NativeModelGeometry.mesh(Constants.id("models/entity/"+name+".mesh.json")).parts()) {
            ModelPart cell=root;for(String child:p.path())cell=cell.getChild(child);cells.put(p.name(),cell);
            if(p.path().length==1)top=cell;
        }
        if(name.equals("tectonic_fist_fx")) {
            for(var part:NativeModelGeometry.mesh(Constants.id("models/entity/"+name+".mesh.json")).parts()) {
                String n=part.name();
                if(n.startsWith("Spike ") && part.path().length==1)spikes[Integer.parseInt(n.substring(6,8))-1]=root.getChild(n);
            }
        }
    }
    public boolean has(String clip) { return animation.has(clip); }
    /** Whether a sprite with a visibility track is on screen at this point of the clip. */
    public boolean showsSprite(String clip, float tick) { return animation.showsPart(clip, tick); }
    /** Whether the clip loops (a projectile's flight that plays on its age rather than stopping at a hold). */
    public boolean loops(String clip) { return animation.loops(clip); }
    /** The clip's length in ticks. */
    public float length(String clip) { return animation.length(clip); }
    @Override public void setupAnim(NativeEffectState state) {
        super.setupAnim(state);cells.values().forEach(p->p.visible=true);
        animation.hideMembranes();animation.apply(state.clip,state.tick,1);
        if(state.root!=null&&top!=null) {
            // drawn in the frame of its caster's root as the caster is drawn (a flyer's turns, a pounce's pitch)
            top.setPos(state.root[0],state.root[1],state.root[2]);
            top.setRotation(state.root[3],state.root[4],state.root[5]);
        }
        // a flat picture whose front is +x: its own xRot rocks it in its plane, so only the yaw is taken over
        if(!state.faceCamera.isEmpty())cells.forEach((name,cell)->{
            for(String start:state.faceCamera)if(name.startsWith(start))cell.yRot=(float)Math.toRadians(state.cameraYaw-state.yaw-90);
        });
        if(state.aimPitch!=0) {
            double a=Math.toRadians(state.aimPitch), c=Math.cos(a), s=Math.sin(a);
            double y=24-state.aimPivot.y*16/state.scale, z=-state.aimPivot.z*16/state.scale;
            rootPart.y+=(float)(y-y*c+z*s);rootPart.z+=(float)(z-y*s-z*c);
            rootPart.xRot+=(float)a;
        }
        for(String name:state.hidden) { var cell=cells.get(name);if(cell!=null)cell.visible=false; }
        if(state.heights!=null)for(int i=0;i<6;i++) {
            if(state.heights[i]==TectonicWave.INVALID)spikes[i].visible=false;
            else spikes[i].y-=state.heights[i]*16/state.scale;
        }
    }
}
