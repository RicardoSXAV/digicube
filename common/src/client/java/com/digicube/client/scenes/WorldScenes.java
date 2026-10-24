package com.digicube.client.scenes;

import com.digicube.Constants;
import com.digicube.analyzer.AnalyzerRecord;
import com.digicube.analyzer.AnalyzerSavedData;
import com.digicube.digimon.DigimonSpecies;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.entity.DigimonEntity;
import com.digicube.fabric.client.model.NativeGroundModel;
import com.digicube.registry.DCEntityTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Hud;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Group {@code world}: every species standing in the frozen scenes world ({@link SceneWorld}), seen from the fixed
 * camera with the HUD shown, so its lit body, its shadow (a serpent's along its body), its glow parts and the wild
 * nameplate are drawn as play draws them: {@code world/<id>.png}. Then a still pool dug in front of the camera,
 * {@code world/water.png}, where the species that swim stand on the floor in the pose they hold at rest in the water
 * and a body of fire ({@code glow} in the model catalog) stands on an island, water behind and around it:
 * {@code world/water_<id>.png}. The last image, {@code world/restored.png}, is the bare world again, the same pixels as
 * {@code world_base/hud_shown}. A species added as data adds its images.
 *
 * <p>Each body is a wild Digimon of level {@link #LEVEL} spawned on the integrated server with no AI, a UUID and a
 * network id fixed by its scene, facing {@link #YAW} with its feet on the middle of a block straight ahead of the
 * camera, as far off as it needs to be seen whole with its nameplate. A body on land is never ticked: it is drawn as it
 * arrived. The pool's bodies are spawned hidden with the pool, stepped {@link #SWIM_TICKS} ticks together in the first
 * body's scene, and each shown in turn; the particles the step left are cleared and the animated sprites held on their
 * first frame ({@link AnimatedSprites}). A hidden body is out of a tamer's sight and a shown one is gone well before
 * the Analyzer would record it; the last scene fails the run if the tamer's Analyzer record changed.
 *
 * <p>The group needs the world as {@code world_base} leaves it, with no Digimon in it, and leaves it so: it runs before
 * any group that puts a tamer's partners out.
 */
final class WorldScenes {

    private static final String GROUP = "world";
    /** The level every body stands at, shown on its wild nameplate. */
    private static final int LEVEL = 10;
    /** Facing the camera turned 45 degrees to its right: a three-quarter view, a whole step of the angle packets carry. */
    private static final float YAW = 135.0F;
    /** The first network id the group's bodies take, one each in scene order, far above any the game hands out. */
    private static final int FIRST_ID = 1_000_000;
    private static final int SETTLE_TICKS = 2;
    /** Ticks the pool's bodies are stepped: a swimmer's pose reaches its full water pose in 13. */
    private static final int SWIM_TICKS = 20;
    /** Ticks the client must stay with the blocks changed, every section drawn and no light left to spread. */
    private static final int DRAWN_TICKS = 10;
    /** A wait that lasts this many ticks says in the log what it still waits for. */
    private static final int REPORT_TICKS = 100;

    /** How much taller than its box a body may be drawn, and the nameplate's room above it, in blocks. */
    private static final double MODEL_MARGIN = 1.1;
    private static final double NAMEPLATE = 0.5;
    /** The slopes from the eye the body must stay within: under the frame's top and above the hotbar. */
    private static final double TOP_SLOPE = Math.tan(Math.toRadians(14));
    private static final double BOTTOM_SLOPE = Math.tan(Math.toRadians(32));
    /** The nearest a body stands, and the room between the camera and its near side: out of reach of the crosshair. */
    private static final double MIN_DISTANCE = 3.5;
    private static final double CLEARANCE = 3.5;

    /** The pool: blocks dug out of the dirt and grass down to the bedrock, in front of the camera. */
    private static final int DEPTH = 3;
    private static final int POOL_MIN_X = -16;
    private static final int POOL_MAX_X = 16;
    private static final int POOL_MIN_Z = 2;
    private static final int POOL_MAX_Z = 26;
    /** The grass's block, the top of the ground the camera stands on. */
    private static final int GROUND_Y = (int) Math.floor(SceneWorld.Y) - 1;

    private WorldScenes() {}

    static List<Scene> scenes() {
        List<DigimonSpecies> species = DigimonSpeciesRegistry.all().stream()
                .sorted(Comparator.comparing(DigimonSpecies::id)).toList();
        Run run = new Run();
        List<Scene> scenes = new ArrayList<>();
        int id = FIRST_ID;
        for (DigimonSpecies kind : species) {
            Body body = new Body(kind.id(), "world/" + kind.id().getPath(), id++, false);
            scenes.add(Scene.world(GROUP, kind.id().getPath(), SETTLE_TICKS, context -> run.land(context, body)));
        }
        List<Body> pool = new ArrayList<>();
        for (DigimonSpecies kind : species) {
            boolean swims = kind.locomotion().canSwim();
            NativeGroundModel.Definition model = NativeGroundModel.definitions().get(kind.id());
            if (!swims && (model == null || !model.glow())) continue;
            pool.add(new Body(kind.id(), "world/water_" + kind.id().getPath(), id++, !swims));
        }
        scenes.add(Scene.world(GROUP, "water", SETTLE_TICKS, context -> run.pool(context, pool)));
        for (int i = 0; i < pool.size(); i++) {
            Body body = pool.get(i);
            boolean first = i == 0;
            scenes.add(Scene.world(GROUP, "water_" + body.species().getPath(), SETTLE_TICKS,
                    context -> run.show(context, pool, body, first)));
        }
        scenes.add(Scene.world(GROUP, "restored", SETTLE_TICKS, run::restore));
        return scenes;
    }

    /**
     * One body of the group.
     *
     * @param scene  the scene it belongs to, which fixes its UUID
     * @param id     its network id
     * @param island whether, in the pool, it stands on an island (a body of fire) rather than the pool's floor
     */
    private record Body(Identifier species, String scene, int id, boolean island) {

        UUID uuid() {
            return UUID.nameUUIDFromBytes(("digicube_scenes/" + scene).getBytes(StandardCharsets.UTF_8));
        }
    }

    /** What the group's scenes share in one run: the bodies out in the world and the tamer's record when it began. */
    private static final class Run {

        /** Server thread: the group's bodies in the level. */
        private final List<DigimonEntity> out = new ArrayList<>();
        /** Server thread: the tamer's Analyzer record before the first body, to compare at the end. */
        private List<Identifier> recordedSpecies;
        private String recordedMarks;
        /** Server thread: the island columns under the bodies of fire. */
        private final List<BlockPos> islands = new ArrayList<>();

        /** A body on land, never ticked. */
        void land(SceneContext context, Body body) {
            showHud(context.minecraft());
            context.onServer(server -> {
                if (recordedSpecies == null) remember(server);
                clear();
                DigimonEntity entity = create(server, body);
                place(entity, distance(entity, tamer(server), 0), 0);
                add(server, entity);
            });
            context.until(present(Map.of(body.id(), true)));
        }

        /** The bare pool: dug, its islands raised, and every body that stands in it spawned hidden. */
        void pool(SceneContext context, List<Body> bodies) {
            showHud(context.minecraft());
            Map<Integer, Boolean> hidden = new HashMap<>();
            BlockPos[] probe = new BlockPos[1];
            context.onServer(server -> {
                clear();
                ServerPlayer tamer = tamer(server);
                List<DigimonEntity> entities = new ArrayList<>();
                for (Body body : bodies) {
                    DigimonEntity entity = create(server, body);
                    hide(entity, true);
                    if (body.island()) {
                        place(entity, distance(entity, tamer, 0), 0);
                        islands.add(BlockPos.containing(entity.getX(), GROUND_Y, entity.getZ()));
                    } else {
                        place(entity, distance(entity, tamer, -DEPTH), -DEPTH);
                    }
                    entities.add(entity);
                }
                for (DigimonEntity entity : entities) {
                    if (entity.getY() < SceneWorld.Y && islands.contains(BlockPos.containing(entity.getX(), GROUND_Y, entity.getZ()))) {
                        throw new IllegalStateException(entity.getSpeciesId() + " would stand inside an island");
                    }
                }
                probe[0] = dig(server.overworld(), true);
                for (DigimonEntity entity : entities) add(server, entity);
            });
            for (Body body : bodies) hidden.put(body.id(), false);
            context.until(drawn(() -> probe[0], Blocks.WATER));
            context.until(present(hidden));
            context.until(minecraft -> {
                AnimatedSprites.firstFrame(minecraft);
                return true;
            });
        }

        /**
         * One of the pool's bodies shown, the one before hidden. The first scene steps them all, now that they and the
         * water are on the client, so each ticks the same number of times on both sides.
         */
        void show(SceneContext context, List<Body> bodies, Body body, boolean first) {
            showHud(context.minecraft());
            Map<Integer, Boolean> shown = new HashMap<>();
            for (Body other : bodies) shown.put(other.id(), other == body);
            if (first) context.step(SWIM_TICKS);
            context.until(minecraft -> {
                if (first) {
                    minecraft.particleEngine.clearParticles();
                    AnimatedSprites.firstFrame(minecraft);
                }
                MinecraftServer server = minecraft.getSingleplayerServer();
                if (server == null) throw new IllegalStateException("no integrated server");
                server.execute(() -> {
                    for (DigimonEntity entity : out) hide(entity, entity.getId() != body.id());
                });
                return true;
            });
            context.until(present(shown));
        }

        /** The pool filled back in and every body gone: the world as the group found it. */
        void restore(SceneContext context) {
            showHud(context.minecraft());
            BlockPos[] probe = new BlockPos[1];
            context.onServer(server -> {
                clear();
                probe[0] = dig(server.overworld(), false);
                islands.clear();
                AnalyzerRecord record = AnalyzerSavedData.get(server).record(tamer(server).getUUID());
                if (!species(record).equals(recordedSpecies) || !marks(record).equals(recordedMarks)) {
                    throw new IllegalStateException("the tamer's Analyzer record changed during the group: "
                            + recordedSpecies + " " + recordedMarks + " -> " + species(record) + " " + marks(record));
                }
            });
            context.until(drawn(() -> probe[0], Blocks.GRASS_BLOCK));
            context.until(present(Map.of()));
        }

        private void remember(MinecraftServer server) {
            AnalyzerRecord record = AnalyzerSavedData.get(server).record(tamer(server).getUUID());
            recordedSpecies = species(record);
            recordedMarks = marks(record);
        }

        private void clear() {
            for (DigimonEntity entity : out) entity.discard();
            out.clear();
        }

        private void add(MinecraftServer server, DigimonEntity entity) {
            if (!server.overworld().addFreshEntity(entity)) throw new IllegalStateException("could not add " + entity);
            out.add(entity);
        }

        /**
         * Digs the pool (water from the bedrock up to the grass's level, the islands left standing) or fills it back in
         * (dirt under grass), telling clients only: no neighbour updates, no flow.
         *
         * @return a block of the pool, to see the change arrive on the client
         */
        private BlockPos dig(ServerLevel level, boolean water) {
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            for (int x = POOL_MIN_X; x <= POOL_MAX_X; x++) {
                for (int z = POOL_MIN_Z; z <= POOL_MAX_Z; z++) {
                    if (water && islands.contains(new BlockPos(x, GROUND_Y, z))) continue;
                    for (int y = GROUND_Y - DEPTH + 1; y <= GROUND_Y; y++) {
                        BlockState state = water ? Blocks.WATER.defaultBlockState()
                                : y == GROUND_Y ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState();
                        level.setBlock(at.set(x, y, z), state, Block.UPDATE_CLIENTS);
                    }
                }
            }
            return new BlockPos(POOL_MIN_X, GROUND_Y, POOL_MIN_Z);
        }
    }

    /**
     * Server thread: hides a body under vanilla's invisibility, or shows it. The effect, not the bare flag: each sync
     * sets the flag from the effects, and a step ticks them.
     */
    private static void hide(DigimonEntity entity, boolean hidden) {
        if (hidden) entity.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, MobEffectInstance.INFINITE_DURATION, 0, false, false, false));
        else entity.removeEffect(MobEffects.INVISIBILITY);
        entity.setInvisible(hidden);
    }

    /** Server thread: a wild body of the species, no AI, its UUID and network id fixed, not yet in the level. */
    private static DigimonEntity create(MinecraftServer server, Body body) {
        DigimonSpecies species = DigimonSpeciesRegistry.getOrThrow(body.species());
        DigimonEntity entity = DCEntityTypes.DIGIMON.create(server.overworld(), EntitySpawnReason.COMMAND);
        if (entity == null) throw new IllegalStateException("no Digimon entity for " + body.species());
        entity.initializeAs(species, LEVEL);
        entity.setId(body.id());
        entity.setUUID(body.uuid());
        entity.setNoAi(true);
        entity.setSilent(true);
        entity.setPersistenceRequired();
        return entity;
    }

    /**
     * How far ahead of the camera a body stands, in whole blocks: its top and nameplate under the frame's top, its feet
     * above the hotbar, and its near side out of the crosshair's reach.
     *
     * @param feet where its feet are, in blocks above the camera's
     */
    private static int distance(DigimonEntity body, ServerPlayer tamer, double feet) {
        double eye = tamer.getEyeHeight();
        double top = feet + body.getBbHeight() * MODEL_MARGIN + NAMEPLATE - eye;
        double distance = Math.max(MIN_DISTANCE, body.getBbWidth() / 2 + CLEARANCE);
        distance = Math.max(distance, top / TOP_SLOPE);
        distance = Math.max(distance, (eye - feet) / BOTTOM_SLOPE);
        return (int) Math.ceil(distance);
    }

    /**
     * Server thread: the body's feet on the middle of a block {@code distance} blocks straight ahead of the camera and
     * {@code feet} blocks above its feet, facing {@link #YAW}.
     */
    private static void place(DigimonEntity entity, int distance, int feet) {
        entity.snapTo(SceneWorld.X, SceneWorld.Y + feet, SceneWorld.Z + distance, YAW, 0.0F);
        entity.setYHeadRot(YAW);
        entity.setYBodyRot(YAW);
    }

    private static ServerPlayer tamer(MinecraftServer server) {
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        if (players.size() != 1) throw new IllegalStateException("the scenes world has " + players.size() + " players");
        return players.getFirst();
    }

    private static List<Identifier> species(AnalyzerRecord record) {
        return record == null ? List.of() : record.species();
    }

    private static String marks(AnalyzerRecord record) {
        return record == null ? "[]" : record.marks().toString();
    }

    private static void showHud(Minecraft minecraft) {
        Hud hud = minecraft.gui.hud;
        if (hud.isHidden()) hud.toggle();
    }

    /**
     * The client holds exactly the group's bodies named, each shown or hidden as given, and none of the group's
     * others. A Digimon that is not the group's fails the scene: another group left it in the world.
     */
    private static Predicate<Minecraft> present(Map<Integer, Boolean> shown) {
        return waiting("bodies", minecraft -> {
            int found = 0;
            for (Entity entity : minecraft.level.entitiesForRendering()) {
                if (!(entity instanceof DigimonEntity digimon)) continue;
                if (digimon.getId() < FIRST_ID) {
                    throw new IllegalStateException("a Digimon from outside the group is in the world: "
                            + digimon.getSpeciesId() + " " + digimon.getUUID());
                }
                Boolean visible = shown.get(digimon.getId());
                if (visible == null) return "body " + digimon.getId() + " still there";
                if (digimon.isInvisible() == visible) return "body " + digimon.getId() + " not yet " + (visible ? "shown" : "hidden");
                found++;
            }
            return found == shown.size() ? null : found + " of " + shown.size() + " bodies arrived";
        });
    }

    /**
     * The client shows {@code block} at the pool's probe, has drawn every section and has no light left to spread,
     * {@link #DRAWN_TICKS} ticks in a row.
     */
    private static Predicate<Minecraft> drawn(Supplier<BlockPos> probe, Block block) {
        int[] still = {0};
        return waiting("blocks", minecraft -> {
            String why = !minecraft.level.getBlockState(probe.get()).is(block) ? "no " + block + " at " + probe.get()
                    : !minecraft.levelRenderer.hasRenderedAllSections() ? "sections left to draw"
                    : minecraft.level.getLightEngine().hasLightWork() ? "light left to spread" : null;
            still[0] = why == null ? still[0] + 1 : 0;
            return still[0] >= DRAWN_TICKS ? null : why == null ? "drawn " + still[0] + " ticks" : why;
        });
    }

    /** A wait that answers why it is not over (null once it is), logged every {@link #REPORT_TICKS} ticks it lasts. */
    private static Predicate<Minecraft> waiting(String what, java.util.function.Function<Minecraft, String> why) {
        int[] asked = {0};
        return minecraft -> {
            String reason = why.apply(minecraft);
            if (reason != null && ++asked[0] % REPORT_TICKS == 0) {
                Constants.LOG.info("[client-scenario] scenes world waiting for {} after {} ticks: {}", what, asked[0], reason);
            }
            return reason == null;
        };
    }
}
