package com.digicube.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashSet;
import java.util.Set;

final class WindTargets {
    private WindTargets() {}

    /** Include the reachable end of a long body even if its parent box is outside the search. */
    static Set<LivingEntity> nearby(ServerLevel level, DigimonEntity caster, AABB area) {
        var targets = new LinkedHashSet<LivingEntity>();
        for (var entity : level.getEntities(caster, area, e -> e instanceof LivingEntity || e instanceof DigimonPart)) {
            LivingEntity other = DigimonPart.livingOf(entity);
            if (other != null && other != caster && other.isAlive() && !other.isSpectator() && !caster.hasPassenger(other)
                    && !caster.isAllyOf(other) && caster.canStrike(other)
                    && (caster.rider() != null || caster.fightsWith(other))) targets.add(other);
        }
        return targets;
    }

    static boolean clear(DigimonEntity caster, Vec3 from, Vec3 to) {
        return caster.level().clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,caster))
                .getType() == HitResult.Type.MISS;
    }

    /** Planted heavy armour deflects the cutting edge. Moving a target off the ground removes that support. */
    static float penetration(LivingEntity target) {
        if (!target.onGround()) return 1;
        double plating = Math.clamp((target.getAttributeValue(Attributes.ARMOR)-5)/4,0,1);
        return (float)(1-.42*plating*plating*plating);
    }

    static double response(LivingEntity target) {
        return 1 - Math.clamp(target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE),0,1);
    }

    static Vec3 closest(AABB box, Vec3 p) {
        return new Vec3(Math.clamp(p.x,box.minX,box.maxX),Math.clamp(p.y,box.minY,box.maxY),
                Math.clamp(p.z,box.minZ,box.maxZ));
    }

    /** Distance from the surface of the nearest exposed part. */
    static float falloff(double gap, double core, double reach, double minimum) {
        return (float)(1-(1-minimum)*Math.clamp((gap-core)/(reach-core),0,1));
    }

    static Vec3 flat(Vec3 v) { return new Vec3(v.x, 0, v.z); }
    static Vec3 tangent(Vec3 radial, int sign) { return new Vec3(-radial.z*sign,0,radial.x*sign); }
}
