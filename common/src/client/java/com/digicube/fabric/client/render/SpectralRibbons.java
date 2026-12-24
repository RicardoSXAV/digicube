package com.digicube.fabric.client.render;

import com.digicube.entity.FledglingFrame;
import com.digicube.entity.FledglingFrame.Shot;
import net.minecraft.world.phys.Vec3;

/** Geometry in level coordinates. UVs follow the moving flame fronts and the actual arc of the wrist. */
public final class SpectralRibbons {
    @FunctionalInterface
    public interface Brush {
        void strip(Vec3 a, Vec3 b, Vec3 left, Vec3 right, int row, double u, double v, double alpha);
    }

    private static final double TAU=2*Math.PI;
    private static final Vec3 UP=new Vec3(0,1,0);
    private final Brush brush;
    private final Vec3 eye;

    public SpectralRibbons(Vec3 eye, Brush brush) {
        this.eye=eye;
        this.brush=brush;
    }

    private static double unit(double x) { return Math.clamp(x,0,1); }
    private static double ease(double x) { x=unit(x); return x*x*(3-2*x); }
    private static Vec3 side(Vec3 axis) {
        return Math.abs(axis.y)>.98 ? new Vec3(1,0,0) : UP.cross(axis).normalize();
    }
    private static Vec3 radial(Vec3 x, Vec3 y, double angle) {
        return x.scale(Math.cos(angle)).add(y.scale(Math.sin(angle)));
    }

    public void draw(FledglingFrame frame, double clock, Vec3 beak) {
        double t=clock-frame.start();
        if (frame.clip().equals("spiral_twister") && beak!=null && t>=3 && t<11 && (frame.stop()<0 || t<frame.stop())) {
            double light=ease((t-3)/6)*ease((11-t)/2);
            Vec3 gaze=eye.subtract(beak).normalize(), x=side(gaze), y=gaze.cross(x);
            for (int i=0;i<6;i++) {
                double u=(t*.24+i*.37)%1;
                Vec3 lane=radial(x,y,i*TAU/6+t*.23);
                spark(beak.add(lane.scale(.04+.26*(1-u))),.027*light,light*Math.sin(Math.PI*u),true);
            }
            stroke(beak,x,.07+.105*light,.085,4,light);
            stroke(beak,y,.05+.075*light,.055,4,light);
        }
        var shot=frame.shot();
        if (shot!=null && shot.live(clock-shot.time())) flame(shot,clock-shot.time(),beak);
        if (!frame.wing().isEmpty()) slash(frame,t);
        for (var impact:frame.impacts()) {
            double age=clock-impact.time();
            if (impact.flame() && shot!=null) age+=lead(clock-shot.time());
            burst(impact,age);
        }
    }

    // The bill follows the interpolated body. Hurt flashes and block contacts arrive on the
    // simulation clock. Let the front close that gap over the first few blocks without
    // starting the stream before the bill opens or shortening the emission at the source.
    private static double lead(double age) { return 2.55*ease(age/5.5); }

    public static double front(Shot shot,double age) { return shot.head(age+lead(age)); }

    private void flame(Shot shot, double age, Vec3 beak) {
        double head=front(shot,age), tail=shot.tail(age), span=head-tail;
        if (span<.002) return;
        Vec3 axis=shot.direction().vec().normalize(), x=side(axis), y=axis.cross(x);
        Vec3 offset=beak==null || tail>0 ? Vec3.ZERO : beak.subtract(shot.mouth().vec()).scale(ease((shot.emission()-age)/1.8));
        double fade=ease(span/.78);
        // One widening helix, 3.55 turns at full reach. A second, softer brush sits under the yellow spine.
        Vec3 last=null, normal=null;
        double lastWidth=0, prevU=0;
        int steps=Math.max(3,(int)Math.ceil(span*19));
        for (int i=0;i<=steps;i++) {
            double d=tail+span*i/steps;
            double a=TAU*(.694*d-.017*d*d)-age*.41+.12*Math.sin(4*d-age*.56);
            double radius=Shot.radius(d)*ease(d/.52);
            double wave=Math.sin(7*d-age*.78)+.6*Math.sin(13*d-age*1.12);
            double edge=ease((d-tail)/.45)*ease((head-d)/.28);
            double width=(.095+.13*radius)*(1+.13*wave)*(.26+.74*Math.sqrt(edge));
            Vec3 ray=radial(x,y,a);
            Vec3 center=shot.at(d).add(offset.scale(1-ease(d/1.1)));
            Vec3 p=center.add(ray.scale(radius*(.83+.039*wave)));
            Vec3 tangent=axis.add(radial(x,y,a+Math.PI*.5).scale(radius*(3.7-.18*d))).add(ray.scale(.11));
            Vec3 across=tangent.cross(eye.subtract(p)).normalize();
            if (normal!=null && normal.dot(across)<0) across=across.scale(-1);
            double u=d*.88-age*.175;
            if (last!=null) {
                double v0=prevU-Math.floor(prevU), v1=v0+u-prevU;
                // A repeated brush wraps between two vertices only at its painted seam.
                if (v1>1) {
                    double share=(1-v0)/(v1-v0);
                    Vec3 mid=last.lerp(p,share), n=normal.lerp(across,share).normalize();
                    double half=lastWidth+(width-lastWidth)*share;
                    ribbon(last,mid,normal.scale(lastWidth),n.scale(half),v0,1,fade);
                    ribbon(mid,p,n.scale(half),across.scale(width),0,v1-1,fade);
                } else ribbon(last,p,normal.scale(lastWidth),across.scale(width),v0,v1,fade);
            }
            if (i%6==3 && d>.22) {
                Vec3 flame=ray.scale(.5).add(axis.scale(-1)).add(radial(x,y,a+Math.PI*.5).scale(-.6)).normalize();
                double lick=.7+.3*Math.sin(i*1.72+age*.41);
                stroke(p.add(flame.scale(width*.92)),flame,width*(1.7+.42*wave)*lick,width*.68,3,.91*fade*edge);
            }
            last=p;
            normal=across;
            lastWidth=width;
            prevU=u;
        }
        for (int i=0;i<16;i++) {
            double u=(i*.618+age*.105)%1, d=(i*.763+age*.047)%1*6;
            if (d>head || d<tail) continue;
            Vec3 ray=radial(x,y,TAU*(.694*d-.017*d*d)-age*.41+.77*u);
            spark(shot.at(d).add(ray.scale(Shot.radius(d)*(.84+.5*u))),.041*(1-.62*u),fade*Math.sin(Math.PI*u),true);
        }
    }

