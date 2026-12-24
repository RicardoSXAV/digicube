package com.digicube.fabric.client.model;

import com.digicube.Constants;
import com.digicube.digimon.AttackCharges;
import com.digicube.digimon.CombatMark;
import com.digicube.digimon.DigimonSpeciesBootstrap;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.entity.FledglingContacts;
import com.digicube.entity.FledglingFrame;
import com.digicube.entity.ai.FlightPhase;
import com.digicube.fabric.client.render.DigimonRenderState;
import com.digicube.fabric.client.render.SpectralRibbons;
import com.digicube.fabric.client.render.TectonicWaveRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;
import java.util.Locale;

import static com.digicube.digimon.DigimonSpeciesBootstrap.PIYORIN_ATTACK;
import static com.digicube.digimon.DigimonSpeciesBootstrap.SPIRAL_TWISTER;

/** Exercise the final native model including the locomotion underneath each live cast. */
public final class NativeFledglingRegressionTest {
    private static final String FIRE="spiral_twister", RIGHT="piyorin_attack", LEFT=RIGHT+"_mirrored";
    private record Marker(String bone,float x,float y,float z) {}
    private static final Marker[] POINTS={
            new Marker("wing_right_claws",-8.43433F,3.66459F,0),new Marker("wing_left_claws",8.43433F,3.66459F,0),
            new Marker("head",0,-6,0),new Marker("bill",.15F,0,-14.5F),new Marker("jaw",0,3,-8.1F),
            new Marker("scroll",0,-2,-5),new Marker("tail",0,-9,9),
            new Marker("left_foot",0,5.7F,0),new Marker("right_foot",0,5.7F,0)};
    private record Sample(Vec3 point,Quaternionf orientation) {}
    private static final class Maximum {
        double value;
        String worst="";
        void see(double v,String scenario, float t, int marker) {
            if (!Double.isFinite(v)) throw new AssertionError(scenario);
            if (v>value) { value=v; worst=scenario+" "+POINTS[marker].bone+"@"+t; }
        }
        @Override public String toString() { return String.format(Locale.ROOT,"%.6f (%s)",value,worst); }
    }
    private final Maximum delta=new Maximum(),turn=new Maximum(),change=new Maximum(),error=new Maximum(),
            foot=new Maximum(),seam=new Maximum(),seamTurn=new Maximum(),slide=new Maximum();
    private final Maximum inherent=new Maximum(),residual=new Maximum();
    private int frames, transitions;
    private final ModelPart root;
    private final NativeGroundModel model;
    private final String[][] paths=new String[POINTS.length][];

    private NativeFledglingRegressionTest() {
        var definition=NativeGroundModel.definitions().get(Constants.id("piyomon"));
        root=definition.createLayer().bakeRoot();
        model=new NativeGroundModel(root,definition);
        for (var p: NativeModelGeometry.mesh(definition.geometry()).parts())
            for (int i=0;i<POINTS.length;i++) if (p.name().equals(POINTS[i].bone)) paths[i]=p.path();
    }

    private Sample position(int index) {
        var stack=new PoseStack();
        TectonicWaveRenderer.applyWorldTransform(stack,0,.375F);
        stack.translate(0,EntityModel.MODEL_Y_OFFSET,0);
        var part=root;
        part.translateAndRotate(stack);
        for (var name:paths[index]) {
            part=part.getChild(name);
            part.translateAndRotate(stack);
        }
        var m=stack.last().pose();
        var marker=POINTS[index];
        var v=m.transformPosition(marker.x/16,marker.y/16,marker.z/16,new Vector3f());
        return new Sample(new Vec3(v.x,v.y,v.z),m.getUnnormalizedRotation(new Quaternionf()).normalize());
    }

    private static FledglingFrame cast(String name,int start,int stop) {
        return new FledglingFrame(start,name,stop,.17F,List.of(),null,List.of());
    }

