package com.digicube.entity;

import com.digicube.digimon.DigimonAttack;
import com.digicube.registry.DCSounds;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import com.digicube.entity.FledglingFrame.Impact;
import com.digicube.entity.FledglingFrame.Point;
import com.digicube.entity.FledglingFrame.Shot;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Small committed hops. Only the gather tracks prey. The released fire and wing history stay in world space. */
public final class FledglingCombat {
    private final DigimonEntity bird;
    private final List<Point> trail = new ArrayList<>();
    private final List<Impact> impacts = new ArrayList<>();
    private final Set<Integer> scorched = new HashSet<>(), struck = new HashSet<>();
    private String clip;
    private long start;
    private int stop = -1, driven = -1;
    private Vec3 momentum, forward;
    private boolean air, lifted, landed, blocked;
    private float yaw;
    private double reach;
    private DigimonAttack fire;
    private Shot shot;
    private boolean dirty, wall;

    FledglingCombat(DigimonEntity bird) { this.bird = bird; }

    boolean moved() { return driven == bird.tickCount; }

    void begin(DigimonAttack attack, boolean mirrored) {
        long now = bird.level().getGameTime();
        if (clip!=null && now-start==12 && !attack.isRanged()) bird.countSkill("wing_follow_up");
        start = now;
        bird.countSkill(attack.isRanged() ? "spiral_cast" : "wing_cast");
        clip = attack.animationName(mirrored);
        stop = -1;
        trail.clear();
        struck.clear();
        momentum = bird.getDeltaMovement().multiply(1, 0, 1);
        if (momentum.length() > .34) momentum = momentum.normalize().scale(.34);
        yaw = bird.yBodyRot;
        air = bird.isFlyingMovement();
        blocked = landed = lifted = false;
        bird.getNavigation().stop();
        dirty = true;
    }

    void cancel() {
        stop = (int)(bird.level().getGameTime()-start);
        if (shot != null && shot.time() >= start) {
            int emitted = Math.clamp(bird.level().getGameTime()-shot.time()+1, 1, FledglingFrame.EMISSION);
            shot = new Shot(shot.time(),shot.mouth(),shot.direction(),shot.length(),shot.wall(),emitted);
        }
        dirty = true;
    }

    private static double ramp(double t) {
        t = Math.clamp(t,0,1);
        return t*t*(3-2*t);
    }

    private double lift(int t, boolean breath) {
        if (air) return -.16*ramp(t/9.);
        return breath ? .39*ramp((t-3)/5.)*ramp((28-t)/6.) : .255*ramp((t-2)/3.)*ramp((13-t)/3.);
    }

