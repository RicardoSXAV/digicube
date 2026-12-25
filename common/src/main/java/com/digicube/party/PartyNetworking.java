package com.digicube.party;

import com.digicube.analyzer.AnalyzerWitness;
import com.digicube.mode.DigiCubeMode;
import com.digicube.mode.DigiCubeModes;
import com.digicube.platform.Services;
import com.digicube.registry.DCItems;
import com.digicube.scan.Scan;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;

import java.util.List;

/** Shared party actions, Digivice use guards and snapshot synchronization. */
public final class PartyNetworking {
    private PartyNetworking() {}

    /** Sends the initial party snapshot after joining. */
    public static void join(ServerPlayer player) {
        send(player, false, "");
    }

    /**
     * Takes a leaving player's partners in and forgets the party and Analyzer sessions. Partners leave the world here, so
     * this runs on the server thread, before the player is saved and removed; a second call changes nothing.
     */
    public static void disconnect(ServerPlayer player) {
        PartyManager.disconnect(player);
        AnalyzerWitness.disconnect(player);
    }

    /** Updates party and Analyzer state before sending snapshots or health changes. */
    public static void tick(MinecraftServer server) {
        PartyManager.tick(server);
        // Before the snapshots, so an open Digivice shows what was just witnessed.
        AnalyzerWitness.tick(server);
        PartySavedData data = PartySavedData.get(server);
        boolean periodic = server.getTickCount() % 20 == 0;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            PartySavedData.Session session = data.session(player.getUUID());
            if (periodic || session.sync.needsSnapshot()) send(player, false, "");
            else if (Services.PLATFORM.canSend(player, PartyHealthPayload.TYPE)) {
                PartyHealthPayload health = session.sync.takeHealthChanges();
                if (health != null) Services.PLATFORM.sendToPlayer(player, health);
            }
        }
    }

    /** Checks a held Digivice use and opens it on the server. */
    public static InteractionResult use(Player player, InteractionHand hand) {
        if (!player.getItemInHand(hand).is(DCItems.DIGIVICE) || player.isSpectator()) return InteractionResult.PASS;
        // A held use button must not open the device UI in the middle of a recall arrival.
        if (player.getCooldowns().isOnCooldown(player.getItemInHand(hand))) return InteractionResult.FAIL;
        if (player instanceof ServerPlayer serverPlayer) {
            com.digicube.digivice.Digivices.reconcile(serverPlayer);
            if (!com.digicube.digivice.Digivices.usable(serverPlayer, player.getItemInHand(hand))) return InteractionResult.FAIL;
            PartySavedData data = PartySavedData.get(serverPlayer.level().getServer());
            data.session(player.getUUID()).open = true;
            send(serverPlayer, true, "");
        }
        return InteractionResult.SUCCESS;
    }

    /** Handles a party action on the server thread. */
    public static void handle(ServerPlayer player, PartyActionPayload payload) {
        PartySavedData data = PartySavedData.get(player.level().getServer());
        PartySavedData.Session session = data.session(player.getUUID());
        if (payload.action() == PartyActionPayload.CLOSE) {
            session.open = false;
            return;
        }
        if (payload.action() == PartyActionPayload.RIDER_ATTACK) {
            // Whoever holds the reins casts; the mount checks that the sender is its controlling rider.
            if (player.isAlive() && !player.isSpectator() && player.getVehicle() instanceof com.digicube.entity.DigimonEntity mount) mount.startRiderAttack(player, payload.value());
            return;
        }
        if (payload.action() == PartyActionPayload.RIDER_RELEASE || payload.action() == PartyActionPayload.RIDER_TAP) {
            if (player.getVehicle() instanceof com.digicube.entity.DigimonEntity mount)
                mount.stopRiderAttack(player,payload.action()==PartyActionPayload.RIDER_TAP);
            return;
        }
        if (payload.action() == PartyActionPayload.JET_PULSE) {
            if (player.getVehicle() instanceof com.digicube.entity.DigimonEntity mount) mount.noteRiderJetPulse(player, payload.value());
            return;
        }
        if (payload.action() == PartyActionPayload.SWIM_ROLL) {
            if (player.getVehicle() instanceof com.digicube.entity.DigimonEntity mount) mount.noteRiderSwimRoll(player, payload.value());
            return;
        }
        boolean order = payload.action() >= PartyActionPayload.HOLD && payload.action() <= PartyActionPayload.OPEN || payload.action() == PartyActionPayload.RIDE
                || payload.action() == PartyActionPayload.ATTACK || payload.action() == PartyActionPayload.AUTO_ATTACK || payload.action() == PartyActionPayload.NOTICE;
        // The V key and the command wheel act from the world, without the Digivice screen open.
        if ((!session.open && payload.action()!=PartyActionPayload.EVOLVE && payload.action()!=PartyActionPayload.REVERT && !order) || !player.isAlive() || player.isSpectator()
                || !com.digicube.digivice.Digivices.hasDevice(player)) return;
        // CONVERT names a family, not a Digimon: there is no evolution intent to check.
        if(payload.action()>=PartyActionPayload.EVOLVE&&payload.action()!=PartyActionPayload.CONVERT&&!order
                &&!com.digicube.party.PartyEvolution.currentIntent(player,payload.member(),payload.generation(),payload.sequence())) {
            send(player,false,"gui.digicube.evolution.stale");return;
        }
        if (payload.action() == PartyActionPayload.NOTICE) {
            // Sent as a tree opens, often right after the order that opened the Digivice: no rate limit, no message.
            com.digicube.party.PartyEvolution.action(player, payload.member(), "notice", 0, null);
            send(player, false, "");
            return;
        }
        int tick = player.level().getServer().getTickCount();
        if (tick - session.lastActionTick < 2) {
            send(player, false, "gui.digicube.party.wait");
            return;
        }
        session.lastActionTick = tick;
        String message = "";
        if (payload.action() == PartyActionPayload.PAGE) session.page = Math.max(0, payload.value());
        else if (payload.action() == PartyActionPayload.SELECT) message = PartyManager.select(player, payload.member(), payload.value());
        else if(payload.action()==PartyActionPayload.EVOLVE||payload.action()==PartyActionPayload.REVERT) {
            net.minecraft.resources.Identifier choice=null;
            if(payload.action()==PartyActionPayload.EVOLVE&&payload.value()!=0) {
                choice=com.digicube.party.PartyEvolution.route(player,payload.member(),payload.value());
                if(choice==null){send(player,false,"gui.digicube.evolution.route");return;}
            }
            message=com.digicube.party.PartyEvolution.action(player,payload.member(),payload.action()==PartyActionPayload.EVOLVE?"evolve":"revert",0,choice);
            if(message.isEmpty())message="gui.digicube.evolution.accepted";
        } else if(payload.action()==PartyActionPayload.ORIGIN) {
            var member=data.roster().get(payload.member());if(member==null||!member.owner().equals(player.getUUID()))return;
            var origins=com.digicube.digimon.EvolutionRules.origins(member.species());
            if(payload.value()<0||payload.value()>=origins.size())return;
            message=com.digicube.party.PartyEvolution.action(player,payload.member(),"origin",0,origins.get(payload.value()));
        }
        else if (payload.action() == PartyActionPayload.HOLD) message = PartyManager.hold(player, payload.member(), true);
        else if (payload.action() == PartyActionPayload.FOLLOW) message = PartyManager.hold(player, payload.member(), false);
        else if (payload.action() == PartyActionPayload.CANCEL_TARGET) message = PartyManager.cancelTarget(player, payload.member());
        else if (payload.action() == PartyActionPayload.RIDE) message = PartyManager.ride(player, payload.member());
        else if (payload.action() == PartyActionPayload.RECALL) message = PartyManager.recall(player, payload.member());
        else if (payload.action() == PartyActionPayload.ATTACK) message = PartyManager.attack(player, payload.member(), payload.value());
        else if (payload.action() == PartyActionPayload.AUTO_ATTACK)
            message = PartyManager.auto(player, payload.member(), payload.value() >> 1, (payload.value() & 1) != 0);
        else if (payload.action() == PartyActionPayload.CONVERT) {
            message = Scan.convert(player, payload.value());
            if (message.isEmpty()) message = "gui.digicube.scan.converted";
        }
        else if (payload.action() == PartyActionPayload.OPEN) {
            session.open = true;
            send(player, true, "");
            return;
        }
        else return;
        send(player, false, message);
    }

    private static void send(ServerPlayer player, boolean open, String message) {
        if (!Services.PLATFORM.canSend(player, PartySnapshotPayload.TYPE)) return;
        PartySavedData data = PartySavedData.get(player.level().getServer());
        DigiCubeMode mode = DigiCubeModes.of(player.level().getServer());
        PartySavedData.Session session = data.session(player.getUUID());
        List<PartyMember> owned = data.roster().owned(player.getUUID());
        session.page = Math.min(session.page, Math.max(0, (owned.size() - 1) / PartySnapshotPayload.PAGE_SIZE));
        int first = session.page * PartySnapshotPayload.PAGE_SIZE;
        List<PartyMemberView> page = session.open ? owned.subList(first,
                Math.min(owned.size(), first + PartySnapshotPayload.PAGE_SIZE)).stream()
                .map(member -> PartyMemberView.of(data, member, mode)).toList() : List.of();
        PartySnapshotPayload snapshot = new PartySnapshotPayload(open, session.page, owned.size(),
                data.roster().party(player.getUUID()).stream().map(member -> PartyMemberView.of(data, member, mode)).toList(),
                page, message, session.open ? AnalyzerWitness.species(player) : List.of(), session.open ? AnalyzerWitness.marks(player) : 0,
                Scan.bars(player.level().getServer(), player.getUUID()));
        if (session.sync.updateSnapshot(snapshot)) Services.PLATFORM.sendToPlayer(player, snapshot);
    }
}
