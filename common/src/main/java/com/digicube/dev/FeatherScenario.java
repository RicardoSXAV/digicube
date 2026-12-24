package com.digicube.dev;

import com.digicube.Constants;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.entity.DigimonEntity;
import com.digicube.entity.FireFeatherEntity;
import com.digicube.entity.ai.AerialInput;
import com.digicube.entity.ai.FlightPhase;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/** Actual collisions, damage, ignition, rider input and autonomous flight on the same level. */
final class FeatherScenario {
    private static final Vec3 START = new Vec3(.5, 250, .5);
    private static final AABB BOX = new AABB(-18, 247, -16, 19, 302, 40);
    private static final String[] CASES = {"near", "far", "dodge", "wall", "expiry", "ground", "ground_down", "hover", "hover_down", "away", "up", "dive", "high", "sortie", "solo", "foreign", "shield", "moving", "manual"};
    private static int index, time, near, planted, detonated, shots, flaps, aiShots, aiFlaps, aiIgnitions;
    private static boolean done, flying, fired, low, blocked;
    private static DigimonEntity bird, target, ally, other;
    private static ServerPlayer rider;
    private static double bottom, rise, before, fastest;
    private static boolean waveSeen;

    private static boolean singleStroke(String name) {
        return switch (name) {
            case "ground_down", "hover", "hover_down", "away", "up", "high" -> true;
            default -> false;
        };
    }
    private static final Set<Integer> seen = new HashSet<>(), bursts = new HashSet<>(), rooted = new HashSet<>();

    static void tick(ServerLevel level) {
        if (done) return;
        try {
            if (bird == null) {
                for (int x = -2; x <= 1; x++) for (int z = -1; z <= 2; z++) level.setChunkForced(x, z, true);
                for (int x = -17; x <= 17; x++) for (int z = -14; z <= 38; z++)
                    level.setBlock(new BlockPos(x, 249, z), Blocks.STONE.defaultBlockState(), 2);
                level.getServer().tickRateManager().requestGameToSprint(2400);
                level.getEntities((Entity) null, BOX).forEach(Entity::discard);
                start(level);
            }
            run(level, CASES[index]);
        } catch (RuntimeException | AssertionError e) {
            Constants.LOG.error("[scenario] FAIL birdramon_combat_checks {} t={}", CASES[index], time, e);
            finish(level);
        }
    }

