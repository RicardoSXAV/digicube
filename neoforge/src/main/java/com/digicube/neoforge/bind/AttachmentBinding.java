package com.digicube.neoforge.bind;

import com.digicube.entity.CombatMarkStore;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;

/**
 * Fabric API {@code attachment.v1} on NeoForge: the data attachments that keep a living entity's combat marks
 * ({@code FabricCombatMarkStore} on Fabric), reached through {@code NeoForgePlatformHelper.combatMarks()}.
 */
public final class AttachmentBinding {

    /**
     * The store while no synced attachment type is registered: it keeps nothing, so the server reads its own copy of
     * the marks ({@code MixinLivingEntity}) and every client reads none.
     */
    private static final CombatMarkStore UNBOUND = new CombatMarkStore() {
        @Override
        public int marks(LivingEntity entity) {
            return 0;
        }

        @Override
        public int marks2(LivingEntity entity) {
            return 0;
        }

        @Override
        public void set(LivingEntity entity, int marks, int marks2) {
        }
    };

    private AttachmentBinding() {}

    public static void init(IEventBus modBus) {
    }

    /** The combat marks' store ({@code IPlatformHelper.combatMarks()}). */
    public static CombatMarkStore combatMarks() {
        return UNBOUND;
    }
}
