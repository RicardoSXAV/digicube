package com.digicube.fabric.client.render;

import com.digicube.Constants;
import com.digicube.entity.DigimonEntity;
import com.digicube.entity.WindCombat;
import com.digicube.entity.WindFrame;
import com.digicube.entity.WindVortex;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Open, painted ribbons. The fast wing tips and both wind moves share a translucent submission. */
public final class WindCurrent {
    private static final Identifier TEXTURE = Constants.id("textures/effect/wind.png");
    private static final net.minecraft.client.renderer.rendertype.RenderType WIND =
            net.minecraft.client.renderer.rendertype.RenderTypes.breezeWind(TEXTURE,0,0);
    private static final Vec3 UP = new Vec3(0,1,0);
    private static final double TAU = 2*Math.PI;
    private final PoseStack.Pose pose;
    private final VertexConsumer out;
    private final Vec3 eye, origin, forward;
    private final double age, partial;
    private final WindFrame frame, previous;
    private final DigimonRenderState state;

    static void submit(DigimonRenderState s, PoseStack stack, SubmitNodeCollector collector, CameraRenderState camera) {
        if ((s.wind==null && s.wake==null) || s.isInvisible) return;
        Vec3 eye = camera.pos.subtract(s.x,s.y,s.z);
        collector.submitCustomGeometry(stack,WIND,
                (pose,v) -> new WindCurrent(s,eye,pose,v).paint());
    }

    private WindCurrent(DigimonRenderState s, Vec3 eye, PoseStack.Pose pose, VertexConsumer out) {
        this.state = s;
        this.eye = eye;
        this.pose = pose;
        this.out = out;
        frame = s.wind;
        previous = s.lastWind;
        age = s.ageInTicks;
        partial = s.windPartial;
        origin = new Vec3(s.x,s.y,s.z);
        forward = Vec3.directionFromRotation(s.flightPitch,s.bodyRot);
    }

    private static double unit(double t) { return Math.clamp(t,0,1); }
    private static double fract(double t) { return t-Math.floor(t); }
    private static double life(double t) { return Math.sin(Math.PI*unit(t)); }
    private static Vec3 across(Vec3 axis) {
        return Math.abs(axis.y)>.97 ? new Vec3(1,0,0) : UP.cross(axis).normalize();
    }

    private void vertex(Vec3 point,int color,double u,double v) {
        out.addVertex(pose,(float)point.x,(float)point.y,(float)point.z).setColor(color)
                .setUv((float)((.5+63*u)/64),(float)(v/128)).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(net.minecraft.util.LightCoordsUtil.FULL_BRIGHT).setNormal(pose,0,1,0);
    }

    /** One segment of a strip, keeping its brush coordinates continuous around the bend. */
    private void strip(Vec3 a,Vec3 b,Vec3 wa,Vec3 wb,double start,double end,int brush,double opacity) {
        int alpha = (int)(unit(opacity)*255);
        if (alpha<5) return;
        int tint = (alpha<<24) | 0xffffff;
        int row = brush*16;
        vertex(a.subtract(wa),tint,start,row+.5);
        vertex(b.subtract(wb),tint,end,row+.5);
        vertex(b.add(wb),tint,end,row+15.5);
        vertex(a.add(wa),tint,start,row+15.5);
    }

    private void stroke(Vec3 a,Vec3 b,double half,int brush,double opacity) {
        Vec3 side = b.subtract(a).cross(eye.subtract(a)).normalize().scale(half);
        strip(a,b,side,side,0,1,brush,opacity);
    }

    /** Partial helix. The width follows each corner, so a loop seen edge-on never turns into a flat polygon. */
    private void curl(Vec3 center,Vec3 axis,double r,double top,double rise,double start,double arc,
                      double width,int brush,double opacity,int steps) {
        Vec3 x = across(axis), y = axis.cross(x).normalize();
        Vec3 a = null, old = null;
        for (int i=0; i<=steps; i++) {
            double t = (double)i/steps, angle = start+t*arc;
            Vec3 radial = x.scale(Math.cos(angle)).add(y.scale(Math.sin(angle)));
            Vec3 b = center.add(radial.scale(r+(top-r)*t)).add(axis.scale(rise*t));
            Vec3 direction = y.scale(Math.cos(angle)).subtract(x.scale(Math.sin(angle))).scale(arc*(r+(top-r)*t))
                    .add(axis.scale(rise)).add(radial.scale(top-r));
            Vec3 normal = direction.cross(eye.subtract(b)).normalize().scale(width*(.35+.65*life(t)));
            if (a!=null) {
                if (normal.dot(old)<0) normal = normal.scale(-1);
                strip(a,b,old,normal,(i-1.)/steps,t,brush,opacity);
            }
            a = b;
            old = normal;
        }
    }

