package com.digicube.client.scenes;

import com.digicube.Constants;
import com.digicube.analyzer.AnalyzerRecord;
import com.digicube.analyzer.AnalyzerSavedData;
import com.digicube.analyzer.AnalyzerWitness;
import com.digicube.digimon.DigimonSpecies;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.digivice.DigiviceSavedData;
import com.digicube.digivice.Digivices;
import com.digicube.entity.DigimonEntity;
import com.digicube.fabric.client.model.NativeGroundModel;
import com.digicube.fabric.client.render.DigimonRenderer;
import com.digicube.party.PartyManager;
import com.digicube.party.PartySavedData;
import com.digicube.registry.DCEntityTypes;
import com.digicube.registry.DCItems;
import com.digicube.scan.ScanSavedData;
import com.mojang.blaze3d.platform.NativeImage;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Group {@code world}: every species standing in the frozen scenes world ({@link SceneWorld}), seen from the fixed
 * camera with the HUD shown, so its lit body, its shadow (a serpent's along its body), its glow parts and the wild
 * nameplate are drawn as play draws them: {@code world/<id>.png}. Owned views ({@code world/owned_<id>.png}) use the
 * normal roster, snapshot and crosshair outline, with the camera aimed at the body's centre. Their 192x180 GUI crop
 * keeps the body and shadow while leaving the live party strip and hotbar outside it. The player is in creative for
 * these views, where a Champion may be deployed directly; temporary party, device, Analyzer and scan registries are
 * restored afterward, along with survival and the empty inventory ({@code world/owned_restored.png}). Then a still
 * pool dug in front of the camera,
 * {@code world/water.png}, where each species that swims stands on the floor in the pose it holds at rest in the water,
 * side on, and each body of fire ({@code glow} in the model catalog) stands on an island raised for it, water behind
 * and around it: {@code world/water_<id>.png}. The last image, {@code world/restored.png}, is the bare world again, the
 * same pixels as {@code world_base/hud_shown}. A species added as data adds its images.
 *
 * <p>Each wild body is a Digimon of level {@link #LEVEL} spawned on the integrated server with no AI, a UUID and a
 * network id fixed by its scene, with its feet on the middle of a block straight ahead of the camera, as far off as it
 * needs to be seen whole with its nameplate. A body standing on land or an island is never ticked: it is drawn as it
 * arrived. The swimmers are spawned with the pool under vanilla's invisibility, stepped {@link #SWIM_TICKS} ticks
 * together in the first one's scene, once they and the water are on the client, and shown in turn. A serpent's cached
 * presentation is initialized again after the renderer reaches its frozen partial tick, so its first still view starts
 * at a fixed age rather than accumulating the setup's frame cadence. The step's particles are cleared and the animated
 * sprites held on their first frame ({@link AnimatedSprites}). A hidden body
 * is out of a tamer's sight and a shown one is gone well before the Analyzer would record it; the last scene fails the
 * run if the tamer's Analyzer record changed.
 *
 * <p>The group needs the world as {@code world_base} leaves it, with no Digimon in it, and leaves it so: it runs before
 * any group that puts a tamer's partners out.
 */
final class WorldScenes {

    private static final String GROUP = "world";
    /** The level every body stands at, shown on its wild nameplate. */
    private static final int LEVEL = 10;
    /**
     * A standing body faces the camera turned 45 degrees to its right (a three-quarter view), a swimmer faces the
     * camera's right a little toward it (side on, its stretched pose and a serpent's trail across the frame): whole
     * steps of the angle packets carry.
     */
    private static final float YAW = 135.0F;
    private static final float SWIM_YAW = 112.5F;
    /** The first network id of the wild/water bodies; owned bodies have a separate range above them. */
    private static final int FIRST_ID = 1_000_000;
    private static final int SETTLE_TICKS = 2;
    /** Ticks the swimmers are stepped: a swimmer reaches its full water pose in 13. */
    private static final int SWIM_TICKS = 20;
    /** Ticks the client must stay with the blocks changed, every section drawn and no light left to spread. */
    private static final int DRAWN_TICKS = 10;
    /** A wait that lasts this many ticks says in the log what it still waits for. */
    private static final int REPORT_TICKS = 100;
    /**
     * {@code DIGICUBE_SCENES_GC=true}: a garbage collection before each capture. The renderer keeps a body's chained
     * parts in maps weakly keyed by the entity, whose equality is its id; the bodies' ids are never reused in a run, so
     * a run with it gives the same images as one without.
     */
    private static final boolean COLLECT = "true".equals(System.getenv("DIGICUBE_SCENES_GC"));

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
            Body body = new Body(kind.id(), "world/" + kind.id().getPath(), id++);
            scenes.add(Scene.world(GROUP, kind.id().getPath(), SETTLE_TICKS, context -> run.land(context, body)));
        }
        int ownedId = FIRST_ID + 2 * species.size();
        for (DigimonSpecies kind : species) {
            Body body = new Body(kind.id(), "world/owned_" + kind.id().getPath(), ownedId++);
            scenes.add(Scene.world(GROUP, "owned_" + kind.id().getPath(), SETTLE_TICKS, context -> run.owned(context, body)));
        }
        scenes.add(Scene.world(GROUP, "owned_restored", SETTLE_TICKS, run::endOwned));
        List<Body> swimmers = new ArrayList<>();
        List<Body> fire = new ArrayList<>();
        for (DigimonSpecies kind : species) {
            NativeGroundModel.Definition model = NativeGroundModel.definitions().get(kind.id());
            if (kind.locomotion().canSwim()) swimmers.add(new Body(kind.id(), "world/water_" + kind.id().getPath(), id++));
            else if (model != null && model.glow()) fire.add(new Body(kind.id(), "world/water_" + kind.id().getPath(), id++));
        }
        scenes.add(Scene.world(GROUP, "water", SETTLE_TICKS, context -> run.pool(context, swimmers)));
        for (int i = 0; i < swimmers.size(); i++) {
            Body body = swimmers.get(i);
            boolean first = i == 0;
            scenes.add(Scene.world(GROUP, "water_" + body.species().getPath(), SETTLE_TICKS,
                    context -> run.swim(context, swimmers, body, first)));
        }
        for (Body body : fire) {
            scenes.add(Scene.world(GROUP, "water_" + body.species().getPath(), SETTLE_TICKS, context -> run.island(context, body)));
        }
        scenes.add(Scene.world(GROUP, "restored", SETTLE_TICKS, run::restore));
        return scenes;
    }

    /**
     * One body of the group.
     *
     * @param scene the scene it belongs to, which fixes its UUID
     * @param id    its network id
     */
    private record Body(Identifier species, String scene, int id) {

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
        private AnalyzerSavedData originalAnalyzer;
        private AnalyzerRecord originalRecord;
        /** Server thread: the island standing in the pool, if one does. */
        private BlockPos island;
        /** Server thread: the original registries stay untouched while the owned views use temporary ones. */
        private PartySavedData parties;
        private AnalyzerSavedData analyzer;
        private ScanSavedData scan;
        private DigiviceSavedData devices;
        private GameType gameType;
        /** Client thread: the hand's settled view interpolation before any owned scene changes the camera heading. */
        private float[] handPose;

        /** A body on land, never ticked. */
        void land(SceneContext context, Body body) {
            showHud(context.minecraft());
            context.onServer(server -> {
                if (recordedSpecies == null) remember(server);
                clear(server);
                DigimonEntity entity = create(server, body);
                hide(entity, true);
                place(entity, distance(entity, tamer(server), 0), 0, YAW);
                add(server, entity);
            });
            showClient(context, Map.of(body.id(), true));
        }

        /** An owned body reached through the real load/roster hooks and aimed at through the ordinary client ray. */
        void owned(SceneContext context, Body body) {
            showHud(context.minecraft());
            if (handPose == null) {
                var clientPlayer = context.minecraft().player;
                handPose = new float[]{clientPlayer.xBob, clientPlayer.xBobO, clientPlayer.yBob, clientPlayer.yBobO};
            }
            // The live HUD is needed for partner aim. Keep its animated strip and hotbar outside this body view.
            context.crop(118, 0, 192, 180);
            context.onServer(server -> {
                clear(server);
                ServerPlayer player = tamer(server);
                var storage = server.overworld().getDataStorage();
                if (parties == null) {
                    parties = PartySavedData.get(server);
                    if (!parties.roster().owned(player.getUUID()).isEmpty() || !player.getInventory().isEmpty()) {
                        throw new IllegalStateException("owned world scenes require an empty party and inventory");
                    }
                    analyzer = AnalyzerSavedData.get(server);
                    scan = ScanSavedData.get(server);
                    devices = DigiviceSavedData.get(server);
                    gameType = player.gameMode();
                    // Already-known fixture species must not leave discovery badges in the later screens.
                    AnalyzerSavedData stagedAnalyzer = new AnalyzerSavedData();
                    stagedAnalyzer.open(player.getUUID(), DigimonSpeciesRegistry.all().stream()
                            .map(DigimonSpecies::id).toList());
                    storage.set(AnalyzerSavedData.TYPE, stagedAnalyzer);
                    storage.set(ScanSavedData.TYPE, new ScanSavedData());
                    storage.set(DigiviceSavedData.TYPE, new DigiviceSavedData());
                    player.setGameMode(GameType.CREATIVE);
                    Digivices.replace(player, new ItemStack(DCItems.DIGIVICE));
                    player.getInventory().setItem(9, player.getInventory().getItem(0));
                    player.getInventory().setItem(0, ItemStack.EMPTY);
                    player.containerMenu.broadcastChanges();
                }
                PartySavedData staged = new PartySavedData();
                storage.set(PartySavedData.TYPE, staged);
                staged.session(player.getUUID()).creative = true;
                DigimonEntity entity = create(server, body);
                entity.setOwner(player);
                NativeGroundModel.Definition model = NativeGroundModel.definitions().get(body.species());
                double margin = model == null ? 0 : model.cullingMargin() * entity.getBody().modelScale();
                // Pad the culling extent for long snouts and tails; stay inside the ordinary 24-block aim reach.
                int framed = Math.max(distance(entity, player, 0),
                        (int) Math.ceil(Math.min(22, (entity.getBbWidth() + 2 * margin) * 1.2)));
                place(entity, framed, 0, YAW);
                add(server, entity);
                var member = staged.roster().get(body.uuid());
                if (member == null || member.slot() != 0 || PartyManager.live(staged, member) != entity) {
                    throw new IllegalStateException("owned body did not enter the live party: " + body.species());
                }
                staged.session(player.getUUID()).sync.invalidate();
            });
            context.until(present(Map.of(body.id(), true)));
            context.until(minecraft -> {
                Entity entity = minecraft.level.getEntity(body.id());
                double distance = entity.getZ() - minecraft.player.getZ();
                float pitch = (float) Math.toDegrees(Math.atan2(minecraft.player.getEyeY()
                        - entity.getY() - entity.getBbHeight() * .5, distance));
                context.camera(SceneWorld.YAW, pitch);
                minecraft.gui.toastManager().clear();
                return minecraft.shouldEntityAppearGlowing(entity);
            });
        }

        /** Restores the exact registries and empty inventory before water scenes or the later staged tamer. */
        void endOwned(SceneContext context) {
            showHud(context.minecraft());
            context.camera(SceneWorld.YAW, SceneWorld.PITCH);
            requireRestored(context);
            context.onServer(server -> {
                clear(server);
                ServerPlayer player = tamer(server);
                var storage = server.overworld().getDataStorage();
                player.getInventory().clearContent();
                player.containerMenu.broadcastChanges();
                storage.set(PartySavedData.TYPE, parties);
                storage.set(AnalyzerSavedData.TYPE, analyzer);
                storage.set(ScanSavedData.TYPE, scan);
                storage.set(DigiviceSavedData.TYPE, devices);
                verifyRecord(server);
                player.setGameMode(gameType);
                // The original connection baseline remembers the empty party and would deduplicate its restoration.
                parties.forgetSession(player.getUUID());
            });
            context.until(present(Map.of()));
            context.until(minecraft -> {
                var player = minecraft.player;
                if (!player.getInventory().isEmpty() || player.isCreative() != (gameType == GameType.CREATIVE)) return false;
                player.xBob = handPose[0];
                player.xBobO = handPose[1];
                player.yBob = handPose[2];
                player.yBobO = handPose[3];
                return true;
            });
        }

        /** The bare pool, dug with every swimmer in it spawned hidden. */
        void pool(SceneContext context, List<Body> swimmers) {
            showHud(context.minecraft());
            Map<Integer, Boolean> hidden = new HashMap<>();
            for (Body body : swimmers) hidden.put(body.id(), false);
            BlockPos probe = new BlockPos(POOL_MIN_X, GROUND_Y, POOL_MIN_Z);
            context.onServer(server -> {
                clear(server);
                ServerPlayer tamer = tamer(server);
                ServerLevel level = server.overworld();
                for (int x = POOL_MIN_X; x <= POOL_MAX_X; x++) {
                    for (int z = POOL_MIN_Z; z <= POOL_MAX_Z; z++) column(level, x, z, true);
                }
                for (Body body : swimmers) {
                    DigimonEntity entity = create(server, body);
                    hide(entity, true);
                    place(entity, distance(entity, tamer, -DEPTH), -DEPTH, SWIM_YAW);
                    add(server, entity);
                }
            });
            context.until(drawn(() -> probe, Blocks.WATER));
            context.until(present(hidden));
            context.until(minecraft -> {
                AnimatedSprites.firstFrame(minecraft);
                return true;
            });
        }

        /**
         * One swimmer shown, the one before hidden. The first scene steps them all, now that they and the water are on
         * the client, so each ticks the same number of times on both sides.
         */
        void swim(SceneContext context, List<Body> swimmers, Body body, boolean first) {
            showHud(context.minecraft());
            Map<Integer, Boolean> shown = new HashMap<>();
            for (Body other : swimmers) shown.put(other.id(), other == body);
            if (first) context.step(SWIM_TICKS);
            context.until(minecraft -> {
                if (first) {
                    minecraft.particleEngine.clearParticles();
                    AnimatedSprites.firstFrame(minecraft);
                }
                return true;
            });
            showClient(context, shown);
            context.until(minecraft -> {
                DigimonEntity entity = (DigimonEntity) minecraft.level.getEntity(body.id());
                if (entity.getBody().serpent() == null) return true;
                // Quiet ticks can share one catch-up frame. Observe the renderer's frozen partial tick explicitly
                // before starting this stationary body's presentation, so every extraction sees the same age.
                if (!minecraft.level.tickRateManager().isEntityFrozen(entity)
                        || minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false) != 1.0F) return false;
                DigimonRenderer renderer = (DigimonRenderer) minecraft.getEntityRenderDispatcher().getRenderer(entity);
                renderer.resetSerpentPresentation(entity);
                return true;
            });
        }

        /** A body of fire on an island raised under it in the pool (the last one's sunk again), never ticked. */
        void island(SceneContext context, Body body) {
            showHud(context.minecraft());
            BlockPos[] probe = new BlockPos[1];
            context.onServer(server -> {
                clear(server);
                ServerLevel level = server.overworld();
                if (island != null) column(level, island.getX(), island.getZ(), true);
                DigimonEntity entity = create(server, body);
                hide(entity, true);
                place(entity, distance(entity, tamer(server), 0), 0, YAW);
                island = BlockPos.containing(entity.getX(), GROUND_Y, entity.getZ());
                column(level, island.getX(), island.getZ(), false);
                probe[0] = island;
                add(server, entity);
            });
            context.until(drawn(() -> probe[0], Blocks.GRASS_BLOCK));
            showClient(context, Map.of(body.id(), true));
            holdWitness(context, body.id());
        }

        /** A bounded observation control: the level stays frozen while the real server clock runs. */
        void holdWitness(SceneContext context, int bodyId) {
            int[] began = {-1};
            boolean[] clientLogged = {false};
            AtomicReference<CompletableFuture<Boolean>> asked = new AtomicReference<>();
            context.until(client -> {
                DigimonEntity shown = (DigimonEntity) client.level.getEntity(bodyId);
                if (!clientLogged[0]) {
                    clientLogged[0] = true;
                    Constants.LOG.info("[world-witness] client begin hidden={} effect={} frozen={} age={}",
                            shown.isInvisible(), shown.hasEffect(MobEffects.INVISIBILITY), client.level.tickRateManager().isEntityFrozen(shown), shown.tickCount);
                }
                MinecraftServer server = client.getSingleplayerServer();
                if (asked.get() == null) asked.set(server.submit(() -> {
                    int tick = server.getTickCount();
                    ServerPlayer player = tamer(server);
                    DigimonEntity body = out.getFirst();
                    AnalyzerRecord record = AnalyzerSavedData.get(server).record(player.getUUID());
                    if (began[0] < 0) {
                        began[0] = tick;
                        Constants.LOG.info("[world-witness] begin server={} level={} frozen={} hidden={} effect={} sees={} record={} species={}",
                                tick, server.overworld().getGameTime(), server.tickRateManager().isFrozen(), body.isInvisible(),
                                body.hasEffect(MobEffects.INVISIBILITY), AnalyzerWitness.sees(player, body),
                                System.identityHashCode(record), species(record));
                    }
                    int elapsed = tick - began[0];
                    if (elapsed > 600) throw new IllegalStateException("world witness control exceeded 600 server ticks");
                    if (elapsed < 40) return false;
                    Constants.LOG.info("[world-witness] end elapsed={} server={} level={} frozen={} hidden={} effect={} sees={} record={} species={}",
                            elapsed, tick, server.overworld().getGameTime(), server.tickRateManager().isFrozen(), body.isInvisible(),
                            body.hasEffect(MobEffects.INVISIBILITY), AnalyzerWitness.sees(player, body),
                            System.identityHashCode(record), species(record));
                    return true;
                }));
                if (!asked.get().isDone()) return false;
                boolean done = asked.getAndSet(null).join();
                if (done) Constants.LOG.info("[world-witness] client end hidden={} effect={} frozen={} age={}",
                        shown.isInvisible(), shown.hasEffect(MobEffects.INVISIBILITY), client.level.tickRateManager().isEntityFrozen(shown), shown.tickCount);
                return done;
            });
        }

        /** The pool filled back in and every body gone: the world as the group found it. */
        void restore(SceneContext context) {
            showHud(context.minecraft());
            requireRestored(context);
            BlockPos probe = new BlockPos(POOL_MIN_X, GROUND_Y, POOL_MIN_Z);
            context.onServer(server -> {
                clear(server);
                ServerLevel level = server.overworld();
                for (int x = POOL_MIN_X; x <= POOL_MAX_X; x++) {
                    for (int z = POOL_MIN_Z; z <= POOL_MAX_Z; z++) column(level, x, z, false);
                }
                island = null;
                verifyRecord(server);
            });
            context.until(drawn(() -> probe, Blocks.GRASS_BLOCK));
            context.until(present(Map.of()));
        }

        private void remember(MinecraftServer server) {
            originalAnalyzer = AnalyzerSavedData.get(server);
            AnalyzerRecord record = originalRecord = originalAnalyzer.record(tamer(server).getUUID());
            if (record == null) throw new IllegalStateException("the scenes tamer has no initialized Analyzer record");
            recordedSpecies = species(record);
            recordedMarks = marks(record);
        }

        private void verifyRecord(MinecraftServer server) {
            AnalyzerSavedData data = AnalyzerSavedData.get(server);
            AnalyzerRecord record = data.record(tamer(server).getUUID());
            if (data != originalAnalyzer || record != originalRecord) {
                throw new IllegalStateException("the tamer's original Analyzer record was replaced during the group");
            }
            if (!species(record).equals(recordedSpecies) || !marks(record).equals(recordedMarks)) {
                throw new IllegalStateException("the tamer's Analyzer record changed during the group: "
                        + recordedSpecies + " " + recordedMarks + " -> " + species(record) + " " + marks(record));
            }
        }

        private void requireHidden(MinecraftServer server, DigimonEntity entity) {
            if (entity.isOwned()) return;
            if (!entity.isInvisible() || !entity.hasEffect(MobEffects.INVISIBILITY)
                    || entity.getEffect(MobEffects.INVISIBILITY).getDuration() != MobEffectInstance.INFINITE_DURATION
                    || AnalyzerWitness.sees(tamer(server), entity)) {
                throw new IllegalStateException("wild scene body escaped observation isolation: " + entity.getSpeciesId());
            }
        }

        private void clear(MinecraftServer server) {
            for (DigimonEntity entity : out) requireHidden(server, entity);
            for (DigimonEntity entity : out) entity.discard();
            out.clear();
        }

        private void add(MinecraftServer server, DigimonEntity entity) {
            if (!server.overworld().addFreshEntity(entity)) throw new IllegalStateException("could not add " + entity);
            out.add(entity);
            requireHidden(server, entity);
        }

        /** Keeps server bodies hidden; a client flag is sampled only during synchronous frame extraction. */
        private void showClient(SceneContext context, Map<Integer, Boolean> shown) {
            Map<Integer, Boolean> hidden = new HashMap<>();
            shown.keySet().forEach(id -> hidden.put(id, false));
            // Ordinary mob pairing carries the visibility metadata, not its active-effect collection.
            context.until(present(hidden));
            context.renderWith(render -> {
                ClientScenes.requirePresentationThread();
                Map<DigimonEntity, Boolean> previous = new HashMap<>();
                try {
                    for (var entry : shown.entrySet()) {
                        Entity entity = context.minecraft().level.getEntity(entry.getKey());
                        if (!(entity instanceof DigimonEntity body)) {
                            throw new IllegalStateException("the client fixture disappeared before capture: " + entry.getKey());
                        }
                        previous.put(body, body.isInvisible());
                        body.setInvisible(!entry.getValue());
                    }
                    for (DigimonEntity body : previous.keySet()) {
                        if (body.isInvisible() == shown.get(body.getId())) {
                            throw new IllegalStateException("client fixture visibility differs at capture: " + body.getId());
                        }
                        if (shown.get(body.getId())) Constants.LOG.info("[world-witness] draw id={} hidden={} prior={} effect={} frozen={} age={}",
                                body.getId(), body.isInvisible(), previous.get(body), body.hasEffect(MobEffects.INVISIBILITY),
                                context.minecraft().level.tickRateManager().isEntityFrozen(body), body.tickCount);
                    }
                    render.run();
                } finally {
                    previous.forEach(DigimonEntity::setInvisible);
                    previous.forEach((body, wasHidden) -> {
                        if (body.isInvisible() != wasHidden) throw new IllegalStateException("client fixture visibility was not restored: " + body.getId());
                    });
                }
            });
        }
    }

    /**
     * Server thread: the pool's column at ({@code x}, {@code z}) from the grass's level down to the bedrock, water or
     * the ground again (dirt under grass), telling clients only: no neighbour updates, no flow.
     */
    private static void column(ServerLevel level, int x, int z, boolean water) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int y = GROUND_Y - DEPTH + 1; y <= GROUND_Y; y++) {
            BlockState state = water ? Blocks.WATER.defaultBlockState()
                    : y == GROUND_Y ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState();
            level.setBlock(at.set(x, y, z), state, Block.UPDATE_CLIENTS);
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
     * {@code feet} blocks above its feet, facing {@code yaw}.
     */
    private static void place(DigimonEntity entity, int distance, int feet, float yaw) {
        entity.snapTo(SceneWorld.X, SceneWorld.Y + feet, SceneWorld.Z + distance, yaw, 0.0F);
        entity.setYHeadRot(yaw);
        entity.setYBodyRot(yaw);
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

    /** Both cleanups must return the exact starting frame, including the connection's HUD state. */
    private static void requireRestored(SceneContext context) {
        var reference = context.minecraft().gameDirectory.toPath().resolve(ClientScenes.FOLDER)
                .resolve("world_base/hud_shown.png");
        context.check(image -> {
            try (var input = Files.newInputStream(reference); NativeImage before = NativeImage.read(input)) {
                if (image.getWidth() != before.getWidth() || image.getHeight() != before.getHeight()) {
                    return "restored frame size differs from world_base/hud_shown";
                }
                int changed = 0;
                for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
                    if (image.getPixel(x, y) != before.getPixel(x, y)) changed++;
                }
                return changed == 0 ? null : "restored frame differs from world_base/hud_shown at " + changed + " pixels";
            } catch (IOException failure) {
                throw new IllegalStateException("could not read world_base/hud_shown", failure);
            }
        });
    }

    /**
     * The client holds exactly the group's bodies named, each shown or hidden as given, and none of the group's
     * others. A Digimon that is not the group's fails the scene: another group left it in the world. With
     * {@link #COLLECT} the garbage is collected the moment they are, before the scene settles and is captured.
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
            if (found != shown.size()) return found + " of " + shown.size() + " bodies arrived";
            if (COLLECT) System.gc();
            return null;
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
