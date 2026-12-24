package com.digicube.entity;

import com.digicube.digimon.DigimonAttack;
import com.digicube.platform.Services;
import com.digicube.registry.DCEffects;
import com.digicube.registry.DCSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

import static com.digicube.entity.WindTargets.*;

/** Server clock for two simultaneous actions. Flying remains under the pilot's control throughout the call. */
public final class WindCombat {
    public static final int DRAW = 70, STREAM = 6, WARNING = 8, RECOVER = 20;
    private final DigimonEntity body;
    private final WindRig rig;
    private final TargetMotion motion = new TargetMotion();
    private final FlightLook look;
    private WindPath path = new WindPath(List.of());
    private WindNeedles volley;
    private WindVortex vortex;
    private DigimonAttack shot, storm;
    private int needle = -1, draw = -1, release = -1, recovery, turn = 1;
    private boolean low, quick, requested, briefPress, riddenStorm, riddenShot;
    private float heading, lastYaw;
    private static final int HISTORY = 6;
    private final float[] yawHistory = new float[HISTORY];
    private final Vec3[] positions = new Vec3[HISTORY];
    private int cursor, movingTick;
    private float movingBank;
    private Vec3 last, descent;
    private int diving;
    private LivingEntity aim;
    private final java.util.Map<Integer,Integer> cuts = new java.util.HashMap<>();
    private final java.util.Map<Integer,Integer> gusts = new java.util.HashMap<>();

    /** Only overlapping impacts on the same body share damage. The rider can move, steer and
     * fire throughout. A shot timed to meet a foe on the way out keeps all of its damage. */
    boolean impact(ServerLevel level, DigimonAttack move, LivingEntity target, Vec3 at, float scale) {
        boolean needleHit = move.kind()==DigimonAttack.Kind.WIND_NEEDLES;
        int id = target.getId();
        var other = (needleHit ? gusts : cuts).get(id);
        int gap = other==null ? 7 : body.tickCount-other;
        float share = gap<7 ? .70F+.30F*gap/7 : 1;
        if (!body.hitWithAttack(level,move,target,at,scale*share,0)) return false;
        (needleHit ? cuts : gusts).put(id,body.tickCount);
        if (gap<7) body.countSkill("wind_overlap");
        return true;
    }

    WindCombat(DigimonEntity body) {
        this.body = body;
        look = body.flightLook();
        rig = new WindRig(body.getSpeciesId(),body.getBody().modelScale());
        heading = body.getYRot();
    }

    public Vec3 predict(LivingEntity target, int ticks) {
        motion.sample(target,body.tickCount);
        return motion.predict(target,ticks);
    }

    public int drawing() { return draw; }
    public int recovery() { return recovery; }
    public WindPath path() { return path; }
    public Vec3 predictedExit(LivingEntity enemy) { return vortex == null ? null : vortex.forecast(enemy); }
    public boolean active() { return needle >= 0 || draw >= 0 || release >= 0 || recovery > 0 || volley != null || vortex != null; }
    public static double cost(DigimonEntity body, DigimonAttack move) {
        return body.flightReserve().costs().attack() * body.getLocomotion().flight().capacityTicks()
                * (move.kind() == DigimonAttack.Kind.WIND_TRAIL ? 2.5 : 1);
    }

    public boolean begin(DigimonAttack move, LivingEntity prey) {
        if (!move.windCast() || !body.isFlyingMovement() || !body.isAttackReady(move)
                || !body.isAttackReadyForThrower(move) || body.flightReserve().charge() < cost(body,move)
                || body.isAttacking() || body.getSwimRoll(0)!=0 || body.hasEffect(DCEffects.FROZEN)
                || body.hasEffect(DCEffects.CONSTRICTED)) return false;
        if (move.kind() == DigimonAttack.Kind.WIND_TRAIL) {
            if (draw >= 0 || release >= 0) return false;
            gusts.clear();
            draw = 0;
            storm = move;
            quick = requested = briefPress = false;
            turn = 1;
            heading = body.getYRot();
            riddenStorm = body.rider()!=null;
            path = new WindPath(List.of());
            sound(DCSounds.STORM_CALL,body.position(),.87F,.98F);
        } else {
            if (needle >= 0) return false;
            cuts.clear();
            shot = move;
            needle = 0;
            diving = 0;
            riddenShot = body.rider()!=null;
            low = body.getDeltaMovement().length() < .18 && look.speed(1)<.18
                    && (last==null || body.position().distanceToSqr(last)<.0324)
                    && body.aerialRiding().wingClearance(5) < 3.4;
            sound(DCSounds.WIND_DRAW,body.position(),.58F,1);
        }
        if (prey != null) aim = prey;
        body.spendWind(move,cost(body,move));
        return true;
    }

    public void release() { release(false); }

    void release(boolean tapped) {
        if (draw<0 || requested) return;
        // Bound the allowance for a release packet delayed behind a busy client frame.
        briefPress = tapped && draw<STREAM+5;
        requested = true;
    }

