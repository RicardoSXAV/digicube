package com.digicube.dev;

import com.digicube.Constants;
import com.digicube.entity.CombatMarkState;
import com.digicube.platform.Services;
import com.digicube.registry.DCEffects;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRotateHeadPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.IntStream;

/**
 * A real vanilla tracker sends a moving, turning cow to a packet sink: an unmarked control, then each packed mark
 * word changing as Inked or Exposed drains. Mark changes keep the same movement gate as other dirty entity data,
 * without forcing velocity updates. Bodies stay outside the level's entity list so no second tracker consumes data.
 */
public final class MarkTrackerScenario {
    private static final int WARMUP = 6, TICKS = 12;
    private static final List<Integer> EVERY_TICK = IntStream.rangeClosed(1, TICKS).boxed().toList();
    private static final List<Integer> INTERVAL_TICKS = List.of(1, 4, 7, 10);
    private static boolean done;

    private MarkTrackerScenario() {}

    public static void tick(ServerLevel level) {
        if (done) return;
        done = true;
        int passed = 0;
        if (measure(level, "unmarked", null, false)) passed++;
        if (measure(level, "inked", DCEffects.INKED, false)) passed++;
        if (measure(level, "exposed", DCEffects.EXPOSED, false)) passed++;
        if (measure(level, "transient_pairing", null, true)) passed++;
        Constants.LOG.info("[scenario] {} mark_tracker_checks cases=4 passed={} failed={}",
                passed == 4 ? "PASS" : "FAIL", passed, 4 - passed);
        level.getServer().halt(false);
    }

    private static boolean measure(ServerLevel level, String name, Holder<MobEffect> effect, boolean transientPairing) {
        Mob body = EntityTypes.COW.create(level, EntitySpawnReason.COMMAND);
        if (body == null) throw new IllegalStateException("no cow");
        body.setNoAi(true);
        body.setNoGravity(true);
        body.setInvulnerable(true);
        body.snapTo(0, CombatScenario.FLOOR_Y + 1, 0, 0, 0);
        if (effect != null) body.addEffect(new MobEffectInstance(effect, 100));
        PacketSink sink = new PacketSink();
        int interval = body.getType().updateInterval();
        // False exercises the dirty-data gate without making velocity tracking mask a needsSync substitution.
        ServerEntity tracker = new ServerEntity(level, body, interval, false, sink);
        for (int tick = 0; tick < WARMUP; tick++) {
            body.tick();
            tracker.sendChanges();
        }
        boolean transientSeen = false, transientCleared = false;
        for (int tick = 1; tick <= TICKS; tick++) {
            body.setDeltaMovement(Vec3.ZERO);
            body.tick();
            if (transientPairing && tick == 2) {
                // Both packed words change and return to their sent value before the next ordinary tracker send.
                CombatMarkState marks = (CombatMarkState) body;
                marks.digicube$chill();
                marks.digicube$freezeGauge(1);
                body.tick();
                transientSeen = marks.digicube$marks() != 0 && marks.digicube$marks2() != 0;
                marks.digicube$thaw();
                body.tick();
                transientCleared = marks.digicube$marks() == 0 && marks.digicube$marks2() == 0;
                // Pairing sends the data last sent and does not consume the pending ordinary tracker update.
                tracker.sendPairingData(Services.PLATFORM.standInPlayer(level), packet -> {});
            }
            body.setPos(tick * 0.125, CombatScenario.FLOOR_Y + 1, 0);
            body.setYRot(tick * 11F);
            body.setXRot(tick * 2F);
            body.setYHeadRot(tick * 11F);
            body.setDeltaMovement(tick * 0.01, 0, 0);
            sink.tick = tick;
            tracker.sendChanges();
        }
        List<Integer> expected = transientPairing ? List.of(1, 2, 4, 7, 10)
                : effect == null ? INTERVAL_TICKS : EVERY_TICK;
        boolean pass = interval == 3 && sink.moves.equals(expected) && sink.heads.equals(expected)
                && sink.velocities.isEmpty() && (!transientPairing || transientSeen && transientCleared);
        Constants.LOG.info("[mark-tracker] {} {} interval={} moveTicks={} headTicks={} velocityTicks={}",
                pass ? "PASS" : "FAIL", name, interval, sink.moves, sink.heads, sink.velocities);
        Constants.LOG.info("[mark-tracker] {} packets={}", name, sink.packets);
        if (transientPairing) Constants.LOG.info("[mark-tracker] transient_pairing seen={} cleared={}",
                transientSeen, transientCleared);
        body.discard();
        return pass;
    }

    private static final class PacketSink implements ServerEntity.Synchronizer {
        private int tick;
        private final List<Integer> moves = new ArrayList<>(), heads = new ArrayList<>(), velocities = new ArrayList<>();
        private final List<String> packets = new ArrayList<>();

        private void accept(Packet<? super ClientGamePacketListener> packet) {
            if (tick == 0) return;
            if (packet instanceof ClientboundMoveEntityPacket move) {
                moves.add(tick);
                packets.add(tick + ":move=" + move.getXa() + "," + move.getYa() + "," + move.getZa()
                        + ";rotation=" + move.getYRot() + "," + move.getXRot()
                        + ";position=" + move.hasPosition() + ";rotated=" + move.hasRotation());
            } else if (packet instanceof ClientboundRotateHeadPacket head) {
                heads.add(tick);
                packets.add(tick + ":head=" + head.getYHeadRot());
            } else if (packet instanceof ClientboundSetEntityMotionPacket motion) {
                velocities.add(tick);
                packets.add(tick + ":velocity=" + motion.movement());
            }
        }

        @Override
        public void sendToTrackingPlayers(Packet<? super ClientGamePacketListener> packet) { accept(packet); }

        @Override
        public void sendToTrackingPlayersAndSelf(Packet<? super ClientGamePacketListener> packet) { accept(packet); }

        @Override
        public void sendToTrackingPlayersFiltered(Packet<? super ClientGamePacketListener> packet,
                                                 Predicate<ServerPlayer> predicate) { accept(packet); }
    }
}
