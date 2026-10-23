package com.digicube.entity;

import net.minecraft.world.entity.LivingEntity;

/**
 * Where every living entity keeps the two packed readouts of its combat marks ({@link CombatMarkState#digicube$marks()}
 * and {@link CombatMarkState#digicube$marks2()}): each loader's data attachments, reached through
 * {@link com.digicube.platform.services.IPlatformHelper#combatMarks()}. Not vanilla's synced entity data, which a mod
 * may not add to a class it does not own (NeoForge refuses it). The server writes them; the body itself, when it is a
 * player, and every client tracking it receive each change and the current values when tracking starts. They are never
 * saved with the entity.
 */
public interface CombatMarkStore {

    /** The first readout; 0 while the body has none of its marks. */
    int marks(LivingEntity entity);

    /** The second readout; 0 while the body has none of its marks. */
    int marks2(LivingEntity entity);

    /** Server side, each tick: both readouts as they are now. A value that changed reaches the clients. */
    void set(LivingEntity entity, int marks, int marks2);
}