    static final int WAKE_TICKS = 11;

    /** A pair of pressure traces shed into the air. Positions are in the world, never tied to the next beat. */
    record Sample(Vec3 center, Vec3 left, Vec3 right, double density) {
        /** Leave the wake just inboard of the outer wing and let it spread as it settles. */
        Vec3 position(int side, double elapsed) {
            double inward = .055+.2*Math.exp(-elapsed*.55);
            return left.lerp(right,side==0 ? inward : 1-inward).add(0,-.64*elapsed/WAKE_TICKS,0);
        }

        double opacity(double elapsed) {
            double t = elapsed/WAKE_TICKS;
            double onset = unit(elapsed/2.5);
            return density*(.04+.94*onset*onset*(3-2*onset))*(1-t*t)*(1-.36*t);
        }

        Sample lerp(Sample other, double t) {
            if (t==1) return other;
            return new Sample(center.lerp(other.center,t),left.lerp(other.left,t),right.lerp(other.right,t),
                    density+(other.density-density)*t);
        }
    }

    record Wake(Sample[] samples, double partial) {}

    /** Integer samples are shared across frames. Only the newest fraction of a tick follows the model. */
    static final class History {
        private final Sample[] ticks = new Sample[WAKE_TICKS+1];
        private Sample last;
        private double time;
        private int count;

        Wake sample(DigimonRenderState s, Vec3[] tips, float strength) {
            double now = s.ageInTicks;
            Vec3 here = new Vec3(s.x,s.y,s.z);
            // Carry a soft highlight down the line with the displaced air. Even the trough stays bright.
            double pressure = .84+.16*Math.cos(now*.74);
            Sample tip = new Sample(here,here.add(tips[0]),here.add(tips[1]),strength*pressure);
            if (last==null || now<time-1 || now-time>2.5 || here.distanceToSqr(last.center)>25) {
                count = 0;
                last = tip;
                time = now;
            } else if (now>time) {
                for (int tick=(int)time+1; tick<=now; tick++) {
                    ticks[tick%ticks.length] = last.lerp(tip,(tick-time)/(now-time));
                    count = Math.min(count+1,ticks.length);
                }
                time = now;
                last = tip;
            }
            // A second view may render an earlier partial of this tick. Do not rewind the ring.
            int start = (int)Math.ceil(now)-1;
            int available = Math.min(WAKE_TICKS,count-((int)time-start));
            if (available<1) return null;
            Sample[] samples = new Sample[available+1];
            samples[0] = tip;
            for (int i=0; i<available; i++) samples[i+1] = ticks[(start-i)%ticks.length];
            return new Wake(samples,now-start);
        }
    }

    private void wake(Wake wake) {
        Sample[] trail = wake.samples();
        for (int side=0; side<2; side++) {
            Vec3 a = null, old = null;
            int oldTint = 0;
            for (int i=0; i<trail.length; i++) {
                Sample sample = trail[i];
                double elapsed = i==0 ? 0 : i-1+wake.partial();
                double t = elapsed/WAKE_TICKS;
                Vec3 b = sample.position(side,elapsed).subtract(origin);
                double alpha = sample.opacity(elapsed);
                int tint = ((int)(unit(alpha)*255)<<24) | 0xffffff;
                if (a!=null && ((oldTint|tint)>>>24)>3) {
                    Vec3 width = b.subtract(a).cross(eye.subtract(a)).normalize();
                    if (old!=null && width.dot(old)<0) width = width.scale(-1);
                    width = width.scale((.055+.095*sample.density)*(1-.62*t)*(.48+.52*unit(elapsed/2.5)));
                    if (old==null) old = width;
                    // The white core of the needle brush, fading from one sample to the next.
                    vertex(a.subtract(old),oldTint,.52,16.5);
                    vertex(b.subtract(width),tint,.43,16.5);
                    vertex(b.add(width),tint,.43,31.5);
                    vertex(a.add(old),oldTint,.52,31.5);
                    old = width;
                } else old = null;
                oldTint = tint;
                a = b;
            }
        }
    }