    private static DigimonEntity spawn(ServerLevel level, String name, Vec3 pos, int side) {
        var mob = DigimonEntity.spawnWild(level, DigimonSpeciesRegistry.getOrThrow(Constants.id(name)), 20, pos);
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);
        mob.setHealth(mob.getMaxHealth());
        mob.setPersistenceRequired();
        mob.joinBattleSide(side);
        mob.setYRot(0);
        mob.yBodyRot = mob.yHeadRot = 0;
        return mob;
    }

    private static void start(ServerLevel level) {
        String name = CASES[index];
        time = planted = detonated = shots = flaps = 0;
        flying = fired = low = blocked = false;
        other = null;
        rooted.clear();
        bottom = 100;
        rise = before = fastest = 0;
        waveSeen = false;
        seen.clear();
        bursts.clear();
        for (int x = -8; x <= 8; x++) for (int y = 250; y <= 255; y++)
            level.setBlock(new BlockPos(x, y, 3), Blocks.AIR.defaultBlockState(), 2);
        bird = spawn(level, "birdramon", START, 1);
        target = spawn(level, "agumon", START.add(0, 0, switch (name) {
            case "near" -> 3;
            case "far", "dodge" -> 14;
            case "expiry", "high" -> 12;
            default -> 6;
        }), 2);
        ally = spawn(level, "agumon", START.add(1.25, 0, 2.0), 1);
        target.setNoAi(true);
        ally.setNoAi(true);
        if (name.equals("foreign")) other = spawn(level, "birdramon", START.add(-2, 0, 1), 1);
        if (name.equals("manual")) bird.setManual(bird.speciesAttacks().get(1), true);
        if (name.equals("ground") || name.equals("dive") || singleStroke(name)) {
            rider = LocomotionScenario.join(level, "WingCheck", START);
            rider.setGameMode(GameType.CREATIVE);
            bird.seatScenarioRider(rider);
            check(rider.startRiding(bird, true, true), "mount");
            bird.driveScenarioRider(true, false);
        }
    }

    private static void run(ServerLevel level, String name) {
        int t = ++time;
        boolean ai = name.equals("sortie") || name.equals("manual") || name.equals("moving");
        if (name.equals("moving")) target.snapTo(.5 + Math.sin(t * .062) * 2.7, 250, 6.5, 0, 0);
        boolean high = name.equals("high");
        boolean dive = name.equals("dive") || high;
        boolean aloft = singleStroke(name) && !name.equals("ground_down") || dive;
        if (ai) {
            if (t >= 4) bird.setTarget(target);
            if (bird.getFlightPhase() == FlightPhase.FLYING) flying = true;
        } else if (rider == null) {
            bird.setTarget(null);
            bird.getNavigation().stop();
            if (t == 6) {
                bird.readyAttacks();
                bird.startAttack(bird.speciesAttacks().get(name.equals("solo") ? 1 : 0), target);
                check(bird.isAttacking(), "ground start");
            }
            if (other != null) {
                other.setTarget(null);
                other.getNavigation().stop();
                if (t == 34) {
                    other.readyAttacks();
                    other.startAttack(other.speciesAttacks().get(1), target);
                    check(other.isAttacking(), "other wave");
                }
            }
            if (t == 34 && name.equals("shield")) {
                before = target.getHealth();
                bird.startAttack(bird.speciesAttacks().get(1), target);
                check(bird.isAttacking(), "wave before wall");
            }
            if (t == 17 && name.equals("wall") || t == 36 && name.equals("shield")) {
                for (int x = -8; x <= 8; x++) for (int y = 250; y <= 255; y++)
                    level.setBlock(new BlockPos(x, y, 3), Blocks.STONE.defaultBlockState(), 2);
            }
            if (t == 18 && (name.equals("dodge") || name.equals("expiry"))) target.snapTo(7, 250, 14.5, 0, 0);
        } else {
            check(rider.getVehicle() == bird, "rider lost");
            if (t == 4 && aloft) {
                bird.snapTo(.5, high ? 279 : dive ? 259 : 255, .5, 0, 0);
                bird.setFlightPhase(FlightPhase.FLYING);
                bird.setNoGravity(true);
                if (dive) bird.setDeltaMovement(0, high ? -.92 : -.54, .12);
                else {
                    bird.setDeltaMovement(Vec3.ZERO);
                    target.setNoGravity(true);
                    target.snapTo(.5, name.equals("hover_down") ? 250 : name.equals("up") ? 260 : 255,
                            name.equals("away") ? -4.5 : name.equals("hover_down") ? 1 : 4.5, 0, 0);
                }
            }
            // A new descent after laying the field. A steep look alone must never start a plunge.
            if (name.equals("dive") && t == 29) bird.setDeltaMovement(0, -.69, .32);
            boolean descending = dive && (t >= 4 && t < 9 || t >= 29 && t <= 32);
            rider.setYRot(0);
            rider.setXRot(high ? 87 : (float) Math.toDegrees(Math.atan2(rider.getEyeY() - target.getY(.5), Math.max(.01, target.getZ() - rider.getZ()))));
            if (name.endsWith("_down")) rider.setXRot(85);
            if (name.equals("hover") || name.equals("away")) rider.setXRot(0);
            if (name.equals("up")) rider.setXRot(-47);
            bird.aerialRiding().accept(new AerialInput(false, false, false, descending));
            bird.driveScenarioRider(true, descending);
            if (t == 6) {
                bird.readyAttacks();
                check(bird.scenarioRiderCast(rider, singleStroke(name) ? 1 : 0), "mounted first cast");
            }
            if (!singleStroke(name) && t == 32) {
                check(planted > 0, "misses never planted");
                before = target.getHealth();
                check(bird.scenarioRiderCast(rider, 1), "mounted second cast " + bird.getFlightPhase());
            }
        }
        var active = bird.getActiveAttack();
        boolean casting = active != null;
        if (casting && !fired) {
            if (active.isRanged()) shots++;
            else flaps++;
            Constants.LOG.info("[wing] {} t={} {} y={} phase={}", name, t, active.id(), bird.getY(), bird.getFlightPhase());
        }
        fired = casting;
        if (flaps > 0 && rider != null) {
            if (casting) {
                var expected = dive ? com.digicube.entity.WingStroke.DIVE : name.endsWith("_down")
                        ? com.digicube.entity.WingStroke.DOWN : com.digicube.entity.WingStroke.FORWARD;
                check(bird.wingStroke() == expected, "stroke " + bird.wingStroke() + " step " + bird.aerialRiding().lastStep());
            }
            fastest = Math.max(fastest, -bird.getDeltaMovement().y);
            bottom = Math.min(bottom, bird.getY() - 250);
            rise = Math.max(rise, bird.getY() - 250 - bottom);
        }
        int live = 0;
        for (var f : level.getEntitiesOfClass(FireFeatherEntity.class, BOX)) {
            if (f.phase() == FireFeatherEntity.Phase.WAVE) {
                waveSeen = true;
                low |= f.getY() < 251.5;
                if (rider != null) {
                    check(f.front().ring() == (dive || name.equals("ground_down")), "wave plane");
                    if (name.equals("hover_down")) check(f.front().axis().y < -.98, "downward front");
                    if (name.equals("up")) check(f.front().axis().y > .5, "upward front");
                }
                blocked |= (f.openSectors() & 1) == 0;
                continue;
            }
            seen.add(f.getId());
            if (f.phase() == FireFeatherEntity.Phase.PLANTED) { live++; rooted.add(f.getId()); }
            if (f.phase() == FireFeatherEntity.Phase.BURST && bursts.add(f.getId()) && rooted.contains(f.getId())) detonated++;
        }
        planted = Math.max(planted, live);
        check(ally.getHealth() == ally.getMaxHealth(), "friendly fire");
        if (t < (ai ? 240 : name.equals("expiry") ? 182 : 78)) return;
        double damage = target.getMaxHealth() - target.getHealth();
        Constants.LOG.info("[wing] {} shots={} waves={} total={} bursts={} planted={} detonated={} damage={} min={} rise={} z={}",
                name, shots, flaps, seen.size(), bursts.size(), planted, detonated, damage, bottom, rise, bird.getZ());
        if (singleStroke(name)) check(waveSeen && flaps == 1 && shots == 0, "single stroke");
        if (!ai && !singleStroke(name) && !name.equals("solo")) check(seen.size() == 8, "eight feathers");
        switch (name) {
            case "near" -> { near = bursts.size(); check(near >= 2 && damage > 0, "near contact"); }
            case "far" -> check(bursts.size() < near, "spread at distance");
            case "dodge", "wall" -> check(damage == 0 && planted > 0, "cover or dodge");
            case "expiry" -> check(planted == 8 && live == 0 && damage == 0, "expiry");
            case "ground" -> check(bird.getZ() < -.5 && low && detonated > 0 && target.getHealth() < before, "ground combo");
            case "ground_down" -> check(low && rise > .55 && Math.abs(bird.getZ() - .5) < .4 && damage > 0, "vertical ground stroke");
            case "hover" -> check(!low && bottom > 4.8 && bird.getZ() < -1 && damage > 0, "level airborne shot");
            case "hover_down" -> check(!low && bottom > 4.8 && rise > 1.6 && damage > 0, "down without diving");
            case "up" -> check(!low && bottom > 2 && damage > 0, "upward shot");
            case "away" -> check(!low && bottom > 4.8 && damage == 0, "enemy behind the fan");
            case "high", "dive" -> check(low && bottom < 1 && rise > 2 && (high ? fastest > 1.7 : detonated > 0), "dive and pullout");
            case "solo" -> check(low && damage > 0 && damage < 15 && detonated == 0, "low wave damage");
            case "foreign" -> check(low && planted > 0 && live == planted && detonated == 0, "other caster's field");
            case "shield" -> check(low && blocked && target.getHealth() == before && live > 0, "wave behind wall");
            case "manual" -> check(shots >= 2 && flaps == 0 && detonated == 0, "manual attack spent");
            case "moving" -> check(flying && shots >= 2 && flaps >= 1 && detonated > 0 && damage > 0, "moving prey");
            case "sortie" -> check(flying && shots >= 2 && flaps >= 1 && detonated > 0 && damage > 0, "autonomous combo");
        }
        if (name.equals("sortie")) {
            aiShots = shots;
            aiFlaps = flaps;
            aiIgnitions = detonated;
        }
        leave(level);
        level.getEntities((Entity) null, BOX).forEach(Entity::discard);
        if (++index == CASES.length) {
            Constants.LOG.info("[scenario] PASS birdramon_combat_checks cases={} near={} aiShots={} aiFlaps={} ignited={}", index, near, aiShots, aiFlaps, aiIgnitions);
            finish(level);
        } else start(level);
    }

    private static void leave(ServerLevel level) {
        if (rider != null) {
            rider.stopRiding();
            LocomotionScenario.leave(level, rider);
            rider = null;
        }
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new IllegalStateException(reason);
    }

    private static void finish(ServerLevel level) {
        done = true;
        leave(level);
        level.getServer().halt(false);
    }
}
