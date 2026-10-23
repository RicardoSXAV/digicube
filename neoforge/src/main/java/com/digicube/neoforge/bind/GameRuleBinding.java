package com.digicube.neoforge.bind;

import com.digicube.mode.DigiCubeMode;
import net.minecraft.world.level.gamerules.GameRule;
import net.neoforged.bus.api.IEventBus;

/**
 * Fabric API {@code gamerule.v1} on NeoForge: the {@code digicube:mode} game rule ({@code FabricModes} on Fabric)
 * and its change callback.
 */
public final class GameRuleBinding {
    private static GameRule<DigiCubeMode> rule;

    private GameRuleBinding() {}

    public static void init(IEventBus modBus) {
    }

    /** {@code digicube:mode}: unset until Create World picks TAMER or CLASSIC. */
    public static GameRule<DigiCubeMode> rule() {
        if (rule == null) throw new IllegalStateException("The DigiCube Mode game rule is not registered");
        return rule;
    }
}