    private void paint() {
        if (state.wake!=null) wake(state.wake);
        if (frame==null || state.windPorts==null) return;
        var cast = frame.pose().at(state.windPartial);
        if (cast.needle()>0 && cast.needle()<=8) {
            double t = cast.needle(), stretch = unit((t-5)/3);
            for (int i=0; i<2; i++) {
                Vec3 hand = state.windPorts[i];
                Vec3 axis = forward.scale(3.5).add(0,.8,0).subtract(hand).normalize();
                int sign = i==0 ? -1 : 1;
                for (int j=0; j<3; j++) {
                    double r = (.25+.13*j)*(.65+.35*unit(t/4))*(1-.78*stretch);
                    curl(hand.subtract(axis.scale(.12+.21*j+.34*stretch)),axis,r,r*.60,.23+.80*stretch,
                            sign*(age*.86+j*2.06),sign*5.14,.136,0,unit((t-j*.55)/2.6),10);
                }
                stroke(hand.subtract(axis.scale(.68*stretch)),hand.add(axis.scale(.31*stretch)),.13,2,stretch);
            }
        }
        for (int i=0; i<frame.needles().size(); i++) needle(i);
        double call = cast.draw()>=0 ? cast.draw() : cast.quick() ? cast.release()+1 : -1;
        if (call>=1 && call<10) {
            double t = (call-1)/9;
            Vec3 mouth = state.windPorts[2].add(forward.scale(.2+1.4*t));
            for (int i=0; i<3; i++) {
                double r = .22+1.62*t+.025*i;
                curl(mouth,forward,r,r+.09,.13,age*.24+i*TAU/3,1.94,.185,1,life(t),7);
            }
        }
        if (cast.draw()>0) gather(cast.draw());
        if (!frame.path().empty()) path();
    }

    private void needle(int i) {
        var n = frame.needles().get(i);
        var prior = previous!=null && i<previous.needles().size() ? previous.needles().get(i) : n;
        Vec3 end = prior.to().lerp(n.to(),partial).subtract(origin);
        Vec3 start = n.from().subtract(origin);
        Vec3 axis = end.subtract(start).normalize();
        double age = n.age()+partial;
        double alpha = n.impact()==0 ? 1 : unit(1-age/3);
        if (axis.lengthSqr()>.5 && alpha>0) {
            stroke(end.subtract(axis.scale(1.34)),end.add(axis.scale(.15)),.181,2,alpha);
            double length = Math.min(3.15,end.distanceTo(start));
            stroke(end.subtract(axis.scale(length)),end,.086,1,.78*alpha);
            curl(end.subtract(axis.scale(1.84)),axis,.22,.025,1.86,this.age*1.4,(i==0 ? 1 : -1)*TAU*2.1,.097,0,alpha,18);
            for (int k=0; k<3; k++) {
                Vec3 offset = across(axis).scale((k-1)*.17).add(0,(k%2-.5)*.19,0);
                stroke(end.subtract(axis.scale(length)).add(offset),end.subtract(axis.scale(.48)).add(offset.scale(.4)),.035,1,.64*alpha);
            }
        }
        if (n.impact()==0) return;
        double t = unit(age/5);
        if (n.impact()==1) {
            for (int k=0; k<3; k++) {
                Vec3 side = across(axis);
                Vec3 up = axis.cross(side);
                double angle = Math.toRadians(n.bank()+(i==0 ? 1 : -1)*(27+10*k));
                Vec3 slash = side.scale(Math.cos(angle)).add(up.scale(Math.sin(angle))).add(axis.scale(.23)).normalize();
                Vec3 mid = end.add(0,(k-1)*.22-.07,0).add(slash.scale(t-.58));
                stroke(mid.subtract(slash.scale(.54+.42*t)),mid.add(slash.scale(.52+.51*t)),.14,3,life(t));
            }
            curl(end,UP,.18+.65*t,.63+.48*t,.48,age,3.9,.135,3,life(t)*.84,9);
        } else if (n.impact()==4) {
            for (int k=0; k<4; k++)
                curl(end.add(0,.09,0),UP,.25+1.23*t,.52+1.13*t,.06,age*.36+k*1.57,1.45,.13,0,life(t),5);
        } else curl(end,forward,.12+.39*t,.46+.36*t,.27,age,4.5,.088,1,.67*life(t),9);
    }

