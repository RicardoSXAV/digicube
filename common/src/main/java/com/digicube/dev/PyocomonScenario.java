package com.digicube.dev;

import com.digicube.Constants;
import com.digicube.digimon.DigimonAttack;
import com.digicube.digimon.DigimonGait;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.entity.AttackGeometry;
import com.digicube.entity.DigimonEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Yokomon on the real clock. Each attack case casts twice at a body of one of three sizes, from eight headings, standing
 * and drifting aside: one hit a cast, the cooldown kept, and Petal Slam's hop carries the body no farther than its
 * travel and never into the victim; invulnerable, interrupted, lost and distant targets take nothing. Then it walks:
 * strolling it steps on its roots, following it hops, and neither asks for a cadence its gait cannot play.
 */
final class PyocomonScenario {
    private record Case(String move, String target, int yaw, double speed, String boundary) {}
    private record Pace(String name, double modifier, boolean hops) {}
    private static final List<Case> CASES = new ArrayList<>();
    private static final List<Pace> PACES = List.of(new Pace("stroll", 0, false), new Pace("follow", 1.15, true), new Pace("panic", 1.4, true));
    static {
        for (String move : new String[]{"petal_slam", "bubble_blow"}) {
            for (String target : new String[]{"koromon", "agumon", "golemon"})
                for (int yaw = 0; yaw < 360; yaw += 45) for (double speed : new double[]{0, -.005, .005})
                    CASES.add(new Case(move, target, yaw, speed, ""));
            for (String boundary : new String[]{"invulnerable", "interrupt", "lost", "range"})
                CASES.add(new Case(move, "agumon", 0, 0, boundary));
        }
    }
    private static final Vec3 ORIGIN = new Vec3(.5, CombatScenario.FLOOR_Y, .5);
    private static final AABB ARENA = new AABB(-16, 294, -16, 16, 312, 16);
    /** Petal Slam's hop, blocks, and what its drive may add in its last tick. */
    private static final double HOP = .5, SLACK = .06;
    /** The hop's share made by the first tick it can land on a body, which ends the drive. */
    private static final double SPENT = .3;
    private static int index = -1, pace = -1, ticks, hits, passed, failed;
    private static boolean initialized, done;
    private static DigimonEntity caster, target;
    private static DigimonAttack attack;
    private static Vec3 start, from;
    private static float health;
    /** How far the hop carried it, the room there was ahead of it, and the worst of every case. */
    private static double carried, room, farthest, deepest;

    private PyocomonScenario() {}

    static void tick(ServerLevel level) {
        if (done) return;
        try {
            if (!initialized) {
                initialized = true;
                for (int x = -1; x <= 0; x++) for (int z = -1; z <= 0; z++) level.setChunkForced(x, z, true);
                CombatScenario.build(level, "flat");
                level.getServer().tickRateManager().requestGameToSprint(30000);
                next(level);
            } else if (pace >= 0) walk(level);
            else observe(level);
        } catch (RuntimeException | AssertionError e) {
            failed++;
            Constants.LOG.error("[pyocomon-case] aborted at {}", pace >= 0 ? PACES.get(pace) : CASES.get(index), e);
            finish(level);
        }
    }

