package com.digicube.dev;

import com.digicube.Constants;
import com.digicube.digimon.DigimonSpecies;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.entity.DigimonEntity;
import com.digicube.platform.Services;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SequencedMap;
import java.util.UUID;

/**
 * Development only: {@code /<species>} stands a previewed body ({@link SpeciesPreviews}) in front of the player and
 * {@code /<species> <clip>} plays one of its clips on it, over and over, as animation alone (nothing is struck). A gait is
 * walked for real, the body carried over the ground at the gait's own pace, so its feet can be judged where they stand.
 * {@code show} goes through every clip with its name over the hotbar, {@code stop} lets it stand, {@code clear} removes it.
 * {@code /muchomon flower} has the player's own partners near it want the next flower now, their wait and chance left aside
 * ({@link DigimonEntity#wantFlower}), so the habit can be seen without waiting for it.
 */
public final class ClipViewer {
    /** In {@link DevStatePayload}: the body's entity id and the clip it plays ("" for none). */
    public static final String CLIP = "viewed_clip", ENTITY = "entity", NAME = "name";
    private static final String VIEWER_TAG = "digicube_clip_viewer";
    /** Ticks a turn round, a rest between two legs and a gait in the tour take. */
    private static final int TURN = 28, REST = 14, TOUR_GAIT = 130;

    /** A clip and how long the tour stays on it. */
    private static final SequencedMap<String, Integer> CLIPS = new LinkedHashMap<>();
    /** Gaits walked for real: the way (forward, left) in blocks a tick, ticks a leg and degrees turned a tick. */
    private static final Map<String, Gait> GAITS = new LinkedHashMap<>();

    private record Gait(double forward, double left, int leg, float turn) {}

    static {
        GAITS.put("walk", new Gait(.0449, 0, 90, 0));
        GAITS.put("run", new Gait(.18, 0, 32, 0));
        GAITS.put("walk_back", new Gait(-.0332, 0, 80, 0));
        GAITS.put("strafe_left", new Gait(0, .0215, 80, 0));
        GAITS.put("strafe_right", new Gait(0, -.0215, 80, 0));
        GAITS.put("pivot_left", new Gait(0, 0, 54, -6.67F));
        GAITS.put("pivot_right", new Gait(0, 0, 54, 6.67F));
        GAITS.put("jump", new Gait(0, 0, 30, 0));
        CLIPS.put("idle", 210);
        GAITS.keySet().forEach(gait -> CLIPS.put(gait, TOUR_GAIT));
        for (int i = 0; i < 4; i++) CLIPS.put("sway_" + i, 80);
        CLIPS.put("tropical_beak_jab", 66);
        CLIPS.put("tropical_beak_samba", 90);
        CLIPS.put("tropical_beak_drop", 126);
        CLIPS.put("counter_slap", 104);
        CLIPS.put("counter_slap_hit", 78);
        CLIPS.put("counter_slap_stumble", 90);
        for (String face : List.of("blink", "half", "smile", "laugh", "sing", "angry", "surprised", "effort", "hurt", "proud", "wink", "sad"))
            CLIPS.put("face_" + face, 74);
    }

    private record Tour(String name, SequencedMap<String, Integer> clips, Map<String, Gait> gaits) {}

    private static final class View {
        final DigimonEntity body;
        final Tour program;
        final float yaw;
        final Vec3 home;
        String clip = "";
        int ticks;
        double climb;
        /** The clip the tour is on, or -1. */
        int tour = -1;

        View(DigimonEntity body, Tour program) {
            this.body = body;
            this.program = program;
            yaw = body.getYRot();
            home = body.position();
        }

        Gait gait() { return program.gaits.get(clip); }
    }

    private static final Map<UUID, View> VIEWS = new HashMap<>();

