package com.digicube.dev;

import com.digicube.Constants;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.entity.DigimonEntity;
import com.digicube.entity.ai.AerialInput;
import com.digicube.entity.ai.AloftNavigation;
import com.digicube.entity.ai.FlightPhase;
import com.digicube.platform.Services;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * Headless check of a body that never lands, on Airdramon: {@code DIGICUBE_SCENARIO=airdramon_checks}. Alone: in flight
 * from its first tick at its hover height, a path flown at its cruise and arrived at slowing down, a turn about flown as
 * an arc it rolls into, a wall flown over, its tamer followed and waited on in the low hover, a tamer who walks off
 * followed again. Under a fake rider flying it as a player's client would: the same cruise as alone, the coast with
 * nothing held, the flare on the back key, the boost and the wind it spends, flight going on with the wind gone, the
 * wind coming back, the zoom on the jump key, a dive carried on level, a dive at the ground levelled out at the low
 * hover, a barrel roll, and the rider getting off in the air. Through all of it the body never stands on anything.
 * The verdict line starts with {@code [airdramon] RESULT} and the run ends with
 * {@code [scenario] PASS|FAIL airdramon_checks}.
 */
public final class AirdramonScenario {
    private static final String NAME = System.getenv("DIGICUBE_SCENARIO");
    private static final int FLOOR = 300, HALF = 40, BACK = -60, FAR = 140, SKY = 60;

    private record Step(String name, int ticks, Runnable start, IntConsumer input, Supplier<String> judge) {}

    private static List<Step> steps;
    private static int stepIndex, stepTick;
    private static DigimonEntity body;
    private static ServerPlayer tamer;
    private static ServerPlayer rider;
    private static final List<Vec3> track = new ArrayList<>();
    private static final List<Double> wind = new ArrayList<>(), height = new ArrayList<>();
    private static final List<Float> yaws = new ArrayList<>();
    private static final List<BlockPos> walls = new ArrayList<>();
    private static boolean done;
    private static int passed, total, stood, notFlying, rollsBefore;
    private static double lowestEver = Double.MAX_VALUE, alonePace;
    private static String lowestIn = "";
    private static final List<String> failures = new ArrayList<>();

    private AirdramonScenario() {}

    public static void tick(ServerLevel level) {
        if (done || !"airdramon_checks".equals(NAME) || level.dimension() != Level.OVERWORLD || !Services.PLATFORM.isDevelopmentEnvironment()) return;
        try {
            if (steps == null) {
                for (int cx = -3; cx <= 2; cx++) for (int cz = -4; cz <= 9; cz++) level.setChunkForced(cx, cz, true);
                com.digicube.spawn.WildSpawner.clear(level);
                build(level);
                body = wild(level);
                steps = plan(level);
                stepIndex = 0;
                begin();
                return;
            }
            record();
            Step step = steps.get(stepIndex);
            if (++stepTick >= step.ticks()) {
                String verdict = step.judge().get();
                total++;
                String line = step.name() + ": " + verdict.substring(verdict.indexOf(' ') + 1);
                if (verdict.startsWith("PASS")) passed++; else failures.add(line);
                Constants.LOG.info("[airdramon] {} {}", verdict.startsWith("PASS") ? "PASS" : "FAIL", line);
                if (++stepIndex >= steps.size()) { finish(level); return; }
                begin();
            }
            steps.get(stepIndex).input().accept(stepTick);
            if (rider != null && rider.getVehicle() == body) body.positionRider(rider);
        } catch (RuntimeException e) {
            Constants.LOG.error("[airdramon] aborted", e);
            failures.add("aborted: " + e);
            finish(level);
        }
    }

    private static DigimonEntity wild(ServerLevel level) {
        var wild = DigimonEntity.spawnWild(level, DigimonSpeciesRegistry.getOrThrow(Constants.id("airdramon")), 20, new Vec3(.5, FLOOR, -20));
        wild.getAttribute(Attributes.MAX_HEALTH).setBaseValue(10_000);
        wild.setHealth(wild.getMaxHealth());
        return wild;
    }

