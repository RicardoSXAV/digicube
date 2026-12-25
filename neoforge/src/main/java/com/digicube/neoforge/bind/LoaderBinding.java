package com.digicube.neoforge.bind;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;

import java.nio.file.Path;

/**
 * Fabric Loader's queries ({@code FabricLoader.getInstance()}) on NeoForge: whether a mod is installed, whether the
 * game runs from a dev workspace, and the game and config directories. {@code NeoForgePlatformHelper} answers the
 * shared code's platform calls with these, where the Fabric helper asks {@code FabricLoader}.
 */
public final class LoaderBinding {

    private LoaderBinding() {}

    /** Nothing to subscribe: FML has every answer before this mod is constructed, as Fabric Loader does. */
    public static void init(IEventBus modBus) {
    }

    /** Fabric's {@code isModLoaded}: the id among the loaded mods, a list FML builds before it constructs any mod. */
    public static boolean isModLoaded(String modId) {
        return ModList.get().isLoaded(modId);
    }

    /** Fabric's {@code isDevelopmentEnvironment}: true in a dev run, false from a shipped jar. */
    public static boolean isDevelopmentEnvironment() {
        return !FMLEnvironment.isProduction();
    }

    /** Fabric's {@code getGameDir}: the directory the game runs in, absolute and normalized. */
    public static Path gameDirectory() {
        return FMLPaths.GAMEDIR.get();
    }

    /** Fabric's {@code getConfigDir}: {@code config} in the game directory, created at the call when missing. */
    public static Path configDirectory() {
        return FMLPaths.getOrCreateGameRelativePath(FMLPaths.CONFIGDIR.relative());
    }
}