    private void ribbon(Vec3 a, Vec3 b, Vec3 wa, Vec3 wb, double u, double v, double alpha) {
        // Put the halo behind its filament. Coincident translucent faces can occlude the hot center.
        Vec3 glowA=a.add(a.subtract(eye).normalize().scale(.014));
        Vec3 glowB=b.add(b.subtract(eye).normalize().scale(.014));
        brush.strip(glowA,glowB,wa.scale(1.46),wb.scale(1.46),1,u,v,alpha*.31);
        brush.strip(a,b,wa,wb,0,u,v,alpha);
    }

    private void slash(FledglingFrame frame,double age) {
        double t=age-FledglingFrame.SWEEP;
        if (t<0 || t>8.6) return;
        var points=frame.wing();
        for (int layer=0;layer<3;layer++) {
            Vec3 prev=null, old=null;
            for (int i=0;i<points.size() && i/8.<=t+.125;i++) {
                Vec3 p=points.get(i).vec();
                double life=unit((t-i/8.)/4.45);
                Vec3 next=points.get(Math.min(points.size()-1,i+1)).vec();
                Vec3 along=next.subtract(points.get(Math.max(i-1,0)).vec());
                Vec3 side=along.cross(eye.subtract(p)).normalize();
                if (old!=null && old.dot(side)<0) side=side.scale(-1);
                Vec3 here=p.add(side.scale(layer==0 ? 0 : layer==1 ? .098 : -.143));
                if (i>0 && life<1) {
                    double u=(i-1)/32., v=i/32.;
                    double w=(layer==0 ? .158 : .056)*(.27+.73*Math.sin(Math.PI*v))*(1-.48*life);
                    double alpha=(layer==0 ? .94 : .64)*ease((1-life)*1.28)*ease((t-u*4)*4)*ease(v*5)*ease((1-u)*5);
                    brush.strip(prev,here,old.scale(w),side.scale(w),layer==0 ? 5 : 7,u,v,alpha);
                }
                prev=here;
                old=side;
            }
        }
    }

    private void burst(FledglingFrame.Impact hit,double age) {
        double t=age/(hit.flame() ? 8.5 : 4.75);
        if (t<0 || t>=1) return;
        Vec3 n=hit.normal().vec().normalize(), x=side(n), y=n.cross(x);
        double size=hit.flame() ? .62 : .31;
        double fade=ease(1-t), spread=size*(1-Math.pow(1-t,3));
        Vec3 at=hit.at().vec().add(n.scale(.034+.14*t));
        if (hit.flame()) {
            Vec3 last=null, old=null;
            for (int i=0;i<=20;i++) {
                double v=i/20., angle=TAU*(v*.89+t*.26);
                Vec3 ray=radial(x,y,angle);
                Vec3 p=at.add(ray.scale(spread*(.51+.06*Math.cos(3*angle)))).add(n.scale(.09*Math.sin(angle*2+t)));
                Vec3 side=ray.scale((.11+.035*Math.sin(3*angle))*(1-t));
                if (i>0) brush.strip(last,p,old,side,3,v-.05,v,.95*fade);
                old=side;
                last=p;
            }
        }
        int count=hit.flame() ? 10 : 7;
        for (int i=0;i<count;i++) {
            Vec3 ray=radial(x,y,i*TAU/count+.15*Math.sin(i*43)).add(n.scale(.22+.15*Math.cos(i*5))).normalize();
            Vec3 p=at.add(ray.scale(spread*(.68+.23*Math.sin(i*11))));
            stroke(p,ray,size*(.19+.33*fade),size*.15*(1-.74*t),hit.flame() ? 2 : 6,fade);
            if (i%2==0) spark(p.add(ray.scale(.63*spread)),.031*(1-.55*t),fade,hit.flame());
        }
    }

    private void stroke(Vec3 center,Vec3 axis,double half,double width,int row,double alpha) {
        Vec3 side=axis.cross(eye.subtract(center)).normalize().scale(width);
        brush.strip(center.subtract(axis.scale(half)),center.add(axis.scale(half)),side,side,row,0,1,alpha);
    }

    private void spark(Vec3 at,double half,double alpha,boolean fire) {
        Vec3 n=eye.subtract(at).normalize(), x=side(n).scale(half), y=n.cross(x);
        brush.strip(at.subtract(x),at.add(x),y,y,fire ? 8 : 9,0,1,alpha);
    }
}
