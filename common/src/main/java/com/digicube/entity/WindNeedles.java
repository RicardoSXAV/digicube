package com.digicube.entity;

import com.digicube.digimon.DigimonAttack;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.digicube.entity.WindTargets.*;

/** Two independent swept missiles. The shared budget is per body, not per part or per wing. */
final class WindNeedles {
    static final double SPEED = .82, CROSS = 3.5;
    private static final double WIDTH = 1.05;
    private final double crossing;
    private final DigimonEntity owner;
    private final DigimonAttack move;
    private final Vec3 center, direction, push;
    private final boolean diving;
    private final int releaseBank;
    private final Set<Integer> cut = new HashSet<>(), gust = new HashSet<>();
    private final Shot left, right;

    WindNeedles(DigimonEntity body, DigimonAttack move, WindRig rig, Vec3 aim, float bank, Vec3 velocity) {
        owner = body;
        this.move = move;
        center = body.position().add(0,.8,0);
        diving = velocity.y < -.28 && -velocity.y > velocity.length()*.48;
        direction = (diving ? velocity : aim).normalize();
        // Keep the free-aim and dive crossing. An aimed volley meets at the observed depth at release.
        crossing = !diving && aim.length()>1.1 && aim.length()<move.range() ? Math.clamp(aim.length(),2.2,5) : CROSS;
        releaseBank = diving ? 0 : Math.round(bank);
        Vec3 ahead = flat(direction).normalize();
        if (ahead.lengthSqr()<.01) ahead = Vec3.directionFromRotation(0,body.getYRot());
        push = Math.abs(bank) > 9 && !diving ? tangent(ahead,bank > 0 ? -1 : 1) : ahead;
        left = new Shot(rig.port(0));
        right = new Shot(rig.port(1));
    }

    void tick(ServerLevel level) { left.tick(level); right.tick(level); }
    List<WindFrame.Needle> view() { return List.of(left.view(),right.view()); }
    boolean done() { return left.fade > 5 && right.fade > 5; }

    static float strength(double range) { return (float)Math.clamp((6-range)*.5,0,1); }

    private final class Shot {
        private final Vec3 start, step;
        private Vec3 at;
        private int impact, fade, age;

        Shot(Vec3 wing) {
            start = at = wing;
            step = center.add(direction.scale(crossing)).subtract(wing).normalize().scale(SPEED);
            // A wing outside a passage cannot fire through its wall.
            if (!clear(owner,center,wing)) impact = 2;
        }

        WindFrame.Needle view() { return new WindFrame.Needle(start,at,impact,impact == 0 ? age : fade,releaseBank); }

        void tick(ServerLevel level) {
            if (impact != 0) { fade++; return; }
            age++;
            Vec3 next = at.add(step);
            double reach = next.subtract(center).dot(direction);
            if (reach > move.range()) next = at.lerp(next,Math.clamp(1-(reach-move.range())/Math.max(.01,step.dot(direction)),0,1));
            var block = level.clip(new ClipContext(at,next,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,owner));
            Vec3 end = block.getLocation(), to = end;
            boolean blocked = block.getType()==HitResult.Type.BLOCK;
            double nearest = at.distanceToSqr(end) + (blocked ? 0 : 1e-6);
            double gap = WIDTH;
            LivingEntity hit = null;
            AABB sweep = new AABB(at,end).inflate(WIDTH);
            for (var target : nearby(level,owner,sweep)) {
                for (var box : HitParts.of(target)) {
                    if (!sweep.intersects(box)) continue;
                    // Wait for closest approach instead of spending a direct shot on its leading edge.
                    // The distance to a box is convex along this segment. Bisect only a possible graze.
                    var core = box.inflate(.14);
                    Vec3 p = core.contains(at) ? at : core.clip(at,end).orElse(null);
                    if (p==null) {
                        if (!blocked && reach<move.range() && closest(box,end).subtract(end).dot(step)>0) continue;
                        Vec3 lo = at, hi = end;
                        for (int i=0; i<5; i++) {
                            Vec3 mid = lo.lerp(hi,.5);
                            if (closest(box,mid).subtract(mid).dot(step)>0) lo = mid;
                            else hi = mid;
                        }
                        p = lo.lerp(hi,.5);
                    }
                    double along = at.distanceToSqr(p);
                    Vec3 contact = closest(box,p);
                    double off = p.distanceTo(contact);
                    if (along>=nearest || off>WIDTH || !clear(owner,p,contact.lerp(box.getCenter(),.1))) continue;
                    hit = target;
                    to = p;
                    nearest = along;
                    gap = off;
                }
            }
            at = to;
            // Range is measured downrange. The first four blocks include the wide inward sweep from each wing.
            float power = strength(at.subtract(center).dot(direction));
            if (power <= 0 || age > 14 || !level.getWorldBorder().isWithinBounds(net.minecraft.core.BlockPos.containing(at))) {
                impact = 3;
            } else if (hit != null) {
                boolean first = cut.add(hit.getId());
                // A broad target can catch both near the wrists, well before the crossing.
                float bonus = Math.clamp(.27F - Math.max(0,hit.getBbWidth()-1.35F)*.17F,.14F,.27F);
                float damage = power*falloff(gap,.24,WIDTH,.30);
                if (owner.windCombat().impact(level,move,hit,at,penetration(hit)*damage*(first ? 1 : bonus))) {
                    double impulse = response(hit)*power*falloff(gap,.24,WIDTH,.27);
                    Vec3 shove = push.scale(first ? .62 : .10).add(0,first && hit.onGround() ? .14 : 0,0);
                    hit.setDeltaMovement(hit.getDeltaMovement().add(shove.scale(impulse)));
                    hit.hurtMarked = true;
                }
                impact = 1;
            } else if (block.getType() == HitResult.Type.BLOCK) {
                impact = 2;
                if (diving && block.getDirection() == Direction.UP) {
                    impact = 4;
                    Vec3 origin = at.add(0,.08,0);
                    for (var e : nearby(level,owner,new AABB(origin,origin).inflate(1.55,.85,1.55))) {
                        Vec3 out = flat(e.position().subtract(origin));
                        if (out.length() > 1.55 || cut.contains(e.getId()) || !clear(owner,origin,e.getBoundingBox().getCenter())
                                || !gust.add(e.getId())) continue;
                        if (owner.hitWithAttack(level,move,e,at,.18F*power,0)) {
                            e.setDeltaMovement(e.getDeltaMovement().add(out.normalize().scale(.14*power*response(e))));
                            e.hurtMarked = true;
                        }
                    }
                }
            }
        }
    }
}
