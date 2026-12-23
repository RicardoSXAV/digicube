package com.digicube.dev;

import com.digicube.Constants;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.entity.DigimonEntity;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Drive the real commands and the viewer clock without waiting for the world between frames. */
final class ClipViewerScenario {
    private ClipViewerScenario() {}

    static void run(ServerLevel level) {
        var server = level.getServer();
        List<String> labels = new ArrayList<>();
        var player = LocomotionScenario.join(level, "ClipViewer", new Vec3(4, 300, 4), packet -> {
            if (packet instanceof ClientboundSystemChatPacket chat && chat.overlay()) labels.add(chat.content().getString());
        });
        var source = player.createCommandSourceStack();
        var other = DigimonEntity.spawnWild(level, DigimonSpeciesRegistry.getOrThrow(Constants.id("muchomon")), 10,
                player.position().add(4, 0, 0));
        try {
            server.getCommands().performPrefixedCommand(source, "muchomon face_blink");
            check(other != null && !other.isRemoved() && labels.getLast().equals("face_blink"), "preserve ordinary bodies");
            for (var entry : SpeciesPreviews.tours().entrySet()) {
                String name = entry.getKey();
                var clips = entry.getValue();
                labels.clear();
                server.getCommands().performPrefixedCommand(source, name + " show");
                var bodies = level.getEntitiesOfClass(DigimonEntity.class, player.getBoundingBox().inflate(12),
                        d -> d.isNoAi() && d.isInvulnerable());
                check(bodies.size() == 1 && bodies.getFirst().getSpeciesId().equals(Constants.id(name)), "switch bodies");
                var body = bodies.getFirst();
                for (var clip : clips.entrySet()) {
                    check(labels.getLast().equals(clip.getKey()), "start " + clip.getKey());
                    for (int t = 1; t < clip.getValue(); t++) ClipViewer.tick(server);
                    check(labels.getLast().equals(clip.getKey()), "hold " + clip.getKey());
                    ClipViewer.tick(server);
                }
                check(labels.getLast().equals(clips.firstEntry().getKey()), "tour loops");
                server.getCommands().performPrefixedCommand(source, name + " " + clips.lastEntry().getKey());
                check(labels.getLast().equals(clips.lastEntry().getKey()), "single clip");
                server.getCommands().performPrefixedCommand(source, name + " stop");
                check(labels.getLast().equals("stand") && !body.isRemoved(), "stop");
                server.getCommands().performPrefixedCommand(source, name + " clear");
                check(body.isRemoved() && !other.isRemoved(), "clear only the preview");
                Constants.LOG.info("[clip-viewer] PASS {} clips={} switch, tour, loop, single, stop, clear", name, clips.size());
            }
            Constants.LOG.info("[scenario] PASS clip_viewer_checks");
        } catch (RuntimeException e) {
            Constants.LOG.error("[scenario] FAIL clip_viewer_checks", e);
        } finally {
            if (other != null) other.discard();
            LocomotionScenario.leave(level, player);
            ClipViewer.tick(server);
            server.halt(false);
        }
    }

    private static void check(boolean result, String message) {
        if (!result) throw new IllegalStateException(message);
    }
}
