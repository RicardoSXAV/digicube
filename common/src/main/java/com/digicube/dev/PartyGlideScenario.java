package com.digicube.dev;

import com.digicube.Constants;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.entity.DigimonEntity;
import com.digicube.entity.ai.FlightPhase;
import com.digicube.party.PartyGlide;
import com.digicube.party.PartyManager;
import com.digicube.party.PartyMember;
import com.digicube.party.PartySavedData;
import com.digicube.platform.Services;
import com.digicube.registry.DCEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Real catch-up flight followed by a moving interception with the same live partner. */
final class PartyGlideScenario {
    private static final Input HOLD = new Input(false, false, false, false, true, false, false);
    private static final int FLOOR = CombatScenario.FLOOR_Y;
    private static ServerPlayer tamer;
    private static DigimonEntity bird;
    private static PartyMember member;
    private static int ticks, flying;
    private static double peak;
    private static boolean done, testing;
    private static int steps;
    private static long generation;
    private static Vec3 previous;

    private record Drop(int height, int behind, int press, boolean gap, boolean rescue, double jumpSpeed) {
        Drop(int height, int behind, int press, boolean gap, boolean rescue) {
            this(height, behind, press, gap, rescue, 0);
        }
    }
    private static final Drop[] DROPS = {
            new Drop(2, 2, 1, false, false), new Drop(3, 2, 1, false, false),
            new Drop(4, 2, 1, false, true), new Drop(5, 3, 1, false, true), new Drop(7, 6, 3, false, true),
            new Drop(8, 8, 2, true, true), new Drop(8, 4, 5, false, true), new Drop(8, 10, 1, false, true),
            new Drop(8, 5, 1, false, true),
            new Drop(1, 3, 1, false, false, .28), new Drop(2, 4, 1, false, false, .32),
            new Drop(7, 5, 1, false, true, .24), new Drop(8, 10, 1, true, true, .33),
            new Drop(8, 13, 1, false, true, .35), new Drop(8, 15, 1, false, true, .36),
            new Drop(8, 10, 8, false, true, .31)
    };
    private static int trial, falling, catches, held, descentTicks, runway;
    private static double speed;
    private static int called;
    private static Vec3 lastPosition;
    private static int resumeTicks;
    private static boolean following;
    private static BlockPos perch;

    /** A real ledge and accumulated gravity, including a delayed press and a missing movement sample. */
    private static boolean drop(PartySavedData data) {
        var sample = DROPS[trial];
        boolean jumping = sample.jumpSpeed > 0;
        if (falling == 0) {
            int top = FLOOR + 10 + sample.height;
            perch = new BlockPos(-sample.behind, top - 1, 7);
            for (int x = -sample.behind; x < 0; x++)
                tamer.level().setBlock(new BlockPos(x, top - 1, 7), Blocks.STONE.defaultBlockState(), 3);
            bird.snapTo(.5 - sample.behind, top, 7.5, -90, 0);
            bird.setOnGround(true);
            bird.setDeltaMovement(Vec3.ZERO);
            tamer.setPos(jumping ? -.5 : .5, top, 7.5);
            lastPosition = bird.position();
            called = 0;
            tamer.fallDistance = 0;
            speed = jumping ? .42 : 0;
        }
        boolean close = !jumping && sample.behind == 5;
        double dx = jumping ? sample.jumpSpeed : close ? 0 : .16;
        tamer.yBodyRot = close ? 180 : 0;
        falling++;
        if (!jumping || falling > 1) speed = (speed - tamer.getGravity()) * .98;
        tamer.setPos(tamer.position().add(dx, speed, 0));
        tamer.setOnGround(false);
        if (speed < 0) tamer.fallDistance -= speed;
        tamer.setLastClientInput(falling >= sample.press ? HOLD : Input.EMPTY);
        var move = new Vec3(dx, speed, 0);
        tamer.setDeltaMovement(move);
        tamer.setKnownMovement(sample.gap && falling == 5 ? Vec3.ZERO : move);
        PartyGlide.tick(data, tamer, false);
        var grip = Services.PLATFORM.glide(tamer);
        if (!sample.rescue) check(grip == null, "short drop " + sample);
        if (grip != null) {
            if (called == 0) called = falling;
            check(bird.position().distanceTo(lastPosition) <= 3.0001, "discontinuous rescue " + sample);
        }
        lastPosition = bird.position();
        if (speed >= 0) check(tamer.getDeltaMovement().y == speed, "changed jump impulse");
        if (speed < 0 && tamer.fallDistance == 0) {
            check(grip != null && bird.getId() == grip.entity() && grip.age(tamer, 0) >= grip.approach(),
                    "braking without contact");
            check(tamer.getDeltaMovement().y >= -PartyGlide.DESCENT, "fall cap");
            speed = tamer.getDeltaMovement().y;
            held++;
        }
        double room = tamer.getY() - FLOOR - 10;
        if (held > 0) check(grip != null, "lost grip beside ledge " + sample);
        if (room > .25 && (held < 2 || close && held < 12)) return false;
        check((held >= 2) == sample.rescue, "unexpected rescue result " + sample);
        if (held >= 2) catches++;
        Constants.LOG.info("[glide-drop] height={} behind={} press={} call={} caught={} room={}", sample.height,
                sample.behind, sample.press, called, held >= 2, Math.round(room * 100) / 100.);
        tamer.setLastClientInput(Input.EMPTY);
        PartyGlide.tick(data, tamer, false);
        for (int x = -sample.behind; x < 0; x++)
            tamer.level().setBlock(new BlockPos(x, perch.getY(), 7), Blocks.AIR.defaultBlockState(), 3);
        perch = null;
        falling = held = 0;
        if (++trial < DROPS.length) return false;
        tamer.yBodyRot = 0;
        check(catches == 12, "missed ledge rescue, caught " + catches);
        return true;
    }

