package com.digicube.fabric.client;

import com.digicube.entity.DigimonEntity;
import com.digicube.entity.FlightLook;
import com.digicube.entity.WindCombat;
import com.digicube.entity.WindVortex;
import com.digicube.registry.DCSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

import java.util.HashMap;
import java.util.Map;

/**
 * Client: what flying feels like. Insect wings buzz in flight (a loop that follows it, deeper and slower
 * for the big ones, louder and higher as the wings work harder). The local rider of an agile flyer ({@code
 * AerialMount.Agility}) also gets the air: a rush of wind that grows with the speed, the view widening as it picks up,
 * shuddering past the dive's top speeds and punching out as it breaks past the burst, tilting into the body's banks (a
 * share of them, eased), swinging through a barrel roll, and a whoosh as the roll begins.
 */
public final class FlightFeel {
    private FlightFeel() {}

    /** Blocks within which a flyer's wings are heard. */
    private static final double RANGE_SQUARED = 36 * 36;
    /** Share of the body's bank the view tilts by, and the most it tilts (degrees). */
    private static final float ROLL_SHARE = .3F, ROLL_MOST = 14;
    private static final Map<Integer, Wings> wings = new HashMap<>();
    private static final Map<Integer, Current> currents = new HashMap<>();
    private static Wind wind;
    private static ClientLevel level;
    private static float roll, previousRoll, fov, previousFov, shake;
    private static int seenRolls = -1;

    /** On disconnecting: its sounds stop and the level is forgotten. */
    public static void clear(Minecraft client) {
        for (var w : wings.values()) client.getSoundManager().stop(w);
        wings.clear();
        for (var sound : currents.values()) client.getSoundManager().stop(sound);
        currents.clear();
        roll = previousRoll = fov = previousFov = shake = 0;
        seenRolls = -1;
        if (wind != null) client.getSoundManager().stop(wind);
        wind = null;
        level = null;
    }

    /** Active sources for the in-game flight checks. */
    public static int soundMask(DigimonEntity entity) {
        var sound = currents.get(entity.getId());
        return (wings.containsKey(entity.getId()) ? 1 : 0)
                | (sound==null || sound.isStopped() ? 0 : sound.funnel ? 4 : 2);
    }

    /** At the end of every client tick. */
    public static void tick(Minecraft client) {
        if (client.level != level) { clear(client); level = client.level; }
        previousRoll = roll;
        previousFov = fov;
        if (level == null || client.player == null || client.isPaused()) return;
        wings.values().removeIf(w -> w.isStopped());
        currents.values().removeIf(Current::isStopped);
        for (var entity : level.entitiesForRendering()) {
            if (entity instanceof DigimonEntity body && body.neverLands()) {
                var frame = body.windFrame();
                if (frame!=null && (frame.pose().draw()>=WindCombat.STREAM || frame.distance()>=0)) {
                    boolean funnel = frame.distance()>=0;
                    var old = currents.get(body.getId());
                    if (old==null || old.body!=body || old.funnel!=funnel) {
                        var sound = new Current(body,funnel);
                        currents.put(body.getId(),sound);
                        client.getSoundManager().play(sound);
                    }
                }
                continue;
            }
            // an agile mount's wings, and an unridden flyer's own (burst flight: Tentomon)
            if (!(entity instanceof DigimonEntity flyer) || !(flyer.aerialMount() == null ? flyer.canFly() : flyer.aerialMount().agility() != null)
                    || flyer.aerialMount() != null && flyer.aerialMount().feathered()
                    || !flyer.getFlightPhase().airborne()
                    || wings.containsKey(flyer.getId()) || flyer.distanceToSqr(client.player) > RANGE_SQUARED) continue;
            if (flyer.getLocomotion().softWingbeats()) {
                featherStroke(flyer);
                continue;
            }
            var w = new Wings(flyer);
            wings.put(flyer.getId(), w);
            client.getSoundManager().play(w);
        }
        DigimonEntity mount = client.player.getVehicle() instanceof DigimonEntity d && d.aerialMount() != null
                && d.aerialMount().agility() != null ? d : null;
        float wantRoll = 0, wantFov = 0, wantShake = 0;
        if (mount != null && mount.getFlightPhase().airborne()) {
            var look = mount.flightLook();
            double cruise = mount.aerialMount().cruiseSpeed();
            float speed = look.speed(1);
            wantRoll = Mth.clamp(look.bank(1) * ROLL_SHARE, -ROLL_MOST, ROLL_MOST);
            wantFov = (float) Mth.clamp((speed - cruise * .9) / (mount.aerialMount().agility().maxSpeed() - cruise) * .24, 0, .24);
            if (look.boomAge() < 8) wantFov += .08F * (1 - look.boomAge() / 8F);
            wantShake = (float) Mth.clamp((speed - FlightLook.BOOM * .8) * 1.4, 0, .6);
            if (mount.aerialMount().feathered() || mount.neverLands()) {
                wantShake = 0;
                wantFov = featheredFov(speed, cruise, mount.aerialMount().agility().maxSpeed());
                if (mount.windCaster()) wantFov += .093F * look.slipstream(1);
            }
            if (wind == null || wind.isStopped()) { wind = new Wind(mount); client.getSoundManager().play(wind); }
            int rolls = mount.rolls();
            if (!mount.aerialMount().feathered() && !mount.neverLands() && seenRolls >= 0 && rolls != seenRolls)
                level.playLocalSound(mount.getX(), mount.getY(), mount.getZ(), SoundEvents.TRIDENT_RIPTIDE_1.value(), SoundSource.NEUTRAL, .8F, 1.25F, false);
            seenRolls = rolls;
        } else seenRolls = mount == null ? -1 : mount.rolls();
        roll = Mth.lerp(.18F, roll, wantRoll);
        fov = Mth.lerp(wantFov > fov ? .25F : .12F, fov, wantFov);
        shake = Mth.lerp(.3F, shake, wantShake);
    }