    private static void next(ServerLevel level) {
        level.getEntities((Entity) null, ARENA).forEach(Entity::discard);
        if (++index == CASES.size()) {
            Constants.LOG.info(String.format(Locale.ROOT, "[pyocomon-case] %d of %d casts passed; Petal Slam carried it %.2f blocks at most, its body %.3f into a victim at most",
                    passed, CASES.size(), farthest, deepest));
            nextPace(level);
            return;
        }
        var c = CASES.get(index);
        ticks = hits = 0;
        carried = 0;
        caster = DigimonEntity.spawnWild(level, DigimonSpeciesRegistry.getOrThrow(Constants.id("pyocomon")), 20, ORIGIN);
        target = DigimonEntity.spawnWild(level, DigimonSpeciesRegistry.getOrThrow(Constants.id(c.target)), 20, ORIGIN.add(0, 0, 2));
        target.setNoAi(true);
        for (var mob : List.of(caster, target)) {
            mob.setNoGravity(true);
            mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);
            mob.setHealth(mob.getMaxHealth());
        }
        attack = caster.getSpecies().orElseThrow().attacks().stream().filter(a -> a.id().getPath().equals(c.move)).findFirst().orElseThrow();
        health = target.getHealth();
        start = target.position();
    }

    private static void observe(ServerLevel level) {
        var c = CASES.get(index);
        ticks++;
        if (target.getHealth() < health - .01 && target.getLastDamageSource() != null && target.getLastDamageSource().getEntity() == caster) hits++;
        health = target.getHealth();
        caster.setTarget(null);
        caster.setLastHurtByMob(null);
        caster.getNavigation().stop();
        boolean slam = !attack.isRanged();
        if (slam && caster.isAttacking()) {
            // The hop is the attack's own: it is left alone, and measured.
            carried = Math.max(carried, caster.position().subtract(ORIGIN).horizontalDistance());
            AABB a = caster.getBoundingBox(), b = target.getBoundingBox();
            double into = Math.min(Math.min(a.maxX - b.minX, b.maxX - a.minX), Math.min(a.maxZ - b.minZ, b.maxZ - a.minZ));
            if (!target.isRemoved()) deepest = Math.max(deepest, into);
        } else {
            caster.setPos(ORIGIN);
            caster.setDeltaMovement(Vec3.ZERO);
        }
        caster.setOnGround(true);
        int phase = ticks < 60 ? ticks : ticks - 60;
        if (phase == 8) {
            caster.setYRot(c.yaw);
            caster.yBodyRot = caster.yHeadRot = c.yaw;
            start = null;
            for (double distance = slam ? 2.5 : 3; distance >= .45; distance -= .025) {
                var p = AttackGeometry.world(ORIGIN, new Vec3(0, 0, distance), c.yaw);
                target.setPos(p);
                if (caster.canAttackFrom(attack, target, ORIGIN)) { start = p; break; }
            }
            if (start == null) throw new AssertionError("No reachable fixture " + c);
            if (slam) start = ORIGIN.add(start.subtract(ORIGIN).scale(.95));
            if (c.boundary.equals("range")) start = ORIGIN.add(0, 0, 15);
            if (c.boundary.equals("invulnerable")) target.setInvulnerable(true);
        }
        var velocity = new Vec3(c.speed, 0, 0).yRot((float) -Math.toRadians(c.yaw));
        if (!target.isRemoved()) {
            target.setPos(start.add(velocity.scale(Math.max(0, phase - 10))));
            target.setDeltaMovement(velocity);
        }
        if (phase == 10) {
            room = room(c.yaw);
            caster.startAttack(attack, target);
            if (c.boundary.isEmpty() && !caster.isAttacking()) throw new AssertionError("Refused " + c);
        }
        if (phase == 12) {
            if (c.boundary.isEmpty() && caster.isAttackReady(attack)) throw new AssertionError("Cooldown missing");
            if (c.boundary.equals("interrupt")) caster.interruptAttack();
            if (c.boundary.equals("lost")) target.discard();
        }
        if (ticks == 55 && !c.boundary.isEmpty() || ticks == 115) {
            int expected = c.boundary.isEmpty() ? 2 : 0;
            farthest = Math.max(farthest, carried);
            boolean hopped = !slam || carried <= HOP + SLACK && (!c.boundary.isEmpty() || carried >= Math.min(SPENT, room - SLACK));
            boolean pass = hits == expected && hopped && !caster.isAttacking() && caster.isAttackReady(attack);
            if (pass) passed++; else failed++;
            Constants.LOG.info(String.format(Locale.ROOT, "[pyocomon-case] %s %s hits=%d hop=%.2f of %.2f clear from=%.2f", pass ? "PASS" : "FAIL", c, hits, carried, room,
                    start.subtract(ORIGIN).horizontalDistance()));
            next(level);
        }
    }

    /** Blocks the caster can go along {@code yaw} before its box meets the target's, at most the hop. */
    private static double room(float yaw) {
        Vec3 ahead = AttackGeometry.world(Vec3.ZERO, new Vec3(0, 0, 1), yaw);
        double clear = 0;
        while (clear < HOP && !caster.getBoundingBox().move(ahead.scale(clear + .01)).intersects(target.getBoundingBox())) clear += .01;
        return clear;
    }

    private static void nextPace(ServerLevel level) {
        level.getEntities((Entity) null, ARENA).forEach(Entity::discard);
        if (++pace == PACES.size()) { finish(level); return; }
        ticks = 0;
        caster = DigimonEntity.spawnWild(level, DigimonSpeciesRegistry.getOrThrow(Constants.id("pyocomon")), 5, ORIGIN.add(0, 0, -11));
        caster.setYRot(0);
        caster.yBodyRot = caster.yHeadRot = 0;
    }

    private static void walk(ServerLevel level) {
        var p = PACES.get(pace);
        var species = caster.getSpecies().orElseThrow();
        var locomotion = species.locomotion();
        DigimonGait gait = locomotion.groundGait();
        float scale = species.body().modelScale();
        // the modifier that settles at the sheet's stroll pace: a walker's steady pace is the square of its speed
        double base = caster.getAttributeValue(Attributes.MOVEMENT_SPEED);
        double modifier = p.modifier > 0 ? p.modifier : Math.sqrt(locomotion.strollPace() / 2.16) / base;
        ticks++;
        if (ticks % 5 == 1) caster.getNavigation().moveTo(.5, CombatScenario.FLOOR_Y, 12.5, modifier);
        if (ticks == 30) from = caster.position();
        if (ticks < 80 && caster.getZ() < 10) return;
        double speed = caster.position().subtract(from).horizontalDistance() / (ticks - 30);
        var drive = gait.drive(speed, 0, scale, false);
        float amount = gait.walkAmount(speed, scale), share = gait.runShare(speed, scale);
        double paid = drive.run() > 0 ? gait.runStride() * share : gait.stride() * amount;
        double cadence = speed * gait.cycleTicks() / (paid * scale);
        boolean pass = ticks - 30 >= 20 && speed > .02 && drive.running() == p.hops && cadence <= gait.maxPlaybackRate();
        if (pass) passed++; else failed++;
        Constants.LOG.info(String.format(Locale.ROOT, "[pyocomon-gait] %s %s pace=%.4f blocks/tick %s, stride share %.2f, cadence %.2f (cap %.2f)", pass ? "PASS" : "FAIL",
                p.name, speed, drive.running() ? "hopping" : "stepping", drive.run() > 0 ? share : amount, cadence, gait.maxPlaybackRate()));
        nextPace(level);
    }

    private static void finish(ServerLevel level) {
        done = true;
        int total = CASES.size() + PACES.size();
        Constants.LOG.info("[scenario] {} pyocomon_checks passed={} failed={} total={}", failed == 0 && passed == total ? "PASS" : "FAIL", passed, failed, total);
        level.getServer().halt(false);
    }
}