    private PartyGlideScenario() {}

    static void tick(ServerLevel level) {
        if (done) return;
        try {
            var data = PartySavedData.get(level.getServer());
            if (++ticks == 1) {
                for (int x = -1; x <= 0; x++) for (int z = -1; z <= 0; z++) level.setChunkForced(x, z, true);
                CombatScenario.build(level, "flat");
                level.getServer().tickRateManager().requestGameToSprint(500);
            }
            if (ticks <= 40) return;
            if (ticks == 41) {
                tamer = LocomotionScenario.join(level, "GlideCheck", new Vec3(.5, FLOOR, 7.5));
                var partner = DCEntityTypes.DIGIMON.create(level, EntitySpawnReason.COMMAND);
                partner.initializeAs(DigimonSpeciesRegistry.getOrThrow(Constants.id("piyomon")), 10);
                member = PartyManager.give(tamer, partner);
                bird = PartyManager.live(data, member);
                check(bird != null && bird.hasAttacks(), "combat partner can still catch");
                bird.snapTo(.5, FLOOR, -6.5, 0, 0);
                return;
            }
            if (!testing && (bird.getFlightPhase() == FlightPhase.APPROACH || bird.getFlightPhase() == FlightPhase.LANDING)) {
                tamer.setSprinting(true);
                tamer.setPos(.5, FLOOR, tamer.getZ() + .24);
            }
            if (following && !testing) {
                tamer.setPos(.5, FLOOR, Math.min(12.5, tamer.getZ() + .24));
                if (++resumeTicks > 8) throw new IllegalStateException("no run after touchdown");
                double pace = bird.position().subtract(previous).horizontalDistance();
                previous = bird.position();
                if (bird.getFlightPhase() != FlightPhase.GROUNDED || pace < .12) return;
                tamer.setSprinting(false);
                testing = true;
            }
            if (!testing) {
                if (bird.getFlightPhase() == FlightPhase.APPROACH) descentTicks++;
                if (bird.getFlightPhase() == FlightPhase.LANDING) runway++;
                peak = Math.max(peak, bird.getY() - FLOOR);
                if (bird.getFlightPhase() == FlightPhase.FLYING) flying++;
                check(ticks < 200, "short flight stalled in " + bird.getFlightPhase() + " peak=" + peak);
                if (flying == 0 || bird.getFlightPhase() != FlightPhase.GROUNDED || !bird.onGround()) return;
                check(peak > .35 && peak < 4 && flying < 60, "flight envelope " + peak + " / " + flying);
                Constants.LOG.info("[glide-flight] approach={} landing={} cruise={}", descentTicks, runway, flying);
                check(descentTicks + runway <= 18, "slow touchdown");
                following = true;
                previous = bird.position();
                return;
            }
            if (trial < DROPS.length) {
                if (!drop(data)) return;
                prepare(data);
            }
            if (!verify(data)) return;
            Constants.LOG.info("[scenario] PASS party_glide_checks flight={} ticks peak={} descent={} slots=3 approach={} rescues={} landing={} resume={}",
                    flying, Math.round(peak * 100) / 100., PartyGlide.DESCENT, steps, catches, descentTicks + runway, resumeTicks);
        } catch (RuntimeException error) {
            Constants.LOG.error("[scenario] FAIL party_glide_checks", error);
        }
        done = true;
        if (tamer != null) {
            if (perch != null) {
                for (int x = perch.getX(); x < 0; x++)
                    level.setBlock(new BlockPos(x, perch.getY(), 7), Blocks.AIR.defaultBlockState(), 3);
            }
            PartyManager.disconnect(tamer);
            LocomotionScenario.leave(level, tamer);
        }
        level.getServer().halt(false);
    }