    void struck(float damage) {
        if (draw >= 0 && damage >= Math.min(11,body.getMaxHealth()*.16F)) interrupt();
    }

    private void interrupt() {
        draw = -1;
        requested = false;
        path = new WindPath(List.of());
        recovery = Math.max(recovery,10);
    }

    private void sound(SoundEvent sound, Vec3 at, float volume, float pitch) {
        body.level().playSound(null,at.x,at.y,at.z,sound,SoundSource.NEUTRAL,volume,pitch);
    }

    private Vec3 aimOffset(DigimonAttack move) {
        Vec3 center = body.position().add(0,.8,0);
        Vec3 direction = Vec3.directionFromRotation(0,body.getYRot());
        if (body.rider()!=null) direction = body.riderAim(body.rider(),move).subtract(center);
        else if (aim != null && aim.isAlive()) {
            Vec3 forecast = motion.predict(aim,move == shot ? 5 : 3);
            if (aim instanceof DigimonEntity flyer && flyer.isFlyingMovement())
                forecast = new Vec3(forecast.x,aim.getY(.5)+Math.clamp(aim.getDeltaMovement().y*4,-1,1),forecast.z);
            if (flat(forecast.subtract(center)).dot(direction)<=0) forecast = aim.getBoundingBox().getCenter();
            Vec3 exit = predictedExit(aim);
            if (exit != null && move==shot) forecast = aim.getBoundingBox().getCenter().add(exit);
            Vec3 goal = forecast.subtract(center);
            // A close opponent can run under the neck during the wing beat. Do not fire backwards.
            if (flat(goal).dot(direction) > 0) direction = goal;
        }
        return direction;
    }

    private void lock(boolean tap) {
        quick = tap;
        if (quick) {
            Vec3 direction = aimOffset(storm).normalize();
            Vec3 base = body.position().add(0,.55,0);
            Vec3 start = base.add(direction.scale(1.15));
            Vec3 end = base.add(direction.scale(3.65));
            path = new WindPath(List.of(start,end));
            if (!clear(body,base,start)) path = new WindPath(List.of());
            else if (!clear(body,start,end)) {
                var hit = body.level().clip(new net.minecraft.world.level.ClipContext(start,end,
                        net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,body));
                path = new WindPath(List.of(start,hit.getLocation().lerp(start,.04)));
            }
        }
        draw = -1;
        release = 0;
        recovery = RECOVER;
        sound(DCSounds.STORM_BREAK,body.position(),quick ? .46F : .86F,quick ? 1.55F : 1);
    }

    // A pilot may send several ticks of motion together. Measure the bend over a short chord too,
    // so one empty movement tick cannot turn a banking shot into a forward shove.
    private float ridingBank(float bank, Vec3 velocity) {
        if (velocity.horizontalDistanceSqr()<.0004 && body.tickCount-movingTick<=8) return movingBank;
        Vec3 then = positions[cursor];
        if (then!=null) {
            double speed = last.subtract(then).horizontalDistance()/HISTORY;
            float rate = Mth.wrapDegrees(lastYaw-yawHistory[cursor])/HISTORY;
            float lean = (float)Math.clamp(-rate*5*Math.clamp((speed-.1)/.32,0,1),-40,40);
            if (Math.abs(lean)>Math.abs(bank)) bank = lean;
        }
        yawHistory[cursor] = lastYaw;
        positions[cursor] = last;
        cursor = (cursor+1)%HISTORY;
        movingBank = bank;
        if (velocity.horizontalDistanceSqr()>=.0004) movingTick = body.tickCount;
        return bank;
    }