    /**
     * Degrees the rider's view tilts this frame (+ its left side down, as the body's bank): a share of the body's bank,
     * and through a barrel roll a swing toward it and back.
     */
    public static float cameraRoll(float partial) {
        var minecraft = Minecraft.getInstance();
        float tilt = Mth.lerp(partial, previousRoll, roll);
        if (minecraft.player != null && minecraft.player.getVehicle() instanceof DigimonEntity mount && mount.aerialMount() != null && mount.aerialMount().agility() != null) {
            float spin = mount.getSwimRoll(partial);
            if (spin != 0) tilt += 22 * Mth.sin(Mth.DEG_TO_RAD * spin * .5F) * Math.signum(spin);
        }
        return tilt;
    }

    /** One continuous lens through hover, cruise and dive. Zero slope at both joins. */
    public static float featheredFov(double speed, double cruise, double top) {
        double u = Math.clamp(speed / cruise, 0, 1);
        double v = Math.clamp((speed - cruise) / (top - cruise), 0, 1);
        return (float) (.047 * u * u * (3 - 2 * u) + .099 * v * v * (3 - 2 * v));
    }

    /** The view's widening with the flight's speed (a share to add to the field of view). */
    public static float fov(float partial) { return Mth.lerp(partial, previousFov, fov); }

    /** The view's shudder at the dive's top speeds (degrees, a fine high shake). */
    public static float[] shake(float partial) {
        if (shake < .01F) return null;
        float t = (Minecraft.getInstance().player == null ? 0 : Minecraft.getInstance().player.tickCount) + partial;
        return new float[]{shake * Mth.sin(t * 7.3F) * .6F, shake * Mth.cos(t * 9.1F) * .5F};
    }

    /** One short feather sound per downstroke, with a deeper note under load. */
    private static void featherStroke(DigimonEntity flyer) {
        if (flyer.isSilent() || !flyer.isAlive()) return;
        var grip = flyer.getOwner() instanceof net.minecraft.world.entity.player.Player player
                ? com.digicube.platform.Services.PLATFORM.glide(player) : null;
        boolean rescue = grip != null && grip.entity() == flyer.getId();
        float t = rescue ? level.getGameTime() - grip.start() - grip.approach() : flyer.flightLook().wing(1);
        boolean loaded = rescue && t >= 0;
        float period = flyer.getLocomotion().flight().timing().loopTicks();
        if (loaded) {
            int phase = (int) t % 28;
            if (phase != 0 && phase != 6 && phase != 14 && phase != 22) return;
        } else {
            float previous = rescue ? t - 1 : flyer.flightLook().wing(0);
            if (Math.floor(previous / period) == Math.floor(t / period)) return;
        }
        float pitch = (loaded ? .88F : 1.08F) + .09F * flyer.getRandom().nextFloat();
        level.playLocalSound(flyer.getX(), flyer.getY() + .7, flyer.getZ(), SoundEvents.PARROT_FLY,
                SoundSource.NEUTRAL, loaded ? .36F : .23F, pitch, false);
    }

    /**
     * A flyer's wings: a buzz that follows it, its pitch and its loudness by how hard the wings work, hushed as they fold
     * for a dive or are swept back through a pounce (a horn's ram: the strike is heard, not the wings).
     */
    private static final class Wings extends AbstractTickableSoundInstance {
        private final DigimonEntity flyer;
        private final float depth;
        private float hush;