    private static void prepare(PartySavedData data) {
        check(bird.getLocomotion().softWingbeats(), "flight sound");
        tamer.setPos(.5, FLOOR + 1.2, 7.5);
        tamer.setOnGround(false);
        tamer.setLastClientInput(HOLD);
        motion(data, -.28, false, false);
        tamer.setPos(.5, FLOOR + 3, 7.5);
        motion(data, -.4, false, false);
        tamer.setPos(.5, FLOOR + 16.5, 7.5);
        motion(data, .2, false, false);
        motion(data, -1.5, false, false);
        var pool = new BlockPos(0, FLOOR + 14, 7);
        var air = tamer.level().getBlockState(pool);
        try {
            tamer.level().setBlock(pool, Blocks.WATER.defaultBlockState(), 3);
            motion(data, -.35, false, false);
        } finally {
            tamer.level().setBlock(pool, air, 3);
        }
        motion(data, -.05, false, false);
        tamer.setLastClientInput(Input.EMPTY);
        motion(data, -.9, false, false);
        tamer.setLastClientInput(HOLD);
        tamer.getAbilities().flying = true;
        motion(data, -.4, false, false);
        tamer.getAbilities().flying = false;
        // The departing companion is on the far side of the ledge.
        var ledge = new BlockPos(-5, FLOOR + 14, 6);
        tamer.level().setBlock(ledge, Blocks.STONE.defaultBlockState(), 3);
        bird.snapTo(-4.5, FLOOR + 15, 6.5, 0, 0);
        bird.setOnGround(true);
        previous = bird.position();
        generation = member.generation();
        motion(data, -.35, true, false);
        check(previous.distanceTo(bird.position()) < .001, "warped at launch");
        tamer.setLastClientInput(Input.EMPTY);
        motion(data, -.4, false, false);
        tamer.setLastClientInput(HOLD);
        motion(data, -.35, true, false);
    }

    private static boolean verify(PartySavedData data) {
        var grip = Services.PLATFORM.glide(tamer);
        check(grip != null && grip.entity() == bird.getId(), "lost incoming partner");
        float age = grip.age(tamer, 0);
        if (age < 1) return false;
        steps++;
        check(steps < 20, "intercept timeout");
        tamer.setOnGround(false);
        tamer.setLastClientInput(HOLD);
        tamer.setPos(tamer.position().add(.10, -.35, -.02));
        boolean caught = age >= grip.approach();
        motion(data, -.35, true, caught);
        check(PartyManager.live(data, member) == bird && member.generation() == generation, "replaced live partner");
        double distance = previous.distanceTo(bird.position());
        check(distance > .025 && distance < 3, "invalid approach step " + distance);
        previous = bird.position();
        if (!caught) return false;
        tamer.level().setBlock(new BlockPos(-5, FLOOR + 14, 6), Blocks.AIR.defaultBlockState(), 3);
        check(steps >= 5, "instant catch");
        Vec3 hand = PartyGlide.suspension(0).wrist(tamer.position(), tamer.yBodyRot, tamer.getScale(), grip.side());
        check(bird.distanceToSqr(hand) < .0025, "braked before contact");
        for (int i = 0; i < 3; i++) {
            check(data.roster().select(tamer.getUUID(), member.id(), i), "slot");
            motion(data, -.32, true, true);
        }
        motion(data, -.06, true, true);
        tamer.setLastClientInput(Input.EMPTY);
        motion(data, -.4, false, false);
        tamer.setLastClientInput(HOLD);
        motion(data, -.4, true, false);
        tamer.setOnGround(true);
        motion(data, -.4, false, false);
        tamer.setOnGround(false);
        motion(data, -.4, true, false);
        check(data.roster().select(tamer.getUUID(), member.id(), -1), "storage");
        motion(data, -.4, false, false);
        check(data.roster().select(tamer.getUUID(), member.id(), 0), "reselect");
        motion(data, -.4, true, false);
        var wall = bird.blockPosition();
        var old = tamer.level().getBlockState(wall);
        try {
            tamer.level().setBlock(wall, Blocks.STONE.defaultBlockState(), 3);
            motion(data, -.4, false, false);
        } finally {
            tamer.level().setBlock(wall, old, 3);
        }
        motion(data, -.4, false, false);
        return true;
    }

    private static void motion(PartySavedData data, double y, boolean present, boolean braking) {
        var velocity = new Vec3(.22, y, -.04);
        tamer.setKnownMovement(velocity);
        tamer.setDeltaMovement(velocity);
        tamer.fallDistance = 12;
        PartyGlide.tick(data, tamer, false);
        check((Services.PLATFORM.glide(tamer) != null) == present, "unexpected grip, y=" + y + " step=" + steps);
        var result = tamer.getDeltaMovement();
        check(result.x == velocity.x && result.z == velocity.z, "steering changed");
        check(result.y == (braking ? Math.max(y, -PartyGlide.DESCENT) : y), "descent");
        check(tamer.fallDistance == (braking ? 0 : 12), "fall distance");
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
}
