package com.digicube.entity;

import com.digicube.digimon.DigimonAttack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.digicube.entity.WindTargets.*;

/** A travelling pressure field. Victims retain steering, collisions, facing and all attack inputs. */
public final class WindVortex {
    public static final double SPEED = .70;
    public static final int DISSOLVE = 9;

    /** Shape grows continuously. The thin outer vanes never extend a hit down to a distant floor. */
    public static double maturity(double length) {
        double t = Math.clamp(length / 18, 0, 1);
        return t*t*(3-2*t);
    }

    public static double height(boolean tap, double length) { return tap ? 2.45 : 3.35 + 2.65*maturity(length); }
    public static double radius(boolean tap, double length) { return tap ? 1.12 : 1.58 + .92*maturity(length); }

    private final DigimonEntity owner;
    private final DigimonAttack move;
    private final WindPath route;
    private final boolean quick;
    private final int sign;
    private final Set<Integer> struck = new HashSet<>();
    private final Map<Integer, Double> pull = new HashMap<>();
    private final Map<LivingEntity, Orbit> orbits = new HashMap<>();
    private final int duration;
    private int tick;
    private double distance;
    private Vec3 previous;
    private LivingEntity expelled;
    private Vec3 exit = Vec3.ZERO;
    private int exitTick = -100;

    public WindVortex(DigimonEntity owner, DigimonAttack move, WindPath path, int sign, boolean quick) {
        this.owner = owner;
        this.move = move;
        route = path;
        this.sign = sign;
        this.quick = quick;
        duration = quick ? 9 : Math.max(10,(int)Math.ceil(path.length()/SPEED));
        previous = route.at(0);
    }

    public boolean done() { return tick > duration + DISSOLVE && orbits.isEmpty(); }
    double progress() { return tick > duration ? route.length() + (tick-duration)*.1 : distance; }
    Vec3 forecast(LivingEntity prey) {
        if (orbits.containsKey(prey)) return orbits.get(prey).tangent().scale(.95);
        return prey == expelled && owner.tickCount-exitTick < 8 ? exit.scale(.5) : null;
    }

    public void tick(ServerLevel level) {
        if (tick <= duration) {
            distance = route.length() * tick / duration;
            Vec3 center = route.at(distance);
            // Advance in short steps so even a skim along the corner of a small target is counted.
            int steps = Math.max(1,(int)Math.ceil(center.distanceTo(previous)/.19));
            if (clear(owner,previous,center) && level.getWorldBorder().isWithinBounds(new AABB(center,center).inflate(.1))) {
                Vec3 travel = flat(route.tangent(distance));
                for (var foe : nearby(level,owner,new AABB(previous,center).inflate(2.6))) {
                    if (struck.contains(foe.getId())) continue;
                    var parts = HitParts.of(foe);
                    for (int i=1; i<=steps; i++) {
                        if (affect(level,foe,parts,previous.lerp(center,(double)i/steps),travel,i==steps)) break;
                    }
                }
            }
            previous = center;
        }
        orbits.entrySet().removeIf(entry -> !entry.getValue().step(entry.getKey()));
        tick++;
    }