        Wings(DigimonEntity flyer) {
            super(SoundEvents.BEE_LOOP, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
            this.flyer = flyer;
            this.looping = true;
            this.delay = 0;
            this.volume = 0;
            // a big body's wings beat deeper
            this.depth = (float) Mth.clamp(1.2 - flyer.getBbHeight() * .17, .45, 1);
            this.x = flyer.getX(); this.y = flyer.getY(); this.z = flyer.getZ();
        }

        @Override public void tick() {
            if (flyer.isRemoved() || !flyer.isAlive() || flyer.neverLands() || flyer.getLocomotion().softWingbeats()
                    || !flyer.getFlightPhase().airborne()) { stop(); return; }
            this.x = flyer.getX(); this.y = flyer.getY() + flyer.getBbHeight() * .6; this.z = flyer.getZ();
            var look = flyer.flightLook();
            float power = look.power(1), dive = look.dive(1);
            var attack = flyer.getAnimatingAttack();
            boolean ram = attack != null && attack.kind() == com.digicube.digimon.DigimonAttack.Kind.POUNCE && flyer.attackAnimationState.isStarted()
                    && flyer.attackAnimationState.getTimeInMillis(flyer.tickCount) / 50F < attack.durationTicks();
            hush = Mth.lerp(.45F, hush, ram ? 1 : 0);
            this.pitch = depth * (.85F + .45F * power) * (1 - .25F * dive);
            this.volume = Mth.clamp((.35F + .55F * power) * (1 - .6F * dive) * (1 - .85F * hush), 0, 1);
        }

        @Override public boolean canStartSilent() { return true; }
    }

    /** A single spatial loop follows the wake, then the actual travelling front, including behind the rider. */
    private static final class Current extends AbstractTickableSoundInstance {
        private final DigimonEntity body;
        private final boolean funnel;

        Current(DigimonEntity body, boolean funnel) {
            super(funnel ? DCSounds.STORM_ROLL : DCSounds.STORM_RISE, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
            this.body = body;
            this.funnel = funnel;
            looping = true;
            volume = 0;
            tick();
        }

        @Override public boolean canStartSilent() { return true; }

        @Override public void tick() {
            var f = body.windFrame();
            if (body.isRemoved() || !body.isAlive() || body.level()!=level || f==null || f.path().empty()
                    || (funnel ? f.distance()<0 : f.pose().draw()<0)) {
                volume = volume*.46F;
                if (volume<.015F) stop();
                return;
            }
            var path = f.path();
            var point = path.at(funnel ? f.distance() : Math.max(0,path.length()-1.25));
            x = point.x;
            y = point.y + (funnel ? .9 : 0);
            z = point.z;
            float size = (float)WindVortex.maturity(path.length());
            if (funnel) {
                float fade = Math.clamp(1-(float)(f.distance()-path.length())/(WindVortex.DISSOLVE*.1F),0,1);
                pitch = f.pose().quick() ? 1.24F : 1.03F-.20F*size;
                volume = Mth.lerp(.51F,volume,fade*(f.pose().quick() ? .38F : .60F+.33F*size));
            } else {
                float pace = Math.clamp(body.flightLook().speed(1)/.95F,0,1);
                float bend = Math.clamp(Math.abs(f.bank())/40,0,1);
                float charge = .58F*size + .42F*f.pose().draw()/WindCombat.DRAW;
                pitch = Mth.lerp(.21F,pitch,.71F+.34F*charge+.16F*pace+.15F*bend);
                volume = Mth.lerp(.23F,volume,.105F+.33F*charge+.10F*bend+.07F*pace);
            }
        }
    }

    /** The rush of air past the local rider: louder and higher with the speed. */
    private static final class Wind extends AbstractTickableSoundInstance {
        private final DigimonEntity mount;

        Wind(DigimonEntity mount) {
            super(SoundEvents.ELYTRA_FLYING, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            this.mount = mount;
            this.looping = true;
            this.delay = 0;
            this.volume = 0;
            this.relative = true;
        }

        @Override public void tick() {
            var player = Minecraft.getInstance().player;
            if (mount.isRemoved() || player == null || player.getVehicle() != mount || !mount.getFlightPhase().airborne()) { stop(); return; }
            float speed = mount.flightLook().speed(1);
            double cruise = mount.aerialMount().cruiseSpeed();
            float share = (float) Mth.clamp((speed - cruise * .5) / (mount.aerialMount().agility().maxSpeed() - cruise * .5), 0, 1);
            this.volume = share * share * .9F;
            this.pitch = .7F + .6F * share;
        }

        @Override public boolean canStartSilent() { return true; }
    }
}