    /**
     * A goal's path reaches only so far: the place is asked for again, as a goal does, until the body is there. A path
     * to anywhere else (a wild body's own stroll) is replaced, so the step measures the way it was given.
     */
    private static void fly(double x, double z, double pace) {
        var path = body.getNavigation().getPath();
        boolean ours = path != null && !body.getNavigation().isDone()
                && Math.abs(path.getTarget().getX() + .5 - x) < 1.5 && Math.abs(path.getTarget().getZ() + .5 - z) < 1.5;
        if (!ours && flat(body.position(), new Vec3(x, 0, z)) > 1.2) body.getNavigation().moveTo(x, FLOOR, z, body.modifierForPace(pace));
    }

    private static void build(ServerLevel level) {
        var stone = Blocks.STONE.defaultBlockState();
        var air = Blocks.AIR.defaultBlockState();
        for (int x = -HALF; x <= HALF; x++) for (int z = BACK; z <= FAR; z++) {
            level.setBlock(new BlockPos(x, FLOOR - 1, z), stone, 2);
            for (int y = FLOOR; y <= FLOOR + SKY; y++) level.setBlock(new BlockPos(x, y, z), air, 2);
        }
    }

    private static List<Step> plan(ServerLevel level) {
        var plan = new ArrayList<Step>();
        var sheet = body.getLocomotion().flight();
        var flight = body.aerialMount();
        var agility = flight.agility();
        var soar = agility.soar();
        var costs = body.flightReserve().costs();
        double cruise = flight.cruiseSpeed(), high = sheet.cruiseHeight(), low = sheet.aloft().low();
        IntConsumer alone = t -> {};

        // --- alone ------------------------------------------------------------------------------------------------------
        plan.add(new Step("aloft from its first tick", 80, () -> {}, t -> body.getNavigation().stop(), () -> {
            double over = height.getLast();
            return verdict(body.getFlightPhase() == FlightPhase.FLYING && body.isNoGravity() && Math.abs(over - high) < .6,
                    "%s, no gravity %s, %.2f blocks over the ground (its hover %.1f)", body.getFlightPhase(), body.isNoGravity(), over, high);
        }));
        plan.add(new Step("hovers in place", 60, () -> place(0, FLOOR + high, -20, 0), t -> body.getNavigation().stop(), () -> {
            double drift = track.getLast().distanceTo(track.getFirst()), bob = spread(height, 0, height.size() - 1);
            return verdict(drift < .4 && bob < .3, "%.2f blocks of drift, its height within %.2f", drift, bob);
        }));
        plan.add(new Step("flies a path", 150, () -> place(0, FLOOR + high, -30, 0), t -> fly(.5, 30, cruise), () -> {
            // (there, a wild body may stroll off again: the tick it first hung still at its place is the one judged)
            Vec3 place = new Vec3(.5, 0, 30);
            int arrived = firstWithin(place, 1.5), still = -1;
            for (int i = Math.max(8, arrived); arrived > 0 && i < track.size() && still < 0; i++) if (pace(i - 5, i) < .06 && flat(track.get(i), place) < 1.5) still = i;
            int at = still < 0 ? track.size() - 1 : still;
            double top = topPace(), end = pace(at - 5, at), off = flat(track.get(at), place);
            alonePace = top;
            return verdict(Math.abs(top - cruise) < .04 && still > 0 && arrived < 135,
                    "top pace %.3f (cruise %.2f), there after %d ticks, hung still %.2f blocks off at %.3f a tick after %d", top, cruise, arrived, off, end, at);
        }));
        plan.add(new Step("sets off by tipping into its way", 30, () -> place(0, FLOOR + high, -30, 0), t -> fly(.5, 30, cruise), () -> {
            double first = pace(0, 4), later = pace(14, 18);
            double dip = track.getFirst().y - track.subList(0, 14).stream().mapToDouble(Vec3::y).min().orElse(0);
            return verdict(first < cruise * .4 && later > cruise * .6 && dip > .02 && dip < 1,
                    "%.3f a tick over its first ticks, %.3f by the fifteenth, a dip of %.2f blocks", first, later, dip);
        }));
        plan.add(new Step("turns about in an arc", 130, () -> {
            place(0, FLOOR + high, 0, 0);
            body.setDeltaMovement(0, 0, cruise);
        }, t -> fly(.5, -34, cruise), () -> {
            float most = 0, first = Math.abs(Mth.wrapDegrees(yaws.get(2) - yaws.get(1)));
            double wide = 0, slowest = Double.MAX_VALUE;
            for (int i = 1; i < yaws.size(); i++) most = Math.max(most, Math.abs(Mth.wrapDegrees(yaws.get(i) - yaws.get(i - 1))));
            for (int i = 0; i < track.size(); i++) wide = Math.max(wide, Math.abs(track.get(i).x - .5));
            for (int i = 1; i < 50 && i < track.size(); i++) slowest = Math.min(slowest, track.get(i).distanceTo(track.get(i - 1)));
            int arrived = firstWithin(new Vec3(.5, 0, -34), 2);
            return verdict(most <= 15 && first < most * .6 && wide > 2 && slowest > cruise * .25 && arrived > 0,
                    "at most %.1f degrees a tick (%.1f on its first), an arc %.1f blocks wide, never under %.3f a tick through it, there after %d ticks",
                    most, first, wide, slowest, arrived);
        }));
        plan.add(new Step("flies over a wall", 200, () -> {
            place(0, FLOOR + high, -30, 0);
            wall(level, -8, 8, 0, 6);
        }, t -> fly(.5, 30, cruise), () -> {
            double off = flat(track.getLast(), new Vec3(.5, 0, 30));
            return verdict(off < 2, "%.2f blocks from its place beyond a wall six blocks high", off);
        }));
        plan.add(new Step("follows its tamer", 160, () -> {
            clearWalls(level);
            body.discard();
            tamer = LocomotionScenario.join(level, "DragonTamer", new Vec3(.5, FLOOR, 20));
            // (in creative a Champion needs no Rookie form to come out of the Digivice)
            tamer.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            DigimonEntity digimon = com.digicube.registry.DCEntityTypes.DIGIMON.create(level, EntitySpawnReason.COMMAND);
            digimon.initializeAs(DigimonSpeciesRegistry.getOrThrow(Constants.id("airdramon")), 20);
            body = com.digicube.party.PartyManager.live(com.digicube.party.PartySavedData.get(level.getServer()), com.digicube.party.PartyManager.give(tamer, digimon));
            if (body == null) throw new IllegalStateException("the partner did not come out");
            place(0, FLOOR + high, -8, 0);
        }, alone, () -> {
            // (beside its tamer it may stroll again: the tick it first hung still there is the one judged)
            int still = -1;
            for (int i = 8; i < track.size() && still < 0; i++)
                if (pace(i - 5, i) < .05 && flat(track.get(i), tamer.position()) < sheet.stopDistance() + 1.5 && Math.abs(height.get(i) - low) < .4) still = i;
            int at = still < 0 ? track.size() - 1 : still;
            double away = flat(track.get(at), tamer.position()), over = height.get(at), end = pace(at - 5, at);
            return verdict(still > 0 && away > 1.5,
                    "%.2f blocks from its tamer, hovering %.2f over the ground (its low hover %.1f), %.3f a tick, after %d ticks", away, over, low, end, at);
        }));
        plan.add(new Step("follows a tamer who walks off", 140, () -> {}, t -> { if (t < 100) tamer.setPos(.5 + t * .12, FLOOR, 20 - t * .1); }, () -> {
            double away = flat(track.getLast(), tamer.position());
            return verdict(away < sheet.stopDistance() + 2.5, "%.2f blocks from a tamer who walked 15 blocks", away);
        }));

        // --- under a rider ----------------------------------------------------------------------------------------------
        plan.add(new Step("cruise under a rider", 70, () -> {
            com.digicube.party.PartyManager.disconnect(tamer);
            body.discard();
            LocomotionScenario.leave(level, tamer);
            body = wild(level);
            rider = Services.PLATFORM.standInPlayer(level, new GameProfile(UUID.randomUUID(), "DragonRider"));
            body.seatScenarioRider(rider);
            seat(rider, body);
            body.driveScenarioRider(true, false);
            place(0, FLOOR + 20, -40, 0);
        }, t -> keys(1, 0, false, false, false, 0, 0), () -> {
            double pace = pace(50, 69), drift = Math.abs(track.getLast().y - track.get(50).y);
            return verdict(Math.abs(pace - cruise) < .03 && Math.abs(pace - alonePace) < .04 && drift < .5,
                    "%.3f blocks a tick (cruise %.2f, alone %.3f), %.2f blocks up or down", pace, cruise, alonePace, drift);
        }));
        plan.add(new Step("coasts with nothing held", 200, () -> place(0, FLOOR + 30, -40, 0), t -> keys(t < 40 ? 1 : 0, 0, false, false, false, 0, 0), () -> {
            double after = pace(59, 60), sunk = track.get(40).y - track.get(100).y, end = pace(track.size() - 4, track.size() - 1);
            double glided = flat(track.getLast(), track.get(40));
            return verdict(after > cruise * .6 && sunk > .3 && sunk < 8 && end < .02 && glided > 12,
                    "%.3f a tick a second after letting go, %.1f blocks glided, %.2f sunk over three seconds, %.3f a tick at the end", after, glided, sunk, end);
        }));
        plan.add(new Step("flares on the back key", 80, () -> place(0, FLOOR + 30, -40, 0), t -> keys(t < 40 ? 1 : -1, 0, false, false, false, 0, 0), () -> {
            double before = pace(38, 40), after = pace(50, 51), rose = track.get(52).y - track.get(40).y;
            return verdict(after < before * .3 && rose > .1, "%.3f a tick into the flare, %.3f half a second on, %.2f blocks gained", before, after, rose);
        }));
        plan.add(new Step("boost spends its wind", 90, () -> place(0, FLOOR + 20, -40, 0), t -> keys(1, 0, false, true, false, 0, 0), () -> {
            double pace = pace(70, 89), rate = (wind.get(70) - wind.get(89)) / 19;
            return verdict(Math.abs(pace - cruise * agility.boost()) < .06 && Math.abs(rate - (costs.boost() - 1)) < .3,
                    "%.3f blocks a tick (%.2f boosted), its wind %.2f a tick (the boost's %.1f over plain flight)", pace, cruise * agility.boost(), rate, costs.boost());
        }));
        plan.add(new Step("flies on with its wind gone", 80, () -> {
            place(0, FLOOR + 20, -40, 0);
            body.flightReserve().restore(0, 0);
        }, t -> { if (t < 60) body.flightReserve().restore(0, 0); keys(1, 0, false, true, false, 0, 0); }, () -> {
            double pace = pace(40, 59), drift = Math.abs(track.get(59).y - track.get(20).y);
            return verdict(Math.abs(pace - cruise) < .04 && drift < .5 && body.getFlightPhase() == FlightPhase.FLYING,
                    "%.3f blocks a tick on the sprint key with no wind (cruise %.2f), %.2f blocks up or down, %s", pace, cruise, drift, body.getFlightPhase());
        }));
        plan.add(new Step("easy flight brings its wind back", 100, () -> {
            place(0, FLOOR + 20, -40, 0);
            body.flightReserve().restore(0, 0);
        }, t -> keys(1, 0, false, false, false, 0, 0), () -> {
            double gained = wind.getLast() - wind.get(1);
            return verdict(gained > 60, "%.0f of %d back in five seconds of cruising", gained, sheet.capacityTicks());
        }));
        plan.add(new Step("zooms on the jump key", 60, () -> place(0, FLOOR + 20, -40, 0), t -> keys(1, 0, t >= 40, false, false, 0, 0), () -> {
            double rose = track.getLast().y - track.get(40).y, before = pace(36, 40), after = pace(55, 59);
            return verdict(rose > 2 && after < before - .05, "%.1f blocks up in a second, %.3f a tick before and %.3f after", rose, before, after);
        }));
        plan.add(new Step("dive and carry", 60, () -> place(0, FLOOR + SKY - 4, -50, 0), t -> keys(1, 0, false, false, false, 0, t < 30 ? 70 : 0), () -> {
            double dive = track.get(29).distanceTo(track.get(28)), carried = pace(45, 59), lowest = lowest();
            return verdict(dive > 1.1 && carried > cruise * 1.3 && lowest > 1, "%.2f blocks a tick at the bottom of the dive, %.2f carried on level 15 ticks later, never under %.1f blocks", dive, carried, lowest);
        }));
        plan.add(new Step("a dive at the ground levels out", 70, () -> place(0, FLOOR + 14, -50, 0), t -> keys(1, 0, false, false, false, 0, 60), () -> {
            double lowest = lowest(), along = pace(55, 69);
            return verdict(lowest > low - .45 && lowest < low + 1 && along > cruise, "never under %.2f blocks (its low hover %.1f), %.2f a tick along the ground", lowest, low, along);
        }));
        plan.add(new Step("the dive key in a hover stops at the low hover", 120, () -> place(0, FLOOR + 6, -20, 0), t -> keys(0, 0, false, false, true, 0, 0), () -> {
            double over = height.getLast();
            return verdict(Math.abs(over - low) < .35 && stood == 0, "%.2f blocks over the ground (its low hover %.1f)", over, low);
        }));
        plan.add(new Step("barrel roll", 30, () -> { place(0, FLOOR + 20, -40, 0); rollsBefore = body.rolls(); },
                t -> keys(1, 1, t == 12 || t == 15, false, false, 0, 0), () -> {
            double aside = Math.abs(track.getLast().x - track.get(12).x);
            return verdict(body.rolls() == rollsBefore + 1 && aside > 2, "%d roll, thrown %.1f blocks aside", body.rolls() - rollsBefore, aside);
        }));
        plan.add(new Step("its rider gets off in the air", 100, () -> {
            place(0, FLOOR + 20, -40, 0);
            unseat(rider, body);
            body.driveScenarioRider(false, false);
        }, alone, () -> {
            double over = height.getLast();
            return verdict(body.getFlightPhase() == FlightPhase.FLYING && over > 1 && stood == 0, "%s, %.1f blocks over the ground five seconds on", body.getFlightPhase(), over);
        }));
        plan.add(new Step("never stood on anything", 1, () -> {}, alone, () ->
                verdict(stood == 0 && notFlying == 0 && lowestEver > low * .6, "%d ticks on the ground, %d out of flight, never under %.2f blocks (%s)", stood, notFlying, lowestEver, lowestIn)));
        return plan;
    }

