package com.digicube.entity;

import net.minecraft.world.entity.LivingEntity;

/**
 * How a client gets the two packed readouts of a living entity's combat marks ({@link CombatMarkState#digicube$marks()}
 * and {@link CombatMarkState#digicube$marks2()}): each loader's data attachments, reached through
 * {@link com.digicube.platform.services.IPlatformHelper#combatMarks()}. Not vanilla's synced entity data, which a mod
 * may not add to a class it does not own (NeoForge refuses it). The server reads its own copy ({@code MixinLivingEntity})
 * and puts it here only from vanilla's ordinary tracker send ({@code MixinServerEntity}); the body itself, when it is a
 * player, and every client tracking it receive each change. A client that starts tracking the body gets the values last
 * put here from the loader's start-tracking sync, after the spawn packet, as vanilla's pairing gives it the entity data
 * last sent. They are never saved.
 */
public interface CombatMarkStore {

    /** Client side: the first readout; 0 while the body has none of its marks. */
    int marks(LivingEntity entity);

    /** Client side: the second readout; 0 while the body has none of its marks. */
    int marks2(LivingEntity entity);

    /**
     * Server side, each tick right before the tracker sends the body's entity data: both readouts as they are now, mostly
     * unchanged. Only a value that changed goes out, at once, in the same flush as that entity data. On a client it
     * changes only that client's copy, as a client diagnostic stages a readout and puts it back.
     */
    void set(LivingEntity entity, int marks, int marks2);
}
