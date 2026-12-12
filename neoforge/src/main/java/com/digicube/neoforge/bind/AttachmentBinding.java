package com.digicube.neoforge.bind;

import com.digicube.Constants;
import com.digicube.entity.CombatMarkStore;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Fabric API {@code attachment.v1} on NeoForge: the data attachments that keep a living entity's combat marks
 * ({@code FabricCombatMarkStore} on Fabric), reached through {@code NeoForgePlatformHelper.combatMarks()}.
 *
 * <p>Each readout is a synced attachment of its own ({@code digicube:combat_marks}, {@code digicube:combat_marks2}),
 * sent to every client: NeoForge sends a value that is set or removed at once to the body itself, when it is a player,
 * and to every client tracking it, and the values last set to a client that starts tracking it, in the pairing bundle
 * right after its spawn packet. With no serializer they are never saved. A readout of 0 is kept as no attachment, so a
 * body without marks sends nothing. NeoForge's {@code setData} syncs on every call and its {@code removeData} even when
 * nothing was there, so the store writes only a value that changed, as Fabric's {@code setAttached} does itself, and
 * reads with {@code getExistingDataOrNull}, never {@code getData}, which creates the value and syncs it.
 *
 * <p>NeoForge copies only saved attachments to a new body, so {@link #transfer} copies these two where Fabric's
 * attachment API copies them: to the body a dimension change makes ({@code MixinEntityAttachmentTransfer}) and to the
 * player a respawn keeping all its data makes, leaving the End ({@code MixinPlayerListAttachmentTransfer}).
 */
public final class AttachmentBinding {

    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, Constants.MOD_ID);
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<Integer>> MARKS = synced("combat_marks");
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<Integer>> MARKS2 = synced("combat_marks2");

    private static final CombatMarkStore STORE = new CombatMarkStore() {
        @Override
        public int marks(LivingEntity entity) {
            return read(entity, MARKS.get());
        }

        @Override
        public int marks2(LivingEntity entity) {
            return read(entity, MARKS2.get());
        }

        @Override
        public void set(LivingEntity entity, int marks, int marks2) {
            put(entity, MARKS.get(), marks);
            put(entity, MARKS2.get(), marks2);
        }
    };

    private AttachmentBinding() {}

    /**
     * Registers both types, on client and server alike: NeoForge syncs only the types both sides registered. The
     * {@code @Mod} constructor calls this, before the attachment types' register event fires.
     */
    public static void init(IEventBus modBus) {
        TYPES.register(modBus);
    }

    /** The combat marks' store ({@code IPlatformHelper.combatMarks()}). */
    public static CombatMarkStore combatMarks() {
        return STORE;
    }

    /**
     * Fabric's attachment transfer for these two types, outside a death: each readout {@code original} holds is set on
     * {@code target} unless it already holds the same, and sent at once to whoever tracks the target then.
     */
    public static void transfer(Entity original, Entity target) {
        copy(original, target, MARKS.get());
        copy(original, target, MARKS2.get());
    }

    private static DeferredHolder<AttachmentType<?>, AttachmentType<Integer>> synced(String path) {
        return TYPES.register(path, () -> AttachmentType.builder(() -> 0).sync(ByteBufCodecs.VAR_INT).build());
    }

    private static int read(LivingEntity entity, AttachmentType<Integer> type) {
        Integer value = entity.getExistingDataOrNull(type);
        return value == null ? 0 : value;
    }

    private static void put(LivingEntity entity, AttachmentType<Integer> type, int value) {
        if (read(entity, type) == value) return;
        if (value == 0) entity.removeData(type);
        else entity.setData(type, value);
    }

    private static void copy(Entity original, Entity target, AttachmentType<Integer> type) {
        Integer value = original.getExistingDataOrNull(type);
        if (value != null && !value.equals(target.getExistingDataOrNull(type))) target.setData(type, value);
    }
}