    // --- helpers ----------------------------------------------------------------------------------------------------

    private static void begin() {
        stepTick = 0;
        track.clear(); wind.clear(); height.clear(); yaws.clear();
        body.flightReserve().restore(body.getLocomotion().flight().capacityTicks(), 0);
        steps.get(stepIndex).start().run();
        record();
    }

    private static void record() {
        track.add(body.position());
        wind.add(body.flightReserve().charge());
        double over = AloftNavigation.heightOver(body, body.position());
        height.add(over);
        yaws.add(body.getYRot());
        // (the first ticks of its life bring it up off the ground it was put on)
        if (stepIndex > 0 || stepTick > 20) {
            if (over < lowestEver) { lowestEver = over; lowestIn = steps.get(stepIndex).name() + " at tick " + stepTick; }
            if (body.onGround()) stood++;
            if (body.getFlightPhase() != FlightPhase.FLYING) notFlying++;
        }
    }

    private static double lowest() { return height.stream().mapToDouble(Double::doubleValue).min().orElse(0); }

    private static double spread(List<Double> values, int from, int to) {
        double least = Double.MAX_VALUE, most = -Double.MAX_VALUE;
        for (int i = from; i <= to; i++) { least = Math.min(least, values.get(i)); most = Math.max(most, values.get(i)); }
        return most - least;
    }

