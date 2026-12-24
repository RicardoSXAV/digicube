package com.digicube.dev;

import com.digicube.Constants;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.entity.DigimonEntity;
import com.digicube.entity.ai.AerialInput;
import com.digicube.entity.ai.FlightPhase;
import com.digicube.party.PartyManager;
import com.digicube.party.PartySavedData;
import com.digicube.registry.DCEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.Locale;

/** A continuous ride, then a second launch to hand the flight back to the bird. */
final class BirdramonScenario {
    // Leave headroom for the full climb below the combat range in a reused scenario world.
    private static final int FLOOR = 214;
    private static final EnumSet<FlightPhase> phases = EnumSet.noneOf(FlightPhase.class);
    private static ServerPlayer rider;
    private static DigimonEntity bird;
    private static int time;
    private static boolean done;
    private static double peak, fastest, spin, side, entry, cruise, touchdown;
    private static Vec3 previous;

    private BirdramonScenario() {}

    static void tick(ServerLevel level) {
        if (done) return;
        try {
            if (rider == null) {
                start(level);
                return;
            }
            int t = ++time;
            check(bird.isAlive(), "missing partner");
            if (t <= 309) check(rider.getVehicle() == bird && bird.getControllingPassenger() == rider, "lost rider");
            Vec3 step = bird.position().subtract(previous);
            previous = bird.position();
            var phase = bird.getFlightPhase();
            if (phases.add(phase)) Constants.LOG.info("[bird] t={} phase={} height={}", t, phase, bird.getY() - FLOOR);
            peak = Math.max(peak, bird.getY() - FLOOR);
            spin = Math.max(spin, Math.abs(bird.getSwimRoll(0)));
            if (t == 29) {
                check(phase == FlightPhase.GROUNDED && bird.getZ() > 2 && step.horizontalDistance() > .14, "ground sprint " + step);
                Constants.LOG.info("[bird] PASS party, Ride and ground sprint");
            }
            if (t == 93) {
                cruise = step.length();
                check(phase == FlightPhase.FLYING && peak > 10 && Math.abs(cruise - .72) < .09, "launch or cruise " + step);
                entry = bird.getX();
                Constants.LOG.info("[bird] PASS running launch, climb and cruise");
            }
            if (t == 120) {
                side = bird.getX() - entry;
                check(bird.rolls() == 1 && bird.lastRollSide() == 1 && spin > 345 && side > 3 && bird.getSwimRoll(0) == 0,
                        "roll " + bird.rolls() + " side " + side + " angle " + spin);
                Constants.LOG.info("[bird] PASS one left roll on double Space");
            }
            if (t >= 120 && t <= 148) fastest = Math.max(fastest, step.length());
            if (t == 152) {
                check(fastest > cruise * 1.55 && bird.getY() > FLOOR && phase == FlightPhase.FLYING, "dive or pullout " + fastest);
                Constants.LOG.info("[bird] PASS dive and recovery above the floor");
            }
            if (phase == FlightPhase.LANDING) touchdown = bird.getZ();
            if (t % 20 == 0) Constants.LOG.info("[bird] t={} position={} travel={} phase={}", t, bird.position(), step, phase);
            if (t == 280) {
                check(phases.size() == FlightPhase.values().length && phase == FlightPhase.GROUNDED
                        && !bird.isNoGravity() && Math.abs(bird.getY() - FLOOR) < .02 && bird.getZ() > touchdown + .9,
                        "landing or resumed walk " + phases);
                Constants.LOG.info("[bird] PASS approach, touchdown and resumed walk");
            }
            if (t == 309) {
                check(phase == FlightPhase.FLYING && bird.getY() > FLOOR + 3, "second launch");
                rider.stopRiding();
                bird.driveScenarioRider(false, false);
                rider.setPos(bird.getX() - 3, FLOOR, bird.getZ());
                return;
            }
            if (t > 309) {
                check(t < 500, "unridden landing stalled in " + phase);
                if (phase != FlightPhase.GROUNDED) return;
                check(!bird.isNoGravity() && Math.abs(bird.getY() - FLOOR) < .08, "unridden contact");
                Constants.LOG.info("[bird] PASS autonomous landing after dismount at tick {}", t);
                Constants.LOG.info(String.format(Locale.ROOT,
                        "[scenario] PASS birdramon_checks peak=%.2f cruise=%.3f dive=%.3f roll=%.2f", peak, cruise, fastest, side));
                stop(level);
                return;
            }
            boolean launch = t >= 30 && t < 76 || t == 280;
            boolean jump = launch || t == 94 || t == 98;
            boolean dive = t >= 120 && t < 143;
            boolean lower = t >= 170 && t < 255;
            boolean boost = t < 32 || t >= 111 && t < 125;
            rider.setYRot(0);
            rider.setXRot(dive ? 44 : 0);
            rider.zza = t < 149 || t >= 255 && t < 280 ? 1 : t < 170 ? -1 : 0;
            rider.xxa = t == 98 ? 1 : 0;
            rider.setJumping(jump);
            rider.setSprinting(boost);
            bird.aerialRiding().accept(new AerialInput(jump, false, boost, dive || lower));
            bird.driveScenarioRider(true, dive || lower);
        } catch (RuntimeException e) {
            Constants.LOG.error("[scenario] FAIL birdramon_checks at tick " + time, e);
            stop(level);
        }
    }

    private static void start(ServerLevel level) {
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 10; z++) level.setChunkForced(x, z, true);
        for (int x = -9; x <= 14; x++) for (int z = -12; z < 166; z++)
            level.setBlock(new BlockPos(x, FLOOR - 1, z), Blocks.STONE.defaultBlockState(), 2);
        rider = LocomotionScenario.join(level, "FlightCheck", new Vec3(.5, FLOOR, .5));
        rider.setGameMode(GameType.CREATIVE);
        var partner = DCEntityTypes.DIGIMON.create(level, EntitySpawnReason.COMMAND);
        partner.initializeAs(DigimonSpeciesRegistry.getOrThrow(Constants.id("birdramon")), 20);
        var member = PartyManager.give(rider, partner);
        bird = PartyManager.live(PartySavedData.get(level.getServer()), member);
        check(bird != null && bird.riderAttacks().size() == 2 && bird.hasAttacks(), "two mounted attacks");
        bird.snapTo(.5, FLOOR, 1.5, 0, 0);
        bird.yBodyRot = bird.yHeadRot = 0;
        check(bird.giveRide(rider), "Ride order");
        bird.seatScenarioRider(rider);
        bird.driveScenarioRider(true, false);
        previous = bird.position();
        level.getServer().tickRateManager().requestGameToSprint(500);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }

    private static void stop(ServerLevel level) {
        done = true;
        if (rider != null) {
            rider.stopRiding();
            PartyManager.disconnect(rider);
            LocomotionScenario.leave(level, rider);
        }
        level.getServer().halt(false);
    }
}