    private void gather(double t) {
        // Two hissing fronts come in from the folded wrists and run down opposite sides of the spine.
        for (int i=0; i<2; i++) for (int k=0; k<3; k++) {
            double time = t-1.3*k;
            if (time<=0) continue;
            double u = fract(time/7.4);
            Vec3 a = null;
            for (int j=0; j<=7; j++) {
                double distance = Math.max(0,u-j*.039);
                Vec3 b;
                if (distance<.32) {
                    b = state.windPorts[i].lerp(state.windJoint(0),distance/.32);
                } else {
                    double index = (distance-.32)*12/.68;
                    int link = Math.min(11,(int)index);
                    b = state.windJoint(link).lerp(state.windJoint(link+1),index-link);
                }
                double angle = age*.44-distance*9.4+i*Math.PI+k*.32;
                double r = (.22+.39*life(distance))*(1-.38*distance);
                b = b.add(across(forward).scale(Math.cos(angle)*r)).add(0,Math.sin(angle)*r,0);
                if (a!=null) stroke(b,a,.082*(1-j*.077),1,life(u)*(k==0 ? .94 : .67));
                a = b;
            }
        }
    }

    private void path() {
        var path = frame.path();
        double head = frame.distance();
        if (head>=0 && previous!=null && previous.distance()>=0)
            head = previous.distance()+(head-previous.distance())*partial;
        double start = Math.max(0,head);
        double end = path.length();
        if (frame.pose().draw()>=0 && path.knots().size()>1)
            end -= (1-partial)*path.knots().getLast().distanceTo(path.knots().get(path.knots().size()-2));
        double warning = frame.pose().release()<0 ? 0 : unit((frame.pose().release()+partial)/WindCombat.WARNING);
        double flare = head<0 ? warning : 1;
        double growth = frame.pose().quick() ? 0 : WindVortex.maturity(path.length());
        // A whole brush spans a travelling ribbon. Anchor the repeat to distance, so it cannot
        // change phase when the last segment grows or the funnel eats the beginning of the line.
        for (int i=0; i<3 && end>start; i++) {
            boolean core = i==2;
            double repeat = core ? 3.6 : 2.84;
            double offset = repeat*fract(age*(core ? .041 : .057)+i*.43);
            double width = (core ? .086 : .143)*(1+.34*flare+.24*growth);
            Vec3 a = null, side = null;
            double u = 0;
            for (double base=offset+repeat*Math.floor((start-offset)/repeat); base<end; base+=repeat) {
                double lo = Math.max(start,base), hi = Math.min(end,base+repeat);
                int steps = Math.max(1,(int)Math.ceil((hi-lo)/.28));
                for (int j=0; j<=steps; j++) {
                    double d = lo+(hi-lo)*j/steps;
                    double v = unit((d-base)/repeat);
                    if (j==0 && a!=null) { u = 0; continue; }
                    Vec3 axis = path.at(d+.57).subtract(path.at(d-.57)).normalize();
                    Vec3 x = across(axis), y = axis.cross(x);
                    double phase = age*(.29+i*.03)-d*1.31+i*2.094;
                    double radius = core ? .03 : .15+.047*Math.sin(phase*.6)+.10*flare+.074*growth;
                    Vec3 b = path.at(d).subtract(origin).add(x.scale(radius*Math.cos(phase))).add(y.scale(radius*Math.sin(phase)));
                    Vec3 normal = axis.cross(eye.subtract(b)).normalize().scale(width);
                    if (a!=null) {
                        if (normal.dot(side)<0) normal = normal.scale(-1);
                        double alpha = (.70+.26*flare)*unit((d+.12)/(1.05+.68*growth));
                        strip(a,b,side,normal,u,v,core ? 5 : 7,core ? alpha*.63 : alpha);
                    }
                    side = normal;
                    a = b;
                    u = v;
                }
            }
        }
        if (frame.pose().draw()>=0) {
            // The rider predicts motion locally. Join the last received world knot to the
            // interpolated plume until release, without shifting any of the earlier knots.
            Vec3 plume = state.windPorts[3];
            Vec3 delta = path.at(end).subtract(origin).subtract(plume);
            double gap = delta.length();
            if (gap>.06 && gap<9) {
                stroke(plume,plume.add(delta),.1,1,.78);
                curl(plume,delta.normalize(),.06,.18,gap,age*.31,gap*1.94,.105,0,.86,7);
            }
        }
        if (head<0) {
            if (end>.01) {
                // Leading eye and bright ticks carry the travel direction down the actual flight line.
                for (int i=0; i<10; i++) {
                    double d = end*fract(age*.029+i*.1);
                    Vec3 mark = path.at(d).subtract(origin);
                    Vec3 along = path.tangent(d);
                    Vec3 normal = across(along).scale(.29+.07*flare);
                    Vec3 point = mark.add(along.scale(.47));
                    stroke(mark.add(normal),point,.095,7,.47+.44*flare);
                    stroke(mark.subtract(normal),point,.095,7,.47+.44*flare);
                }
                double r = .41+flare*.48+.25*growth;
                curl(path.at(0).subtract(origin),UP,r,r+.06,.29,age*.58,5.35,.158,0,.47+flare*.50,12);
            }
        } else {
            double fade = unit(1-(head-path.length())/(WindVortex.DISSOLVE*.10));
            Vec3 travel = path.at(Math.min(head,path.length())+1.2).subtract(path.at(Math.min(head,path.length())-1.2)).normalize();
            if (fade>0) funnel(path.at(head).subtract(origin),travel,fade);
        }
        if (state.windWater!=null) {
            Vec3 at = state.windWater.subtract(origin);
            for (int i=0; i<2; i++) {
                double t = fract(age/7+i*.5);
                curl(at,UP,.22+t,.25+t,0,age*.15,5.7,.061,1,life(t)*.82,15);
            }
        }
    }

