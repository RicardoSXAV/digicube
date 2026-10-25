package com.digicube.client.scenes;

import com.digicube.mode.DigiCubeMode;
import com.digicube.mode.DigiCubeModes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.flat.FlatLayerInfo;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.storage.LevelStorageSource;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The scenes world, made again on every run: a flat plains world (bedrock, two dirt, grass; no structures, lakes or
 * decoration) with a fixed seed, peaceful survival, no mob spawning, the clock stopped at noon, clear weather held, the
 * TAMER mode staged ({@link DigiCubeModes#stage}), the tamer's inventory emptied and stood on a fixed spot and facing.
 * Once its sections are drawn the level is frozen ({@code ServerTickRateManager}) so bodies, particles and animated
 * textures stand still; a scene runs it on only through {@link SceneContext#step}.
 */
public final class SceneWorld {

    /** The world's folder under {@code saves/}; a run deletes the last run's one first. */
    public static final String LEVEL_ID = "digicube_scenes";
    public static final long SEED = 0L;
    /** The day clock's ticks: noon. */
    public static final long TIME = 6000L;
    /** The camera's spot: the tamer's feet on the grass, at the middle of a block, facing south and a little down. */
    public static final double X = 0.5;
    public static final double Y = -60.0;
    public static final double Z = 0.5;
    public static final float YAW = 0.0F;
    public static final float PITCH = 15.0F;
    /** Clear weather this long, with the weather cycle off as well. */
    private static final int CLEAR_TICKS = 1_000_000;

    private SceneWorld() {}

    /** Deletes the last run's scenes world and creates it again; the client joins it on its own. */
    static void create(Minecraft minecraft) throws IOException {
        LevelStorageSource levels = minecraft.getLevelSource();
        if (levels.levelExists(LEVEL_ID)) {
            try (LevelStorageSource.LevelStorageAccess access = levels.createAccess(LEVEL_ID)) {
                access.deleteLevel();
            }
        }
        LevelSettings settings = new LevelSettings("DigiCube Scenes", GameType.SURVIVAL,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
        minecraft.createWorldOpenFlows().createFreshLevel(LEVEL_ID, settings, new WorldOptions(SEED, false, false),
                SceneWorld::dimensions, new TitleScreen());
    }

    private static WorldDimensions dimensions(HolderLookup.Provider registries) {
        FlatLevelGeneratorSettings flat = new FlatLevelGeneratorSettings(Optional.of(HolderSet.<StructureSet>direct()),
                registries.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS), List.of());
        flat.getLayersInfo().add(new FlatLayerInfo(1, Blocks.BEDROCK));
        flat.getLayersInfo().add(new FlatLayerInfo(2, Blocks.DIRT));
        flat.getLayersInfo().add(new FlatLayerInfo(1, Blocks.GRASS_BLOCK));
        flat.updateLayers();
        return WorldPresets.createNormalWorldDimensions(registries).replaceOverworldGenerator(registries, new FlatLevelSource(flat));
    }

    /**
     * The client is in the world: its level and tamer exist and the loading screen has closed. A screen the join opens
     * at once (the Partner Link, when loading took long) may already be up; the runner escapes it next.
     */
    static boolean joined(Minecraft minecraft) {
        return minecraft.level != null && minecraft.player != null && minecraft.getSingleplayerServer() != null
                && minecraft.gui.overlay() == null && !(minecraft.gui.screen() instanceof LevelLoadingScreen);
    }

    /** Server thread: the rules, clock, weather and mode the world keeps, and the tamer on the spot. */
    static void stage(MinecraftServer server) {
        GameRules rules = server.getGameRules();
        rules.set(GameRules.SPAWN_MOBS, false, server);
        rules.set(GameRules.ADVANCE_TIME, false, server);
        rules.set(GameRules.ADVANCE_WEATHER, false, server);
        ServerLevel level = server.overworld();
        level.dimensionType().defaultClock().ifPresent(clock -> server.clockManager().setTotalTicks(clock, TIME));
        server.setWeatherParameters(CLEAR_TICKS, 0, false, false);
        DigiCubeModes.stage(server, DigiCubeMode.TAMER);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            player.getInventory().clearContent();
            player.teleportTo(level, X, Y, Z, Set.of(), YAW, PITCH, true);
        }
    }

    /** Server thread: stops the level; only {@link SceneContext#step} runs it on. */
    static void freeze(MinecraftServer server) {
        server.tickRateManager().setFrozen(true);
    }

    /**
     * Before a world capture: the tamer faces the camera's way with no turn to interpolate, as the panorama capture
     * does, and must still stand on the spot.
     */
    static void pinCamera(Minecraft minecraft) {
        pinCamera(minecraft, YAW, PITCH);
    }

    static void pinCamera(Minecraft minecraft, float yaw, float pitch) {
        LocalPlayer player = minecraft.player;
        if (player == null) throw new IllegalStateException("no tamer in the scenes world");
        if (Math.abs(player.getX() - X) > 1.0E-4 || Math.abs(player.getY() - Y) > 1.0E-4 || Math.abs(player.getZ() - Z) > 1.0E-4) {
            throw new IllegalStateException("the tamer left the camera's spot: " + player.position());
        }
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.yRotO = yaw;
        player.xRotO = pitch;
    }
}