    private static double pace(int from, int to) {
        int last = Math.min(to, track.size() - 1);
        return track.get(last).subtract(track.get(from)).length() / (last - from);
    }

    private static double topPace() {
        double top = 0;
        for (int i = 5; i < track.size(); i++) top = Math.max(top, flat(track.get(i), track.get(i - 5)) / 5);
        return top;
    }

    private static double flat(Vec3 a, Vec3 b) { return a.subtract(b).horizontalDistance(); }

    /** The first tick the body was within {@code reach} blocks of {@code point} over the ground, or -1. */
    private static int firstWithin(Vec3 point, double reach) {
        for (int i = 0; i < track.size(); i++) if (flat(track.get(i), point) < reach) return i;
        return -1;
    }

    private static void wall(ServerLevel level, int fromX, int toX, int z, int high) {
        for (int x = fromX; x <= toX; x++) for (int y = FLOOR; y < FLOOR + high; y++) {
            BlockPos block = new BlockPos(x, y, z);
            level.setBlock(block, Blocks.STONE.defaultBlockState(), 2);
            walls.add(block);
        }
    }

    private static void clearWalls(ServerLevel level) {
        for (BlockPos block : walls) level.setBlock(block, Blocks.AIR.defaultBlockState(), 2);
        walls.clear();
    }