    private ClipViewer() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        if (!Services.PLATFORM.isDevelopmentEnvironment()) return;
        register(dispatcher, new Tour("muchomon", CLIPS, GAITS));
        SpeciesPreviews.tours().forEach((name, clips) -> {
            if (DigimonSpeciesRegistry.get(Constants.id(name)).isPresent()) register(dispatcher, new Tour(name, clips, Map.of()));
        });
    }

    private static void register(CommandDispatcher<CommandSourceStack> dispatcher, Tour program) {
        var command = Commands.literal(program.name)
                .executes(context -> play(context.getSource().getPlayerOrException(), program, "idle"))
                .then(Commands.argument("clip", StringArgumentType.word())
                        .suggests((context, builder) -> {
                            List<String> words = new ArrayList<>(List.of("show", "stop", "clear"));
                            words.addAll(program.clips.keySet());
                            return SharedSuggestionProvider.suggest(words, builder);
                        })
                        .executes(context -> play(context.getSource().getPlayerOrException(), program, StringArgumentType.getString(context, "clip"))));
        if (program.name.equals("muchomon"))
            command.then(Commands.literal("flower").executes(context -> flower(context.getSource().getPlayerOrException())));
        dispatcher.register(command);
    }

    private static int flower(ServerPlayer player) {
        var near = player.level().getEntitiesOfClass(DigimonEntity.class, player.getBoundingBox().inflate(16),
                digimon -> digimon.isOwnedBy(player) && com.digicube.digimon.FlowerHabits.get(digimon.getSpeciesId()) != null);
        near.forEach(DigimonEntity::wantFlower);
        player.sendSystemMessage(Component.literal(near.size() + " partner(s) will want the next flower near them"));
        return near.size();
    }

    private static int play(ServerPlayer player, Tour program, String clip) {
        View view = VIEWS.get(player.getUUID());
        if (clip.equals("clear")) {
            if (view == null || !view.program.name.equals(program.name)) return 0;
            view.body.discard();
            VIEWS.remove(player.getUUID());
            return 1;
        }
        boolean show = clip.equals("show"), stop = clip.equals("stop");
        if (!show && !stop && !program.clips.containsKey(clip)) {
            player.sendSystemMessage(Component.literal("No clip " + clip));
            return 0;
        }
        if (view == null || !view.program.name.equals(program.name) || view.body.isRemoved()
                || view.body.level() != player.level() || view.body.distanceToSqr(player) > 24 * 24) {
            if (view != null) view.body.discard();
            view = stand(player, program);
            if (view == null) return 0;
            VIEWS.put(player.getUUID(), view);
        }
        view.tour = show ? 0 : -1;
        start(player, view, show ? program.clips.firstEntry().getKey() : stop ? "" : clip);
        return 1;
    }

    /** Ahead of the player, facing them, out of every fight. Leave room for a tall body's head. */
    private static View stand(ServerPlayer player, Tour program) {
        DigimonSpecies species = DigimonSpeciesRegistry.get(Constants.id(program.name)).orElse(null);
        if (species == null) return null;
        ServerLevel level = player.level();
        // a body saved with the world by an earlier session goes first
        List<DigimonEntity> left = new ArrayList<>();
        for (var entity : level.getAllEntities())
            if (entity instanceof DigimonEntity digimon && digimon.entityTags().contains(VIEWER_TAG)
                    && VIEWS.values().stream().noneMatch(v -> v.body == digimon))
                left.add(digimon);
        left.forEach(DigimonEntity::discard);
        double distance = Math.max(3, species.body().dimensions().height() * 1.5);
        DigimonEntity body = DigimonEntity.spawnWild(level, species, 10, player.position().add(way(player.getYRot(), distance, 0)));
        if (body == null) return null;
        body.addTag(VIEWER_TAG);
        body.setNoAi(true);
        body.setInvulnerable(true);
        body.setSilent(true);
        face(body, player.getYRot() + 180);
        return new View(body, program);
    }

    private static void start(ServerPlayer player, View view, String clip) {
        view.clip = clip;
        view.ticks = 0;
        view.climb = 0;
        // a gait passes in front of the player, half its leg to each side of where the body first stood
        Gait gait = view.gait();
        float yaw = view.yaw + (gait != null && gait.forward != 0 ? 90 : 0);
        Vec3 from = gait == null ? view.home : view.home.subtract(way(yaw, gait.forward, gait.left).scale(gait.leg / 2.0));
        view.body.snapTo(from.x, from.y, from.z, yaw, 0);
        face(view.body, yaw);
        CompoundTag tag = new CompoundTag(), state = new CompoundTag();
        tag.putInt(ENTITY, view.body.getId());
        tag.putString(NAME, gait == null ? clip : "");
        state.put(CLIP, tag);
        Services.PLATFORM.sendToPlayer(player, new DevStatePayload(state, ""));
        player.sendOverlayMessage(Component.literal(clip.isEmpty() ? "stand" : clip));
    }

    /** Server tick hook, called by the loader module. */
    public static void tick(MinecraftServer server) {
        for (Iterator<Map.Entry<UUID, View>> it = VIEWS.entrySet().iterator(); it.hasNext(); ) {
            var entry = it.next();
            View view = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || view.body.isRemoved()) {
                view.body.discard();
                it.remove();
                continue;
            }
            Gait gait = view.gait();
            if (gait != null) walk(view, gait);
            view.ticks++;
            if (view.tour >= 0 && view.ticks >= view.program.clips.get(view.clip)) {
                List<String> names = List.copyOf(view.program.clips.keySet());
                view.tour = (view.tour + 1) % names.size();
                start(player, view, names.get(view.tour));
            } else if (view.tour >= 0 && view.ticks % 40 == 0) player.sendOverlayMessage(Component.literal(view.clip));
        }
    }

    /** One tick of a gait: out along its way, a rest, and back (a body going ahead or back turns round for it). */
    private static void walk(View view, Gait gait) {
        DigimonEntity body = view.body;
        boolean turns = gait.forward != 0, jumps = view.clip.equals("jump");
        int lap = gait.leg + REST + (turns ? TURN + REST : 0), at = view.ticks % lap;
        double forward = 0, left = 0;
        if (at < gait.leg) {
            int way = !turns && view.ticks / lap % 2 == 1 ? -1 : 1;
            forward = gait.forward;
            left = gait.left * way;
            if (gait.turn != 0) face(body, body.getYRot() + gait.turn);
        } else if (turns && at >= gait.leg + REST && at < gait.leg + REST + TURN) face(body, body.getYRot() + 180F / TURN);
        // a player's own jump under the game's gravity; otherwise it is only kept on the ground
        if (jumps && at == 0) view.climb = .42;
        else view.climb = jumps && !body.onGround() ? (view.climb - .08) * .98 : -.1;
        body.move(MoverType.SELF, way(body.getYRot(), forward, left).add(0, view.climb, 0));
    }

    private static Vec3 way(float yaw, double forward, double left) {
        double turn = Math.toRadians(yaw);
        return new Vec3(-Math.sin(turn) * forward + Math.cos(turn) * left, 0, Math.cos(turn) * forward + Math.sin(turn) * left);
    }

    private static void face(DigimonEntity body, float yaw) {
        body.setYRot(yaw);
        body.yBodyRot = body.yHeadRot = yaw;
    }
}