    private void transition(int gait,int phase,String name,int stop,int handoff,String second) {
        var state=new DigimonRenderState();
        state.modelScale=.375F;
        state.species=Constants.id("piyomon");
        state.flightPhase=gait==3 ? FlightPhase.FLYING : FlightPhase.GROUNDED;
        state.groundAnimationAmount=gait==1 ? .74F : gait==2 ? 1 : 0;
        state.groundRunAmount=gait==2 ? 1 : 0;
        state.flightCruise=.86F;
        state.flightPower=.7F;
        state.quickLanding=true;
        var first=cast(name,0,stop);
        var next=second==null ? null : cast(second,handoff,-1);
        String label=gait+"."+phase+" "+name+" cut="+stop+" to "+second+"@"+handoff;
        Sample[] last=null;
        Vec3[] velocity=new Vec3[POINTS.length];
        Vec3[] free=new Vec3[POINTS.length],freeVelocity=new Vec3[POINTS.length];
        int end=next!=null ? handoff+(second.equals(FIRE)?36:21) : stop>=0 ? stop+8 : name.equals(FIRE) ? 37 : 22;
        transitions++;
        for (int frame=-8;frame<=end*8;frame++) {
            float t=frame/8F;
            state.ageInTicks=38+phase+t;
            state.fledglingTime=t;
            state.wingClock=21+phase+t;
            state.flightPhaseTime=32+t;
            state.groundAnimationPhase=(t+phase+12)*(gait==2 ? 2 : 1);
            state.fledgling=t>=handoff && next!=null ? next : first;
            state.lastFledgling=state.fledgling==next ? first : null;
            state.yRot=(float)(24*Math.sin(.17*t));
            model.setupAnim(state);
            frames++;
            boolean joint=Math.abs(t)<.26 || stop>=0 && Math.abs(t-stop)<.26 || next!=null && Math.abs(t-handoff)<.26;
            double[] currentJump=new double[POINTS.length];
            Sample[] now=new Sample[POINTS.length];
            for (int i=0;i<POINTS.length;i++) {
                now[i]=position(i);
                if (last==null) continue;
                Vec3 step=now[i].point.subtract(last[i].point);
                double angle=Math.toDegrees(2*Math.acos(Math.min(1,Math.abs(now[i].orientation.dot(last[i].orientation)))));
                delta.see(step.length(),label,t,i);
                turn.see(angle,label,t,i);
                if (i>=7) foot.see(step.length(),label,t,i);
                if (velocity[i]!=null) {
                    double jump=step.subtract(velocity[i]).length();
                    currentJump[i]=jump;
                    change.see(jump,label,t,i);
                    if (joint) {
                        seam.see(jump,label,t,i);
                        seamTurn.see(angle,label,t,i);
                    }
                }
                velocity[i]=step;
            }
            // Subtract the unmodified wingbeat at the same phase. A rapid downstroke is not a splice.
            if (gait==3) {
                var active=state.fledgling;
                state.fledgling=null;
                model.setupAnim(state);
                state.fledgling=active;
                for (int i=0;i<POINTS.length;i++) {
                    Vec3 sample=position(i).point;
                    if (free[i]!=null) {
                        Vec3 diff=sample.subtract(free[i]);
                        if (freeVelocity[i]!=null && joint) {
                            double baseline=diff.subtract(freeVelocity[i]).length();
                            inherent.see(baseline,label,t,i);
                            if (last!=null) residual.see(Math.max(0,currentJump[i]-baseline),label,t,i);
                        }
                        freeVelocity[i]=diff;
                    }
                    free[i]=sample;
                }
            } else if (joint) {
                for (int i=0;i<POINTS.length;i++) residual.see(currentJump[i],label,t,i);
            }
            last=now;
            var layer=FledglingPose.layer(state.fledgling,t,gait==3);
            float age=layer.tick();
            boolean fire=layer.name().equals(FIRE);
            if (layer.weight()>.99999F && (fire ? age>=9 && age<=22 : age>=5 && age<=9)) {
                int marker=fire ? 3 : layer.name().equals(LEFT) ? 1 : 0;
                Vec3 tip=fire ? now[3].point.lerp(now[4].point,.4) : now[marker].point;
                error.see(tip.distanceTo(FledglingContacts.local(layer.name(),age)),label,t,marker);
            }
            if (gait==0 && t>=0 && stop<0 && second==null && (fire ? t<=3 || t>=28 : t<=2 || t>=14.25)) {
                for (int i=7;i<=8;i++) slide.see(velocity[i].length(),label,t,i);
            }
        }
    }