    private static void place(double x, double y, double z, float yaw) {
        body.getNavigation().stop();
        body.snapTo(x + .5, y, z, yaw, 0);
        body.setDeltaMovement(Vec3.ZERO);
        body.yBodyRot = body.yHeadRot = yaw;
        if (rider != null && rider.getVehicle() == body) keys(0, 0, false, false, false, yaw, 0);
    }

    private static void keys(float forward, float strafe, boolean jump, boolean sprint, boolean dive, float yaw, float pitch) {
        rider.setYRot(yaw);
        rider.setXRot(pitch);
        rider.zza = forward;
        rider.xxa = strafe;
        rider.setJumping(jump);
        rider.setSprinting(sprint);
        body.aerialRiding().accept(new AerialInput(jump, false, sprint, dive));
        body.driveScenarioRider(true, dive);
    }

    private static String verdict(boolean pass, String format, Object... args) {
        return (pass ? "PASS " : "FAIL ") + String.format(java.util.Locale.ROOT, format, args);
    }

    /** Fabric's fake player refuses every ride, so the two ends of the vanilla link are set directly (development only). */
    private static void seat(ServerPlayer player, DigimonEntity vehicle) { link(player, vehicle, com.google.common.collect.ImmutableList.of(player)); }

    private static void unseat(ServerPlayer player, DigimonEntity vehicle) {
        link(player, null, com.google.common.collect.ImmutableList.of());
        try {
            var riders = net.minecraft.world.entity.Entity.class.getDeclaredField("passengers");
            riders.setAccessible(true);
            riders.set(vehicle, com.google.common.collect.ImmutableList.of());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot unseat the fake rider", e);
        }
    }

    private static void link(ServerPlayer player, DigimonEntity vehicle, com.google.common.collect.ImmutableList<net.minecraft.world.entity.Entity> riding) {
        try {
            var seat = net.minecraft.world.entity.Entity.class.getDeclaredField("vehicle");
            seat.setAccessible(true);
            seat.set(player, vehicle);
            if (vehicle != null) {
                var riders = net.minecraft.world.entity.Entity.class.getDeclaredField("passengers");
                riders.setAccessible(true);
                riders.set(vehicle, riding);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot seat the fake rider", e);
        }
    }

    private static void finish(ServerLevel level) {
        done = true;
        Constants.LOG.info("[airdramon] RESULT {} of {} checks passed{}", passed, total, failures.isEmpty() ? "" : "; failed: " + String.join(" | ", failures));
        Constants.LOG.info("[scenario] {} airdramon_checks passed={} failed={} total={}", failures.isEmpty() ? "PASS" : "FAIL", passed, failures.size(), total);
        level.getServer().halt(false);
    }
}
