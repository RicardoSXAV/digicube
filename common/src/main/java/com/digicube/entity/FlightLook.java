package com.digicube.entity;

import com.digicube.entity.ai.FlightPhase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * How a flyer carries itself on the wing, read from how it moves (every client sees that, so
 * nothing is synced but the barrel roll). Each share eases toward what the motion asks for, so the pose never snaps:
 * <ul>
 *   <li>{@code cruise}: how far it flies on ahead (0 hovering, 1 at its cruise and on), leaning into its way</li>
 *   <li>{@code dash}: level flight well past cruise (the sprint key's wingbeats, or a dive's speed carried on)</li>
 *   <li>{@code dive}: going down steeply at speed, the wings swept back into an arrow</li>
 *   <li>{@code brake}: a flare, losing speed fast or backing off</li>
 *   <li>{@code bank}: degrees into a turn and a slide (+ the left side down, as the model's roll); {@code pitch}: degrees
 *   the path tips the body (+ nose down)</li>
 *   <li>{@code power}: how hard the wings work (a climb, a takeoff, a boost); the wing clock runs faster with it</li>
 *   <li>of a body that never lands ({@code locomotion.flight.aloft}): {@code glide}, its wings held spread (it coasts or
 *   comes down at speed, and in a steady cruise it beats in bursts and rides between them); {@code low}, how much of
 *   its hover is the low one (the ground as near as its sheet's {@code low}, none of it at its {@code cruise_height});
 *   {@code ground}, the blocks of air under its feet</li>
 * </ul>
 * An agile flyer also stirs the world under it: the downwash raises the ground's dust (or the water's spray) when it flies low,
 * the air streams past it at speed, a ring bursts round it as it breaks past {@link #BOOM} blocks a tick, its takeoff
 * and its landing throw a ring of dust.
 */
public final class FlightLook {
    private float cruise, dash, dive, brake, bank, pitch, power = .4F, wing;
    private float pCruise, pDash, pDive, pBrake, pBank, pPitch, pPower = .4F, pWing;
    private float glide, low, ground = PROBE, pGlide, pLow, pGround = PROBE;
    /** Blocks under a body that never lands its ground is looked for. */
    private static final int PROBE = 12;
    private float sweep, previousSweep, sweepVelocity;
    private float slipstream, previousSlipstream;

    /** Shared by both wing trails and the chase view. A dive can earn the same effect as powered flight. */
    public float slipstream(float partial) { return Mth.lerp(partial,previousSlipstream,slipstream); }

    /** Pull the chase view out on the draw and settle it after release, keeping velocity continuous. */
    public float sweep(float partial) { return Mth.lerp(partial,previousSweep,sweep); }
    private void frameStorm(DigimonEntity e) {
        previousSweep = sweep;
        var cast = e.windFrame();
        float target = 0;
        if (cast!=null && !cast.pose().quick()) {
            if (cast.pose().draw()>=WindCombat.STREAM)
                target = 3.2F+4.8F*unit(cast.path().length()/26);
            else if (cast.pose().release()>=0 && cast.distance()<cast.path().length())
                target = Math.min(sweep,3.2F+4.8F*unit((cast.path().length()-Math.max(0,cast.distance()))/26));
        }
        sweepVelocity = .63F*sweepVelocity+.05F*(target-sweep);
        sweep = Math.clamp(sweep+sweepVelocity,0,8);
    }
    private double lastSpeed;
    private float speed, pSpeed;
    private Vec3 airflow = Vec3.ZERO, previousFlow = Vec3.ZERO;
    private double distance, previousDistance;
    private float approach, previousApproach;
    public float approach(float partial) { return Mth.lerp(partial, previousApproach, approach); }
    public Vec3 airflow(float partial) { return previousFlow.lerp(airflow, partial); }
    public double flightDistance(float partial) { return Mth.lerp(partial, previousDistance, distance); }
    private FlightPhase lastPhase = FlightPhase.GROUNDED;
    private double fallSpeed;
    private boolean boomed;
    /** Client ticks since the speed last broke past BOOM (for the rider's camera), and since the last hard landing. */
    private int boomAge = 1000, landAge = 1000;
    private float landWeight;

    /** Blocks a tick past which the air bursts in a ring round the body. */
    public static final double BOOM = 1.42;

    public float cruise(float p) { return Mth.lerp(p, pCruise, cruise); }
    public float dash(float p) { return Mth.lerp(p, pDash, dash); }
    public float dive(float p) { return Mth.lerp(p, pDive, dive); }
    public float brake(float p) { return Mth.lerp(p, pBrake, brake); }
    public float bank(float p) { return Mth.lerp(p, pBank, bank); }
    public float pitch(float p) { return Mth.lerp(p, pPitch, pitch); }
    public float power(float p) { return Mth.lerp(p, pPower, power); }
    public float wing(float p) { return Mth.lerp(p, pWing, wing); }
    public float speed(float p) { return Mth.lerp(p, pSpeed, speed); }
    public float glide(float p) { return Mth.lerp(p, pGlide, glide); }
    public float low(float p) { return Mth.lerp(p, pLow, low); }
    public float ground(float p) { return Mth.lerp(p, pGround, ground); }
    public int boomAge() { return boomAge; }
    public int landAge() { return landAge; }
    public float landWeight() { return landWeight; }

    /** A detached client preview's fixed carriage and wing clock, without advancing world effects. */
    void preview(String posture, float at) {
        cruise = pCruise = posture.equals("fly") ? 1 : 0;
        dash = pDash = posture.equals("fly_dash") ? 1 : 0;
        dive = pDive = posture.equals("fly_dive") ? 1 : 0;
        brake = pBrake = posture.equals("fly_brake") ? 1 : 0;
        power = pPower = posture.equals("fly_dash") || posture.equals("takeoff") ? 1 : .4F;
        low = pLow = posture.equals("fly_low") ? 1 : 0;
        glide = pGlide = posture.equals("wings_glide") ? 1 : 0;
        wing = pWing = at;
    }

    public void tick(DigimonEntity e) {
        tick(e,new Vec3(e.getX()-e.xo,e.getY()-e.yo,e.getZ()-e.zo),Mth.wrapDegrees(e.getYRot()-e.yRotO));
    }

    /** Mounted movement packets can precede the server's old-position snapshot. */
    void tick(DigimonEntity e, Vec3 moved, float turn) {
        pCruise = cruise; pDash = dash; pDive = dive; pBrake = brake; pBank = bank; pPitch = pitch; pPower = power; pWing = wing; pSpeed = speed;
        pGlide = glide; pLow = low; pGround = ground;
        boomAge++; landAge++;
        var phase = e.getFlightPhase();
        var mount = e.aerialMount();
        double cruiseSpeed = mount != null ? mount.cruiseSpeed() : e.getLocomotion().flight() != null ? e.getLocomotion().flight().speed() : .5;
        double v = moved.length(), h = moved.horizontalDistance();
        if (mount != null && mount.feathered()) {
            feathered(e, phase, moved, v, h, mount);
            return;
        }
        if (e.neverLands()) {
            frameStorm(e);
            previousFlow = airflow;
            // Smooth position packet jitter before deriving acceleration, brake, bank and glide.
            if (v>3.2) moved = airflow;
            airflow = airflow.lerp(moved,.53);
            moved = airflow;
            v = moved.length();
            h = moved.horizontalDistance();
            previousSlipstream = slipstream;
            if (e.windCaster() && mount!=null && mount.agility()!=null) {
                double boost = mount.agility().boost();
                float t = unit((v/cruiseSpeed-1.06)/Math.max(.1,boost-1.06));
                float target = t*t*(3-2*t);
                slipstream = Mth.lerp(target>slipstream ? .36F : .19F,slipstream,target);
                if (slipstream<.001F) slipstream = 0;
            }
        }
        double yaw = Math.toRadians(e.getYRot());
        Vec3 ahead = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw)), left = new Vec3(Math.cos(yaw), 0, Math.sin(yaw));
        double forward = moved.dot(ahead), aside = moved.dot(left);
        boolean aloft = phase.airborne();
        float wantCruise = 0, wantDash = 0, wantDive = 0, wantBrake = 0, wantBank = 0, wantPitch = 0, wantPower = .45F;
        float rate = 1, wantGlide = 0, wantLow = 0;
        var never = e.getLocomotion().flight() != null ? e.getLocomotion().flight().aloft() : null;
        if (aloft) {
            wantCruise = (float) Mth.clamp(forward / (cruiseSpeed * .75), 0, 1);
            wantDive = (float) (Mth.clamp((-moved.y - .22) / .4, 0, 1) * Mth.clamp((v - cruiseSpeed * .7) / (cruiseSpeed * .6), 0, 1));
            wantDash = (float) (Mth.clamp((h - cruiseSpeed * 1.08) / (cruiseSpeed * .45), 0, 1) * (1 - wantDive));
            double slowing = lastSpeed - v;
            wantBrake = (float) Math.max(Mth.clamp((slowing - .025) / .05, 0, 1) * (1 - wantDive), Mth.clamp(-forward / .08, 0, 1));
            wantBank = (float) Mth.clamp(-turn * (1.6 + 7 * h) + aside * 75, -55, 55);
            double path = Math.toDegrees(Math.atan2(-moved.y, Math.max(1.0E-3, h)));
            // a diving body points down its path; a cruising one tips a little with its climb or its descent
            wantPitch = (float) (v < .05 ? 0 : Mth.clamp(path, -50, 80) * (.25 + .75 * wantDive) * Mth.clamp(v / .25, 0, 1));
            wantPower = (float) Mth.clamp(.35 + Math.max(0, moved.y) * 4 + wantDash * .6 + (phase == FlightPhase.TAKEOFF ? .7 : 0) + wantBrake * .3, 0, 1);
            rate = (float) (1 + .45 * wantPower + .2 * wantDash - .45 * wantDive);
            if (never != null) {
                float room = air(e);
                ground = ground >= PROBE && room < PROBE ? room : Mth.lerp(.35F, ground, room);
                double high = e.getLocomotion().flight().cruiseHeight();
                wantLow = (float) (1 - Mth.clamp((ground - never.low() - .25) / Math.max(.5, high - never.low() - .5), 0, 1));
                // under way and neither gaining speed nor height its wings are held: always while it loses speed or
                // comes down, and in a steady cruise between its bursts of beats
                boolean easy = h > cruiseSpeed * .55 && moved.y < .03 && v - lastSpeed < .006 && wantBrake < .2F && wantDash < .3F;
                boolean coasting = lastSpeed - v > .0015 || moved.y < -.05;
                // Ride the end of each downbeat into the next glide. The same phase drives the sound.
                float rest = unit(.5 - 1.35*Math.cos(2*Math.PI*(wing-5)/48));
                wantGlide = easy ? (coasting ? 1 : rest)*(1-wantDive) : 0;
                float turnBank = (float)Math.toDegrees(Math.atan2(-Math.toRadians(turn)*h,.082));
                float bankLimit = e.aloftHandling().agility().bank();
                wantBank = Mth.clamp(turnBank+(float)aside*28,-bankLimit,bankLimit)
                        * unit((h+.02)/.27) * (1-.65F*unit(Math.abs(e.getSwimRoll(0))/75));
                float effort = unit(.2+Math.max(0,moved.y)*2.4+Math.max(0,v-lastSpeed)*10+.51*wantDash+.37*wantBrake);
                wantPower = effort;
                rate = .91F+.37F*power-.18F*dive;
                wantPower = Math.max(wantPower * (1 - .5F * wantGlide), 0);
                rate *= 1 - .35F * wantGlide;
            }
        }
        glide = Mth.lerp(wantGlide > glide ? .14F : .22F, glide, wantGlide);
        low = Mth.lerp(.12F, low, wantLow);
        float ease = aloft ? .2F : .3F;
        cruise = Mth.lerp(ease, cruise, wantCruise);
        dash = Mth.lerp(ease, dash, wantDash);
        dive = Mth.lerp(wantDive > dive ? .16F : .22F, dive, wantDive);
        brake = Mth.lerp(.25F, brake, wantBrake);
        bank = Mth.lerp(.16F, bank, wantBank);
        pitch = Mth.lerp(.18F, pitch, wantPitch);
        power = Mth.lerp(.2F, power, wantPower);
        speed = (float) v;
        wing += aloft || phase == FlightPhase.LANDING ? rate : 0;
        if (never!=null && aloft && e.level().isClientSide() && (int)((pWing+12)/16)!=(int)((wing+12)/16)
                && glide<.63 && dive<.45 && e.getSwimRoll(0)==0 && (e.windFrame()==null
                || e.windFrame().pose().callWings()+e.windFrame().pose().shotWeight()<.25F)) {
            e.level().playLocalSound(e.getX(),e.getY()+1.2,e.getZ(),com.digicube.registry.DCSounds.SOAR_BEAT,
                    SoundSource.NEUTRAL,(.23F+.21F*power)*(1-glide),.91F+.18F*power,false);
        }
        boolean agile = mount != null && mount.agility() != null;
        if (agile && e.level().isClientSide()) world(e, moved, v, h, cruiseSpeed, phase);
        if (agile && phase == FlightPhase.LANDING && lastPhase != FlightPhase.LANDING) {
            landAge = 0;
            landWeight = (float) Mth.clamp(fallSpeed / .5, .25, 1);
            ring(e, 14 + (int) (landWeight * 18), .18 + .25 * landWeight);
            e.level().playLocalSound(e.getX(), e.getY(), e.getZ(), SoundEvents.RAVAGER_STEP, SoundSource.NEUTRAL, .5F + .5F * landWeight, .75F, false);
        }
        if (agile && phase == FlightPhase.TAKEOFF && lastPhase == FlightPhase.GROUNDED) {
            ring(e, 16, .3);
            e.level().playLocalSound(e.getX(), e.getY(), e.getZ(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.NEUTRAL, .7F, 1.55F, false);
        }
        fallSpeed = Math.max(0, -moved.y) * .5 + fallSpeed * .5;
        lastPhase = phase;
        lastSpeed = v;
    }

    /** Read the bird's actual trajectory, also for a distant rider. Time the stroke from the spring of the legs. */
    private void feathered(DigimonEntity e, FlightPhase phase, Vec3 moved, double v, double h,
                           com.digicube.digimon.AerialMount mount) {
        previousFlow = airflow;
        previousDistance = distance;
        previousApproach = approach;
        approach = switch (phase) {
            case APPROACH -> e.landingProgress(1);
            case FLYING -> Math.max(0, approach - .14F);
            default -> 0;
        };
        if (v > 3 || phase == FlightPhase.GROUNDED) {
            v = h = 0;
            moved = Vec3.ZERO;
            airflow = previousFlow = Vec3.ZERO;
        }
        airflow = airflow.lerp(moved, .55);
        distance += v;
        if (phase == FlightPhase.GROUNDED) {
            wing = pWing = cruise = dash = dive = brake = pitch = bank = glide = power = speed = 0;
            low = 1;
            ground = 0;
            lastSpeed = 0;
            lastPhase = phase;
            return;
        }
        var a = mount.agility();
        double pace = v / mount.cruiseSpeed();
        float height = (float) e.aerialRiding().wingClearance(PROBE);
        ground = height < ground ? height : Mth.lerp(.45F, ground, height);
        double yaw = Math.toRadians(e.getYRot());
        double lateral = moved.x * Math.cos(yaw) + moved.z * Math.sin(yaw);
        double turn = Mth.wrapDegrees(e.getYRot() - e.yRotO);
        double descent = -moved.y / Math.max(.05, v);
        float diving = unit((descent - .18) * 1.8) * unit((pace - .74) * 1.45);
        float stopping = unit((lastSpeed - v - .028) * 13);
        float burst = unit((pace - 1.05) * 2.3);
        float effort = unit(.13 + Math.max(0, moved.y) * 2 + Math.max(0, v - lastSpeed) * 9
                + .47 * burst + .56 * stopping);
        if (phase == FlightPhase.TAKEOFF) effort = 1;
        // At steady cruise one full stroke carries the next two glides. Gather the wrists on the
        // preceding upstroke. A shallow descent can carry the wings for the whole glide.
        int period = mount.wingLoopTicks();
        double beat = wing / period;
        float drive = unit(.5 + 1.65 * (Math.cos((beat - .18) * 2 * Math.PI / 3) - .46));
        float rest = unit((pace - .63) * 2.5) * unit(1 - effort) * unit(1 - (v - lastSpeed) * 18);
        rest *= 1 - drive * unit(1 + moved.y * 12);
        if (phase != FlightPhase.FLYING || moved.y > .08) rest = 0;
        float path = (float) Math.toDegrees(Math.atan2(-moved.y, Math.max(.01, h)));
        float bend = (float) Math.toDegrees(Math.atan2(-Math.toRadians(turn) * h, .086));
        float targetBank = Mth.clamp(bend + (float) lateral * 35, -a.bank(), a.bank());
        cruise = Mth.lerp(.19F, cruise, unit((h / mount.cruiseSpeed() - .12) * 1.35));
        dash = Mth.lerp(.15F, dash, burst);
        dive = Mth.lerp(.23F, dive, diving);
        brake = Mth.lerp(.26F, brake, stopping);
        power = Mth.lerp(.23F, power, effort);
        glide = Mth.lerp(rest > glide ? .1F : .24F, glide, rest);
        low = unit((5.8 - ground) / 3.4);
        pitch = Mth.lerp(.25F, pitch, Mth.clamp(path, -49, 76) * unit(1.18 * h + diving + .12));
        bank = Mth.lerp(.2F, bank, targetBank * unit((ground + 1) / 7));
        speed = Mth.lerp(.4F, speed, (float) v);
        if (phase == FlightPhase.TAKEOFF && lastPhase != phase) wing = pWing = 0;
        if (phase != FlightPhase.TAKEOFF || e.getFlightPhaseTime(0) >= mount.liftTick()) {
            wing += (.94F + power * .36F - glide * .27F - dive * .24F);
        }
        // One quiet rush at the drive of each real stroke, silent on tucked wings.
        if (phase.airborne() && (int) ((pWing + period - 2) / period) != (int) ((wing + period - 2) / period)
                && e.getSwimRoll(0) == 0 && dive < .5F && glide < .68F)
            e.level().playLocalSound(e.getX(), e.getY() + 2, e.getZ(), SoundEvents.ENDER_DRAGON_FLAP,
                    SoundSource.NEUTRAL, (.18F + .26F * power) * (1 - glide), 1.18F + .14F * power, false);
        lastSpeed = v;
        lastPhase = phase;
    }

    private static float unit(double x) { return (float) Math.clamp(x, 0, 1); }

    /** The blocks of air under the body's feet, down to the first thing that stops a body or holds water; PROBE for none. */
    private static float air(DigimonEntity e) {
        var level = e.level();
        var at = new BlockPos.MutableBlockPos();
        for (int d = 0; d <= PROBE; d++) {
            at.set(e.getX(), e.getY() - d, e.getZ());
            var shape = level.getBlockState(at).getCollisionShape(level, at);
            double top = !shape.isEmpty() ? at.getY() + shape.max(net.minecraft.core.Direction.Axis.Y)
                    : !level.getFluidState(at).isEmpty() ? at.getY() + level.getFluidState(at).getHeight(level, at) : Double.NaN;
            if (!Double.isNaN(top) && top <= e.getY() + 1.0E-3) return (float) Math.min(PROBE, e.getY() - top);
        }
        return PROBE;
    }

    /** What the flight stirs in the world round the body (particles and the burst's sound), on this client. */
    private void world(DigimonEntity e, Vec3 moved, double v, double h, double cruiseSpeed, FlightPhase phase) {
        var level = e.level();
        var random = e.getRandom();
        if (!phase.airborne()) { boomed = false; return; }
        // the air streaming past at speed
        if (!e.windCaster() && v > cruiseSpeed * 1.25) {
            Vec3 back = moved.scale(-.6);
            int n = (int) Mth.clamp((v - cruiseSpeed) * 6, 1, 6);
            for (int i = 0; i < n; i++) {
                double a = random.nextDouble() * Math.PI * 2, r = e.getBbWidth() * (.6 + random.nextDouble() * .8);
                Vec3 side = new Vec3(Math.cos(a) * r, e.getBbHeight() * (.2 + random.nextDouble() * .8), Math.sin(a) * r);
                level.addParticle(ParticleTypes.CLOUD, e.getX() + side.x + moved.x, e.getY() + side.y, e.getZ() + side.z + moved.z, back.x * .3, back.y * .3, back.z * .3);
            }
        }
        // the burst as the body breaks past BOOM
        if (v > BOOM && !boomed) {
            boomed = true;
            boomAge = 0;
            Vec3 dir = moved.normalize(), u = dir.cross(new Vec3(0, 1, 0));
            if (u.lengthSqr() < 1.0E-4) u = new Vec3(1, 0, 0);
            u = u.normalize();
            Vec3 w = dir.cross(u).normalize();
            Vec3 middle = e.position().add(0, e.getBbHeight() * .5, 0);
            if (!e.windCaster()) for (int i = 0; i < 28; i++) {
                double a = i * Math.PI * 2 / 28;
                Vec3 out = u.scale(Math.cos(a)).add(w.scale(Math.sin(a)));
                level.addParticle(ParticleTypes.CLOUD, middle.x + out.x * 1.2, middle.y + out.y * 1.2, middle.z + out.z * 1.2,
                        out.x * .35 - dir.x * .2, out.y * .35 - dir.y * .2, out.z * .35 - dir.z * .2);
            }
            level.playLocalSound(middle.x, middle.y, middle.z, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST_FAR, SoundSource.NEUTRAL, 1.2F, .55F, false);
        } else if (v < BOOM * .85) boomed = false;
        // the downwash: dust (or spray over water) under a body flying low, more the harder its wings work
        if (e.tickCount % 2 != 0) return;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int below = -1;
        for (int d = 0; d <= 5; d++) {
            at.set(e.getX(), e.getY() - d - .01, e.getZ());
            if (!level.getFluidState(at).isEmpty() && level.getFluidState(at).is(FluidTags.WATER) || !level.getBlockState(at).getCollisionShape(level, at).isEmpty()) { below = d; break; }
        }
        if (below < 0) return;
        boolean water = level.getFluidState(at).is(FluidTags.WATER);
        double surface = at.getY() + (water ? level.getFluidState(at).getHeight(level, at) : 1);
        double height = e.getY() - surface;
        if (height > 4.5) return;
        float strength = (float) ((1 - height / 4.5) * (.5 + power));
        int n = (int) (strength * 6) + (h > .5 ? 3 : 0);
        var block = level.getBlockState(at);
        for (int i = 0; i < n; i++) {
            double a = random.nextDouble() * Math.PI * 2, r = .5 + random.nextDouble() * 1.4;
            double x = e.getX() + Math.cos(a) * r, z = e.getZ() + Math.sin(a) * r;
            double out = .08 + strength * .12;
            if (water) level.addParticle(h > .4 ? ParticleTypes.SPLASH : ParticleTypes.BUBBLE_POP, x, surface + .05, z, Math.cos(a) * out - moved.x * .4, .12 + strength * .1, Math.sin(a) * out - moved.z * .4);
            else if (!block.isAir()) level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, block), x, surface + .05, z, Math.cos(a) * out * 2, .05, Math.sin(a) * out * 2);
        }
        if (water && h > .5) level.addParticle(ParticleTypes.CLOUD, e.getX(), surface + .1, e.getZ(), -moved.x * .2, .03, -moved.z * .2);
    }

    /** A ring of dust thrown out from under the body (a takeoff, a landing). */
    private static void ring(DigimonEntity e, int n, double speed) {
        var level = e.level();
        BlockPos under = BlockPos.containing(e.getX(), e.getY() - .2, e.getZ());
        var block = level.getBlockState(under);
        if (block.isAir()) return;
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n;
            level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, block), e.getX() + Math.cos(a) * 1.1, e.getY() + .1, e.getZ() + Math.sin(a) * 1.1,
                    Math.cos(a) * speed, .08, Math.sin(a) * speed);
            if (i % 2 == 0) level.addParticle(ParticleTypes.POOF, e.getX() + Math.cos(a) * .9, e.getY() + .15, e.getZ() + Math.sin(a) * .9,
                    Math.cos(a) * speed * .6, .02, Math.sin(a) * speed * .6);
        }
    }
}
