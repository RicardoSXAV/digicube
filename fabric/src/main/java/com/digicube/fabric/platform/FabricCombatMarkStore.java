package com.digicube.fabric.platform;

import com.digicube.Constants;
import com.digicube.entity.CombatMarkStore;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.LivingEntity;

/**
 * Fabric's {@link CombatMarkStore}: each readout is a data attachment of its own ({@code digicube:combat_marks},
 * {@code digicube:combat_marks2}). Fabric sends a changed value at once to the body itself, when it is a player, and to
 * every client tracking it, and the values last set to a client that starts tracking it, right after its spawn packet
 * ({@code EntityTrackingEvents.START_TRACKING}). With no persistence codec they
 * are never saved. A readout of 0 is kept as no attachment, so a body without marks sends nothing. Fabric copies a
 * body's attachments to the body a dimension change makes; clients there see the copy until the tracker's next send.
 */
public final class FabricCombatMarkStore implements CombatMarkStore {

    private static final AttachmentType<Integer> MARKS = synced("combat_marks");
    private static final AttachmentType<Integer> MARKS2 = synced("combat_marks2");
    static final FabricCombatMarkStore INSTANCE = new FabricCombatMarkStore();

    private FabricCombatMarkStore() {}

    /**
     * Loading this class registers both types. The mod initializer calls this on client and server alike: a client
     * names the synced types it knows while it configures, and is sent only those.
     */
    public static void init() {}

    private static AttachmentType<Integer> synced(String path) {
        return AttachmentRegistry.create(Constants.id(path),
                builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
    }

    @Override
    public int marks(LivingEntity entity) {
        return entity.getAttachedOrElse(MARKS, 0);
    }

    @Override
    public int marks2(LivingEntity entity) {
        return entity.getAttachedOrElse(MARKS2, 0);
    }

    @Override
    public void set(LivingEntity entity, int marks, int marks2) {
        put(entity, MARKS, marks);
        put(entity, MARKS2, marks2);
    }

    private static void put(LivingEntity entity, AttachmentType<Integer> type, int value) {
        if (entity.getAttachedOrElse(type, 0) != value) entity.setAttached(type, value == 0 ? null : value);
    }
}