    private boolean affect(ServerLevel level, LivingEntity foe, List<AABB> parts, Vec3 center, Vec3 travel, boolean attract) {
        double range = quick ? 1.65 : 2.55, core = quick ? .86 : 1.18;
        double edge = quick ? 1.55 : 2.4;
        double distance = Double.POSITIVE_INFINITY;
        Vec3 contact = null;
        for (AABB box : parts) {
            if (box.maxY < center.y-(quick ? 1.18 : 1.48) || box.minY > center.y+(quick ? .9 : 1.55+.82*maturity(route.length()))) continue;
            Vec3 near = closest(box,center);
            double d = near.subtract(center).horizontalDistance();
            if (d < distance && d <= range && clear(owner,center,near.lerp(box.getCenter(),.15))) {
                distance = d;
                contact = near;
            }
        }
        if (contact == null) return false;
        int id = foe.getId();
        boolean resistant = foe instanceof DigimonEntity body && body.windGrace();
        // Do not spend the single hit on the leading fringe when the core is still approaching.
        boolean closing = contact.subtract(center).dot(travel) > .02;
        if (distance > edge || distance > .35 && closing && (tick < duration || !attract)) {
            if (distance<=core || !attract || resistant) return false;
            Vec3 inward = flat(center.subtract(foe.position())).normalize();
            double left = .15 - pull.getOrDefault(id,0.);
            double amount = Math.min(left,(quick ? .009 : .023)*response(foe)*(range-distance)/(range-core));
            if (amount > 0) {
                foe.setDeltaMovement(foe.getDeltaMovement().add(inward.scale(amount)));
                foe.hurtMarked = true;
                pull.merge(id,amount,Double::sum);
            }
            return false;
        }
        // Record the body once, including a blocked blow. A loop in the ribbon cannot retry it.
        struck.add(id);
        float power = quick ? .78F : 1 + .20F*(float)maturity(route.length());
        power *= falloff(distance,.35,edge,.30);
        if (owner.windCombat().impact(level,move,foe,contact,power*penetration(foe))
                && distance<=core && !resistant && response(foe) > 0 && !foe.isPassenger()) {
            if (foe instanceof DigimonEntity body) body.windGrace(32);
            orbits.put(foe,new Orbit(foe,center));
        }
        return true;
    }

    private final class Orbit {
        private final int total = quick ? 6 : 12;
        private final double startY;
        private Vec3 radial, axis;
        private int age;
        private double budget;

        Orbit(LivingEntity prey, Vec3 center) {
            startY = prey.getY();
            axis = center;
            radial = flat(prey.position().subtract(axis)).normalize();
            if (radial.lengthSqr() < .1) radial = WindTargets.tangent(flat(route.tangent(distance)).normalize(),sign);
            if (radial.lengthSqr() < .1) radial = new Vec3(1,0,0);
            budget = (quick ? .85 : 1.68)*response(prey);
        }

        Vec3 tangent() { return WindTargets.tangent(radial,sign); }

        boolean step(LivingEntity prey) {
            if (!prey.isAlive() || prey.level()!=owner.level() || owner.isAllyOf(prey) || prey.isPassenger()
                    || !clear(owner,axis,prey.getBoundingBox().getCenter())) return false;
            Vec3 v = prey.getDeltaMovement();
            double weight = response(prey);
            if (age >= total) {
                exit = tangent().scale((quick ? .13 : .245)*weight);
                prey.setDeltaMovement(v.add(exit));
                prey.hurtMarked = true;
                exitTick = owner.tickCount;
                expelled = prey;
                return false;
            }
            // A moving local eddy follows a fraction of the front and sheds its passenger after a third turn.
            Vec3 drift = flat(previous.subtract(axis)).scale(.024);
            if (drift.length() > .041) drift = drift.normalize().scale(.041);
            axis = axis.add(drift);
            Vec3 offset = flat(prey.position().subtract(axis));
            if (offset.length() > 2.7) return false;
            double angle = Math.toRadians(quick ? 13 : 10);
            radial = radial.scale(Math.cos(angle)).add(tangent().scale(Math.sin(angle)));
            Vec3 steer = radial.scale(quick ? .47 : .64).subtract(offset).scale(.42).add(drift);
            double allowance = budget / (total-age);
            if (steer.length() > allowance) steer = steer.normalize().scale(allowance);
            budget -= steer.length();
            double lift = age < (quick ? 2 : 5) && prey.getY() < startY+.38 && v.y < .1 ? .083*weight : 0;
            // Never set a position or yaw. Preserve voluntary velocity and let vanilla integrate the impulse.
            Vec3 next = flat(v).scale(1-.58*weight).add(steer);
            prey.setDeltaMovement(next.x,Math.max(v.y, lift > 0 ? lift : v.y),next.z);
            prey.hurtMarked = true;
            age++;
            return true;
        }
    }
}