    private static void paint() {
        var p=new FledglingFrame.Point(Vec3.ZERO);
        var direction=new FledglingFrame.Point(new Vec3(0,0,1));
        var shot=new FledglingFrame.Shot(9,p,direction,6,null,14);
        var f=new FledglingFrame(0,FIRE,-1,0,List.of(),shot,List.of());
        double last=0;
        for (int i=0;i<=8*13;i++) {
            double t=i/8., head=SpectralRibbons.front(shot,t);
            if (head<last || head>shot.length() || head-last>.112 || i==0 && head!=0
                    || t>=5.5 && Math.abs(head-shot.head(t+2.65))>.053)
                throw new AssertionError("Flame front lost release or contact at "+t);
            last=head;
        }
        int[] count={0};
        for (Vec3 eye:List.of(new Vec3(0,0,9),new Vec3(4,0,2),new Vec3(-2,3,1))) {
            var brush=new SpectralRibbons(eye,(a,b,x,y,row,u,v,alpha)->{
                if (!Double.isFinite(x.length()+y.length()) || alpha<0 || alpha>1 || u<0 || v>1.0001
                        || (a.z<-.0001 || b.z>6.0001) && row==0) throw new AssertionError("Invalid brush "+a+" "+b);
                count[0]++;
            });
            for (int i=0;i<=8*36;i++) brush.draw(f,i/8.,null);
        }
        if (count[0]<50000) throw new AssertionError("The helix disappeared");
    }

    private void run() {
        for (int gait=0;gait<4;gait++) for (int phase=0;phase<(gait==3 ? 7 : 3);phase++) {
            for (String name:List.of(FIRE,RIGHT,LEFT)) {
                transition(gait,phase,name,-1,-1,null);
                for (int t:name.equals(FIRE) ? new int[]{2,7,10,19,26} : new int[]{2,5,7,10})
                    transition(gait,phase,name,t,-1,null);
            }
            for (int t:new int[]{12,14,16,19,24}) transition(gait,phase,RIGHT,-1,t,LEFT);
            transition(gait,phase,LEFT,-1,12,RIGHT);
            transition(gait,phase,FIRE,-1,34,LEFT);
            transition(gait,phase,RIGHT,-1,12,FIRE);
        }
        Constants.LOG.info("Fledgling {} transitions {} samples. Step {} turn {} acceleration {} feet {} plant {} seam {} seamTurn {} contacts {}",
                transitions,frames,delta,turn,change,foot,slide,seam,seamTurn,error);
        Constants.LOG.info("Wingbeat control {} maximum excess {}",inherent,residual);
        if (delta.value>.17 || turn.value>22 || change.value>.05 || foot.value>.08 || slide.value>.001
                || seam.value>.033 || residual.value>.016 || seamTurn.value>15 || error.value>.003)
            throw new AssertionError("Fledgling transition or contact drift");
    }

    public static void main(String[] args) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        DigimonSpeciesBootstrap.registerBuiltIn();
        if (CombatMark.of(SPIRAL_TWISTER)!=CombatMark.BURN || CombatMark.of(PIYORIN_ATTACK)!=null
                || AttackCharges.of(PIYORIN_ATTACK)!=2 || AttackCharges.of(SPIRAL_TWISTER)!=1
                || DigimonSpeciesRegistry.getOrThrow(Constants.id("piyomon")).attacks().size()!=2)
            throw new AssertionError("Analyzer mark or charges");
        new NativeFledglingRegressionTest().run();
        paint();
    }
}