    /** Stop short of the first body along the step, even if the intended victim dodged. */
    private Vec3 limit(ServerLevel level, Vec3 step) {
        if (step.horizontalDistanceSqr()<1e-7) return step;
        AABB box = bird.getBoundingBox();
        double share = 1;
        for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class,box.expandTowards(step).inflate(.025),
                e -> e != bird && e.isAlive() && !e.isSpectator())) {
            AABB obstacle = other.getBoundingBox().inflate(.015);
            if (box.intersects(obstacle)) {
                if (other.position().subtract(bird.position()).multiply(1,0,1).dot(step)>0) share=0;
                continue;
            }
            double lo=0, hi=share;
            for (int i=0; i<9; i++) {
                double mid = (lo+hi)*.5;
                if (box.move(step.scale(mid)).intersects(obstacle)) hi=mid;
                else lo=mid;
            }
            share=lo;
        }
        if (share<.98) blocked=true;
        return step.multiply(share,1,share);
    }

    /** Move once, through the ordinary block collision solver. Release travel as soon as the feet land. */
    void advance(ServerLevel level, DigimonAttack attack, LivingEntity target, TargetMotion lead, int t) {
        boolean breath = attack.kind() == DigimonAttack.Kind.SPIRAL_FLAME;
        if (breath && t==0) cue(level,bird.position(),DCSounds.SPIRAL_DRAW,.61F);
        if (!breath && t==4) cue(level,bird.position(),clip.endsWith("_mirrored") ? DCSounds.WING_CUT_LEFT : DCSounds.WING_CUT,.64F);
        int gather = breath ? attack.hitTick() : 3;
        Vec3 before = bird.position();
        Vec3 aim = null;
        if (t<=gather && target != null) {
            aim = breath ? lead.intercept(target,before.add(0,1,0),FledglingFrame.SPEED,gather-t)
                         : lead.predict(target,Math.max(0,6.7-t));
            yaw = Mth.approachDegrees(yaw,AttackGeometry.yaw(before,aim),breath ? 23 : 36);
            forward = Vec3.directionFromRotation(0,yaw);
            reach = Math.clamp(aim.subtract(before).dot(forward)-target.getBbWidth()*.5-.48,0,2);
        }
        bird.fledglingFacing(yaw);
        if (t <= (breath ? 28 : 11)) {
            double push = breath ? -.115*(ramp((t-8)/4.)-ramp((t-9)/4.))
                                 : t<3 || blocked ? 0 : reach*(ramp((t-2)/5.)-ramp((t-3)/5.));
            double dy = lift(t,breath)-lift(t-1,breath);
            if (!air && t==(breath ? 28 : 11)) dy-=.045;
            Vec3 step = forward.scale(push).add(momentum.scale(Math.pow(air ? .64 : .42,t+1))).add(0,dy,0);
            if (!breath) step = limit(level,step);
            if (!air && t==(breath ? 4 : 3) && bird.onGround()) {
                dust(level);
                if (!breath) cue(level,before,DCSounds.WING_HOP,.46F);
            }
            bird.move(MoverType.SELF,step);
            if (!air && bird.getY()>before.y+.001) lifted=true;
            if (bird.horizontalCollision) blocked=true;
            bird.setDeltaMovement(Vec3.ZERO);
            driven=bird.tickCount;
        }
        if (breath) {
            if (t==attack.hitTick()) release(level,attack,aim,t);
        } else if (t>=FledglingFrame.SWEEP && t<=9) {
            for (int i=trail.isEmpty() ? 8 : 1; i<=8; i++) {
                Vec3 feet = before.lerp(bird.position(),i/8.);
                Vec3 tip = AttackGeometry.world(feet,FledglingContacts.local(clip,t-1+i/8.),yaw);
                trail.add(new Point(tip));
                if (t>=attack.hitTick()) strike(level,attack,tip,feet);
            }
            dirty=true;
        }
    }

    private void cue(ServerLevel level, Vec3 point, SoundEvent sound, float volume) {
        level.playSound(null,point.x,point.y,point.z,sound,SoundSource.NEUTRAL,volume,.97F+bird.getRandom().nextFloat()*.06F);
    }

    private void dust(ServerLevel level) {
        var ground=level.getBlockState(bird.blockPosition().below());
        if (!ground.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK,ground),
                bird.getX(),bird.getY()+.04,bird.getZ(),4,.11,.02,.11,.027);
    }

    private void strike(ServerLevel level, DigimonAttack attack, Vec3 tip, Vec3 feet) {
        for (var foe : level.getEntitiesOfClass(LivingEntity.class,new AABB(tip,tip).inflate(.205,.25,.18),
                e -> eligible(e,struck))) {
            if (!clear(level,feet.add(0,.55,0),tip) || !clear(level,tip,nearest(tip,foe.getBoundingBox()))) continue;
            struck.add(foe.getId());
            if (bird.hitWithAttack(level,attack,foe,feet,1,1)) {
                bird.countSkill("wing_hit");
                impact(level,tip,forward.scale(-1),false);
            }
        }
    }

    private boolean eligible(LivingEntity other, Set<Integer> hits) {
        return other!=bird && other.isAlive() && !hits.contains(other.getId()) && bird.canStrike(other) && !bird.isAllyOf(other);
    }

    private static Vec3 nearest(Vec3 p, AABB box) {
        return new Vec3(Math.clamp(p.x,box.minX,box.maxX),Math.clamp(p.y,box.minY,box.maxY),Math.clamp(p.z,box.minZ,box.maxZ));
    }

    private boolean clear(ServerLevel level, Vec3 a, Vec3 b) {
        return level.clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,bird)).getType()==HitResult.Type.MISS;
    }

    private void release(ServerLevel level, DigimonAttack attack, Vec3 aim, int t) {
        Vec3 from = AttackGeometry.world(bird.position(),FledglingContacts.local(clip,t),yaw);
        Vec3 origin=bird.position().add(0,.76,0);
        if (!clear(level,origin,from)) from=origin;
        Vec3 to = aim.subtract(from);
        Vec3 axis = forward.scale(Math.max(.28,to.horizontalDistance())).add(0,to.y,0).normalize();
        shot = new Shot(level.getGameTime(),new Point(from),new Point(axis),attack.range(),null,FledglingFrame.EMISSION);
        cue(level,from,DCSounds.SPIRAL_FIRE,.76F);
        fire=attack;
        scorched.clear();
        wall=false;
        dirty=true;
    }

    /** The interior counts. Sample the entire live length each tick, including the previous trailing edge. */
    private void burn(ServerLevel level, int age) {
        double head=shot.head(age+1), tail=shot.tail(age);
        Vec3 a=shot.at(tail), b=shot.at(head);
        var block=level.clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,bird));
        if (block.getType()!=HitResult.Type.MISS && !wall) {
            wall=true;
            Vec3 normal=Vec3.atLowerCornerOf(block.getDirection().getUnitVec3i());
            head=block.getLocation().distanceTo(shot.mouth().vec());
            shot=new Shot(shot.time(),shot.mouth(),shot.direction(),head,new Point(normal),shot.emission());
            b=shot.at(head);
            impact(level,b,normal,true);
        }
        for (var foe : level.getEntitiesOfClass(LivingEntity.class,new AABB(a,b).inflate(Shot.radius(head)),
                e -> eligible(e,scorched))) {
            AABB box=foe.getBoundingBox();
            int steps=Math.max(1,(int)Math.ceil((head-tail)*10));
            for (int i=0;i<=steps;i++) {
                double d=tail+(head-tail)*i/steps;
                Vec3 center=shot.at(d), touch=nearest(center,box);
                if (touch.distanceTo(center)>Shot.radius(d) || !clear(level,center,touch)
                        || !clear(level,shot.mouth().vec(),touch)) continue;
                scorched.add(foe.getId());
                if (bird.hitWithAttack(level,fire,foe,a,1,1)) {
                    bird.countSkill("spiral_hit");
                    DigimonEntity.scorch(foe,FledglingFrame.BURN);
                    impact(level,touch,shot.direction().vec().scale(-1),true);
                }
                break;
            }
        }
    }

    private void impact(ServerLevel level, Vec3 point, Vec3 normal, boolean flame) {
        // Two strikes twelve ticks apart can share a frame of history. Only deduplicate
        // contacts made by this same cast, never the answering wing.
        long release=flame ? shot.time() : start;
        if (impacts.stream().noneMatch(hit -> hit.flame()==flame && hit.time()>=release))
            cue(level,point,flame ? DCSounds.SPIRAL_BLOOM : DCSounds.WING_SLAP,flame ? .73F : .56F);
        if (impacts.size()<12) impacts.add(new Impact(level.getGameTime(),new Point(point),new Point(normal),flame));
        dirty=true;
    }

    void tick(ServerLevel level) {
        long now=level.getGameTime();
        if (shot!=null) {
            int age=(int)(now-shot.time());
            if (shot.live(age)) burn(level,age);
            else if (age>shot.length()/FledglingFrame.SPEED+shot.emission()+4) { shot=null; dirty=true; }
        }
        if (impacts.removeIf(p -> now-p.time()>12)) dirty=true;
        if (lifted && !landed && bird.onGround() && (stop>=0 || now-start>=10)) {
            dust(level);
            cue(level,bird.position(),DCSounds.WING_SETTLE,.39F);
            landed=true;
        }
        if (now-start>44 && shot==null && impacts.isEmpty()) {
            if (bird.fledglingFrame()!=null) bird.fledglingFrame(null);
            return;
        }
        if (!dirty) return;
        bird.fledglingFrame(new FledglingFrame(start,clip,stop,(float)momentum.length(),
                List.copyOf(trail),shot,List.copyOf(impacts)));
        dirty=false;
    }
}