    /** The foot stays on the flown line. A leaning shoulder, a luminous twisted core and split
     * outer sails describe different pressure bands, leaving windows through the funnel. */
    private void funnel(Vec3 center,Vec3 travel,double fade) {
        boolean tap = frame.pose().quick();
        double length = frame.path().length();
        int sign = frame.pose().turn();
        double formed = unit((frame.pose().release()+partial-(tap ? 4 : WindCombat.WARNING)+1)/(tap ? 3 : 5));
        double burst = 1-fade;
        double height = WindVortex.height(tap,length)*(.44+.56*formed)*(.74+.26*fade);
        double crown = WindVortex.radius(tap,length)*(.51+.49*formed)*(1+.41*burst);
        double base = tap ? 1.12 : 1.46;
        Vec3 axis = UP.add(travel.scale(-.13)).add(.056*Math.cos(age*.29),0,.056*Math.sin(age*.29)).normalize();
        Vec3 foot = center.subtract(axis.scale(base)).add(0,burst*height*.12,0);

        // The eye curls up from a hard white hook. Faster threads wrap around the open throat.
        for (int i=0; i<3; i++) {
            double angle = i*2.094 - sign*age*(.53+.056*i);
            curl(foot,axis,.13*crown,(.27+.04*i)*crown,height*(.78+.06*i),angle,
                    -sign*(8.2+i*.64),crown*(i==0 ? .115 : .084),i==0 ? 4 : 7,fade*(.88-.13*i),25);
        }
        for (int j=0; j<14; j++) {
            double t = (j+.38)/14;
            int layer = j%3;
            double spin = age*(.305+.061*layer);
            double angle = -sign*(spin+2.4*j+.125*Math.sin(age*.21+j));
            double r = (.123+.29*t+.57*t*t+.025*Math.sin(angle*.91))*crown;
            double arc = -sign*(3.96+.68*Math.sin(2.37*j));
            Vec3 root = foot.add(axis.scale(height*(t-.054)));
            double width = height*(.041+.043*t);
            curl(root,axis,r*.84,r+crown*(.101+.04*burst),height*(.148+.081*t),
                    angle,arc,width,layer==1 ? 0 : 6,fade*(layer==2 ? .73 : .94),13);
            if (layer==0 || j==13) {
                curl(root.add(axis.scale(.03*height)),axis,r*.89,r*1.19,height*.135,angle+.28,
                        arc*.86,width*.42,7,.93*fade,11);
                curl(root,axis,r*.76,r*1.12,.208*height,angle+3.3,arc*.89,width*.53,1,.68*fade,11);
            }
        }
        // Ragged lip at the crown and an outward pressure ring where the moving front expires.
        for (int k=0; k<4; k++) {
            double start = k*TAU/4 - sign*age*.31;
            curl(foot.add(axis.scale(.92*height)),axis,crown*.76,crown*(1.07+burst*.26),
                    height*(.11+.05*Math.cos(k*4+age*.38)),start,-sign*1.79,.055*height,7,fade*.9,8);
            if (burst>0) curl(center,UP,crown*(.4+.96*burst),crown*(.74+1.06*burst),.2+.48*burst,
                    start,sign*1.43,crown*.132,0,life(burst),7);
        }
        // Loose fragments start far from the centre, tighten into the spiral and shed tangentially.
        for (int j=0; j<(tap ? 23 : 49); j++) {
            double t = fract(age*(.037+.004*(j%4))+j*.618);
            double angle = -sign*(age*.47+j*2.4);
            double r = .148+1.04*Math.pow(1-t,6)+1.13*t*t;
            Vec3 radial = new Vec3(Math.cos(angle),0,-Math.sin(angle));
            Vec3 at = foot.add(axis.scale(height*t)).add(radial.scale(r*crown));
            Vec3 along = UP.cross(radial).scale(-sign).add(axis.scale(.39)).add(radial.scale(t*t-.25));
            stroke(at,at.add(along.scale((.1+.119*(j%3))*crown)),.024+.021*(j%3),j%4==1 ? 6 : 4,fade*life(t));
        }
    }