    /** End of the movement tick, including when a rider owns travel. */
    void tick(ServerLevel level) {
        if (body.getTarget()!=null) {
            aim = body.getTarget();
            motion.sample(aim,body.tickCount);
        }
        boolean riding = body.rider()!=null;
        if (!active() && body.windFrame()==null && !riding) {
            if (last!=null) java.util.Arrays.fill(positions,null);
            last = null;
            rig.reset();
            return;
        }
        Vec3 velocity = last == null ? body.getDeltaMovement() : body.position().subtract(last);
        float yawStep = last==null ? 0 : Mth.wrapDegrees(body.getYRot()-lastYaw);
        lastYaw = body.getYRot();
        last = body.position();
        if (riding) look.tick(body,velocity,yawStep);
        else look.tick(body);
        float bank = riding ? ridingBank(look.bank(1),velocity) : look.bank(1);
        if (!active() && body.windFrame()==null) {
            rig.reset();
            return;
        }
        if (!body.isAlive() || body.evolutionLocked() || !body.isFlyingMovement() || velocity.lengthSqr() > 64) {
            needle = draw = release = -1;
            recovery = 0;
            vortex = null;
            volley = null;
            path = new WindPath(List.of());
        }
        boolean frozen = body.hasEffect(DCEffects.FROZEN) || body.hasEffect(DCEffects.CONSTRICTED);
        if (draw >= 0 && (frozen || riddenStorm != (body.rider()!=null))) interrupt();
        if (needle >= 0 && needle < shot.hitTick() && (frozen || riddenShot != (body.rider()!=null))) needle = -1;
        if (recovery > 0) recovery--;
        if (needle >= 0 && ++needle >= shot.durationTicks()) needle = -1;
        if (release >= 0) release++;
        if (draw >= 0) {
            float change = Mth.wrapDegrees(body.getYRot()-heading);
            if (Math.abs(change) >= 1.2 && velocity.horizontalDistance() > .06) turn = change > 0 ? 1 : -1;
            heading = body.getYRot();
            draw++;
            if (requested && (draw < STREAM || briefPress)) lock(true);
        }
        // The low-hover floor automatically levels the last few ticks of a steep pass.
        if (needle >= 0 && velocity.y < -.28 && -velocity.y > velocity.length()*.48) {
            if (diving==0 || velocity.normalize().y < descent.normalize().y) descent = velocity;
            diving = 8;
        } else if (velocity.y > .02) diving = 0;
        else if (diving > 0) diving--;
        float pitch = look.pitch(1);
        WindPose pose = pose();
        // A bundled rider update can span several blocks. Carry the spine round that bend in
        // short steps, without advancing any attack timers or replaying a hit. At most 195 knots.
        WindFrame prior = body.windFrame();
        if (riding && prior!=null && velocity.lengthSqr()>1.05) {
            int steps = velocity.lengthSqr()>4 ? 3 : 2;
            for (int i=1; i<steps; i++) {
                float t = (float)i/steps;
                rig.step(prior.origin().lerp(last,t), look, lastYaw-yawStep*(1-t),
                        Mth.lerp(t,prior.pitch(),pitch),Mth.lerp(t,prior.bank(),bank)+body.getSwimRoll(0),prior.pose());
                if (draw>STREAM) trace(rig.spine().getLast());
            }
        }
        rig.step(last,look,body.getYRot(),pitch,bank+body.getSwimRoll(0),pose);
        List<Vec3> spine = rig.spine();
        if (draw >= STREAM) {
            trace(spine.getLast());
            if (requested || draw >= DRAW) lock(false);
        }
        if (needle >= 0 && needle == shot.hitTick()) {
            volley = new WindNeedles(body,shot,rig,aimOffset(shot),bank,diving>0 ? descent : velocity);
            if (draw < 0 && look.ground(1) < 4.5) recovery = Math.max(recovery,RECOVER);
            sound(DCSounds.WIND_SNAP,last,.72F,1);
        } else if (volley!=null) {
            volley.tick(level);
            if (volley.done()) volley = null;
        }
        if (release == (quick ? 4 : WARNING) && !path.empty()) {
            vortex = new WindVortex(body,storm,path,turn,quick);
        }
        if (vortex != null) {
            double previousDistance = vortex.progress();
            vortex.tick(level);
            if (previousDistance <= path.length() && vortex.progress() > path.length()) {
                sound(DCSounds.STORM_FADE,path.at(path.length()),quick ? .32F : .53F,quick ? 1.34F : 1);
            }
            if (vortex.done()) {
                vortex = null;
                path = new WindPath(List.of());
            }
        }
        if (release > RECOVER && vortex == null) release = -1;
        WindFrame frame = new WindFrame(body.getId(),last,pose(),pitch,bank,recovery,
                active() ? spine : List.of(),path,vortex == null ? -1 : vortex.progress(),
                volley == null ? List.of() : volley.view());
        body.windFrame(frame);
        for (var player : level.players()) if (player.connection != null && player.distanceToSqr(body) < 96*96)
            Services.PLATFORM.sendToPlayer(player,frame);
    }

    private void trace(Vec3 tip) {
        if (!path.empty() && !clear(body,path.knots().getLast(),tip)) path = new WindPath(List.of());
        path = path.add(tip,storm.range());
    }

    private WindPose pose() { return new WindPose(needle,low,draw,release,quick,turn); }

    /** The same brake envelope applies to the pilot and to autonomous flight, before collision checks. */
    public static Vec3 flight(WindFrame frame, Vec3 next, float yaw) {
        if (frame == null) return next;
        WindPose pose = frame.pose();
        if (pose.low() && pose.needle() >= 8 && pose.needle() <= 10)
            next = next.add(Vec3.directionFromRotation(0,yaw).scale(-.039));
        if (frame.recovery() <= 0) return next;
        // Spread braking over the downstroke and taper the cap before handing the throttle back.
        double t = 1-frame.recovery()/(double)RECOVER;
        double stop = Math.clamp(1-(RECOVER-frame.recovery())/5.,0,1);
        double carry = stop*stop*(3-2*stop);
        double max = (pose.release() >= 0 && pose.release() <= RECOVER ? .095 : .22)+.19*t*t;
        Vec3 flat = flat(next);
        if (flat.length() > max) flat = flat.normalize().scale(max+(flat.length()-max)*carry);
        double vertical = Math.clamp(next.y,-.16,.035+.07*t);
        return new Vec3(flat.x,vertical+Math.min(0,next.y-vertical)*carry,flat.z);
    }
}