    /** Sample one surface per update, even when a long current covers several chunks. */
    static Vec3 surface(DigimonEntity body,WindFrame f) {
        if (f==null || f.path().empty()) return null;
        Vec3 point = f.distance()>=0 ? f.path().at(f.distance()) : f.path().knots().getLast();
        var hit = body.level().clip(new ClipContext(point,point.add(0,-2.35,0),
                ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,body));
        return hit.getType()==HitResult.Type.MISS ? null : hit.getLocation().add(0,.035,0);
    }

    private static boolean water(DigimonEntity body,Vec3 surface) {
        return body.level().getFluidState(BlockPos.containing(surface.add(0,-.07,0))).is(net.minecraft.tags.FluidTags.WATER);
    }

    public static Vec3 ripple(DigimonEntity body,WindFrame f) {
        Vec3 at = surface(body,f);
        return at!=null && water(body,at) ? at : null;
    }

    public static void particles(DigimonEntity body,WindFrame f) {
        if (f==null) return;
        for (var n : f.needles()) if (n.impact()==4 && n.age()==0) debris(body,n.to(),9);
        Vec3 at = surface(body,f);
        if (at!=null) {
            debris(body,at,f.distance()>=0 ? 3 : 1);
            if (f.distance()<0 || f.distance()>f.path().length() || f.pose().quick()) return;
            var level = body.level();
            var block = level.getBlockState(BlockPos.containing(at.add(0,-.07,0)));
            boolean wet = water(body,at);
            if (!wet && block.isAir()) return;
            for (int i=0; i<4; i++) {
                double angle = body.tickCount*.79+i*1.57;
                double r = 1.15+.36*Math.sin(angle*2);
                double x = Math.cos(angle), z = Math.sin(angle), turn = f.pose().turn()*.34;
                level.addParticle(wet ? ParticleTypes.SPLASH : new BlockParticleOption(ParticleTypes.BLOCK,block),
                        at.x+r*x,at.y+.07,at.z+r*z,-.36*x-turn*z,.49+.11*i,-.36*z+turn*x);
            }
        }
    }

    private static void debris(DigimonEntity body,Vec3 at,int amount) {
        var level = body.level();
        var state = level.getBlockState(BlockPos.containing(at.add(0,-.07,0)));
        boolean wet = water(body,at);
        if (!wet && state.isAir()) return;
        for (int i=0; i<amount; i++) {
            double a = body.tickCount*2.4+TAU*i/amount, x = Math.cos(a), z = Math.sin(a);
            double side = amount==9 ? .23 : -.078;
            level.addParticle(wet ? ParticleTypes.SPLASH : new BlockParticleOption(ParticleTypes.BLOCK,state),
                    at.x+x*.44,at.y+.05,at.z+z*.44,x*side-z*.065,.11,z*side+x*.065);
        }
    }
}
